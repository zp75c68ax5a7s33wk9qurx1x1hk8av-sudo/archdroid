package com.archlinux.arm.apps

import android.annotation.SuppressLint
import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Environment
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.webkit.URLUtil
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import java.net.URLEncoder

class FirefoxAppView(
    context: Context,
    initialUrl: String? = null
) : LinearLayout(context) {

    private data class BrowserTab(
        val id: Int,
        var title: String,
        val webView: WebView
    )

    private val tabs = mutableListOf<BrowserTab>()
    private var activeTabIndex = -1
    private var tabSeq = 0
    private var desktopMode = false

    private val tabStrip: LinearLayout
    private val urlEt: EditText
    private val desktopBtn: TextView
    private val progressBar: ProgressBar
    private val webContainer: FrameLayout

    private val mobileUa: String
    private val desktopUa = "Mozilla/5.0 (X11; Linux x86_64; rv:128.0) Gecko/20100101 Firefox/128.0"

    private fun dp(v: Int): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), resources.displayMetrics).toInt()

    init {
        orientation = VERTICAL
        setBackgroundColor(Color.parseColor("#1C1B22"))

        mobileUa = WebSettings.getDefaultUserAgent(context)

        // Tab strip
        val tabBarRow = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(Color.parseColor("#15141A"))
            setPadding(dp(4), dp(4), dp(4), dp(2))
        }
        val tabScroll = HorizontalScrollView(context).apply {
            isHorizontalScrollBarEnabled = false
            layoutParams = LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f)
        }
        tabStrip = LinearLayout(context).apply { orientation = HORIZONTAL }
        tabScroll.addView(tabStrip)

        val addTabBtn = TextView(context).apply {
            text = " + "
            textSize = 15f
            setTextColor(Color.parseColor("#FF7139"))
            setBackgroundColor(Color.parseColor("#2B2A33"))
            setPadding(dp(8), dp(4), dp(8), dp(4))
            setOnClickListener { openNewTab(null) }
        }
        tabBarRow.addView(tabScroll)
        tabBarRow.addView(addTabBtn)
        addView(tabBarRow)

        // Navigation & URL bar
        val navBar = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(Color.parseColor("#2B2A33"))
            setPadding(dp(6), dp(5), dp(6), dp(5))
        }

        fun navBtn(sym: String, onClick: () -> Unit): TextView = TextView(context).apply {
            text = sym
            textSize = 14f
            setTextColor(Color.parseColor("#FBFBFE"))
            setPadding(dp(7), dp(4), dp(7), dp(4))
            setOnClickListener { onClick() }
        }

        urlEt = EditText(context).apply {
            hint = "Search or enter address"
            textSize = 12.5f
            setTextColor(Color.parseColor("#FBFBFE"))
            setHintTextColor(Color.parseColor("#9B9A9F"))
            setBackgroundColor(Color.parseColor("#1C1B22"))
            setPadding(dp(10), dp(6), dp(10), dp(6))
            isSingleLine = true
            imeOptions = EditorInfo.IME_ACTION_GO
            layoutParams = LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = dp(4)
                marginEnd = dp(4)
            }
            setOnEditorActionListener { _, actionId, event ->
                if (actionId == EditorInfo.IME_ACTION_GO ||
                    (event != null && event.keyCode == KeyEvent.KEYCODE_ENTER && event.action == KeyEvent.ACTION_DOWN)
                ) {
                    navigateToInput(text?.toString().orEmpty())
                    true
                } else {
                    false
                }
            }
        }

        desktopBtn = TextView(context).apply {
            text = "PC"
            textSize = 11f
            typeface = Typeface.MONOSPACE
            setTextColor(Color.parseColor("#9B9A9F"))
            setBackgroundColor(Color.parseColor("#1C1B22"))
            setPadding(dp(7), dp(5), dp(7), dp(5))
            setOnClickListener { toggleDesktopMode() }
        }

        navBar.addView(navBtn("◀") { currentWebView()?.goBack() })
        navBar.addView(navBtn("▶") { currentWebView()?.goForward() })
        navBar.addView(navBtn("↻") { currentWebView()?.reload() })
        navBar.addView(navBtn("⌂") { loadStartPage(currentWebView()) })
        navBar.addView(urlEt)
        navBar.addView(desktopBtn)
        addView(navBar)

        // Bookmarks strip
        val bmScroll = HorizontalScrollView(context).apply {
            isHorizontalScrollBarEnabled = false
            setBackgroundColor(Color.parseColor("#23222B"))
        }
        val bmRow = LinearLayout(context).apply {
            orientation = HORIZONTAL
            setPadding(dp(6), dp(3), dp(6), dp(3))
        }
        val bookmarks = listOf(
            "Arch ARM" to "https://archlinuxarm.org",
            "ArchWiki" to "https://wiki.archlinux.org",
            "DuckDuckGo" to "https://duckduckgo.com",
            "GitHub" to "https://github.com",
            "Google" to "https://www.google.com",
            "YouTube" to "https://m.youtube.com"
        )
        for ((name, link) in bookmarks) {
            val tv = TextView(context).apply {
                text = name
                textSize = 11f
                setTextColor(Color.parseColor("#CFCFD8"))
                setPadding(dp(8), dp(2), dp(8), dp(2))
                setOnClickListener { navigateToInput(link) }
            }
            bmRow.addView(tv)
        }
        bmScroll.addView(bmRow)
        addView(bmScroll)

        progressBar = ProgressBar(context, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            visibility = View.GONE
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, dp(3))
        }
        addView(progressBar)

        webContainer = FrameLayout(context).apply {
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f)
        }
        addView(webContainer)

        openNewTab(initialUrl)
    }

    fun cleanup() {
        for (tab in tabs) {
            tab.webView.stopLoading()
            tab.webView.destroy()
        }
        tabs.clear()
    }

    private fun currentWebView(): WebView? =
        tabs.getOrNull(activeTabIndex)?.webView

    @SuppressLint("SetJavaScriptEnabled")
    private fun createConfiguredWebView(): WebView {
        val wv = WebView(context)
        wv.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            setSupportZoom(true)
            builtInZoomControls = true
            displayZoomControls = false
            useWideViewPort = true
            loadWithOverviewMode = true
            mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
            userAgentString = if (desktopMode) desktopUa else mobileUa
        }

        wv.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                val url = request?.url?.toString() ?: return false
                if (url.startsWith("http://") || url.startsWith("https://") || url.startsWith("about:")) {
                    return false
                }
                return try {
                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    true
                } catch (_: Throwable) {
                    false
                }
            }

            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                if (view == currentWebView() && url != null && !url.startsWith("data:")) {
                    urlEt.setText(url)
                }
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                val idx = tabs.indexOfFirst { it.webView == view }
                if (idx >= 0) {
                    tabs[idx].title = view?.title?.takeIf { it.isNotBlank() } ?: "Firefox"
                    refreshTabStrip()
                }
            }
        }

        wv.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                if (view == currentWebView()) {
                    progressBar.progress = newProgress
                    progressBar.visibility = if (newProgress in 1..99) View.VISIBLE else View.GONE
                }
            }

            override fun onReceivedTitle(view: WebView?, title: String?) {
                val idx = tabs.indexOfFirst { it.webView == view }
                if (idx >= 0 && !title.isNullOrBlank()) {
                    tabs[idx].title = title
                    refreshTabStrip()
                }
            }
        }

        wv.setDownloadListener { url, userAgent, contentDisposition, mimetype, _ ->
            try {
                val req = DownloadManager.Request(Uri.parse(url)).apply {
                    setMimeType(mimetype)
                    addRequestHeader("User-Agent", userAgent)
                    val filename = URLUtil.guessFileName(url, contentDisposition, mimetype)
                    setTitle(filename)
                    setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                    setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, filename)
                }
                val dm = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
                dm.enqueue(req)
                Toast.makeText(context, "Downloading to /Download...", Toast.LENGTH_SHORT).show()
            } catch (t: Throwable) {
                Toast.makeText(context, "Download failed: ${t.message}", Toast.LENGTH_SHORT).show()
            }
        }
        return wv
    }

    fun openNewTab(url: String?) {
        tabSeq++
        val wv = createConfiguredWebView()
        val tab = BrowserTab(tabSeq, "New Tab", wv)
        tabs.add(tab)
        webContainer.addView(
            wv,
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
        )
        selectTab(tabs.lastIndex)
        if (url.isNullOrBlank()) {
            loadStartPage(wv)
        } else {
            navigateToInput(url)
        }
    }

    private fun selectTab(index: Int) {
        if (index !in tabs.indices) return
        activeTabIndex = index
        for (i in tabs.indices) {
            tabs[i].webView.visibility = if (i == index) View.VISIBLE else View.GONE
        }
        val u = tabs[index].webView.url
        urlEt.setText(if (u != null && !u.startsWith("data:")) u else "")
        refreshTabStrip()
    }

    private fun closeTab(index: Int) {
        if (tabs.size <= 1) {
            loadStartPage(currentWebView())
            return
        }
        val removed = tabs.removeAt(index)
        webContainer.removeView(removed.webView)
        removed.webView.destroy()
        selectTab(index.coerceAtMost(tabs.lastIndex))
    }

    private fun refreshTabStrip() {
        tabStrip.removeAllViews()
        for ((i, tab) in tabs.withIndex()) {
            val active = i == activeTabIndex
            val pill = LinearLayout(context).apply {
                orientation = HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setBackgroundColor(if (active) Color.parseColor("#2B2A33") else Color.parseColor("#1B1A22"))
                setPadding(dp(8), dp(4), dp(6), dp(4))
                layoutParams = LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply {
                    marginEnd = dp(4)
                }
            }
            val titleTv = TextView(context).apply {
                text = tab.title.take(16)
                textSize = 11f
                setTextColor(if (active) Color.WHITE else Color.parseColor("#9B9A9F"))
                setOnClickListener { selectTab(i) }
            }
            val closeTv = TextView(context).apply {
                text = " ×"
                textSize = 12f
                setTextColor(Color.parseColor("#F85149"))
                setOnClickListener { closeTab(i) }
            }
            pill.addView(titleTv)
            pill.addView(closeTv)
            tabStrip.addView(pill)
        }
    }

    private fun toggleDesktopMode() {
        desktopMode = !desktopMode
        desktopBtn.setTextColor(if (desktopMode) Color.parseColor("#33CCFF") else Color.parseColor("#9B9A9F"))
        for (t in tabs) {
            t.webView.settings.userAgentString = if (desktopMode) desktopUa else mobileUa
        }
        currentWebView()?.reload()
        Toast.makeText(context, if (desktopMode) "Desktop Firefox UA enabled" else "Mobile UA", Toast.LENGTH_SHORT).show()
    }

    fun navigateToInput(rawInput: String) {
        val q = rawInput.trim()
        if (q.isEmpty()) return
        val target = when {
            q.startsWith("http://") || q.startsWith("https://") -> q
            !q.contains(" ") && q.contains(".") -> "https://$q"
            else -> "https://duckduckgo.com/?q=" + URLEncoder.encode(q, "UTF-8")
        }
        currentWebView()?.loadUrl(target)
    }

    private fun loadStartPage(wv: WebView?) {
        val html = """
            <!DOCTYPE html>
            <html>
            <head>
              <meta name="viewport" content="width=device-width, initial-scale=1.0">
              <style>
                body { background: #1C1B22; color: #FBFBFE; font-family: sans-serif; margin: 0; padding: 28px 18px; text-align: center; }
                .logo { color: #FF7139; font-size: 28px; font-weight: bold; margin-bottom: 6px; }
                .sub { color: #1793D1; font-size: 13px; margin-bottom: 24px; }
                .grid { display: grid; grid-template-columns: repeat(2, 1fr); gap: 12px; max-width: 420px; margin: 0 auto; }
                a { display: block; background: #2B2A33; color: #E6EDF3; text-decoration: none; padding: 14px; border-radius: 10px; border: 1px solid #3A3944; font-size: 14px; }
                a span { display: block; font-size: 11px; color: #8B949E; margin-top: 4px; }
              </style>
            </head>
            <body>
              <div class="logo">Firefox • Arch ARM</div>
              <div class="sub">Mozilla Gecko / Android WebView</div>
              <div class="grid">
                <a href="https://archlinuxarm.org">Arch Linux ARM<span>archlinuxarm.org</span></a>
                <a href="https://wiki.archlinux.org">ArchWiki<span>wiki.archlinux.org</span></a>
                <a href="https://duckduckgo.com">DuckDuckGo<span>Private Search</span></a>
                <a href="https://github.com">GitHub<span>Code & Repositories</span></a>
                <a href="https://www.google.com">Google<span>Search</span></a>
                <a href="https://m.youtube.com">YouTube<span>Video</span></a>
              </div>
            </body>
            </html>
        """.trimIndent()
        wv?.loadDataWithBaseURL("https://archlinuxarm.org/", html, "text/html", "UTF-8", null)
    }
}
