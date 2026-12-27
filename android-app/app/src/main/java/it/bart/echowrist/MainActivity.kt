package it.bart.echowrist

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.res.ColorStateList
import android.os.Bundle
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.WindowInsets
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.Switch
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import kotlin.concurrent.thread
import kotlin.math.roundToInt

/**
 * Schermata principale, con la stessa grafica di Pebble Mouse: stato (accesso ad Amazon),
 * Echo comandato dall'orologio, comandi preferiti, prova di un comando, account.
 */
class MainActivity : Activity() {

    private lateinit var api: AlexaApi
    private lateinit var statusCard: View
    private lateinit var statusIcon: TextView
    private lateinit var statusTitle: TextView
    private lateinit var statusDetail: TextView
    private lateinit var loginBox: View
    private lateinit var btnCountry: TextView
    private lateinit var echoCard: View
    private lateinit var echoList: LinearLayout
    private lateinit var echoEmpty: View
    private lateinit var btnRefresh: TextView
    private lateinit var favList: LinearLayout
    private lateinit var favEdit: EditText
    private lateinit var tryEdit: EditText
    private lateinit var tryResult: TextView
    private lateinit var btnAccount: TextView
    private var refreshing = false

    private fun dp(v: Int) = (v * resources.displayMetrics.density).roundToInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        api = AlexaApi(this)

        val root = findViewById<View>(R.id.root)
        val pad = dp(16)
        root.setOnApplyWindowInsetsListener { v, insets ->
            val i = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout() or WindowInsets.Type.ime())
            v.setPadding(i.left + pad, i.top + pad, i.right + pad, i.bottom + pad)
            insets
        }
        if (resources.getBoolean(R.bool.wide)) {
            findViewById<View>(R.id.content).layoutParams =
                FrameLayout.LayoutParams(dp(520), FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER_HORIZONTAL)
        }

        statusCard = findViewById(R.id.statusCard)
        statusIcon = findViewById(R.id.statusIcon)
        statusTitle = findViewById(R.id.statusTitle)
        statusDetail = findViewById(R.id.status)
        loginBox = findViewById(R.id.loginBox)
        btnCountry = findViewById(R.id.btnCountry)
        echoCard = findViewById(R.id.echoCard)
        echoList = findViewById(R.id.echoList)
        echoEmpty = findViewById(R.id.echoEmpty)
        btnRefresh = findViewById(R.id.btnRefresh)
        favList = findViewById(R.id.favList)
        favEdit = findViewById(R.id.favEdit)
        tryEdit = findViewById(R.id.tryEdit)
        tryResult = findViewById(R.id.tryResult)
        btnAccount = findViewById(R.id.btnAccount)

        findViewById<View>(R.id.btnLogin).setOnClickListener {
            @Suppress("DEPRECATION")
            startActivityForResult(Intent(this, LoginActivity::class.java), REQ_LOGIN)
        }
        btnCountry.setOnClickListener { pickCountry() }
        btnRefresh.setOnClickListener { refreshEchos() }

        findViewById<View>(R.id.btnAdd).setOnClickListener { addFavorite() }
        findViewById<Switch>(R.id.autoListen).apply {
            isChecked = Store.autoListen(this@MainActivity)
            setOnCheckedChangeListener { _, on ->
                Store.setAutoListen(this@MainActivity, on)
                Watch.sendFavorites(this@MainActivity, Store.favorites(this@MainActivity))
            }
        }
        favEdit.setOnEditorActionListener { _, id, _ -> if (id == EditorInfo.IME_ACTION_DONE) { addFavorite(); true } else false }

        findViewById<View>(R.id.btnSend).setOnClickListener { send(tryEdit.text.toString()) }
        tryEdit.setOnEditorActionListener { _, id, _ -> if (id == EditorInfo.IME_ACTION_SEND) { send(tryEdit.text.toString()); true } else false }

        val help = findViewById<View>(R.id.helpBox)
        findViewById<View>(R.id.btnHelp).setOnClickListener {
            help.visibility = if (help.visibility == View.VISIBLE) View.GONE else View.VISIBLE
        }
        btnAccount.setOnClickListener { if (api.isLoggedIn) logout() else pickCountry() }

        refresh()
        if (api.isLoggedIn && Store.echos(this).isEmpty()) refreshEchos()
    }

    override fun onResume() {
        super.onResume()
        Bridge.listener = { runOnUiThread { refresh() } }
        refresh()
    }

    override fun onPause() {
        super.onPause()
        Bridge.listener = null
    }

    @Deprecated("Activity semplice, senza androidx")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        @Suppress("DEPRECATION")
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_LOGIN && resultCode == RESULT_OK) {
            Store.clear(this)
            refreshEchos()
        }
        refresh()
    }

    // ---------------------------------------------------------------- stato

    private fun refresh() {
        val logged = api.isLoggedIn
        val echo = Store.selectedEcho(this)
        when {
            !logged -> setStatus(R.color.warn_bg, R.color.warn_fg, R.color.warn_icon, "!",
                getString(R.string.st_login_title), getString(R.string.st_login_detail))
            echo == null -> setStatus(R.color.warn_bg, R.color.warn_fg, R.color.warn_icon, "!",
                getString(R.string.st_noecho_title), getString(R.string.st_noecho_detail))
            else -> setStatus(R.color.ok_bg, R.color.ok_fg, R.color.ok_icon, "✓",
                getString(R.string.st_ready_title),
                getString(R.string.st_ready_detail, api.userName.ifEmpty { "Amazon" }, api.region.label))
        }
        loginBox.visibility = if (logged) View.GONE else View.VISIBLE
        btnCountry.text = getString(R.string.btn_country, api.region.label)
        echoCard.visibility = if (logged) View.VISIBLE else View.GONE
        btnAccount.text = if (logged) getString(R.string.btn_logout) else getString(R.string.btn_country, api.region.label)
        btnRefresh.text = getString(if (refreshing) R.string.refreshing else R.string.btn_refresh)
        showEchos()
        showFavorites()
        if (Bridge.lastResult.isNotEmpty()) {
            tryResult.text = Bridge.lastResult
            tryResult.visibility = View.VISIBLE
        }
    }

    private fun setStatus(bg: Int, fg: Int, icon: Int, glyph: String, title: String, detail: String) {
        statusCard.backgroundTintList = ColorStateList.valueOf(getColor(bg))
        statusIcon.backgroundTintList = ColorStateList.valueOf(getColor(icon))
        statusIcon.text = glyph
        statusTitle.text = title
        statusTitle.setTextColor(getColor(fg))
        statusDetail.text = detail
        statusDetail.setTextColor(getColor(fg))
    }

    private fun divider() = View(this).apply {
        setBackgroundColor(getColor(R.color.divider))
        layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(1))
    }

    // ---------------------------------------------------------------- Echo

    private fun showEchos() {
        val list = Store.echos(this)
        val sel = Store.selectedEcho(this)?.serial
        echoList.removeAllViews()
        echoEmpty.visibility = if (list.isEmpty() && !refreshing) View.VISIBLE else View.GONE
        list.forEachIndexed { i, e ->
            if (i > 0) echoList.addView(divider())
            val row = LayoutInflater.from(this).inflate(R.layout.row_echo, echoList, false)
            row.findViewById<TextView>(R.id.name).text = e.name
            row.findViewById<TextView>(R.id.sub).text = when {
                e.serial == sel -> getString(R.string.echo_in_use)
                e.online -> getString(R.string.echo_online)
                else -> getString(R.string.echo_offline)
            }
            row.findViewById<ImageView>(R.id.check).visibility = if (e.serial == sel) View.VISIBLE else View.INVISIBLE
            row.setOnClickListener {
                Store.setSelected(this, e.serial)
                thread { Bridge.pushEchos(this) }
                refresh()
            }
            echoList.addView(row)
        }
    }

    private fun refreshEchos() {
        if (refreshing) return
        refreshing = true
        refresh()
        thread {
            val err = try { Bridge.refreshEchos(this); Bridge.pushEchos(this); null }
                      catch (e: Exception) { e.message ?: e.toString() }
            runOnUiThread {
                refreshing = false
                if (err != null) Toast.makeText(this, err, Toast.LENGTH_LONG).show()
                refresh()
            }
        }
    }

    // ---------------------------------------------------------------- comandi preferiti

    private fun showFavorites() {
        val favs = Store.favorites(this)
        favList.removeAllViews()
        favs.forEachIndexed { i, s ->
            if (i > 0) favList.addView(divider())
            val row = LayoutInflater.from(this).inflate(R.layout.row_fav, favList, false)
            row.findViewById<TextView>(R.id.text).apply {
                text = s
                setOnClickListener { send(s) }
            }
            row.findViewById<View>(R.id.remove).setOnClickListener {
                saveFavorites(favs.also { it.removeAt(i) })
            }
            favList.addView(row)
        }
    }

    private fun addFavorite() {
        val s = favEdit.text.toString().trim()
        if (s.isEmpty()) return
        val favs = Store.favorites(this)
        if (favs.size >= Store.MAX_FAVS) {
            Toast.makeText(this, R.string.favs_full, Toast.LENGTH_SHORT).show()
            return
        }
        favs.add(s)
        favEdit.setText("")
        saveFavorites(favs)
    }

    private fun saveFavorites(favs: List<String>) {
        Store.setFavorites(this, favs)
        thread { Watch.sendFavorites(this, Store.favorites(this)) }
        refresh()
    }

    // ---------------------------------------------------------------- prova

    private fun send(text: String) {
        val s = text.trim()
        if (s.isEmpty()) return
        tryResult.text = getString(R.string.sending)
        tryResult.visibility = View.VISIBLE
        thread { Bridge.say(this, s) }
    }

    // ---------------------------------------------------------------- account

    private fun pickCountry() {
        val regions = AlexaApi.REGIONS
        AlertDialog.Builder(this)
            .setTitle(R.string.pick_country)
            .setSingleChoiceItems(regions.map { it.label }.toTypedArray(), regions.indexOf(api.region)) { d, i ->
                if (regions[i] != api.region) {
                    api.logout()
                    Store.clear(this)
                    api.region = regions[i]
                }
                d.dismiss()
                refresh()
            }
            .show()
    }

    private fun logout() {
        api.logout()
        Store.clear(this)
        Bridge.lastResult = ""
        tryResult.visibility = View.GONE
        thread { Bridge.pushAll(this) }
        Toast.makeText(this, R.string.logged_out, Toast.LENGTH_SHORT).show()
        refresh()
    }

    companion object {
        private const val REQ_LOGIN = 1
    }
}
