package it.bart.echowrist

import android.content.Context
import android.util.Log
import io.rebble.pebblekit2.client.DefaultPebbleSender
import io.rebble.pebblekit2.common.model.PebbleDictionaryItem
import io.rebble.pebblekit2.common.model.TransmissionResult
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.Locale
import java.util.UUID

/**
 * Invio all'orologio con PebbleKit Android 2. Un messaggio alla volta, ritentando
 * se l'orologio lo rifiuta (in Pebble Mouse, senza ritentare, lo stato si perdeva).
 */
object Watch {
    const val TAG = "EchoWristWatch"
    val APP_UUID: UUID = UUID.fromString("86050465-cd2b-4e21-ace7-052aa6751c73")

    // Numeri delle message key (ordine di messageKeys in pebble-app/package.json, da 10000).
    val KEY_CMD = 10000u
    val KEY_TEXT = 10001u
    val KEY_LIST = 10002u
    val KEY_SEL = 10003u
    val KEY_STATE = 10004u
    val KEY_LANG = 10005u

    // Stati, come in main.c.
    const val ST_READY = 0
    const val ST_WORKING = 1
    const val ST_SENT = 2
    const val ST_ERROR = 3
    const val ST_LOGIN = 4

    private var sender: DefaultPebbleSender? = null
    private val lock = Mutex()

    private fun sender(c: Context) = sender ?: DefaultPebbleSender(c.applicationContext).also { sender = it }

    private fun lang() = if (Locale.getDefault().language == "it") "it" else "en"

    private fun send(c: Context, data: Map<UInt, PebbleDictionaryItem>) {
        Bridge.scope.launch {
            lock.withLock {
                repeat(4) { attempt ->
                    val res = try {
                        sender(c).sendDataToPebble(APP_UUID, data) ?: emptyMap()
                    } catch (e: Exception) {
                        Log.w(TAG, "invio fallito", e); emptyMap()
                    }
                    // Nessun orologio, o l'app EchoWrist non è aperta: inutile insistere.
                    if (res.isEmpty() || res.values.any { it is TransmissionResult.Success }) return@withLock
                    if (res.values.all { it is TransmissionResult.FailedDifferentAppOpen ||
                                it is TransmissionResult.FailedWatchNotConnected }) return@withLock
                    Log.d(TAG, "rifiutato (${res.values}), tentativo ${attempt + 1}")
                    delay(300L * (attempt + 1))
                }
            }
        }
    }

    private fun text(s: String) = PebbleDictionaryItem.Text(s)

    fun sendFavorites(c: Context, favs: List<String>) = send(c, mapOf(
        KEY_CMD to text("favs"), KEY_LANG to text(lang()),
        KEY_LIST to text(favs.joinToString("\n") { it.replace('\n', ' ').take(Store.MAX_FAV_LEN) }),
        // Con i comandi va anche l'opzione "avvia già in ascolto" (1 o 0) nella chiave sel.
        KEY_SEL to PebbleDictionaryItem.Int32(if (Store.autoListen(c)) 1 else 0),
    ))

    fun sendEchos(c: Context, echos: List<AlexaApi.Echo>, sel: Int) = send(c, mapOf(
        KEY_CMD to text("echos"), KEY_LANG to text(lang()),
        KEY_LIST to text(echos.take(16).joinToString("\n") { it.name.replace('\n', ' ').take(40) }),
        KEY_SEL to PebbleDictionaryItem.Int32(sel),
    ))

    fun sendState(c: Context, state: Int, msg: String = "") = send(c, mapOf(
        KEY_CMD to text("state"), KEY_LANG to text(lang()),
        KEY_STATE to PebbleDictionaryItem.Int32(state), KEY_TEXT to text(msg.take(90)),
    ))
}
