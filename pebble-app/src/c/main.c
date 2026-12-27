// Pebble Echo: comanda gli Echo/Alexa dal polso.
// L'orologio manda il testo (comando preferito o dettato) all'app Android Pebble Echo,
// che lo fa eseguire all'Echo scelto. Grafica nello stile di Pebble Mouse: sfondo
// pieno, barra dei pulsanti nera a destra, icona grande al centro, scritta in basso.
#include <pebble.h>

#define TR(it, en) (s_en ? (en) : (it))

// --- misure (schermo emery 200x228, come Pebble Mouse)
#define BAR_W 30          // barra dei pulsanti a destra
#define Y_UP 40           // altezza del pulsante SU
#define Y_SEL 114         // SELECT
#define Y_DOWN 190        // GIU
#define ICON_CY 104       // centro dell'icona grande
#define PK_LISTEN 1        // chiave persist: avvia gia in ascolto
#define LISTEN_DELAY_MS 400 // attesa prima della dettatura automatica (finestra gia disegnata)
#define BUBBLE_DY -4      // la sagoma al centro sta 4 pixel sopra ICON_CY
#define BLINK_MS 350      // lampeggio della sagoma mentre invia
#define STATUS_BASE 17    // dall'alto della scritta GOTHIC_18_BOLD alla sua ultima riga di pixel
#define TEXT_BOTTOM 193   // ultima riga della scritta di stato (punta della freccia GIU in Pebble Mouse)

#define TEXT_MAX 300      // lunghezza massima di un comando
#define LIST_MAX 900      // elenco (comandi o Echo) separato da \n
#define MAX_ITEMS 16
#define TICK_MS 40
#define SPIN_MS 1100      // un giro della luce mentre l'Echo lavora
#define SENT_HOLD_MS 600  // l'animazione "inviato" resta ferma un attimo
#define RESULT_MS 3500    // poi si torna al nome dell'Echo
#define HELLO_MS 2500     // ogni quanto si richiama il telefono se non risponde
#define HELLO_TRIES 6
#define TAP_MS 450        // tocco breve sul touch = dettatura
#define WORK_TIMEOUT_MS 15000   // senza risposta dal telefono dopo l'invio: errore

// Stati: i primi cinque arrivano anche dal telefono (chiave "state").
enum { ST_READY = 0, ST_WORKING = 1, ST_SENT = 2, ST_ERROR = 3, ST_LOGIN = 4, ST_OFFLINE = 5 };

static Window *s_main, *s_menu_win;
static Layer *s_canvas;
static MenuLayer *s_menu;
static bool s_menu_echos;          // il menu aperto è quello degli Echo (altrimenti i comandi)

static bool s_en;
static int s_state = ST_OFFLINE;
static char s_msg[96];             // scritta di stato mandata dal telefono
static int s_hello_left = HELLO_TRIES;

static char s_favs_buf[LIST_MAX];
static char *s_favs[MAX_ITEMS];
static int s_nfavs;
static char s_echos_buf[LIST_MAX];
static char *s_echos[MAX_ITEMS];
static int s_nechos;
static int s_sel = -1;

static DictationSession *s_dict;
static GDrawCommandSequence *s_sent_seq;
static AppTimer *s_anim, *s_hello_timer, *s_result_timer, *s_retry_timer;
static uint64_t s_t0;              // inizio dell'animazione in corso
static bool s_touch_ok;
static uint64_t s_down_ms;
static bool s_touching;

static uint64_t now_ms(void) {
  time_t s;
  uint16_t ms;
  time_ms(&s, &ms);
  return (uint64_t)s * 1000 + ms;
}

static void redraw(void) {
  if (s_canvas) layer_mark_dirty(s_canvas);
}

// ------------------------------------------------------------------ elenchi

// Divide il testo (righe separate da \n) nel buffer e negli puntatori.
static int split_list(const char *src, char *buf, char **items) {
  strncpy(buf, src, LIST_MAX - 1);
  buf[LIST_MAX - 1] = '\0';
  int n = 0;
  char *p = buf;
  while (*p && n < MAX_ITEMS) {
    items[n++] = p;
    char *nl = strchr(p, '\n');
    if (!nl) break;
    *nl = '\0';
    p = nl + 1;
  }
  return n;
}

// ------------------------------------------------------------------ invio al telefono

// Coda di messaggi: uno alla volta, ritentando se l'invio fallisce.
typedef struct {
  char cmd[8];
  char text[TEXT_MAX];
  int sel;
} Out;
#define QN 4
static Out s_q[QN];
static int s_qh, s_qn, s_tries;
static bool s_busy;

static void set_state(int st, const char *msg);
static void q_pump(void);

static void retry_cb(void *ctx) {
  s_retry_timer = NULL;
  q_pump();
}

static void retry_later(void) {
  if (!s_retry_timer) s_retry_timer = app_timer_register(400, retry_cb, NULL);
}

static void q_pump(void) {
  if (s_busy || !s_qn) return;
  Out *o = &s_q[s_qh];
  DictionaryIterator *it;
  if (app_message_outbox_begin(&it) != APP_MSG_OK) { retry_later(); return; }
  dict_write_cstring(it, MESSAGE_KEY_cmd, o->cmd);
  if (o->text[0]) dict_write_cstring(it, MESSAGE_KEY_text, o->text);
  if (o->sel >= 0) dict_write_int32(it, MESSAGE_KEY_sel, o->sel);
  if (app_message_outbox_send() == APP_MSG_OK) s_busy = true;
  else retry_later();
}

static void q_pop(void) {
  s_qh = (s_qh + 1) % QN;
  s_qn--;
  s_tries = 0;
}

static void send_cmd(const char *cmd, const char *text, int sel) {
  if (s_qn == QN) q_pop();   // coda piena: si perde il più vecchio
  Out *o = &s_q[(s_qh + s_qn) % QN];
  strncpy(o->cmd, cmd, sizeof(o->cmd) - 1);
  o->cmd[sizeof(o->cmd) - 1] = '\0';
  strncpy(o->text, text ? text : "", TEXT_MAX - 1);
  o->text[TEXT_MAX - 1] = '\0';
  o->sel = sel;
  s_qn++;
  q_pump();
}

static void outbox_sent(DictionaryIterator *it, void *ctx) {
  s_busy = false;
  if (s_qn) q_pop();
  q_pump();
}

static void outbox_failed(DictionaryIterator *it, AppMessageResult reason, void *ctx) {
  s_busy = false;
  if (!s_qn) return;
  if (++s_tries < 3) { retry_later(); return; }
  bool say = strcmp(s_q[s_qh].cmd, "say") == 0;
  q_pop();
  if (say) set_state(ST_ERROR, TR("Telefono non raggiungibile", "Phone not reachable"));
  q_pump();
}

static void send_say(const char *text) {
  if (!text || !text[0]) return;
  if (s_state == ST_LOGIN) { redraw(); return; }   // la scritta dice già di fare l'accesso
  set_state(ST_WORKING, NULL);
  send_cmd("say", text, -1);
}

static void hello_cb(void *ctx) {
  s_hello_timer = NULL;
  if (s_state != ST_OFFLINE) return;
  if (s_hello_left-- <= 0) { redraw(); return; }   // ora la scritta dice "telefono non collegato"
  send_cmd("hello", NULL, -1);
  s_hello_timer = app_timer_register(HELLO_MS, hello_cb, NULL);
}

// ------------------------------------------------------------------ animazioni e stato

static uint32_t seq_total(GDrawCommandSequence *s) {
  return s ? gdraw_command_sequence_get_total_duration(s) : 0;
}

static bool animating(void) {
  if (s_state == ST_WORKING) return true;
  return s_state == ST_SENT && s_sent_seq && now_ms() - s_t0 < seq_total(s_sent_seq) + SENT_HOLD_MS;
}

static void anim_tick(void *ctx) {
  s_anim = NULL;
  if (s_state == ST_WORKING && now_ms() - s_t0 > WORK_TIMEOUT_MS) {
    set_state(ST_ERROR, TR("Nessuna risposta dal telefono", "No answer from the phone"));
    return;
  }
  redraw();
  if (animating()) s_anim = app_timer_register(TICK_MS, anim_tick, NULL);
}

static void anim_kick(void) {
  if (!s_anim) s_anim = app_timer_register(TICK_MS, anim_tick, NULL);
  redraw();
}

static void result_cb(void *ctx) {
  s_result_timer = NULL;
  if (s_state == ST_SENT || s_state == ST_ERROR) {
    s_state = ST_READY;
    redraw();
  }
}

static void set_state(int st, const char *msg) {
  const int old = s_state;
  s_state = st;
  if (msg) {
    strncpy(s_msg, msg, sizeof(s_msg) - 1);
    s_msg[sizeof(s_msg) - 1] = '\0';
  }
  if (st != old || st == ST_SENT) s_t0 = now_ms();
  if (s_result_timer) { app_timer_cancel(s_result_timer); s_result_timer = NULL; }
  if (st == ST_SENT || st == ST_ERROR) s_result_timer = app_timer_register(RESULT_MS, result_cb, NULL);
  if (st == ST_SENT && old != ST_SENT) vibes_short_pulse();
  if (st == ST_ERROR && old != ST_ERROR) vibes_double_pulse();
  anim_kick();
}

// ------------------------------------------------------------------ messaggi dal telefono

static void inbox_received(DictionaryIterator *it, void *ctx) {
  Tuple *t = dict_find(it, MESSAGE_KEY_lang);
  if (t && t->type == TUPLE_CSTRING) s_en = strncmp(t->value->cstring, "it", 2) != 0;

  Tuple *cmd = dict_find(it, MESSAGE_KEY_cmd);
  if (!cmd || cmd->type != TUPLE_CSTRING) return;
  const char *c = cmd->value->cstring;
  Tuple *list = dict_find(it, MESSAGE_KEY_list);
  Tuple *sel = dict_find(it, MESSAGE_KEY_sel);
  Tuple *text = dict_find(it, MESSAGE_KEY_text);
  Tuple *state = dict_find(it, MESSAGE_KEY_state);

  if (strcmp(c, "favs") == 0) {
    s_nfavs = split_list(list && list->type == TUPLE_CSTRING ? list->value->cstring : "", s_favs_buf, s_favs);
    // Con i comandi arriva lopzione "avvia gia in ascolto" (sel = 1): la ricordo per il
    // prossimo avvio, quando il telefono potrebbe rispondere tardi.
    if (sel) persist_write_bool(PK_LISTEN, sel->value->int32 != 0);
  } else if (strcmp(c, "echos") == 0) {
    s_nechos = split_list(list && list->type == TUPLE_CSTRING ? list->value->cstring : "", s_echos_buf, s_echos);
    s_sel = sel ? (int)sel->value->int32 : -1;
    if (s_sel >= s_nechos) s_sel = -1;
  } else if (strcmp(c, "state") == 0 && state) {
    set_state((int)state->value->int32, text && text->type == TUPLE_CSTRING ? text->value->cstring : "");
  }
  // Qualsiasi risposta vuol dire che il telefono c'è.
  if (s_state == ST_OFFLINE) s_state = ST_READY;
  if (s_menu) menu_layer_reload_data(s_menu);
  redraw();
}

// ------------------------------------------------------------------ dettatura

static void dictation_cb(DictationSession *session, DictationSessionStatus status,
                         char *transcription, void *ctx) {
  if (status == DictationSessionStatusSuccess) send_say(transcription);
  else if (status != DictationSessionStatusFailureTranscriptionRejected &&
           status != DictationSessionStatusFailureTranscriptionRejectedWithError)
    set_state(ST_ERROR, TR("Dettatura non riuscita", "Dictation failed"));
}

static void start_dictation(void) {
  if (s_state == ST_LOGIN || s_state == ST_OFFLINE) { vibes_short_pulse(); return; }
  if (!s_dict) s_dict = dictation_session_create(TEXT_MAX, dictation_cb, NULL);
  if (!s_dict || dictation_session_start(s_dict) != DictationSessionStatusSuccess)
    set_state(ST_ERROR, TR("Dettatura non disponibile", "Dictation unavailable"));
}

// ------------------------------------------------------------------ disegno

static GFont font(const char *key) { return fonts_get_system_font(key); }

static int text_h(const char *s, const char *f, int w) {
  return graphics_text_layout_get_content_size(s, font(f), GRect(0, 0, w, 300),
                                               GTextOverflowModeWordWrap, GTextAlignmentLeft).h;
}

// Grigio solo se il telefono manca davvero (Bluetooth spento o nessuna risposta dopo tutti
// i tentativi) o se manca l'accesso: mentre si collega all'avvio resta azzurro.
static bool phone_ok(void) {
  if (s_state == ST_LOGIN) return false;
  if (s_state == ST_OFFLINE)
    return s_hello_left > 0 && connection_service_peek_pebble_app_connection();
  return true;
}

// Microfono centrato in (cx, cy), alto 15 px (lo stesso di Pebble Mouse).
static void draw_mic(GContext *ctx, int cx, int cy) {
  graphics_fill_rect(ctx, GRect(cx - 3, cy - 7, 7, 10), 3, GCornersAll);
  graphics_context_set_stroke_width(ctx, 2);
  graphics_draw_arc(ctx, GRect(cx - 6, cy - 6, 13, 12), GOvalScaleModeFitCircle,
                    DEG_TO_TRIGANGLE(95), DEG_TO_TRIGANGLE(265));
  graphics_context_set_stroke_width(ctx, 1);
  graphics_draw_line(ctx, GPoint(cx, cy + 6), GPoint(cx, cy + 7));
  graphics_draw_line(ctx, GPoint(cx - 3, cy + 7), GPoint(cx + 3, cy + 7));
}

// Elenco (comandi preferiti): tre righe con pallino, centrate in (cx, cy).
static void draw_list_icon(GContext *ctx, int cx, int cy) {
  for (int i = -1; i <= 1; i++) {
    const int y = cy + i * 6;
    graphics_fill_rect(ctx, GRect(cx - 8, y - 1, 3, 3), 0, GCornerNone);
    graphics_fill_rect(ctx, GRect(cx - 3, y - 1, 11, 3), 0, GCornerNone);
  }
}

// Echo visto di lato (cilindro), solo contorno: icona del dispositivo comandato.
static void draw_speaker(GContext *ctx, int cx, int cy, int w, int h) {
  graphics_context_set_stroke_width(ctx, 2);
  graphics_draw_round_rect(ctx, GRect(cx - w / 2, cy - h / 2, w, h), 3);
  graphics_draw_line(ctx, GPoint(cx - w / 2 + 2, cy - h / 2 + 4), GPoint(cx + w / 2 - 2, cy - h / 2 + 4));
  graphics_context_set_stroke_width(ctx, 1);
}

static void draw_bar(GContext *ctx, GRect b) {
  const int bx = b.size.w - BAR_W / 2;
  graphics_context_set_fill_color(ctx, GColorBlack);
  graphics_fill_rect(ctx, GRect(b.size.w - BAR_W, 0, BAR_W, b.size.h), 0, GCornerNone);
  graphics_context_set_stroke_color(ctx, GColorWhite);
  graphics_context_set_fill_color(ctx, GColorWhite);
  draw_list_icon(ctx, bx, Y_UP);
  draw_mic(ctx, bx, Y_SEL);
  draw_speaker(ctx, bx, Y_DOWN, 11, 15);
}

static void fill_box(GContext *ctx, GColor c, int x, int y, int w, int h, int r) {
  graphics_context_set_fill_color(ctx, c);
  graphics_fill_rect(ctx, GRect(x, y, w, h), r, r ? GCornersAll : GCornerNone);
}

// Rettangolo arrotondato simmetrico: due rettangoli e quattro cerchi uguali in posizioni
// speculari (il riquadro arrotondato del Pebble ha gli angoli destri diversi dai sinistri).
static void round_box(GContext *ctx, GColor c, int x, int y, int w, int h, int r) {
  fill_box(ctx, c, x + r, y, w - 2 * r, h, 0);
  fill_box(ctx, c, x, y + r, w, h - 2 * r, 0);
  graphics_context_set_fill_color(ctx, c);
  graphics_fill_circle(ctx, GPoint(x + r, y + r), r);
  graphics_fill_circle(ctx, GPoint(x + w - 1 - r, y + r), r);
  graphics_fill_circle(ctx, GPoint(x + r, y + h - 1 - r), r);
  graphics_fill_circle(ctx, GPoint(x + w - 1 - r, y + h - 1 - r), r);
}

// Sagoma del Pebble con la punta del fumetto (design/watch-center.svg, disegno di Bart):
// fascia di colore "band" con bordo nero, aperta in basso a sinistra, punta verso il basso.
// Misure in pixel attorno al centro (cx, cy): linea centrale 74x74 (quadrata), fascia 10, bordo 3.
static void draw_bubble(GContext *ctx, int cx, int cy, GColor bg, GColor band) {
  round_box(ctx, GColorBlack, cx - 45, cy - 46, 91, 91, 24);   // bordo esterno
  round_box(ctx, band, cx - 42, cy - 43, 85, 85, 21);           // fascia
  round_box(ctx, GColorBlack, cx - 32, cy - 33, 65, 65, 11);    // bordo interno
  round_box(ctx, bg, cx - 29, cy - 30, 59, 59, 8);              // dentro
  // Fessura in basso a sinistra del centro. Righe sotto il centro: 29-31 bordo interno,
  // 32-41 fascia, 42-44 bordo esterno (che resta chiuso sotto la fessura).
  // Diagonale a 45 gradi: il suo bordo sinistro L scende di 1 pixel per riga (gradini tutti
  // uguali, anche dove si attacca al bordo interno). A sinistra di L la fessura, che si
  // stringe fino a chiudersi contro il bordo dritto; nella fascia la diagonale nera è larga
  // 4 pixel (3 di spessore vero) e a destra resta la punta bianca.
  for (int r = 29; r <= 41; r++) {
    const int L = 6 - (r - 29);
    if (L + 6 > 0) fill_box(ctx, bg, cx - 6, cy + r, L + 6, 1, 0);
    if (r >= 32) fill_box(ctx, GColorBlack, cx + L, cy + r, 4, 1, 0);
  }
  fill_box(ctx, GColorBlack, cx - 9, cy + 29, 3, 13, 0);         // bordo dritto a sinistra
}

// Al centro la sagoma del Pebble a fumetto; dopo l'invio l'animazione di Pebble Mouse.
static void draw_dot(GContext *ctx, int cx, int cy) {
  const uint64_t t = now_ms();
  if (s_state == ST_SENT && s_sent_seq) {
    uint32_t el = t - s_t0, total = seq_total(s_sent_seq);
    if (el < total + SENT_HOLD_MS) {
      if (el >= total) el = total - 1;
      GDrawCommandFrame *f = gdraw_command_sequence_get_frame_by_elapsed(s_sent_seq, el);
      GSize sz = gdraw_command_sequence_get_bounds_size(s_sent_seq);
      if (f) gdraw_command_frame_draw(ctx, s_sent_seq, f, GPoint(cx - sz.w / 2, cy - sz.h / 2));
      return;
    }
  }
  // Bianca; rossa se errore; mentre invia lampeggia bianco/blu, come la luce di Alexa.
  GColor band = GColorWhite;
  if (s_state == ST_ERROR) band = GColorRed;
  else if (s_state == ST_WORKING && ((t - s_t0) / BLINK_MS) % 2) band = GColorBlue;
  draw_bubble(ctx, cx, cy + BUBBLE_DY, phone_ok() ? GColorVividCerulean : GColorLightGray, band);
}

static const char *status_text(void) {
  switch (s_state) {
    case ST_OFFLINE:
      return s_hello_left > 0 ? TR("Collegamento...", "Connecting...")
                              : TR("Apri Pebble Echo sul telefono", "Open Pebble Echo on your phone");
    case ST_WORKING: return TR("Invio...", "Sending...");
    case ST_LOGIN:
    case ST_SENT:
    case ST_ERROR:
      if (s_msg[0]) return s_msg;
      return s_state == ST_LOGIN ? TR("Accedi nell'app", "Sign in in the app")
                                 : s_state == ST_SENT ? TR("Inviato", "Sent") : TR("Errore", "Error");
    default:
      if (s_sel >= 0 && s_sel < s_nechos) return s_echos[s_sel];
      return s_nechos ? TR("Scegli un Echo", "Pick an Echo") : TR("Nessun Echo", "No Echo found");
  }
}

static void canvas_update(Layer *layer, GContext *ctx) {
  const GRect b = layer_get_bounds(layer);
  const int cw = b.size.w - BAR_W;
  const GColor bg = phone_ok() ? GColorVividCerulean : GColorLightGray;
  graphics_context_set_fill_color(ctx, bg);
  graphics_fill_rect(ctx, b, 0, GCornerNone);

  draw_dot(ctx, cw / 2, ICON_CY);

  // Scritta di stato: l'ultima riga alla stessa altezza di Pebble Mouse.
  const char *txt = status_text();
  const int tw = cw - 12;
  const int one = text_h("A", FONT_KEY_GOTHIC_18_BOLD, tw), all = text_h(txt, FONT_KEY_GOTHIC_18_BOLD, tw);
  graphics_context_set_text_color(ctx, GColorBlack);
  graphics_draw_text(ctx, txt, font(FONT_KEY_GOTHIC_18_BOLD),
                     GRect(6, TEXT_BOTTOM - STATUS_BASE - (all - one), tw, all + 4),
                     GTextOverflowModeWordWrap, GTextAlignmentCenter, NULL);

  draw_bar(ctx, b);
}

// ------------------------------------------------------------------ menu (comandi e Echo)

static uint16_t menu_rows(MenuLayer *m, uint16_t section, void *ctx) {
  const int n = s_menu_echos ? s_nechos : s_nfavs;
  return n ? n : 1;   // una riga che spiega che l'elenco è vuoto
}

static int16_t menu_header_h(MenuLayer *m, uint16_t section, void *ctx) { return 30; }

static void menu_header(GContext *ctx, const Layer *cell, uint16_t section, void *data) {
  const GRect b = layer_get_bounds(cell);
  graphics_context_set_text_color(ctx, GColorBlack);
  graphics_draw_text(ctx, s_menu_echos ? TR("Echo", "Echo") : TR("Comandi", "Commands"),
                     font(FONT_KEY_GOTHIC_18_BOLD), GRect(8, 2, b.size.w - 16, 24),
                     GTextOverflowModeTrailingEllipsis, GTextAlignmentLeft, NULL);
  graphics_context_set_fill_color(ctx, GColorVividCerulean);
  graphics_fill_rect(ctx, GRect(0, b.size.h - 3, b.size.w, 3), 0, GCornerNone);
}

static int16_t menu_cell_h(MenuLayer *m, MenuIndex *i, void *ctx) { return 48; }

static void menu_draw_row(GContext *ctx, const Layer *cell, MenuIndex *i, void *data) {
  const GRect b = layer_get_bounds(cell);
  const int n = s_menu_echos ? s_nechos : s_nfavs;
  const char *s;
  if (!n) s = s_menu_echos ? TR("Nessun Echo trovato", "No Echo found")
                           : TR("Aggiungi i comandi nell'app", "Add commands in the app");
  else s = s_menu_echos ? s_echos[i->row] : s_favs[i->row];
  const bool mark = s_menu_echos && n && i->row == s_sel;
  const int right = mark ? 30 : 8;
  graphics_draw_text(ctx, s, font(n ? FONT_KEY_GOTHIC_24_BOLD : FONT_KEY_GOTHIC_18),
                     GRect(8, n ? 8 : 4, b.size.w - 8 - right, b.size.h - 4),
                     GTextOverflowModeTrailingEllipsis, GTextAlignmentLeft, NULL);
  if (mark) {   // Echo in uso: pallino pieno a destra
    graphics_context_set_fill_color(ctx, GColorBlack);
    graphics_fill_circle(ctx, GPoint(b.size.w - 16, b.size.h / 2), 5);
  }
}

static void menu_select(MenuLayer *m, MenuIndex *i, void *ctx) {
  if (s_menu_echos) {
    if (!s_nechos) return;
    s_sel = i->row;
    send_cmd("echo", NULL, s_sel);
    if (s_state == ST_SENT || s_state == ST_ERROR) s_state = ST_READY;
    window_stack_pop(true);
  } else {
    if (!s_nfavs) return;
    static char text[TEXT_MAX];
    strncpy(text, s_favs[i->row], TEXT_MAX - 1);
    text[TEXT_MAX - 1] = '\0';
    window_stack_pop(true);
    send_say(text);
  }
}

static void menu_load(Window *w) {
  Layer *root = window_get_root_layer(w);
  s_menu = menu_layer_create(layer_get_bounds(root));
  menu_layer_set_callbacks(s_menu, NULL, (MenuLayerCallbacks) {
    .get_num_rows = menu_rows,
    .get_header_height = menu_header_h,
    .draw_header = menu_header,
    .get_cell_height = menu_cell_h,
    .draw_row = menu_draw_row,
    .select_click = menu_select,
  });
  menu_layer_set_normal_colors(s_menu, GColorWhite, GColorBlack);
  menu_layer_set_highlight_colors(s_menu, GColorVividCerulean, GColorBlack);
  menu_layer_set_click_config_onto_window(s_menu, w);
  if (s_menu_echos && s_sel > 0)
    menu_layer_set_selected_index(s_menu, MenuIndex(0, s_sel), MenuRowAlignCenter, false);
  layer_add_child(root, menu_layer_get_layer(s_menu));
}

static void menu_unload(Window *w) {
  menu_layer_destroy(s_menu);
  s_menu = NULL;
  window_destroy(w);
  s_menu_win = NULL;
}

static void open_menu(bool echos) {
  if (s_menu_win) return;
  s_menu_echos = echos;
  s_menu_win = window_create();
  window_set_window_handlers(s_menu_win, (WindowHandlers) { .load = menu_load, .unload = menu_unload });
  window_stack_push(s_menu_win, true);
}

// ------------------------------------------------------------------ pulsanti e touch

static void up_click(ClickRecognizerRef r, void *ctx) { open_menu(false); }
static void select_click(ClickRecognizerRef r, void *ctx) { start_dictation(); }
static void down_click(ClickRecognizerRef r, void *ctx) { open_menu(true); }

static void click_config(void *ctx) {
  window_single_click_subscribe(BUTTON_ID_UP, up_click);
  window_single_click_subscribe(BUTTON_ID_SELECT, select_click);
  window_single_click_subscribe(BUTTON_ID_DOWN, down_click);
}

// Un tocco breve sullo schermo principale avvia la dettatura.
static void touch_handler(const TouchEvent *e, void *ctx) {
  if (window_stack_get_top_window() != s_main) { s_touching = false; return; }
  if (e->type == TouchEvent_Touchdown) {
    s_touching = true;
    s_down_ms = now_ms();
  } else if (e->type == TouchEvent_Liftoff) {
    if (s_touching && now_ms() - s_down_ms < TAP_MS) start_dictation();
    s_touching = false;
  }
}

// ------------------------------------------------------------------ avvio

static void main_load(Window *w) {
  Layer *root = window_get_root_layer(w);
  s_canvas = layer_create(layer_get_bounds(root));
  layer_set_update_proc(s_canvas, canvas_update);
  layer_add_child(root, s_canvas);
}

static void main_unload(Window *w) {
  layer_destroy(s_canvas);
  s_canvas = NULL;
}

static void listen_cb(void *data) { start_dictation(); }

static void init(void) {
  s_en = strncmp(i18n_get_system_locale(), "it", 2) != 0;
  app_message_register_inbox_received(inbox_received);
  app_message_register_outbox_sent(outbox_sent);
  app_message_register_outbox_failed(outbox_failed);
  app_message_open(LIST_MAX + 128, TEXT_MAX + 64);

  s_sent_seq = gdraw_command_sequence_create_with_resource(RESOURCE_ID_SENT_SEQUENCE);

  s_main = window_create();
  window_set_click_config_provider(s_main, click_config);
  window_set_window_handlers(s_main, (WindowHandlers) { .load = main_load, .unload = main_unload });
  window_stack_push(s_main, true);

  s_touch_ok = touch_service_is_enabled();
  if (s_touch_ok) touch_service_subscribe(touch_handler, NULL);

  hello_cb(NULL);   // chiede al telefono comandi, Echo e stato

  // Opzione "avvia gia in ascolto": aperta a mano o con lavvio rapido, parte la dettatura.
  const AppLaunchReason why = launch_reason();
  if (persist_read_bool(PK_LISTEN) && (why == APP_LAUNCH_USER || why == APP_LAUNCH_QUICK_LAUNCH))
    app_timer_register(LISTEN_DELAY_MS, listen_cb, NULL);
}

static void deinit(void) {
  if (s_touch_ok) touch_service_unsubscribe();
  if (s_dict) dictation_session_destroy(s_dict);
  window_destroy(s_main);
  if (s_sent_seq) gdraw_command_sequence_destroy(s_sent_seq);
}

int main(void) {
  init();
  app_event_loop();
  deinit();
}
