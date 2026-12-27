package it.bart.echowrist

import android.annotation.SuppressLint
import android.app.Activity
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.util.Log
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast

/**
 * Pagina di accesso Amazon vera, dentro una WebView. Non leggiamo mai la password:
 * aspettiamo solo il redirect finale /ap/maplanding che contiene il codice di autorizzazione.
 */
class LoginActivity : Activity() {

    private lateinit var api: AlexaApi
    private var done = false

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        api = AlexaApi(this)

        val cm = CookieManager.getInstance()
        cm.removeAllCookies(null)
        val base = "https://www.${api.region.amazon}"
        for (c in api.loginCookies()) cm.setCookie(base, "$c; Domain=.${api.region.amazon}; Path=/; Secure")
        cm.flush()

        val web = WebView(this)
        web.settings.javaScriptEnabled = true
        web.settings.domStorageEnabled = true
        web.settings.userAgentString = AlexaApi.WEB_UA
        cm.setAcceptThirdPartyCookies(web, true)
        web.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, req: WebResourceRequest) = check(req.url.toString())
            override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) {
                if (check(url)) view.stopLoading()
            }
        }
        setContentView(web)
        web.loadUrl(api.newLoginUrl())
    }

    /** true se è il redirect finale: in quel caso registra il dispositivo e chiude. */
    private fun check(url: String): Boolean {
        if (!url.contains("/ap/maplanding")) return false
        if (done) return true
        done = true
        val code = Uri.parse(url).getQueryParameter("openid.oa2.authorization_code")
        api.fileLog("Login: arrivato a maplanding, codice ${if (code.isNullOrEmpty()) "ASSENTE" else "presente"}")
        // Parametri ricevuti, con i valori lunghi (token, firme) accorciati.
        val u = Uri.parse(url)
        api.fileLog("  parametri: " + u.queryParameterNames.joinToString(" ") { k ->
            val v = u.getQueryParameter(k) ?: ""
            "$k=" + when {
                k.contains("code") || k.contains("token") -> "***(${v.length})"
                v.length > 60 -> v.take(12) + "…(${v.length})"
                else -> v
            }
        })
        if (code.isNullOrEmpty()) {
            Log.w(AlexaApi.TAG, "maplanding senza codice: $url")
            finishWith(false, "Accesso non riuscito (nessun codice)")
            return true
        }
        val raw = CookieManager.getInstance().getCookie("https://www.${api.region.amazon}") ?: ""
        val cookies = raw.split(';').map { it.trim() }.filter { '=' in it }
            .associate { it.substringBefore('=') to it.substringAfter('=') }
        Thread {
            try {
                api.register(code, cookies)
                runOnUiThread { finishWith(true, "Accesso eseguito") }
            } catch (e: Exception) {
                Log.e(AlexaApi.TAG, "Registrazione", e)
                api.fileLog("ERRORE registrazione: $e")
                runOnUiThread { finishWith(false, e.message ?: "Errore") }
            }
        }.start()
        return true
    }

    private fun finishWith(ok: Boolean, msg: String) {
        Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
        setResult(if (ok) RESULT_OK else RESULT_CANCELED)
        finish()
    }
}
