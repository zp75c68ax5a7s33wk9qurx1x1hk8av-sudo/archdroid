package com.archlinux.arm

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.TextWatcher
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.GridLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import com.archlinux.arm.apps.AppsDrawerView
import com.archlinux.arm.apps.FirefoxAppView
import com.archlinux.arm.apps.HtopAppView
import com.archlinux.arm.apps.MousepadAppView
import com.archlinux.arm.apps.SettingsAppView
import com.archlinux.arm.apps.TerminalAppView
import com.archlinux.arm.apps.ThunarAppView
import com.archlinux.arm.apps.WifiManagerAppView
import com.archlinux.arm.system.AppEntry
import com.archlinux.arm.system.ArchThemePrefs
import com.archlinux.arm.system.ArchWallpaperView
import com.archlinux.arm.system.DesktopTheme
import com.archlinux.arm.system.DeviceInfoHelper
import com.archlinux.arm.system.PermissionHelper
import com.archlinux.arm.system.WallpaperPreset
import com.archlinux.arm.ui.DesktopActions
import com.archlinux.arm.ui.DesktopWindow
import com.archlinux.arm.ui.DesktopWindowManager
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : AppCompatActivity(), DesktopActions {

    private val handler = Handler(Looper.getMainLooper())
    private lateinit var rootFrame: FrameLayout
    private lateinit var wallpaperView: ArchWallpaperView
    private lateinit var desktopLayer: FrameLayout
    private lateinit var topPanel: LinearLayout
    private lateinit var workspaceBar: LinearLayout
    private lateinit var taskbarContainer: LinearLayout
    private lateinit var trayWifiTv: TextView
    private lateinit var trayBatTv: TextView
    private lateinit var trayClockTv: TextView
    private lateinit var hyprDock: LinearLayout
    private lateinit var whiskerOverlay: FrameLayout
    private lateinit var whiskerAppList: LinearLayout
    private lateinit var desktopWm: DesktopWindowManager

    private var cachedAndroidApps: List<AppEntry> = emptyList()
    private var whiskerQuery: String = ""

    private val trayTick = object : Runnable {
        override fun run() {
            updateSystemTray()
            handler.postDelayed(this, 5000L)
        }
    }

    private fun dp(v: Int): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), resources.displayMetrics).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        rootFrame = FrameLayout(this)
        wallpaperView = ArchWallpaperView(this)
        rootFrame.addView(
            wallpaperView,
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
        )

        val mainColumn = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        }

        topPanel = buildTopPanel()
        mainColumn.addView(topPanel)

        desktopLayer = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        desktopLayer.addView(buildDesktopIconsGrid())
        mainColumn.addView(desktopLayer)

        hyprDock = buildHyprDock()
        mainColumn.addView(hyprDock)

        rootFrame.addView(mainColumn)

        whiskerOverlay = buildWhiskerMenu()
        whiskerOverlay.visibility = View.GONE
        rootFrame.addView(whiskerOverlay)

        setContentView(rootFrame)

        desktopWm = DesktopWindowManager(this, desktopLayer) {
            refreshPanelState()
        }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (whiskerOverlay.visibility == View.VISIBLE) {
                    whiskerOverlay.visibility = View.GONE
                    return
                }
                val active = desktopWm.windows.firstOrNull { it.id == desktopWm.activeWindowId }
                if (active != null && !active.isMinimized) {
                    desktopWm.minimizeWindow(active)
                }
                // Intentionally consume Back on Home launcher so desktop stays active
            }
        })

        applyDesktopTheme(ArchThemePrefs.getTheme(this))
        applyWallpaper(ArchThemePrefs.getWallpaper(this))
        refreshPanelState()
        loadAppsAsync()

        val prefs = getSharedPreferences("arch_boot_prefs", Context.MODE_PRIVATE)
        if (!prefs.getBoolean("asked_perms_once", false)) {
            prefs.edit().putBoolean("asked_perms_once", true).apply()
            PermissionHelper.requestAllRuntimePermissions(this)
        }

        handler.post(trayTick)
    }

    override fun onResume() {
        super.onResume()
        updateSystemTray()
        loadAppsAsync()
        // Refresh open Thunar or Settings views after returning from Android system permission screens
        for (w in desktopWm.windows) {
            val child = w.contentContainer.getChildAt(0)
            if (child is ThunarAppView) child.refresh()
            if (child is SettingsAppView) child.render()
        }
    }

    override fun onDestroy() {
        handler.removeCallbacks(trayTick)
        for (w in desktopWm.windows.toList()) {
            try {
                w.onCloseCleanup?.invoke()
            } catch (_: Throwable) {
            }
        }
        super.onDestroy()
    }

    private fun loadAppsAsync() {
        Thread {
            val apps = DeviceInfoHelper.getInstalledApps(this)
            handler.post {
                cachedAndroidApps = apps
                renderWhiskerApps()
            }
        }.start()
    }

    private fun buildTopPanel(): LinearLayout {
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8), dp(4), dp(8), dp(4))
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(42))
        }

        // Arch Whisker Menu button
        val menuBtn = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(6), dp(4), dp(8), dp(4))
            setOnClickListener { toggleWhiskerMenu() }
        }
        val logoIv = ImageView(this).apply {
            setImageResource(R.drawable.ic_arch_logo)
            layoutParams = LinearLayout.LayoutParams(dp(20), dp(20)).apply { marginEnd = dp(5) }
        }
        val logoTv = TextView(this).apply {
            text = "Arch"
            textSize = 12.5f
            typeface = Typeface.MONOSPACE
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(Color.parseColor("#33CCFF"))
        }
        menuBtn.addView(logoIv)
        menuBtn.addView(logoTv)
        bar.addView(menuBtn)

        // Workspaces 1..4
        workspaceBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(4), 0, dp(4), 0)
        }
        bar.addView(workspaceBar)

        // Open Windows Taskbar
        val taskScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        taskbarContainer = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        taskScroll.addView(taskbarContainer)
        bar.addView(taskScroll)

        // System Tray
        trayWifiTv = TextView(this).apply {
            text = "WiFi"
            textSize = 11f
            typeface = Typeface.MONOSPACE
            setTextColor(Color.parseColor("#33CCFF"))
            setPadding(dp(6), dp(4), dp(6), dp(4))
            setOnClickListener { openWifiManager() }
        }
        trayBatTv = TextView(this).apply {
            text = "100%"
            textSize = 11f
            typeface = Typeface.MONOSPACE
            setTextColor(Color.parseColor("#3FB950"))
            setPadding(dp(5), dp(4), dp(5), dp(4))
            setOnClickListener { openHtop() }
        }
        trayClockTv = TextView(this).apply {
            text = "00:00"
            textSize = 11.5f
            typeface = Typeface.MONOSPACE
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(Color.parseColor("#E6EDF3"))
            setPadding(dp(5), dp(4), dp(4), dp(4))
            setOnClickListener { openSettings() }
        }

        bar.addView(trayWifiTv)
        bar.addView(trayBatTv)
        bar.addView(trayClockTv)
        return bar
    }

    private fun buildDesktopIconsGrid(): View {
        val scroll = ScrollView(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        }
        val grid = GridLayout(this).apply {
            columnCount = 4
            setPadding(dp(12), dp(14), dp(12), dp(16))
        }

        val items = listOf(
            Triple("Terminal", R.drawable.ic_terminal) { openTerminal(null) },
            Triple("Thunar", R.drawable.ic_thunar) { openThunar(null) },
            Triple("Firefox", R.drawable.ic_firefox) { openFirefox(null) },
            Triple("htop", R.drawable.ic_htop) { openHtop() },
            Triple("Wi-Fi", R.drawable.ic_wifi) { openWifiManager() },
            Triple("Apps", R.drawable.ic_apps) { openAppsDrawer() },
            Triple("Mousepad", R.drawable.ic_editor) { openMousepad(null) },
            Triple("Settings", R.drawable.ic_settings) { openSettings() },
            Triple("Home App", R.drawable.ic_home_exit) {
                PermissionHelper.openAndroidSystemHomePickerOrSettings(this)
            }
        )

        for ((label, icon, action) in items) {
            val cell = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                setPadding(dp(8), dp(10), dp(8), dp(12))
                layoutParams = GridLayout.LayoutParams().apply {
                    width = 0
                    columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
                }
                setOnClickListener { action() }
            }
            val iv = ImageView(this).apply {
                setImageResource(icon)
                layoutParams = LinearLayout.LayoutParams(dp(44), dp(44)).apply { bottomMargin = dp(6) }
            }
            val tv = TextView(this).apply {
                text = label
                textSize = 11.5f
                setTextColor(Color.parseColor("#E6EDF3"))
                setShadowLayer(4f, 0f, 1f, Color.BLACK)
                gravity = Gravity.CENTER
            }
            cell.addView(iv)
            cell.addView(tv)
            grid.addView(cell)
        }

        scroll.addView(grid)
        return scroll
    }

    private fun buildHyprDock(): LinearLayout {
        val dock = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(dp(10), dp(6), dp(10), dp(6))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                bottomMargin = dp(8)
                topMargin = dp(4)
            }
        }
        val dockApps = listOf(
            R.drawable.ic_terminal to { openTerminal(null) },
            R.drawable.ic_thunar to { openThunar(null) },
            R.drawable.ic_firefox to { openFirefox(null) },
            R.drawable.ic_htop to { openHtop() },
            R.drawable.ic_wifi to { openWifiManager() },
            R.drawable.ic_apps to { openAppsDrawer() },
            R.drawable.ic_settings to { openSettings() }
        )
        for ((iconRes, action) in dockApps) {
            val iv = ImageView(this).apply {
                setImageResource(iconRes)
                setPadding(dp(7), dp(5), dp(7), dp(5))
                layoutParams = LinearLayout.LayoutParams(dp(42), dp(42)).apply {
                    marginStart = dp(2)
                    marginEnd = dp(2)
                }
                setOnClickListener { action() }
            }
            dock.addView(iv)
        }
        return dock
    }

    private fun buildWhiskerMenu(): FrameLayout {
        val backdrop = FrameLayout(this).apply {
            setBackgroundColor(Color.parseColor("#88000000"))
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
            setOnClickListener { visibility = View.GONE }
        }

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#141B22"))
                cornerRadius = dp(10).toFloat()
                setStroke(dp(1), Color.parseColor("#1793D1"))
            }
            setPadding(dp(10), dp(10), dp(10), dp(10))
            layoutParams = FrameLayout.LayoutParams(
                (resources.displayMetrics.widthPixels * 0.92f).toInt(),
                (resources.displayMetrics.heightPixels * 0.68f).toInt(),
                Gravity.TOP or Gravity.CENTER_HORIZONTAL
            ).apply { topMargin = dp(52) }
            setOnClickListener { /* absorb clicks */ }
        }

        // Header
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(4), 0, dp(4), dp(8))
        }
        header.addView(ImageView(this).apply {
            setImageResource(R.drawable.ic_arch_logo)
            layoutParams = LinearLayout.LayoutParams(dp(24), dp(24)).apply { marginEnd = dp(8) }
        })
        header.addView(TextView(this).apply {
            text = "Arch Linux ARM • Whisker Menu"
            textSize = 14f
            typeface = Typeface.MONOSPACE
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(Color.parseColor("#33CCFF"))
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })
        header.addView(TextView(this).apply {
            text = "✕"
            textSize = 16f
            setTextColor(Color.parseColor("#F85149"))
            setPadding(dp(8), dp(4), dp(8), dp(4))
            setOnClickListener { backdrop.visibility = View.GONE }
        })
        card.addView(header)

        // Search bar
        val searchEt = EditText(this).apply {
            hint = "Search Arch or Android apps..."
            textSize = 13f
            setTextColor(Color.parseColor("#E6EDF3"))
            setHintTextColor(Color.parseColor("#6E7681"))
            setBackgroundColor(Color.parseColor("#0D1218"))
            setPadding(dp(10), dp(8), dp(10), dp(8))
            isSingleLine = true
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    whiskerQuery = s?.toString()?.trim().orEmpty()
                    renderWhiskerApps()
                }
                override fun afterTextChanged(s: Editable?) {}
            })
        }
        card.addView(searchEt)

        // Two-column body: Left = Built-in Arch tools, Right = Real Android apps
        val cols = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f).apply {
                topMargin = dp(8)
            }
        }

        val leftScroll = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 0.44f)
        }
        val leftCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

        val archMenuItems = listOf(
            Triple("Terminal", R.drawable.ic_terminal) { openTerminal(null) },
            Triple("Thunar Files", R.drawable.ic_thunar) { openThunar(null) },
            Triple("Firefox", R.drawable.ic_firefox) { openFirefox(null) },
            Triple("htop Monitor", R.drawable.ic_htop) { openHtop() },
            Triple("Wi-Fi Pairing", R.drawable.ic_wifi) { openWifiManager() },
            Triple("Mousepad", R.drawable.ic_editor) { openMousepad(null) },
            Triple("All Apps", R.drawable.ic_apps) { openAppsDrawer() },
            Triple("Arch Settings", R.drawable.ic_settings) { openSettings() },
            Triple("Switch Theme", R.drawable.ic_arch_logo) {
                val next = if (ArchThemePrefs.getTheme(this) == DesktopTheme.XFCE4) DesktopTheme.HYPRLAND else DesktopTheme.XFCE4
                applyDesktopTheme(next)
            },
            Triple("Home Settings", R.drawable.ic_home_exit) {
                PermissionHelper.openAndroidSystemHomePickerOrSettings(this)
            }
        )

        for ((title, iconRes, act) in archMenuItems) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(6), dp(8), dp(6), dp(8))
                setBackgroundColor(Color.parseColor("#1A232D"))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(4) }
                setOnClickListener {
                    backdrop.visibility = View.GONE
                    act()
                }
            }
            row.addView(ImageView(this).apply {
                setImageResource(iconRes)
                layoutParams = LinearLayout.LayoutParams(dp(20), dp(20)).apply { marginEnd = dp(8) }
            })
            row.addView(TextView(this).apply {
                text = title
                textSize = 12f
                setTextColor(Color.parseColor("#E6EDF3"))
            })
            leftCol.addView(row)
        }
        leftScroll.addView(leftCol)

        val rightScroll = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 0.56f).apply {
                marginStart = dp(8)
            }
        }
        whiskerAppList = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        rightScroll.addView(whiskerAppList)

        cols.addView(leftScroll)
        cols.addView(rightScroll)
        card.addView(cols)

        backdrop.addView(card)
        return backdrop
    }

    private fun renderWhiskerApps() {
        whiskerAppList.removeAllViews()
        val list = cachedAndroidApps.filter {
            whiskerQuery.isEmpty() ||
                it.label.contains(whiskerQuery, ignoreCase = true) ||
                it.packageName.contains(whiskerQuery, ignoreCase = true)
        }
        for (app in list.take(80)) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(6), dp(6), dp(6), dp(6))
                setBackgroundColor(Color.parseColor("#161D24"))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(3) }
                setOnClickListener {
                    whiskerOverlay.visibility = View.GONE
                    DeviceInfoHelper.launchAndroidApp(this@MainActivity, app.packageName)
                }
            }
            if (app.icon != null) {
                row.addView(ImageView(this).apply {
                    setImageDrawable(app.icon)
                    layoutParams = LinearLayout.LayoutParams(dp(22), dp(22)).apply { marginEnd = dp(8) }
                })
            }
            row.addView(TextView(this).apply {
                text = app.label
                textSize = 12f
                setTextColor(Color.parseColor("#E6EDF3"))
                maxLines = 1
            })
            whiskerAppList.addView(row)
        }
    }

    private fun toggleWhiskerMenu() {
        whiskerOverlay.visibility = if (whiskerOverlay.visibility == View.VISIBLE) View.GONE else View.VISIBLE
        if (whiskerOverlay.visibility == View.VISIBLE) {
            whiskerOverlay.bringToFront()
        }
    }

    private fun refreshPanelState() {
        // Workspaces 1..4
        workspaceBar.removeAllViews()
        for (i in 0 until 4) {
            val active = i == desktopWm.activeWorkspace
            val hasWins = desktopWm.windows.any { it.workspaceIndex == i }
            val pill = TextView(this).apply {
                text = "${i + 1}"
                textSize = 11f
                typeface = Typeface.MONOSPACE
                setTextColor(
                    when {
                        active -> Color.WHITE
                        hasWins -> Color.parseColor("#33CCFF")
                        else -> Color.parseColor("#8B949E")
                    }
                )
                background = GradientDrawable().apply {
                    setColor(Color.parseColor(if (active) "#1793D1" else "#1E2833"))
                    cornerRadius = dp(4).toFloat()
                }
                gravity = Gravity.CENTER
                setPadding(dp(7), dp(3), dp(7), dp(3))
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    marginEnd = dp(3)
                }
                setOnClickListener { desktopWm.setWorkspace(i) }
            }
            workspaceBar.addView(pill)
        }

        // Open windows on current workspace
        taskbarContainer.removeAllViews()
        val wsWindows = desktopWm.windows.filter { it.workspaceIndex == desktopWm.activeWorkspace }
        for (w in wsWindows) {
            val isActive = w.id == desktopWm.activeWindowId && !w.isMinimized
            val btn = TextView(this).apply {
                text = w.title.take(12)
                textSize = 11f
                typeface = Typeface.MONOSPACE
                setTextColor(if (isActive) Color.WHITE else Color.parseColor("#C9D1D9"))
                background = GradientDrawable().apply {
                    setColor(Color.parseColor(if (isActive) "#1B4965" else "#1C252E"))
                    cornerRadius = dp(4).toFloat()
                    if (isActive) setStroke(dp(1), Color.parseColor("#33CCFF"))
                }
                setPadding(dp(8), dp(4), dp(8), dp(4))
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    marginEnd = dp(4)
                }
                setOnClickListener {
                    if (isActive) desktopWm.minimizeWindow(w)
                    else desktopWm.focusWindow(w)
                }
            }
            taskbarContainer.addView(btn)
        }
    }

    private fun updateSystemTray() {
        val ssid = DeviceInfoHelper.getWifiSsid(this)
        trayWifiTv.text = if (ssid == "Offline") "NoNet" else ssid.take(8)
        val bat = DeviceInfoHelper.getBatteryStats(this)
        trayBatTv.text = "${if (bat.isCharging) "⚡" else ""}${bat.level}%"
        trayClockTv.text = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
    }

    override fun applyDesktopTheme(theme: DesktopTheme) {
        ArchThemePrefs.setTheme(this, theme)
        val lp = topPanel.layoutParams as LinearLayout.LayoutParams
        if (theme == DesktopTheme.HYPRLAND) {
            lp.setMargins(dp(8), dp(6), dp(8), dp(4))
            topPanel.background = GradientDrawable().apply {
                setColor(Color.parseColor("#DD121922"))
                cornerRadius = dp(16).toFloat()
                setStroke(dp(1), Color.parseColor("#33CCFF"))
            }
            hyprDock.visibility = View.VISIBLE
            hyprDock.background = GradientDrawable().apply {
                setColor(Color.parseColor("#DD121922"))
                cornerRadius = dp(18).toFloat()
                setStroke(dp(1), Color.parseColor("#1793D1"))
            }
        } else {
            lp.setMargins(0, 0, 0, 0)
            topPanel.setBackgroundColor(Color.parseColor("#161D24"))
            hyprDock.visibility = View.GONE
        }
        topPanel.layoutParams = lp
        if (::desktopWm.isInitialized) {
            desktopWm.applyThemeToAll()
        }
    }

    override fun applyWallpaper(preset: WallpaperPreset) {
        ArchThemePrefs.setWallpaper(this, preset)
        wallpaperView.preset = preset
    }

    override fun openTerminal(initialDir: String?) {
        val view = TerminalAppView(this, this, initialDir)
        desktopWm.openWindow(
            idPrefix = "term",
            title = "Terminal (zsh)",
            iconRes = R.drawable.ic_terminal,
            contentView = view,
            onCloseCleanup = { view.cleanup() }
        )
    }

    override fun openThunar(initialPath: String?) {
        val existing = desktopWm.findWindowByIdPrefix("thunar")
        if (existing != null && initialPath == null) {
            desktopWm.focusWindow(existing)
            return
        }
        if (existing != null && initialPath != null) {
            val tv = existing.contentContainer.getChildAt(0) as? ThunarAppView
            tv?.navigateTo(File(initialPath))
            desktopWm.focusWindow(existing)
            return
        }
        val view = ThunarAppView(this, this, initialPath)
        desktopWm.openWindow(
            idPrefix = "thunar",
            title = "Thunar File Manager",
            iconRes = R.drawable.ic_thunar,
            contentView = view
        )
    }

    override fun openFirefox(initialUrl: String?) {
        val existing = desktopWm.findWindowByIdPrefix("firefox")
        if (existing != null) {
            val fv = existing.contentContainer.getChildAt(0) as? FirefoxAppView
            if (!initialUrl.isNullOrBlank()) fv?.openNewTab(initialUrl)
            desktopWm.focusWindow(existing)
            return
        }
        val view = FirefoxAppView(this, initialUrl)
        desktopWm.openWindow(
            idPrefix = "firefox",
            title = "Mozilla Firefox",
            iconRes = R.drawable.ic_firefox,
            contentView = view,
            startMaximized = true,
            onCloseCleanup = { view.cleanup() }
        )
    }

    override fun openHtop() {
        val existing = desktopWm.findWindowByIdPrefix("htop")
        if (existing != null) {
            desktopWm.focusWindow(existing)
            return
        }
        lateinit var winRef: DesktopWindow
        val view = HtopAppView(this) {
            desktopWm.closeWindow(winRef)
        }
        winRef = desktopWm.openWindow(
            idPrefix = "htop",
            title = "htop — System Monitor",
            iconRes = R.drawable.ic_htop,
            contentView = view,
            onCloseCleanup = { view.cleanup() }
        )
    }

    override fun openWifiManager() {
        val existing = desktopWm.findWindowByIdPrefix("wifi")
        if (existing != null) {
            desktopWm.focusWindow(existing)
            return
        }
        val view = WifiManagerAppView(this) {
            PermissionHelper.requestAllRuntimePermissions(this)
        }
        desktopWm.openWindow(
            idPrefix = "wifi",
            title = "NetworkManager — Wi-Fi",
            iconRes = R.drawable.ic_wifi,
            contentView = view,
            onCloseCleanup = { view.cleanup() }
        )
    }

    override fun openAppsDrawer() {
        val existing = desktopWm.findWindowByIdPrefix("apps")
        if (existing != null) {
            desktopWm.focusWindow(existing)
            return
        }
        val view = AppsDrawerView(this)
        desktopWm.openWindow(
            idPrefix = "apps",
            title = "Android Applications",
            iconRes = R.drawable.ic_apps,
            contentView = view
        )
    }

    override fun openSettings() {
        val existing = desktopWm.findWindowByIdPrefix("settings")
        if (existing != null) {
            (existing.contentContainer.getChildAt(0) as? SettingsAppView)?.render()
            desktopWm.focusWindow(existing)
            return
        }
        val view = SettingsAppView(this, this, this)
        desktopWm.openWindow(
            idPrefix = "settings",
            title = "Arch ARM Settings & Permissions",
            iconRes = R.drawable.ic_settings,
            contentView = view
        )
    }

    override fun openMousepad(filePath: String?) {
        val view = MousepadAppView(this, filePath)
        val name = filePath?.substringAfterLast('/') ?: "arch_notes.txt"
        desktopWm.openWindow(
            idPrefix = "mousepad",
            title = "Mousepad — $name",
            iconRes = R.drawable.ic_editor,
            contentView = view
        )
    }
}
