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
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import com.bugenzhao.mnga.protos.datamodel.DataModel.AuthInfo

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
        actions.addView(Button(this).apply { text = "重新加载"; setOnClickListener { load() } })
        check = Button(this).apply {
            text = "检查登录状态"
            setOnClickListener {
                if (!readSession()) status.text = "完成 NGA 网页验证后再检查登录状态。"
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
        progressBar.progress = 0
        progressBar.visibility = View.VISIBLE
        status.text = "正在打开 NGA 官方登录…"
        val view = web ?: createWebView().also {
            web = it
            viewport.addView(it, FrameLayout.LayoutParams(-1, -1))
        }
        check.isEnabled = true
        view.post {
            if (web === view && !isFinishing) view.loadUrl(LOGIN_URL)
        }
        handler.postDelayed(timeout, 25_000)
        handler.removeCallbacks(poll)
        handler.post(poll)
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun createWebView() = WebView(this).apply {
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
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

            override fun onPageFinished(view: WebView, url: String) {
                if (view !== web || pageFailed || !allowed(Uri.parse(url))) return
                handler.removeCallbacks(timeout)
                progressBar.visibility = View.INVISIBLE
                status.text = "请在 bbs.nga.cn 官方网页登录。"
            }

            override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                if (request.isForMainFrame) showFailure("无法加载 NGA 登录页（错误 ${error.errorCode}）。请重新加载。")
            }

            override fun onReceivedHttpError(view: WebView, request: WebResourceRequest, response: WebResourceResponse) {
                if (request.isForMainFrame) showFailure("NGA 登录页返回 HTTP ${response.statusCode}。请重新加载。")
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

    private val timeout = Runnable { showFailure("NGA 登录页加载超时。请重新加载。") }

    private val poll = object : Runnable {
        override fun run() {
            if (!isFinishing && !isDestroyed && !readSession()) handler.postDelayed(this, 1000)
        }
    }

    private fun readSession(): Boolean {
        val header = cookies.getCookie("$ORIGIN/") ?: return false
        val values = header.split(';').associate { field ->
            field.substringBefore('=').trim() to field.substringAfter('=', "").trim()
        }
        val uid = values["ngaPassportUid"].orEmpty()
        val token = values["ngaPassportCid"].orEmpty()
        if (!uid.matches(UID) || token.isEmpty()) return false
        val session = AuthInfo.newBuilder().setUid(uid).setToken(token).build()
        setResult(RESULT_OK, Intent().putExtra(SESSION, session.toByteArray()))
        finish()
        return true
    }

    private fun disposeWebView() {
        web?.let {
            web = null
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
        internal const val SESSION = "com.bugenzhao.mnga.auth.SESSION"
        private const val ORIGIN = "https://bbs.nga.cn"
        private const val LOGIN_URL = "$ORIGIN/nuke.php?__lib=login&__act=account&login"
        private val UID = Regex("[0-9]{1,24}")

        private fun allowed(uri: Uri): Boolean = uri.scheme == "https" &&
            uri.host == "bbs.nga.cn" && uri.port in setOf(-1, 443)
    }
}
