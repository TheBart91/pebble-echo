package it.bart.echowrist

import android.content.Context
import android.util.Base64
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest
import java.security.SecureRandom

/**
 * Client dell'API NON ufficiale di Alexa (la stessa usata da alexa-remote2 / alexapy).
 * Tutto il codice che parla con Amazon sta qui, così quando Amazon cambia qualcosa
 * c'è un solo file da aggiustare. Nessun server intermedio: tutto parte dal telefono.
 */
class AlexaApi(context: Context) {

    /** Paese Amazon: dominio, handle della pagina di login, lingua. */
    data class Region(val label: String, val tld: String, val handle: String, val locale: String) {
        val amazon get() = "amazon.$tld"
        val alexaHost get() = "alexa.amazon.$tld"
    }

    data class Echo(
        val name: String, val serial: String, val type: String,
        val family: String, val customerId: String, val online: Boolean,
    )

    class AuthException(msg: String) : Exception(msg)

    companion object {
        const val TAG = "EchoWrist"
        // Tipo di dispositivo dell'app Alexa per iOS: è quello che Amazon si aspetta da questo flusso.
        private const val DEVICE_TYPE = "A2IVLV5VM2W81"
        // Valori allineati ad alexa-cookie2 (dicembre 2026).
        private const val APP_VERSION = "2.2.651540.0"
        private const val OS_VERSION = "18.3.1"
        const val WEB_UA = "Mozilla/5.0 (iPhone; CPU iPhone OS 18_3_1 like Mac OS X) " +
            "AppleWebKit/605.1.15 (KHTML, like Gecko) Mobile/15E148"
        private const val API_UA = "AmazonWebView/Amazon Alexa/$APP_VERSION/iOS/$OS_VERSION/iPhone"

        val REGIONS = listOf(
            Region("Italia", "it", "_it", "it-IT"),
            Region("Deutschland", "de", "_de", "de-DE"),
            Region("United Kingdom", "co.uk", "_uk", "en-GB"),
            Region("France", "fr", "_fr", "fr-FR"),
            Region("España", "es", "_es", "es-ES"),
            Region("United States", "com", "", "en-US"),
        )

        private fun b64url(b: ByteArray) =
            Base64.encodeToString(b, Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)

        private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

        private fun randomBytes(n: Int) = ByteArray(n).also { SecureRandom().nextBytes(it) }
    }

    private val prefs = context.getSharedPreferences("alexa", Context.MODE_PRIVATE)
    private val log = StringBuilder()
    /** Registro su file (il logcat dei Samsung si riempie in pochi minuti). Si legge con
     *  adb shell run-as it.bart.echowrist cat files/log.txt */
    private val logFile = java.io.File(context.filesDir, "log.txt")

    fun fileLog(s: String) = synchronized(logFile) {
        if (logFile.length() > 200_000) logFile.delete()
        logFile.appendText("${java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.ROOT).format(java.util.Date())} $s\n")
    }

    var region: Region
        get() = REGIONS.firstOrNull { it.tld == prefs.getString("tld", null) } ?: guessRegion()
        set(v) { prefs.edit().putString("tld", v.tld).apply() }

    /** Paese di partenza dal paese (o dalla lingua) del telefono; altrimenti amazon.com. */
    private fun guessRegion(): Region {
        val l = java.util.Locale.getDefault()
        val byCountry = mapOf("IT" to "it", "DE" to "de", "AT" to "de", "GB" to "co.uk", "IE" to "co.uk",
            "FR" to "fr", "ES" to "es", "US" to "com")[l.country]
        val byLang = mapOf("it" to "it", "de" to "de", "fr" to "fr", "es" to "es")[l.language]
        val tld = byCountry ?: byLang ?: "com"
        return REGIONS.first { it.tld == tld }
    }

    val isLoggedIn get() = prefs.getString("refresh", null) != null

    // ---------- 1. Login (WebView) ----------

    /** Seriale del "dispositivo" che registriamo su Amazon: fisso per questa installazione. */
    private val serial: String
        get() = prefs.getString("serial", null) ?: randomBytes(16).joinToString("") { "%02x".format(it) }
            .also { prefs.edit().putString("serial", it).apply() }

    /** Id del client OAuth: esadecimale di (32 cifre esadecimali MAIUSCOLE + "#A2IVLV5VM2W81"). */
    private val clientId: String
        get() = prefs.getString("clientId", null) ?: run {
            val upper = randomBytes(16).joinToString("") { "%02X".format(it) }
            ("$upper#$DEVICE_TYPE").toByteArray().joinToString("") { "%02x".format(it) }
        }.also { prefs.edit().putString("clientId", it).apply() }

    /** Prepara un nuovo login: PKCE (verifier salvato) e URL della pagina Amazon. */
    fun newLoginUrl(): String {
        val verifier = b64url(randomBytes(32))
        prefs.edit().putString("verifier", verifier).apply()
        val challenge = b64url(MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray()))
        val r = region
        val p = linkedMapOf(
            "openid.return_to" to "https://www.${r.amazon}/ap/maplanding",
            "openid.assoc_handle" to "amzn_dp_project_dee_ios${r.handle}",
            "openid.identity" to "http://specs.openid.net/auth/2.0/identifier_select",
            "pageId" to "amzn_dp_project_dee_ios${r.handle}",
            "accountStatusPolicy" to "P1",
            "openid.claimed_id" to "http://specs.openid.net/auth/2.0/identifier_select",
            "openid.mode" to "checkid_setup",
            // Nome dello spazio dell'estensione OAuth: resta amazon.com per tutti i paesi,
            // con amazon.it Amazon ignora l'estensione e non manda il codice (verificato 27/12/2026).
            "openid.ns.oa2" to "http://www.amazon.com/ap/ext/oauth/2",
            "openid.oa2.client_id" to "device:$clientId",
            "openid.ns.pape" to "http://specs.openid.net/extensions/pape/1.0",
            "openid.oa2.response_type" to "code",
            "openid.ns" to "http://specs.openid.net/auth/2.0",
            "openid.pape.max_auth_age" to "0",
            "openid.oa2.scope" to "device_auth_access",
            "openid.oa2.code_challenge_method" to "S256",
            "openid.oa2.code_challenge" to challenge,
            "language" to r.locale.replace('-', '_'),
        )
        return "https://www.${r.amazon}/ap/signin?" +
            p.entries.joinToString("&") { "${enc(it.key)}=${enc(it.value)}" }
    }

    /** Cookie da mettere nella WebView prima del login, come fa l'app Alexa. */
    fun loginCookies(): List<String> {
        val frc = Base64.encodeToString(randomBytes(313), Base64.NO_WRAP)
        val mapMd = Base64.encodeToString(JSONObject()
            .put("device_user_dictionary", JSONArray())
            .put("device_registration_data", JSONObject().put("software_version", "1"))
            .put("app_identifier", JSONObject()
                .put("app_version", APP_VERSION).put("bundle_id", "com.amazon.echo"))
            .toString().toByteArray(), Base64.NO_WRAP)
        prefs.edit().putString("frc", frc).apply()
        return listOf("frc=$frc", "map-md=$mapMd")
    }

    // ---------- 2. Registrazione: codice → refresh token ----------

    /** Chiamato con il codice preso dal redirect /ap/maplanding. Rete: non sul thread principale. */
    fun register(code: String, webCookies: Map<String, String>) {
        val r = region
        val body = JSONObject()
            .put("requested_extensions", JSONArray(listOf("device_info", "customer_info")))
            .put("cookies", JSONObject()
                .put("website_cookies", JSONArray(webCookies.map {
                    JSONObject().put("Name", it.key).put("Value", it.value)
                }))
                .put("domain", ".${r.amazon}"))
            .put("registration_data", JSONObject()
                .put("domain", "Device")
                .put("app_version", APP_VERSION)
                .put("device_type", DEVICE_TYPE)
                .put("device_name", "%FIRST_NAME%'s%DUPE_STRATEGY_1ST%Pebble Echo")
                .put("os_version", OS_VERSION)
                .put("device_serial", serial)
                .put("device_model", "iPhone")
                .put("app_name", "Pebble Echo")
                .put("software_version", "1"))
            .put("auth_data", JSONObject()
                .put("authorization_code", code)
                .put("code_verifier", prefs.getString("verifier", ""))
                .put("code_algorithm", "SHA-256")
                .put("client_domain", "DeviceLegacy")
                .put("client_id", clientId))
            .put("user_context_map", JSONObject().put("frc", prefs.getString("frc", "")))
            .put("requested_token_type", JSONArray(listOf("bearer", "mac_dms", "website_cookies")))

        // Prima sul dominio del paese (api.amazon.it), poi, se rifiuta, su api.amazon.com.
        var res = Res(0, "")
        for (host in listOf("api.${r.amazon}", "api.amazon.com").distinct()) {
            res = http("POST", "https://$host/auth/register",
                body.toString(), "application/json", mapOf(
                    "x-amzn-identity-auth-domain" to host,
                    "Accept" to "application/json",
                    "Cookie" to webCookies.entries.joinToString("; ") { "${it.key}=${it.value}" }))
            if (res.code == 200) { say("Registrazione accettata da $host"); break }
        }
        if (res.code != 200) throw AuthException("Registrazione rifiutata (${res.code}): ${res.body.take(300)}")
        val success = JSONObject(res.body).getJSONObject("response").getJSONObject("success")
        val refresh = success.getJSONObject("tokens").getJSONObject("bearer").getString("refresh_token")
        val name = success.optJSONObject("extensions")?.optJSONObject("customer_info")?.optString("name") ?: ""
        prefs.edit().putString("refresh", refresh).putString("name", name).remove("cookies").apply()
        say("Registrato come \"$name\"")
    }

    val userName get() = prefs.getString("name", "") ?: ""

    fun logout() {
        prefs.edit().remove("refresh").remove("cookies").remove("csrf").remove("name").apply()
    }

    // ---------- 3. Cookie per il dominio Alexa (+ CSRF) ----------

    private var cookies: MutableMap<String, String>
        get() = prefs.getString("cookies", null)?.let { s ->
            val o = JSONObject(s); o.keys().asSequence().associateWith { o.getString(it) }.toMutableMap()
        } ?: mutableMapOf()
        set(v) { prefs.edit().putString("cookies", JSONObject(v as Map<*, *>).toString()).apply() }

    /** Scambia il refresh token con i cookie di sessione (durano circa 2 settimane). */
    private fun refreshCookies() {
        val r = region
        val refresh = prefs.getString("refresh", null) ?: throw AuthException("Non hai fatto l'accesso")
        val form = listOf(
            "di.os.name" to "iOS",
            "app_version" to APP_VERSION,
            "domain" to ".${r.amazon}",
            "source_token" to refresh,
            "requested_token_type" to "auth_cookies",
            "source_token_type" to "refresh_token",
            "di.hw.version" to "iPhone",
            "di.sdk.version" to "6.12.4",
            "app_name" to "Pebble Echo",
            "di.os.version" to OS_VERSION,
        ).joinToString("&") { "${enc(it.first)}=${enc(it.second)}" }
        val res = http("POST", "https://www.${r.amazon}/ap/exchangetoken/cookies", form,
            "application/x-www-form-urlencoded", mapOf("x-amzn-identity-auth-domain" to "api.${r.amazon}"))
        if (res.code != 200) throw AuthException("Rinnovo cookie rifiutato (${res.code}): ${res.body.take(300)}")
        val all = JSONObject(res.body).getJSONObject("response").getJSONObject("tokens").getJSONObject("cookies")
        val jar = mutableMapOf<String, String>()
        for (domain in all.keys()) {
            val arr = all.getJSONArray(domain)
            for (i in 0 until arr.length()) {
                val c = arr.getJSONObject(i)
                jar[c.getString("Name")] = c.getString("Value").trim('"')
            }
        }
        say("Cookie rinnovati (${jar.size})")
        cookies = jar
        fetchCsrf()
    }

    /** Il token CSRF arriva come cookie "csrf" da una qualsiasi di queste pagine. */
    private fun fetchCsrf() {
        val host = "https://${region.alexaHost}"
        for (path in listOf("/api/language", "/spa/index.html", "/api/devices-v2/device?cached=false",
                "/templates/oobe/d-device-pick.handlebars", "/api/strings")) {
            http("GET", host + path, null, null, alexaHeaders(withCsrf = false))
            if (cookies.containsKey("csrf")) { say("CSRF ottenuto da $path"); return }
        }
        throw AuthException("Token CSRF non ricevuto da ${region.alexaHost}")
    }

    private fun alexaHeaders(withCsrf: Boolean = true): Map<String, String> {
        val jar = cookies
        val h = mutableMapOf(
            "Cookie" to jar.entries.joinToString("; ") { "${it.key}=${it.value}" },
            "Referer" to "https://${region.alexaHost}/spa/index.html",
            "Origin" to "https://${region.alexaHost}",
            "Accept" to "application/json; charset=utf-8",
        )
        if (withCsrf) jar["csrf"]?.let { h["csrf"] = it }
        return h
    }

    /** Chiamata all'API Alexa; se i cookie sono scaduti li rinnova e riprova una volta. */
    private fun alexa(method: String, path: String, json: String? = null): Res {
        if (cookies.isEmpty() || !cookies.containsKey("csrf")) refreshCookies()
        val url = "https://${region.alexaHost}$path"
        var res = http(method, url, json, json?.let { "application/json; charset=utf-8" }, alexaHeaders())
        if (res.code == 401 || res.code == 403) {
            say("Sessione scaduta (${res.code}), rinnovo")
            refreshCookies()
            res = http(method, url, json, json?.let { "application/json; charset=utf-8" }, alexaHeaders())
        }
        return res
    }

    // ---------- 4. Echo e comandi ----------

    fun devices(): List<Echo> {
        val res = alexa("GET", "/api/devices-v2/device?cached=false")
        if (res.code != 200) throw Exception("Elenco dispositivi: errore ${res.code} ${res.body.take(200)}")
        val arr = JSONObject(res.body).getJSONArray("devices")
        val out = mutableListOf<Echo>()
        for (i in 0 until arr.length()) {
            val d = arr.getJSONObject(i)
            val caps = d.optJSONArray("capabilities")?.let { a -> (0 until a.length()).map { a.getString(it) } } ?: emptyList()
            // Teniamo solo ciò che sa parlare/eseguire comandi (Echo, Fire TV, ecc.), non le app o i gruppi.
            // Le app Alexa (telefono: VOX, che comprende EchoWrist stesso; PC: REAVER) non sono Echo.
            if (d.optString("deviceFamily") in setOf("VOX", "REAVER")) continue
            if ("VOLUME_SETTING" !in caps && "MICROPHONE" !in caps) continue
            out += Echo(
                d.optString("accountName"), d.optString("serialNumber"), d.optString("deviceType"),
                d.optString("deviceFamily"), d.optString("deviceOwnerCustomerId"), d.optBoolean("online"),
            )
        }
        say("Trovati ${out.size} dispositivi")
        return out
    }

    /** Fa eseguire all'Echo un comando come se fosse stato detto a voce. */
    fun textCommand(echo: Echo, text: String) = sequence(echo, "Alexa.TextCommand",
        JSONObject().put("text", text), skillId = "amzn1.ask.1p.tellalexa")

    /** Fa pronunciare un testo all'Echo (utile per provare che la connessione funziona). */
    fun speak(echo: Echo, text: String) = sequence(echo, "Alexa.Speak", JSONObject().put("textToSpeak", text))

    private fun sequence(echo: Echo, type: String, payload: JSONObject, skillId: String? = null) {
        payload.put("deviceType", echo.type).put("deviceSerialNumber", echo.serial)
            .put("locale", region.locale).put("customerId", echo.customerId)
        val node = JSONObject()
            .put("@type", "com.amazon.alexa.behaviors.model.OpaquePayloadOperationNode")
            .put("type", type)
            .put("operationPayload", payload)
        if (skillId != null) node.put("skillId", skillId)
        val seq = JSONObject()
            .put("@type", "com.amazon.alexa.behaviors.model.Sequence")
            .put("startNode", node)
        val body = JSONObject()
            .put("behaviorId", "PREVIEW")
            .put("sequenceJson", seq.toString())
            .put("status", "ENABLED")
        val res = alexa("POST", "/api/behaviors/preview", body.toString())
        if (res.code !in 200..299) throw Exception("Comando rifiutato (${res.code}): ${res.body.take(200)}")
        say("$type → ${echo.name}: ok (${res.code})")
    }

    // ---------- HTTP ----------

    data class Res(val code: Int, val body: String)

    private fun http(method: String, url: String, body: String?, contentType: String?,
                     headers: Map<String, String>): Res {
        val c = URL(url).openConnection() as HttpURLConnection
        c.requestMethod = method
        c.connectTimeout = 15000
        c.readTimeout = 20000
        c.instanceFollowRedirects = false
        c.setRequestProperty("User-Agent", API_UA)
        c.setRequestProperty("Accept-Language", region.locale)
        headers.forEach { (k, v) -> c.setRequestProperty(k, v) }
        if (body != null) {
            c.doOutput = true
            contentType?.let { c.setRequestProperty("Content-Type", it) }
            c.outputStream.use { it.write(body.toByteArray()) }
        }
        val code = c.responseCode
        // I Set-Cookie del dominio Alexa (es. csrf) finiscono nel nostro barattolo.
        if (url.contains(region.alexaHost)) {
            val set = c.headerFields.entries.filter { it.key.equals("Set-Cookie", true) }.flatMap { it.value }
            if (set.isNotEmpty()) {
                val jar = cookies
                for (line in set) {
                    val kv = line.substringBefore(';')
                    val k = kv.substringBefore('=').trim()
                    if (k.isNotEmpty()) jar[k] = kv.substringAfter('=').trim().trim('"')
                }
                cookies = jar
            }
        }
        val text = (if (code < 400) c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() } ?: ""
        // Gli errori si registrano per intero (non contengono token); le risposte buone solo in breve.
        fileLog("$method ${url.substringBefore('?')} → $code")
        if (code >= 400) { Log.w(TAG, "$method $url → $code $text"); fileLog("  risposta: $text") }
        else Log.d(TAG, "$method $url → $code ${text.take(200).replace('\n', ' ')}")
        return Res(code, text)
    }

    private fun say(s: String) { Log.i(TAG, s); fileLog(s); synchronized(log) { log.append(s).append('\n') } }

    fun takeLog(): String = synchronized(log) { log.toString().also { log.clear() } }
}
