package app.ghostbrowser

import android.app.Activity
import android.app.AlertDialog
import android.os.Bundle
import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.view.inputmethod.EditorInfo
import android.webkit.*
import android.widget.*

class MainActivity : Activity() {
    private lateinit var web: WebView
    private lateinit var address: EditText
    private lateinit var status: TextView
    private lateinit var home: LinearLayout
    private var tor: EmbeddedTorManager? = null
    private var torReady = false
    private var torStatus = "Tor is starting"
    private val bg = Color.rgb(9, 12, 11)
    private val panel = Color.rgb(21, 28, 24)
    private val green = Color.rgb(91, 255, 143)
    private val amber = Color.rgb(255, 190, 80)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = bg
        window.navigationBarColor = bg
        buildUi()
        configureBrowser()
        tor = EmbeddedTorManager(this) { message, ready ->
            runOnUiThread {
                torReady = ready
                torStatus = message
                status.text = if (ready) "● TOR CONNECTED" else "● $message"
                status.setTextColor(if (ready) green else amber)
                if (ready) showHome()
            }
        }
        tor?.start()
    }

    private fun buildUi() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(bg)
            setPadding(12, 8, 12, 6)
        }
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val brand = TextView(this).apply {
            text = "◉  GHOST BROWSER"
            textSize = 19f
            setTextColor(green)
            setPadding(3, 10, 3, 10)
            letterSpacing = 0.06f
        }
        val privacy = TextView(this).apply {
            text = "PRIVACY"
            textSize = 10f
            setTextColor(green)
            setPadding(10, 5, 10, 5)
            setBackgroundColor(panel)
            setOnClickListener { showPrivacyInfo() }
        }
        header.addView(brand, LinearLayout.LayoutParams(0, -2, 1f))
        header.addView(privacy)
        status = TextView(this).apply {
            text = "● STARTING EMBEDDED TOR — BROWSING LOCKED"
            textSize = 10f
            setTextColor(amber)
            setPadding(4, 2, 4, 9)
        }
        address = EditText(this).apply {
            hint = "HTTPS-адрес или поисковый запрос"
            setSingleLine(true)
            textSize = 14f
            setTextColor(Color.WHITE)
            setHintTextColor(Color.GRAY)
            setPadding(13, 8, 13, 8)
            setBackgroundColor(panel)
            imeOptions = EditorInfo.IME_ACTION_GO
            setOnEditorActionListener { _, action, _ ->
                if (action == EditorInfo.IME_ACTION_GO) {
                    navigate(address.text.toString()); true
                } else false
            }
        }
        val controls = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(0, 6, 0, 6)
        }
        addControl(controls, "←") { if (web.canGoBack()) web.goBack() }
        addControl(controls, "→") { if (web.canGoForward()) web.goForward() }
        addControl(controls, "↻") { if (torReady) web.reload() }
        addControl(controls, "⌂") { showHome() }
        addControl(controls, "⋮") { showMenu() }
        home = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(14, 28, 14, 20)
        }
        web = WebView(this)
        root.addView(header)
        root.addView(status)
        root.addView(address, LinearLayout.LayoutParams(-1, 48))
        root.addView(controls)
        root.addView(home, LinearLayout.LayoutParams(-1, 0, 1f))
        root.addView(web, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
        showHome()
    }

    private fun addControl(parent: LinearLayout, label: String, action: () -> Unit) {
        val b = Button(this).apply {
            text = label
            textSize = 16f
            setTextColor(green)
            setBackgroundColor(panel)
            setOnClickListener { action() }
        }
        parent.addView(b, LinearLayout.LayoutParams(0, 44, 1f).apply {
            setMargins(2, 0, 2, 0)
        })
    }

    private fun addHomeButton(parent: LinearLayout, label: String, action: () -> Unit) {
        val b = Button(this).apply {
            text = label
            textSize = 14f
            setTextColor(green)
            setBackgroundColor(panel)
            setOnClickListener { action() }
        }
        parent.addView(b, LinearLayout.LayoutParams(-1, 52).apply {
            setMargins(0, 6, 0, 6)
        })
    }

    @Suppress("SetJavaScriptEnabled")
    private fun configureBrowser() {
        web.setBackgroundColor(bg)
        web.settings.apply {
            javaScriptEnabled = false
            domStorageEnabled = false
            databaseEnabled = false
            allowFileAccess = false
            allowContentAccess = false
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            javaScriptCanOpenWindowsAutomatically = false
            setSupportMultipleWindows(false)
            cacheMode = WebSettings.LOAD_NO_CACHE
            safeBrowsingEnabled = true
        }
        CookieManager.getInstance().setAcceptCookie(false)
        CookieManager.getInstance().setAcceptThirdPartyCookies(web, false)
        WebView.setWebContentsDebuggingEnabled(false)
        web.webChromeClient = object : WebChromeClient() {
            override fun onGeolocationPermissionsShowPrompt(
                origin: String?, callback: GeolocationPermissions.Callback?
            ) { callback?.invoke(origin, false, false) }
            override fun onPermissionRequest(request: PermissionRequest?) { request?.deny() }
        }
        web.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                val uri = request?.url ?: return true
                if (uri.scheme != "https") return true
                if (!torReady) {
                    Toast.makeText(this@MainActivity, "Tor не подключён — трафик заблокирован", Toast.LENGTH_LONG).show()
                    return true
                }
                return false
            }
            override fun onReceivedSslError(
                view: WebView?, handler: SslErrorHandler?, error: android.net.http.SslError?
            ) { handler?.cancel() }
        }
    }

    private fun showHome() {
        web.visibility = View.GONE
        home.visibility = View.VISIBLE
        home.removeAllViews()
        val title = TextView(this).apply {
            text = "GHOST"
            textSize = 34f
            setTextColor(green)
            gravity = Gravity.CENTER
            letterSpacing = 0.18f
        }
        val subtitle = TextView(this).apply {
            text = if (torReady) "EMBEDDED TOR · CONNECTED" else "EMBEDDED TOR · BROWSING LOCKED"
            textSize = 10f
            setTextColor(Color.LTGRAY)
            gravity = Gravity.CENTER
            setPadding(0, 6, 0, 24)
        }
        home.addView(title)
        home.addView(subtitle)
        addHomeButton(home, "Проверить подключение Tor") {
            if (torReady) loadPage("https://check.torproject.org/")
            else Toast.makeText(this, "Tor ещё не готов. Обычная сеть заблокирована.", Toast.LENGTH_LONG).show()
        }
        addHomeButton(home, "Поиск DuckDuckGo") {
            if (torReady) loadPage("https://duckduckgo.com/")
            else Toast.makeText(this, "Ожидайте подключения Tor", Toast.LENGTH_SHORT).show()
        }
        addHomeButton(home, "Перезапустить Tor") { restartTor() }
        addHomeButton(home, "Параметры приватности") { showPrivacyInfo() }
    }

    private fun loadPage(url: String) {
        if (!torReady) {
            Toast.makeText(this, "Tor не подключён — запрос не отправлен", Toast.LENGTH_LONG).show()
            return
        }
        home.visibility = View.GONE
        web.visibility = View.VISIBLE
        address.setText(url)
        web.loadUrl(url)
    }

    private fun navigate(raw: String) {
        if (!torReady) {
            Toast.makeText(this, "Tor не подключён — запрос заблокирован", Toast.LENGTH_LONG).show()
            return
        }
        val value = raw.trim()
        if (value.isEmpty()) return
        val target = when {
            value.startsWith("https://") -> value
            value.startsWith("http://") -> {
                Toast.makeText(this, "Разрешены только HTTPS-сайты", Toast.LENGTH_LONG).show()
                return
            }
            value.contains(".") && !value.contains(" ") -> "https://$value"
            else -> "https://duckduckgo.com/?q=" + java.net.URLEncoder.encode(value, "UTF-8")
        }
        loadPage(target)
    }

    private fun showMenu() {
        val options = arrayOf("Проверить Tor", "Очистить данные вручную", "О приватности")
        AlertDialog.Builder(this).setTitle("GHOST BROWSER")
            .setItems(options) { _, which ->
                when (which) {
                    0 -> loadPage("https://check.torproject.org/")
                    1 -> clearData()
                    2 -> showPrivacyInfo()
                }
            }.show()
    }

    private fun clearData() {
        AlertDialog.Builder(this)
            .setTitle("Очистить данные браузера?")
            .setMessage("Будут удалены cookies, кэш WebView, история и данные сайтов.")
            .setNegativeButton("Отмена", null)
            .setPositiveButton("Очистить") { _, _ ->
                web.stopLoading()
                web.clearHistory()
                web.clearCache(true)
                web.clearFormData()
                CookieManager.getInstance().removeAllCookies(null)
                CookieManager.getInstance().flush()
                WebStorage.getInstance().deleteAllData()
                address.setText("")
                showHome()
                Toast.makeText(this, "Локальные данные очищены", Toast.LENGTH_SHORT).show()
            }.show()
    }

    private fun restartTor() {
        torReady = false
        status.text = "● RESTARTING TOR — BROWSING LOCKED"
        status.setTextColor(amber)
        web.stopLoading()
        Toast.makeText(this, "Перезапустите приложение для нового запуска Tor", Toast.LENGTH_LONG).show()
    }

    private fun showPrivacyInfo() {
        AlertDialog.Builder(this)
            .setTitle("Встроенный Tor — статус и ограничения")
            .setMessage(
                "Tor запускается внутри приложения через Tor Android native service. " +
                "WebView направляется через локальный HTTPS CONNECT → SOCKS5 мост. " +
                "При недоступности Tor мост отвечает ошибкой, а не переходит на прямое соединение.\n\n" +
                "Это не официальный Tor Browser. WebView не обеспечивает равную ему защиту от fingerprinting. " +
                "JavaScript, cookies и DOM storage выключены; многие сайты могут работать некорректно. " +
                "Используйте Tor Browser для более сильной защиты."
            )
            .setPositiveButton("Понятно", null)
            .show()
    }

    override fun onBackPressed() {
        when {
            ::web.isInitialized && web.visibility == View.VISIBLE && web.canGoBack() -> web.goBack()
            ::web.isInitialized && web.visibility == View.VISIBLE -> showHome()
            else -> super.onBackPressed()
        }
    }

    override fun onDestroy() {
        web.stopLoading()
        web.loadUrl("about:blank")
        web.clearHistory()
        web.removeAllViews()
        web.destroy()
        tor?.stop()
        super.onDestroy()
    }
}
