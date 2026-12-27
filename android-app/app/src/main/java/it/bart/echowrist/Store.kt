package it.bart.echowrist

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** Impostazioni dell'app: comandi preferiti, Echo trovati (copia locale) ed Echo scelto. */
object Store {
    private fun prefs(c: Context) = c.getSharedPreferences("echowrist", Context.MODE_PRIVATE)

    /** Massimo di comandi sull'orologio (deve stare nel messaggio da 900 caratteri). */
    const val MAX_FAVS = 12
    const val MAX_FAV_LEN = 60

    fun favorites(c: Context): MutableList<String> {
        val s = prefs(c).getString("favs", null)
            ?: return c.resources.getStringArray(R.array.default_favs).toMutableList()
        val a = JSONArray(s)
        return MutableList(a.length()) { a.getString(it) }
    }

    fun setFavorites(c: Context, list: List<String>) {
        prefs(c).edit().putString("favs", JSONArray(list.take(MAX_FAVS)).toString()).apply()
    }

    fun echos(c: Context): List<AlexaApi.Echo> {
        val a = JSONArray(prefs(c).getString("echos", "[]"))
        return List(a.length()) { i ->
            val o = a.getJSONObject(i)
            AlexaApi.Echo(o.getString("name"), o.getString("serial"), o.getString("type"),
                o.getString("family"), o.getString("customer"), o.getBoolean("online"))
        }
    }

    fun setEchos(c: Context, list: List<AlexaApi.Echo>) {
        val a = JSONArray(list.map {
            JSONObject().put("name", it.name).put("serial", it.serial).put("type", it.type)
                .put("family", it.family).put("customer", it.customerId).put("online", it.online)
        })
        prefs(c).edit().putString("echos", a.toString()).apply()
    }

    fun selectedSerial(c: Context): String? = prefs(c).getString("sel", null)

    fun setSelected(c: Context, serial: String) {
        prefs(c).edit().putString("sel", serial).apply()
    }

    /** L'Echo scelto; se non c'è (o non esiste più) il primo acceso dell'elenco. */
    fun selectedEcho(c: Context): AlexaApi.Echo? {
        val list = echos(c)
        return list.firstOrNull { it.serial == selectedSerial(c) } ?: list.firstOrNull { it.online } ?: list.firstOrNull()
    }

    /** Sullorologio la dettatura parte appena si apre lapp. */
    fun autoListen(c: Context) = prefs(c).getBoolean("listen", false)

    fun setAutoListen(c: Context, on: Boolean) {
        prefs(c).edit().putBoolean("listen", on).apply()
    }

    fun clear(c: Context) {
        prefs(c).edit().remove("echos").remove("sel").apply()
    }
}
