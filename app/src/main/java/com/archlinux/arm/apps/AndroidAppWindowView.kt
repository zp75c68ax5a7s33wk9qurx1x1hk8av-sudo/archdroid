package com.archlinux.arm.apps

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.archlinux.arm.system.AppEntry
import com.archlinux.arm.system.DeviceInfoHelper
import com.archlinux.arm.system.PinnedAppsPrefs
import com.archlinux.arm.ui.DesktopActions
import java.util.Locale

class AndroidAppWindowView(
    context: Context,
    private val app: AppEntry,
    private val actions: DesktopActions
) : FrameLayout(context) {

    private var embeddedWebView: WebView? = null
    private val cardScroll: ScrollView
    private val webWrapper: LinearLayout
    private val pinBtn: TextView

    private fun dp(v: Int): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), resources.displayMetrics).toInt()

    init {
        setBackgroundColor(Color.parseColor("#262A2E"))

        cardScroll = ScrollView(context).apply {
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
        }
        val body = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(16))
        }

        // App Header
        val header = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(12))
        }
        val iconIv = ImageView(context).apply {
            if (app.icon != null) setImageDrawable(app.icon)
            layoutParams = LinearLayout.LayoutParams(dp(52), dp(52)).apply { marginEnd = dp(12) }
        }
        val titleCol = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val version = DeviceInfoHelper.getAppVersionName(context, app.packageName)
        titleCol.addView(TextView(context).apply {
            text = app.label
            textSize = 16.5f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor("#EFF0F1"))
        })
        titleCol.addView(TextView(context).apply {
            text = "${app.packageName}  •  v$version"
            textSize = 11f
            typeface = Typeface.MONOSPACE
            setTextColor(Color.parseColor("#8D99A6"))
        })
        titleCol.addView(TextView(context).apply {
            text = if (app.isSystem) "Android System App" else "Installed Application"
            textSize = 11f
            setTextColor(Color.parseColor("#3DAEE9"))
        })
        header.addView(iconIv)
        header.addView(titleCol)
        body.addView(header)

        body.addView(View(context).apply {
            setBackgroundColor(Color.parseColor("#383D42"))
            layoutParams = LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, dp(1)).apply { bottomMargin = dp(12) }
        })

        fun makeBtn(textLabel: String, bgHex: String, strokeHex: String, onClick: () -> Unit): TextView {
            return TextView(context).apply {
                text = textLabel
                textSize = 12.5f
                setTextColor(Color.parseColor("#EFF0F1"))
                gravity = Gravity.CENTER
                background = GradientDrawable().apply {
                    setColor(Color.parseColor(bgHex))
                    cornerRadius = dp(6).toFloat()
                    setStroke(dp(1), Color.parseColor(strokeHex))
                }
                setPadding(dp(12), dp(11), dp(12), dp(11))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(8) }
                setOnClickListener { onClick() }
            }
        }

        // 1. Freeform Floating Launch
        body.addView(makeBtn("Launch Floating Window (Android Freeform)", "#224E6A", "#3DAEE9") {
            val rect = Rect()
            getGlobalVisibleRect(rect)
            if (rect.width() < 200 || rect.height() < 200) {
                val dm = resources.displayMetrics
                rect.set(dp(30), dp(80), dm.widthPixels - dp(30), dm.heightPixels - dp(120))
            }
            val ok = DeviceInfoHelper.launchAndroidAppFreeform(context, app.packageName, rect)
            if (!ok) {
                Toast.makeText(context, "Cannot launch ${app.label}", Toast.LENGTH_SHORT).show()
            }
        })

        // 2. Fullscreen Launch
        body.addView(makeBtn("Launch Fullscreen", "#31363B", "#4D5359") {
            if (!DeviceInfoHelper.launchAndroidApp(context, app.packageName)) {
                Toast.makeText(context, "Cannot launch ${app.label}", Toast.LENGTH_SHORT).show()
            }
        })

        // 3. Embedded Web Mode (for Discord, YouTube, Telegram, etc.)
        val webUrl = detectWebCompanionUrl(app)
        if (webUrl != null) {
            body.addView(makeBtn("Run Web Version Inside This Window ($webUrl)", "#2C3540", "#3DAEE9") {
                openEmbeddedWeb(webUrl)
            })
        }

        // 4. Quick Action Row (Pin to Desktop, App Info, Dev Options)
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(4); bottomMargin = dp(8) }
        }

        pinBtn = TextView(context).apply {
            text = if (PinnedAppsPrefs.isPinned(context, app.packageName)) "Unpin Desktop" else "Pin to Desktop"
            textSize = 11.5f
            setTextColor(Color.parseColor("#EFF0F1"))
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#31363B"))
                cornerRadius = dp(5).toFloat()
                setStroke(dp(1), Color.parseColor("#4D5359"))
            }
            setPadding(dp(8), dp(9), dp(8), dp(9))
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(6) }
            setOnClickListener {
                val pinned = PinnedAppsPrefs.togglePin(context, app.packageName)
                text = if (pinned) "Unpin Desktop" else "Pin to Desktop"
                actions.refreshDesktopShortcuts()
                Toast.makeText(
                    context,
                    if (pinned) "Pinned ${app.label} to Desktop" else "Removed ${app.label} from Desktop",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }

        val infoBtn = TextView(context).apply {
            text = "App Info"
            textSize = 11.5f
            setTextColor(Color.parseColor("#EFF0F1"))
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#31363B"))
                cornerRadius = dp(5).toFloat()
                setStroke(dp(1), Color.parseColor("#4D5359"))
            }
            setPadding(dp(8), dp(9), dp(8), dp(9))
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            setOnClickListener {
                val i = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${app.packageName}"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(i)
            }
        }
        row.addView(pinBtn)
        row.addView(infoBtn)
        body.addView(row)

        // Note about Android Freeform
        body.addView(TextView(context).apply {
            text = "Tip: Để app Android gốc (PUBG, Discord...) mở dạng cửa sổ nổi thu nhỏ trực tiếp trên màn hình, hãy bật 'Enable freeform windows' trong Developer Options."
            textSize = 11f
            setTextColor(Color.parseColor("#8D99A6"))
            setPadding(0, dp(4), 0, dp(6))
        })

        body.addView(makeBtn("Open Android Developer Options", "#232629", "#3B4045") {
            try {
                context.startActivity(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (_: Throwable) {
                context.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
        })

        cardScroll.addView(body)
        addView(cardScroll)

        // Embedded Web container (hidden until triggered)
        webWrapper = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
        }
        addView(webWrapper)
    }

    fun cleanup() {
        embeddedWebView?.let {
            it.stopLoading()
            it.destroy()
        }
        embeddedWebView = null
    }

    private fun detectWebCompanionUrl(app: AppEntry): String? {
        val pkg = app.packageName.lowercase(Locale.US)
        val lbl = app.label.lowercase(Locale.US)
        return when {
            pkg.contains("discord") || lbl.contains("discord") -> "https://discord.com/app"
            pkg.contains("youtube") || lbl.contains("youtube") -> "https://m.youtube.com"
            pkg.contains("telegram") || lbl.contains("telegram") -> "https://web.telegram.org"
            pkg.contains("spotify") || lbl.contains("spotify") -> "https://open.spotify.com"
            pkg.contains("reddit") || lbl.contains("reddit") -> "https://www.reddit.com"
            pkg.contains("github") || lbl.contains("github") -> "https://github.com"
            pkg.contains("tiktok") || lbl.contains("tiktok") -> "https://www.tiktok.com"
            pkg.contains("facebook") || lbl.contains("facebook") -> "https://m.facebook.com"
            pkg.contains("instagram") || lbl.contains("instagram") -> "https://www.instagram.com"
            pkg.contains("twitter") || pkg.contains("x.android") -> "https://x.com"
            else -> null
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun openEmbeddedWeb(url: String) {
        cardScroll.visibility = View.GONE
        webWrapper.visibility = View.VISIBLE
        webWrapper.removeAllViews()

        val bar = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(Color.parseColor("#232629"))
            setPadding(dp(8), dp(5), dp(8), dp(5))
        }
        val backCardBtn = TextView(context).apply {
            text = "← Options"
            textSize = 11.5f
            setTextColor(Color.parseColor("#3DAEE9"))
            setPadding(dp(6), dp(4), dp(10), dp(4))
            setOnClickListener {
                webWrapper.visibility = View.GONE
                cardScroll.visibility = View.VISIBLE
            }
        }
        val titleTv = TextView(context).apply {
            text = "${app.label} (Web Floating)"
            textSize = 11.5f
            setTextColor(Color.parseColor("#EFF0F1"))
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val reloadBtn = TextView(context).apply {
            text = "↻"
            textSize = 14f
            setTextColor(Color.parseColor("#EFF0F1"))
            setPadding(dp(8), dp(4), dp(6), dp(4))
            setOnClickListener { embeddedWebView?.reload() }
        }
        bar.addView(backCardBtn)
        bar.addView(titleTv)
        bar.addView(reloadBtn)

        val pb = ProgressBar(context, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(3))
        }

        val wv = WebView(context).apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
            settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                databaseEnabled = true
                useWideViewPort = true
                loadWithOverviewMode = true
                userAgentString = "Mozilla/5.0 (X11; Linux x86_64; rv:128.0) Gecko/20100101 Firefox/128.0"
            }
            webViewClient = WebViewClient()
            webChromeClient = object : WebChromeClient() {
                override fun onProgressChanged(view: WebView?, newProgress: Int) {
                    pb.progress = newProgress
                    pb.visibility = if (newProgress in 1..99) View.VISIBLE else View.GONE
                }
            }
        }
        embeddedWebView = wv

        webWrapper.addView(bar)
        webWrapper.addView(pb)
        webWrapper.addView(wv)
        wv.loadUrl(url)
    }
}
