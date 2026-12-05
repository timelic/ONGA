package com.bugenzhao.mnga.auth

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.webkit.CookieManager
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebSettings
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import org.json.JSONObject

/** The official login stays in a native window so WebView owns its rendering surface. */
class NgaLoginActivity : Activity() {
    private val handler = Handler(Looper.getMainLooper())
    private val cookies by lazy { CookieManager.getInstance() }
    private lateinit var viewport: FrameLayout
    private lateinit var status: TextView
    private lateinit var progressBar: ProgressBar
    private lateinit var check: Button
    private var web: WebView? = null
    private var pageFailed = false
    private var selectedOrigin = 0
    private var triedAlternate = false
    private var formReady = false
    private var loadAttempt = 0
    private var loginCheckInProgress = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildLayout()
        status.text = "正在打开 NGA 官方登录…"
        check.isEnabled = false
        cookies.removeAllCookies {
            cookies.flush()
            if (!isFinishing && !isDestroyed && web == null) load()
        }
    }

    @Suppress("DEPRECATION")
    private fun buildLayout() {
        val margin = (resources.displayMetrics.density * 12).toInt()
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setOnApplyWindowInsetsListener { view, insets ->
                view.setPadding(insets.systemWindowInsetLeft, insets.systemWindowInsetTop,
                    insets.systemWindowInsetRight, insets.systemWindowInsetBottom)
                insets
            }
        }
        status = TextView(this).apply {
            textSize = 14f
            setPadding(margin, margin, margin, 0)
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        }
        root.addView(status)
        val actions = LinearLayout(this).apply { setPadding(margin, 0, margin, 0) }
        actions.addView(Button(this).apply { text = "返回"; setOnClickListener { finish() } })
        actions.addView(Button(this).apply {
            text = "重新加载"
            setOnClickListener {
                if (pageFailed || !formReady) selectedOrigin = (selectedOrigin + 1) % LoginOrigins.size
                triedAlternate = false
                load()
            }
        })
        check = Button(this).apply {
            text = "检查登录状态"
            setOnClickListener {
                if (!readCookieSession()) checkPageSession(showPrompt = true)
            }
        }
        actions.addView(check)
        root.addView(actions)
        progressBar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
        }
        root.addView(progressBar, LinearLayout.LayoutParams(-1, (margin / 3).coerceAtLeast(2)))
        viewport = FrameLayout(this)
        root.addView(viewport, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
    }

    private fun load() {
        if (isFinishing || isDestroyed) return
        handler.removeCallbacks(timeout)
        pageFailed = false
        formReady = false
        loadAttempt++
        loginCheckInProgress = false
        progressBar.progress = 0
        progressBar.visibility = View.VISIBLE
        status.text = "正在打开 NGA 官方登录…"
        val view = web ?: createWebView().also {
            web = it
            viewport.addView(it, FrameLayout.LayoutParams(-1, -1))
        }
        check.isEnabled = true
        view.post {
            if (web === view && !isFinishing) {
                val origin = LoginOrigins[selectedOrigin]
                view.loadUrl("$origin$LoginPath?login", mapOf("Referer" to "$origin/"))
            }
        }
        handler.postDelayed(timeout, 12_000)
        handler.removeCallbacks(poll)
        handler.post(poll)
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun createWebView() = WebView(this).apply {
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        settings.cacheMode = WebSettings.LOAD_NO_CACHE
        settings.useWideViewPort = true
        settings.loadWithOverviewMode = true
        settings.allowFileAccess = false
        settings.allowContentAccess = false
        cookies.setAcceptThirdPartyCookies(this, false)
        webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView, newProgress: Int) {
                if (view === web && !pageFailed) progressBar.progress = newProgress
            }
        }
        webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean =
                request.isForMainFrame && !allowed(request.url)

            override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) {
                if (!allowed(Uri.parse(url))) {
                    view.stopLoading()
                    showFailure("已阻止离开 NGA 官方登录页。")
                }
            }

            override fun onPageCommitVisible(view: WebView, url: String) {
                if (view === web && !pageFailed && allowed(Uri.parse(url))) checkPageSession()
            }

            override fun onPageFinished(view: WebView, url: String) {
                if (view === web && !pageFailed && allowed(Uri.parse(url))) checkPageSession()
            }

            override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                if (view === web && request.isForMainFrame) failLoad("无法加载 NGA 登录页（错误 ${error.errorCode}）。请重新加载。")
            }

            override fun onReceivedHttpError(view: WebView, request: WebResourceRequest, response: WebResourceResponse) {
                if (view === web && request.isForMainFrame) failLoad("NGA 登录页返回 HTTP ${response.statusCode}。请重新加载。")
            }

            override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                showFailure("网页渲染已停止。请重新加载。")
                disposeWebView()
                return true
            }
        }
    }

    private fun showFailure(message: String) {
        pageFailed = true
        handler.removeCallbacks(timeout)
        progressBar.visibility = View.INVISIBLE
        status.text = message
    }

    private fun failLoad(message: String) {
        if (pageFailed || formReady || isFinishing || isDestroyed) return
        if (triedAlternate) {
            showFailure(message)
            return
        }
        triedAlternate = true
        val attempt = loadAttempt
        handler.post {
            if (attempt == loadAttempt && !formReady && !isFinishing && !isDestroyed) {
                selectedOrigin = (selectedOrigin + 1) % LoginOrigins.size
                disposeWebView()
                load()
            }
        }
    }

    private val timeout = Runnable { failLoad("NGA 登录页加载超时。请重新加载。") }

    private val poll = object : Runnable {
        override fun run() {
            if (isFinishing || isDestroyed || readCookieSession()) return
            checkPageSession()
            handler.postDelayed(this, 500)
        }
    }

    private fun readCookieSession(): Boolean = LoginOrigins.any { origin ->
        val header = cookies.getCookie("$origin/") ?: return@any false
        val values = header.split(';').associate { field ->
            field.substringBefore('=').trim() to field.substringAfter('=', "").trim()
        }
        finishWithSession(values["ngaPassportUid"].orEmpty(), values["ngaPassportCid"].orEmpty())
    }

    private fun checkPageSession(showPrompt: Boolean = false) {
        val view = web ?: return
        if (loginCheckInProgress || isFinishing || isDestroyed) return
        val url = Uri.parse(view.url.orEmpty())
        if (!allowed(url) || url.path != LoginPath) return
        loginCheckInProgress = true
        val attempt = loadAttempt
        view.evaluateJavascript(LoginCallback) { result ->
            if (web !== view || attempt != loadAttempt || isFinishing || isDestroyed) return@evaluateJavascript
            loginCheckInProgress = false
            val current = Uri.parse(view.url.orEmpty())
            if (!allowed(current) || current.path != LoginPath) return@evaluateJavascript
            val response = runCatching { JSONObject(result) }.getOrNull() ?: return@evaluateJavascript
            response.optJSONObject("session")?.let {
                if (finishWithSession(it.optString("uid"), it.optString("token"))) return@evaluateJavascript
            }
            if (!formReady && response.optBoolean("ready")) {
                formReady = true
                pageFailed = false
                handler.removeCallbacks(timeout)
                progressBar.visibility = View.INVISIBLE
                status.text = "请在 ${current.host} 的 NGA 官方页面登录。"
            } else if (showPrompt && formReady && !pageFailed) {
                status.text = "请先在 NGA 页面完成登录。"
            }
        }
    }

    private fun finishWithSession(uid: String, token: String): Boolean {
        if (!uid.matches(UID) || token.isEmpty() || token.length > 512 ||
            token.any { it <= ' ' || it == ';' || it == ',' || it >= '\u007f' }) return false
        setResult(RESULT_OK, Intent().putExtra(SESSION_UID, uid).putExtra(SESSION_TOKEN, token))
        finish()
        return true
    }

    private fun disposeWebView() {
        web?.let {
            web = null
            loginCheckInProgress = false
            viewport.removeView(it)
            it.stopLoading()
            it.destroy()
        }
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        disposeWebView()
        cookies.removeAllCookies { cookies.flush() }
        super.onDestroy()
    }

    companion object {
        internal const val SESSION_UID = "com.bugenzhao.mnga.auth.SESSION_UID"
        internal const val SESSION_TOKEN = "com.bugenzhao.mnga.auth.SESSION_TOKEN"
        private const val LoginPath = "/nuke/account.html"
        private val LoginOrigins = listOf("https://ngabbs.com", "https://bbs.nga.cn")
        private val UID = Regex("[1-9][0-9]{0,23}")

        // The standalone NGA form normally reports success to its own browser wrapper.
        // Receive only that callback in the top-level account page.
        private val LoginCallback = """
            (() => {
                if (window.top !== window || location.pathname !== "$LoginPath" ||
                    (location.origin !== "${LoginOrigins[0]}" && location.origin !== "${LoginOrigins[1]}")) return null;
                if (!window.__bungaAccount && !window.__API) {
                    const account = { session: null };
                    window.__bungaAccount = account;
                    window.__API = {
                        get: (action, value) => {
                            if (action === "appid") return "5004";
                            if (action === "style") return "web";
                            if (action === "userAgent") return navigator.userAgent;
                            if (action === "loginSuccess") {
                                try {
                                    const result = typeof value === "string" ? JSON.parse(value) : value;
                                    if (result && result.uid && typeof result.token === "string") {
                                        account.session = { uid: String(result.uid), token: result.token };
                                    }
                                } catch (_) {}
                            }
                            return "";
                        }
                    };
                }
                const form = document.getElementById("main");
                return {
                    ready: Boolean(form && form.childElementCount),
                    session: window.__bungaAccount ? window.__bungaAccount.session : null
                };
            })()
        """.trimIndent()

        private fun allowed(uri: Uri): Boolean = uri.scheme == "https" && uri.userInfo == null &&
            uri.port in setOf(-1, 443) && LoginOrigins.any { it == "https://${uri.host}" }
    }
}
