# Pebble Echo

**Trasforma il tuo Pebble Time 2 in un Echo da polso.**
Detta un comando all'orologio, o scegline uno dai preferiti, e uno dei tuoi Echo di Amazon lo esegue come se l'avessi detto a voce: luci, prese, termostati, musica, timer, domande… tutto quello che sa fare Alexa.

[English](README.md) · [Sostieni il progetto su Ko-fi](https://ko-fi.com/thebart91)

<p align="center"><img src="store/banner-720x320.png" alt="Pebble Echo" width="540"></p>

## Perché l'ho creata

Volevo comandare la domotica di casa dal polso **senza Home Assistant, senza un Raspberry e senza nessun altro dispositivo acceso in casa**. Se hai un Echo hai già tutto quello che serve: Pebble Echo parla con Alexa direttamente dal telefono, quindi non c'è nessun server da installare e nessun account da affidare a qualcun altro. Il tuo Pebble diventa semplicemente un altro modo per parlare con il tuo Echo.

## Cosa serve

- Un **Pebble Time 2** con l'app Pebble di Core Devices su un telefono **Android 11 o più recente**.
- Un **account Amazon con almeno un Echo** (o un altro dispositivo Alexa) configurato nell'app Alexa.
- Le due app gratuite:
  - l'**app per l'orologio** Pebble Echo (Pebble Appstore, oppure il file `.pbw` nelle [Release](https://github.com/TheBart91/pebble-echo/releases/latest));
  - l'**app Android** Pebble Echo (file `.apk` nelle [Release](https://github.com/TheBart91/pebble-echo/releases/latest)) sul telefono collegato all'orologio.

## Configurazione

1. **Installa l'app Android** dal file `.apk`: aprilo sul telefono e, se te lo chiede, consenti l'installazione di app dal browser o dal gestore file.
2. Apri Pebble Echo, controlla il **paese Amazon** e tocca **Accedi con Amazon**. L'accesso si fa sulla pagina di Amazon, dentro l'app: la password va solo ad Amazon.
3. **Scegli l'Echo** che eseguirà i comandi (si può cambiare anche dall'orologio).
4. **Installa l'app per l'orologio** e aprila: lo sfondo azzurro vuol dire che è collegata al telefono e pronta.

## Sull'orologio

| Tasto | Azione |
|---|---|
| SELECT, o un tocco sullo schermo | detta un comando |
| SU | comandi preferiti |
| GIÙ | scegli l'Echo |

La sagoma al centro lampeggia mentre il comando parte, poi un'animazione conferma l'invio; l'Echo risponde a voce. Lo sfondo grigio vuol dire che il telefono non si raggiunge (Bluetooth spento, app Android chiusa) o che bisogna rifare l'accesso nell'app.

Nell'app Android puoi:
- modificare i **comandi preferiti** (fino a 12) e provarli con un tocco;
- attivare **Avvia già in ascolto**: quando apri l'app sull'orologio parte subito la dettatura. Metti Pebble Echo sull'avvio rapido di un tasto e basta una pressione lunga per parlare con Alexa.

L'app segue la lingua del telefono: italiano o inglese.

## Privacy

- **Nessun server mio**: l'orologio parla con l'app Android via Bluetooth e l'app Android parla direttamente con Amazon.
- L'accesso si fa sulla pagina di Amazon. L'app conserva solo il codice di accesso che Amazon le dà, salvato sul telefono; *Esci da Amazon* lo cancella.
- Nessun dato raccolto o condiviso: niente statistiche, niente pubblicità.

## Da sapere

Pebble Echo usa lo stesso accesso **non ufficiale** dell'app Alexa (quello di progetti come alexa-remote2). Oggi funziona, ma Amazon può cambiarlo in qualsiasi momento: in quel caso l'app potrebbe smettere di funzionare finché non esce un aggiornamento. Provata con Amazon Italia; sono previsti anche Stati Uniti, Regno Unito, Germania, Francia e Spagna. Se ne provi uno, fammi sapere come va.

## Compilare dai sorgenti

- **App Android** (`android-app/`, Kotlin, senza AndroidX): JDK 17 e Android SDK, poi `gradlew assembleDebug` (oppure `assembleRelease`; i dati di firma si leggono da fuori del progetto, vedi `app/build.gradle.kts`). Tutte le chiamate ad Amazon stanno in `AlexaApi.kt`.
- **App per l'orologio** (`pebble-app/`, C, senza PebbleKit JS): si compila con [CloudPebble](https://cloudpebble.repebble.com) o con il Pebble SDK, piattaforma `emery`. Chiavi dei messaggi, in quest'ordine: `cmd`, `text`, `list`, `sel`, `state`, `lang`.
  Il `.pbw` deve poi dichiarare l'app Android companion (`companionApp` in `appinfo.json`), perché l'app Pebble le consegni i messaggi dell'orologio:
  `powershell -ExecutionPolicy Bypass -File tools\add-companion.ps1 -In <scaricato.pbw> -Out pebble-echo.pbw`

## Sostegno

Pebble Echo è gratuita e open source. Se ti è utile, puoi [offrirmi un caffè su Ko-fi](https://ko-fi.com/thebart91) ☕.
Problemi e idee: [issue su GitHub](https://github.com/TheBart91/pebble-echo/issues).

## Licenza

[MIT](LICENSE).

Pebble Echo è un progetto indipendente, **non affiliato ad Amazon né approvato da Amazon**. Amazon, Alexa ed Echo sono marchi di Amazon.com, Inc. o delle sue affiliate; Pebble è un marchio del rispettivo proprietario. Sono citati solo per dire con cosa funziona l'app.

Il flusso di accesso segue il lavoro di [alexa-cookie2](https://github.com/Apollon77/alexa-cookie) di Apollon77 (MIT). L'animazione "inviato" viene da [pebble-examples/pdc-sequence](https://github.com/pebble-examples/pdc-sequence) (MIT, © 2015 Pebble Technology).
