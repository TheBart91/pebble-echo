package it.bart.echowrist

import android.content.Context
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Collega orologio, app e Alexa: esegue i comandi (dall'orologio o dalla schermata
 * di prova) sull'Echo scelto e tiene aggiornato l'orologio.
 */
object Bridge {
    const val TAG = "EchoWrist"
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** Chi guarda (la schermata principale) viene avvisato quando cambia qualcosa. */
    @Volatile var listener: (() -> Unit)? = null
    @Volatile var lastResult: String = ""

    private fun changed() = listener?.invoke()

    /** Messaggio arrivato dall'orologio. */
    fun onWatch(c: Context, cmd: String, text: String?, sel: Int?) {
        Log.d(TAG, "dall'orologio: $cmd")
        when (cmd) {
            "hello" -> scope.launch { pushAll(c) }
            "say" -> if (!text.isNullOrBlank()) scope.launch { say(c, text.trim()) }
            "echo" -> {
                val e = Store.echos(c).getOrNull(sel ?: -1) ?: return
                Store.setSelected(c, e.serial)
                changed()
            }
        }
    }

    /** Manda all'orologio tutto quello che serve: comandi, Echo, stato. */
    fun pushAll(c: Context) {
        val api = AlexaApi(c)
        Watch.sendFavorites(c, Store.favorites(c))
        if (!api.isLoggedIn) {
            Watch.sendEchos(c, emptyList(), -1)
            Watch.sendState(c, Watch.ST_LOGIN, c.getString(R.string.w_login))
            return
        }
        if (Store.echos(c).isEmpty()) {
            try { refreshEchos(c) } catch (e: Exception) { Log.w(TAG, "elenco Echo", e) }
        }
        pushEchos(c)
        Watch.sendState(c, Watch.ST_READY)
    }

    fun pushEchos(c: Context) {
        val list = Store.echos(c)
        val sel = Store.selectedEcho(c)
        Watch.sendEchos(c, list, list.indexOfFirst { it.serial == sel?.serial })
    }

    /** Rilegge gli Echo da Amazon (rete: non sul thread principale). */
    fun refreshEchos(c: Context): List<AlexaApi.Echo> {
        val list = AlexaApi(c).devices()
            .sortedWith(compareByDescending<AlexaApi.Echo> { it.online }.thenBy { it.name.lowercase() })
        Store.setEchos(c, list)
        changed()
        return list
    }

    /** Fa eseguire il comando all'Echo scelto. Rete: non sul thread principale. */
    fun say(c: Context, text: String): Boolean {
        val api = AlexaApi(c)
        if (!api.isLoggedIn) {
            Watch.sendState(c, Watch.ST_LOGIN, c.getString(R.string.w_login))
            return false
        }
        val echo = Store.selectedEcho(c) ?: run {
            fail(c, c.getString(R.string.w_no_echo)); return false
        }
        Watch.sendState(c, Watch.ST_WORKING)
        return try {
            api.textCommand(echo, text)
            lastResult = c.getString(R.string.result_sent, text, echo.name)
            Watch.sendState(c, Watch.ST_SENT, c.getString(R.string.w_sent, echo.name))
            changed()
            true
        } catch (e: AlexaApi.AuthException) {
            Log.w(TAG, "accesso", e)
            api.fileLog("ERRORE accesso: ${e.message}")
            fail(c, c.getString(R.string.w_login_again))
            false
        } catch (e: Exception) {
            Log.w(TAG, "comando", e)
            api.fileLog("ERRORE comando: ${e.message}")
            fail(c, c.getString(R.string.w_failed))
            false
        }
    }

    private fun fail(c: Context, msg: String) {
        lastResult = msg
        Watch.sendState(c, Watch.ST_ERROR, msg)
        changed()
    }
}
