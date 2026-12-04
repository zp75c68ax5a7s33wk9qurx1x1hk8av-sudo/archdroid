package com.archlinux.arm

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.TextUtils
import android.text.TextWatcher
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.animation.AccelerateInterpolator
import android.view.animation.DecelerateInterpolator
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.GridLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import com.archlinux.arm.apps.AndroidAppWindowView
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
import com.archlinux.arm.system.PinnedAppsPrefs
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
    private lateinit var mainColumn: LinearLayout
    private lateinit var wallpaperView: ArchWallpaperView
    private lateinit var desktopLayer: FrameLayout
    private lateinit var desktopIconsGrid: View
    private lateinit var desktopIconsCol: GridLayout
    private lateinit var panelBar: LinearLayout
    private lateinit var panelDivider: View
    private lateinit var pinnedQuickBar: LinearLayout
    private lateinit var workspaceBar: LinearLayout
    private lateinit var taskbarContainer: LinearLayout
    private lateinit var trayWifiTv: TextView
    private lateinit var trayBatTv: TextView
    private lateinit var trayClockTv: TextView
    private lateinit var hyprDock: LinearLayout

    // KDE Plasma Kickoff Menu
    private lateinit var kickoffOverlay: FrameLayout
    private lateinit var kickoffCard: LinearLayout
    private lateinit var kickoffCategoryList: LinearLayout
    private lateinit var kickoffRightGrid: GridLayout
    private lateinit var kickoffTabApps: TextView
    private lateinit var kickoffTabPlaces: TextView

    private lateinit var desktopWm: DesktopWindowManager

    private var cachedAndroidApps: List<AppEntry> = emptyList()
    private var kickoffQuery: String = ""
    private var kickoffCategory: String = "Favorites"
    private var kickoffModePlaces: Boolean = false

    private val trayTick = object : Runnable {
        override fun run() {
            updateSystemTray()
            handler.postDelayed(this, 5000L)
        }
    }

    private val wallpaperPickerLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) {
                if (ArchThemePrefs.saveCustomWallpaperFromUri(this, uri)) {
                    applyWallpaper(WallpaperPreset.CUSTOM_IMAGE)
                    for (w in desktopWm.windows) {
                        val child = w.contentContainer.getChildAt(0)
                        if (child is SettingsAppView) child.render()
                    }
                    Toast.makeText(this, "Wallpaper updated!", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(this, "Could not load selected image", Toast.LENGTH_SHORT).show()
                }
            }
        }

    private fun animateTap(v: View) {
        v.animate().scaleX(0.90f).scaleY(0.90f).setDuration(75L).withEndAction {
            v.animate().scaleX(1f).scaleY(1f).setDuration(110L).setInterpolator(DecelerateInterpolator()).start()
        }.start()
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

        mainColumn = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        }

        panelBar = buildPanelBar()
        panelDivider = View(this).apply {
            setBackgroundColor(Color.parseColor("#3B4045"))
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(1))
        }

        desktopLayer = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        desktopIconsGrid = buildDesktopIconsGrid()
        desktopLayer.addView(desktopIconsGrid)

        hyprDock = buildHyprDock()

        rootFrame.addView(mainColumn)

        kickoffOverlay = buildKickoffMenu()
        kickoffOverlay.visibility = View.GONE
        rootFrame.addView(kickoffOverlay)

        setContentView(rootFrame)

        desktopWm = DesktopWindowManager(this, desktopLayer) {
            refreshPanelState()
        }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (kickoffOverlay.visibility == View.VISIBLE) {
                    hideKickoffMenu()
                    return
                }
                val active = desktopWm.windows.firstOrNull { it.id == desktopWm.activeWindowId }
                if (active != null && !active.isMinimized) {
                    desktopWm.minimizeWindow(active)
                }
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

        // Open System Settings (About this System) once on first start to showcase KDE Plasma Arch ARM look
        if (!prefs.getBoolean("shown_about_once", false)) {
            prefs.edit().putBoolean("shown_about_once", true).apply()
            desktopLayer.post { openSettings() }
        }

        handler.post(trayTick)
    }

    override fun onResume() {
        super.onResume()
        updateSystemTray()
        loadAppsAsync()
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
                renderDesktopShortcuts()
                renderKickoffRight()
            }
        }.start()
    }

    private fun buildPanelBar(): LinearLayout {
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(6), dp(2), dp(8), dp(2))
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(46))
        }

        // Start / Kickoff Button (Arch Logo)
        val startBtn = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(dp(6), dp(4), dp(8), dp(4))
            setOnClickListener { toggleKickoffMenu() }
        }
        startBtn.addView(ImageView(this).apply {
            setImageResource(R.drawable.ic_arch_logo)
            layoutParams = LinearLayout.LayoutParams(dp(24), dp(24))
        })
        bar.addView(startBtn)

        // Pinned KDE Panel Quick-Launch Icons (Settings, Discover/Apps, Thunar/Dolphin, Firefox, Terminal)
        pinnedQuickBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val pinned = listOf(
            R.drawable.ic_settings to { openSettings() },
            R.drawable.ic_apps to { openAppsDrawer() },
            R.drawable.ic_thunar to { openThunar(null) },
            R.drawable.ic_firefox to { openFirefox(null) },
            R.drawable.ic_terminal to { openTerminal(null) }
        )
        for ((iconRes, action) in pinned) {
            pinnedQuickBar.addView(ImageView(this).apply {
                setImageResource(iconRes)
                setPadding(dp(5), dp(6), dp(5), dp(6))
                layoutParams = LinearLayout.LayoutParams(dp(34), dp(34))
                setOnClickListener {
                    animateTap(this)
                    action()
                }
            })
        }
        bar.addView(pinnedQuickBar)

        // Workspaces 1..4 (compact)
        workspaceBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(4), 0, dp(4), 0)
        }
        bar.addView(workspaceBar)

        // Open Windows Taskbar
        val taskScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f)
        }
        taskbarContainer = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        taskScroll.addView(taskbarContainer)
        bar.addView(taskScroll)

        // System Tray (Wi-Fi, Volume/Settings, Battery, Chevron, Two-line Clock/Date)
        trayWifiTv = TextView(this).apply {
            text = "WiFi"
            textSize = 10.5f
            setTextColor(Color.parseColor("#3DAEE9"))
            setPadding(dp(5), dp(4), dp(5), dp(4))
            setOnClickListener { openWifiManager() }
        }
        val trayAudioTv = TextView(this).apply {
            text = "🔊"
            textSize = 12f
            setTextColor(Color.parseColor("#EFF0F1"))
            setPadding(dp(4), dp(4), dp(4), dp(4))
            setOnClickListener { openSettings() }
        }
        trayBatTv = TextView(this).apply {
            text = "100%"
            textSize = 10.5f
            setTextColor(Color.parseColor("#3FB950"))
            setPadding(dp(4), dp(4), dp(4), dp(4))
            setOnClickListener { openHtop() }
        }
        val trayChevronTv = TextView(this).apply {
            text = "⌃"
            textSize = 13f
            setTextColor(Color.parseColor("#BDC3C7"))
            setPadding(dp(3), dp(4), dp(5), dp(4))
            setOnClickListener { openHtop() }
        }
        trayClockTv = TextView(this).apply {
            text = "12:00 PM\n12/05/26"
            textSize = 10.5f
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
            setTextColor(Color.parseColor("#EFF0F1"))
            setPadding(dp(4), dp(2), dp(2), dp(2))
            setOnClickListener { openSettings() }
        }

        bar.addView(trayWifiTv)
        bar.addView(trayAudioTv)
        bar.addView(trayBatTv)
        bar.addView(trayChevronTv)
        bar.addView(trayClockTv)
        return bar
    }

    private fun buildDesktopIconsGrid(): View {
        val scroll = ScrollView(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.MATCH_PARENT,
                Gravity.TOP or Gravity.START
            )
        }
        desktopIconsCol = GridLayout(this).apply {
            columnCount = 2
            setPadding(dp(10), dp(12), dp(10), dp(12))
        }
        scroll.addView(desktopIconsCol)
        renderDesktopShortcuts()
        return scroll
    }

    private fun renderDesktopShortcuts() {
        if (!::desktopIconsCol.isInitialized) return
        desktopIconsCol.removeAllViews()

        val items = listOf(
            Triple("Terminal", R.drawable.ic_terminal) { openTerminal(null) },
            Triple("Thunar", R.drawable.ic_thunar) { openThunar(null) },
            Triple("Firefox", R.drawable.ic_firefox) { openFirefox(null) },
            Triple("htop", R.drawable.ic_htop) { openHtop() },
            Triple("Wi-Fi", R.drawable.ic_wifi) { openWifiManager() },
            Triple("Discover", R.drawable.ic_apps) { openAppsDrawer() },
            Triple("Settings", R.drawable.ic_settings) { openSettings() }
        )

        for ((label, icon, action) in items) {
            addDesktopShortcutTile(label, icon, null) { action() }
        }

        // Also show pinned Android apps (or auto-surface Discord / PUBG if installed!)
        val pinnedPkgs = PinnedAppsPrefs.getPinnedPackages(this)
        val matchedDesktopApps = cachedAndroidApps.filter { app ->
            val pkg = app.packageName.lowercase(Locale.US)
            val lbl = app.label.lowercase(Locale.US)
            pkg in pinnedPkgs ||
                pkg.contains("discord") ||
                pkg.contains("pubg") ||
                pkg.contains("tencent.ig") ||
                lbl == "discord" ||
                lbl.contains("pubg")
        }
        for (app in matchedDesktopApps.distinctBy { it.packageName }.take(8)) {
            addDesktopShortcutTile(app.label, R.drawable.ic_apps, app.icon) {
                openAndroidAppWindow(app)
            }
        }
    }

    private fun addDesktopShortcutTile(
        label: String,
        iconRes: Int,
        drawableIcon: android.graphics.drawable.Drawable?,
        onClick: () -> Unit
    ) {
        val cell = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(7), dp(6), dp(7), dp(8))
            layoutParams = GridLayout.LayoutParams()
            setOnClickListener {
                animateTap(this)
                onClick()
            }
        }
        val iv = ImageView(this).apply {
            if (drawableIcon != null) setImageDrawable(drawableIcon)
            else setImageResource(iconRes)
            layoutParams = LinearLayout.LayoutParams(dp(40), dp(40)).apply { bottomMargin = dp(4) }
        }
        val tv = TextView(this).apply {
            text = label.take(11)
            textSize = 10.5f
            setTextColor(Color.parseColor("#EFF0F1"))
            setShadowLayer(5f, 0f, 1f, Color.BLACK)
            gravity = Gravity.CENTER
            maxLines = 1
        }
        cell.addView(iv)
        cell.addView(tv)
        desktopIconsCol.addView(cell)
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

    private fun buildKickoffMenu(): FrameLayout {
        val backdrop = FrameLayout(this).apply {
            setBackgroundColor(Color.parseColor("#55000000"))
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
            setOnClickListener { hideKickoffMenu() }
        }

        kickoffCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#2A2E32"))
                cornerRadius = dp(6).toFloat()
                setStroke(dp(1), Color.parseColor("#4D5359"))
            }
            elevation = dp(14).toFloat()
            layoutParams = FrameLayout.LayoutParams(
                (resources.displayMetrics.widthPixels * 0.94f).toInt(),
                (resources.displayMetrics.heightPixels * 0.64f).toInt(),
                Gravity.BOTTOM or Gravity.START
            ).apply {
                leftMargin = dp(6)
                bottomMargin = dp(52)
            }
            setOnClickListener { /* absorb outside click */ }
        }

        // Top User Avatar + Name + Search Box
        val topHeader = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(Color.parseColor("#232629"))
            setPadding(dp(10), dp(8), dp(10), dp(8))
        }
        val avatar = TextView(this).apply {
            text = "A"
            textSize = 13f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#D85C8A"))
            }
            layoutParams = LinearLayout.LayoutParams(dp(26), dp(26)).apply { marginEnd = dp(8) }
        }
        val userLabel = TextView(this).apply {
            text = "arch"
            textSize = 12.5f
            setTextColor(Color.parseColor("#EFF0F1"))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                marginEnd = dp(10)
            }
        }
        val searchEt = EditText(this).apply {
            hint = "Search..."
            textSize = 12f
            setTextColor(Color.parseColor("#EFF0F1"))
            setHintTextColor(Color.parseColor("#7F8C8D"))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#1B1E20"))
                cornerRadius = dp(4).toFloat()
                setStroke(dp(1), Color.parseColor("#3B4045"))
            }
            setPadding(dp(10), dp(6), dp(10), dp(6))
            isSingleLine = true
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    kickoffQuery = s?.toString()?.trim().orEmpty()
                    renderKickoffRight()
                }
                override fun afterTextChanged(s: Editable?) {}
            })
        }
        topHeader.addView(avatar)
        topHeader.addView(userLabel)
        topHeader.addView(searchEt)
        kickoffCard.addView(topHeader)

        kickoffCard.addView(View(this).apply {
            setBackgroundColor(Color.parseColor("#35393E"))
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(1))
        })

        // Two-column Body (Categories left + App/Places grid right)
        val bodyRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
        }

        val leftScroll = ScrollView(this).apply {
            setBackgroundColor(Color.parseColor("#232629"))
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 0.36f)
        }
        kickoffCategoryList = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(4), dp(6), dp(4), dp(6))
        }
        leftScroll.addView(kickoffCategoryList)

        val midDivider = View(this).apply {
            setBackgroundColor(Color.parseColor("#35393E"))
            layoutParams = LinearLayout.LayoutParams(dp(1), LinearLayout.LayoutParams.MATCH_PARENT)
        }

        val rightScroll = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 0.64f)
        }
        kickoffRightGrid = GridLayout(this).apply {
            columnCount = 3
            setPadding(dp(8), dp(8), dp(8), dp(10))
        }
        rightScroll.addView(kickoffRightGrid)

        bodyRow.addView(leftScroll)
        bodyRow.addView(midDivider)
        bodyRow.addView(rightScroll)
        kickoffCard.addView(bodyRow)

        kickoffCard.addView(View(this).apply {
            setBackgroundColor(Color.parseColor("#35393E"))
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(1))
        })

        // Bottom Footer (Applications | Places  ...  Sleep | Restart | Shut Down)
        val footer = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(Color.parseColor("#232629"))
            setPadding(dp(8), dp(6), dp(8), dp(6))
        }

        kickoffTabApps = TextView(this).apply {
            text = "Applications"
            textSize = 11.5f
            setPadding(dp(8), dp(5), dp(8), dp(5))
            setOnClickListener {
                kickoffModePlaces = false
                renderKickoffCategories()
                renderKickoffRight()
            }
        }
        kickoffTabPlaces = TextView(this).apply {
            text = "Places"
            textSize = 11.5f
            setPadding(dp(8), dp(5), dp(8), dp(5))
            setOnClickListener {
                kickoffModePlaces = true
                renderKickoffCategories()
                renderKickoffRight()
            }
        }
        val spacer = View(this).apply {
            layoutParams = LinearLayout.LayoutParams(0, 1, 1f)
        }

        fun powerBtn(label: String, onClick: () -> Unit): TextView = TextView(this).apply {
            text = label
            textSize = 11f
            setTextColor(Color.parseColor("#BDC3C7"))
            setPadding(dp(6), dp(5), dp(6), dp(5))
            setOnClickListener {
                backdrop.visibility = View.GONE
                onClick()
            }
        }

        footer.addView(kickoffTabApps)
        footer.addView(kickoffTabPlaces)
        footer.addView(spacer)
        footer.addView(powerBtn("Sleep") {
            desktopWm.windows.forEach { desktopWm.minimizeWindow(it) }
        })
        footer.addView(powerBtn("Restart") {
            recreate()
        })
        footer.addView(powerBtn("Shut Down") {
            PermissionHelper.openAndroidSystemHomePickerOrSettings(this)
        })

        kickoffCard.addView(footer)
        backdrop.addView(kickoffCard)

        renderKickoffCategories()
        renderKickoffRight()
        return backdrop
    }

    private fun renderKickoffCategories() {
        kickoffTabApps.setTextColor(Color.parseColor(if (!kickoffModePlaces) "#3DAEE9" else "#BDC3C7"))
        kickoffTabPlaces.setTextColor(Color.parseColor(if (kickoffModePlaces) "#3DAEE9" else "#BDC3C7"))

        val categories = listOf(
            "Favorites",
            "All Applications",
            "Development",
            "Internet",
            "Multimedia",
            "Office",
            "Settings",
            "System",
            "Utilities"
        )
        kickoffCategoryList.removeAllViews()
        for (cat in categories) {
            val active = !kickoffModePlaces && kickoffCategory == cat
            kickoffCategoryList.addView(TextView(this).apply {
                text = cat
                textSize = 11.5f
                setTextColor(Color.parseColor(if (active) "#FFFFFF" else "#D5DCE2"))
                background = if (active) {
                    GradientDrawable().apply {
                        setColor(Color.parseColor("#224E6A"))
                        cornerRadius = dp(3).toFloat()
                        setStroke(dp(1), Color.parseColor("#3DAEE9"))
                    }
                } else null
                setPadding(dp(8), dp(7), dp(8), dp(7))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(2) }
                setOnClickListener {
                    kickoffModePlaces = false
                    kickoffCategory = cat
                    renderKickoffCategories()
                    renderKickoffRight()
                }
            })
        }
    }

    private fun renderKickoffRight() {
        kickoffRightGrid.removeAllViews()

        if (kickoffModePlaces) {
            val sd = Environment.getExternalStorageDirectory() ?: filesDir
            val places = listOf(
                "Home (~)" to sd,
                "Downloads" to File(sd, "Download"),
                "Pictures" to File(sd, "Pictures"),
                "DCIM" to File(sd, "DCIM"),
                "Documents" to File(sd, "Documents"),
                "Music" to File(sd, "Music"),
                "App Data" to filesDir,
                "Root /" to File("/")
            )
            for ((name, dir) in places) {
                addKickoffGridTile(name, R.drawable.ic_folder, null, false) {
                    openThunar(dir.absolutePath)
                }
            }
            return
        }

        val archItems = listOf(
            QuadItem("Discover", R.drawable.ic_apps, "All Applications") { openAppsDrawer() },
            QuadItem("Dolphin / Thunar", R.drawable.ic_thunar, "System") { openThunar(null) },
            QuadItem("Firefox Browser", R.drawable.ic_firefox, "Internet") { openFirefox(null) },
            QuadItem("Terminal (zsh)", R.drawable.ic_terminal, "Development") { openTerminal(null) },
            QuadItem("System Settings", R.drawable.ic_settings, "Settings") { openSettings() },
            QuadItem("htop Monitor", R.drawable.ic_htop, "System") { openHtop() },
            QuadItem("Connections", R.drawable.ic_wifi, "Internet") { openWifiManager() },
            QuadItem("Mousepad", R.drawable.ic_editor, "Utilities") { openMousepad(null) },
            QuadItem("Office Notes", R.drawable.ic_editor, "Office") { openMousepad(null) }
        )

        val matchedBuiltins = if (kickoffQuery.isNotEmpty()) {
            archItems.filter { it.label.contains(kickoffQuery, ignoreCase = true) }
        } else {
            when (kickoffCategory) {
                "Favorites" -> archItems.take(6)
                "All Applications" -> archItems
                else -> archItems.filter { it.cat == kickoffCategory }
            }
        }

        for ((idx, item) in matchedBuiltins.withIndex()) {
            addKickoffGridTile(item.label, item.iconRes, null, idx == 0 && kickoffCategory == "Favorites") {
                item.action()
            }
        }

        if (kickoffQuery.isNotEmpty() || kickoffCategory == "All Applications" ||
            kickoffCategory in listOf("Internet", "Multimedia", "Utilities")
        ) {
            val filteredApps = cachedAndroidApps.filter {
                kickoffQuery.isEmpty() ||
                    it.label.contains(kickoffQuery, ignoreCase = true) ||
                    it.packageName.contains(kickoffQuery, ignoreCase = true)
            }.take(45)

            for (app in filteredApps) {
                addKickoffGridTile(app.label, null, app.icon, false) {
                    openAndroidAppWindow(app)
                }
            }
        }
    }

    private fun addKickoffGridTile(
        label: String,
        iconRes: Int?,
        drawableIcon: android.graphics.drawable.Drawable?,
        highlight: Boolean,
        onClick: () -> Unit
    ) {
        val cell = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(6), dp(8), dp(6), dp(8))
            if (highlight) {
                background = GradientDrawable().apply {
                    setColor(Color.parseColor("#224E6A"))
                    cornerRadius = dp(4).toFloat()
                    setStroke(dp(1), Color.parseColor("#3DAEE9"))
                }
            }
            layoutParams = GridLayout.LayoutParams().apply {
                width = 0
                columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
            }
            setOnClickListener {
                animateTap(this)
                hideKickoffMenu()
                onClick()
            }
        }

        val iv = ImageView(this).apply {
            if (drawableIcon != null) setImageDrawable(drawableIcon)
            else if (iconRes != null) setImageResource(iconRes)
            layoutParams = LinearLayout.LayoutParams(dp(36), dp(36)).apply { bottomMargin = dp(4) }
        }
        val tv = TextView(this).apply {
            text = label
            textSize = 10.5f
            setTextColor(Color.parseColor("#EFF0F1"))
            gravity = Gravity.CENTER
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
        }
        cell.addView(iv)
        cell.addView(tv)
        kickoffRightGrid.addView(cell)
    }

    private data class QuadItem(
        val label: String,
        val iconRes: Int,
        val cat: String,
        val action: () -> Unit
    )

    private fun toggleKickoffMenu() {
        if (kickoffOverlay.visibility == View.VISIBLE) {
            hideKickoffMenu()
        } else {
            val lp = kickoffCard.layoutParams as FrameLayout.LayoutParams
            val theme = ArchThemePrefs.getTheme(this)
            if (theme == DesktopTheme.PLASMA) {
                lp.gravity = Gravity.BOTTOM or Gravity.START
                lp.topMargin = 0
                lp.bottomMargin = dp(52)
            } else {
                lp.gravity = Gravity.TOP or Gravity.START
                lp.topMargin = dp(52)
                lp.bottomMargin = 0
            }
            kickoffCard.layoutParams = lp
            kickoffOverlay.visibility = View.VISIBLE
            kickoffOverlay.bringToFront()
            kickoffOverlay.alpha = 0f
            kickoffOverlay.animate().alpha(1f).setDuration(150L).start()
            kickoffCard.translationY = if (theme == DesktopTheme.PLASMA) dp(28).toFloat() else -dp(24).toFloat()
            kickoffCard.alpha = 0f
            kickoffCard.animate()
                .translationY(0f)
                .alpha(1f)
                .setDuration(185L)
                .setInterpolator(DecelerateInterpolator())
                .start()
        }
    }

    private fun hideKickoffMenu() {
        if (kickoffOverlay.visibility != View.VISIBLE) return
        val theme = ArchThemePrefs.getTheme(this)
        kickoffCard.animate()
            .translationY(if (theme == DesktopTheme.PLASMA) dp(24).toFloat() else -dp(20).toFloat())
            .alpha(0f)
            .setDuration(130L)
            .setInterpolator(AccelerateInterpolator())
            .start()
        kickoffOverlay.animate()
            .alpha(0f)
            .setDuration(130L)
            .setListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    kickoffOverlay.animate().setListener(null)
                    kickoffOverlay.visibility = View.GONE
                    kickoffOverlay.alpha = 1f
                    kickoffCard.alpha = 1f
                    kickoffCard.translationY = 0f
                }
            })
            .start()
    }

    private fun refreshPanelState() {
        val theme = ArchThemePrefs.getTheme(this)
        workspaceBar.removeAllViews()
        if (theme != DesktopTheme.PLASMA) {
            workspaceBar.visibility = View.VISIBLE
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
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply { marginEnd = dp(3) }
                    setOnClickListener { desktopWm.setWorkspace(i) }
                }
                workspaceBar.addView(pill)
            }
        } else {
            workspaceBar.visibility = View.GONE
        }

        // Open windows taskbar
        taskbarContainer.removeAllViews()
        val wsWindows = desktopWm.windows.filter { it.workspaceIndex == desktopWm.activeWorkspace }
        for (w in wsWindows) {
            val isActive = w.id == desktopWm.activeWindowId && !w.isMinimized
            val item = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(dp(6), dp(2), dp(6), dp(2))
                setBackgroundColor(
                    if (isActive) Color.parseColor("#313840") else Color.TRANSPARENT
                )
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                ).apply { marginEnd = dp(3) }
                setOnClickListener {
                    if (isActive) desktopWm.minimizeWindow(w)
                    else desktopWm.focusWindow(w)
                }
            }
            if (isActive) {
                item.addView(View(this).apply {
                    setBackgroundColor(Color.parseColor("#3DAEE9"))
                    layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(2))
                })
            }
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, 0, 1f)
            }
            row.addView(ImageView(this).apply {
                if (w.iconDrawable != null) setImageDrawable(w.iconDrawable)
                else setImageResource(w.iconRes)
                layoutParams = LinearLayout.LayoutParams(dp(16), dp(16)).apply { marginEnd = dp(4) }
            })
            row.addView(TextView(this).apply {
                text = w.title.take(10)
                textSize = 10.5f
                setTextColor(Color.parseColor(if (isActive) "#EFF0F1" else "#BDC3C7"))
            })
            item.addView(row)
            taskbarContainer.addView(item)
        }
    }

    private fun updateSystemTray() {
        val ssid = DeviceInfoHelper.getWifiSsid(this)
        trayWifiTv.text = if (ssid == "Offline") "NoNet" else "WiFi"
        val bat = DeviceInfoHelper.getBatteryStats(this)
        trayBatTv.text = "${if (bat.isCharging) "⚡" else ""}${bat.level}%"
        val timeStr = SimpleDateFormat("h:mm a", Locale.US).format(Date())
        val dateStr = SimpleDateFormat("M/d/yy", Locale.US).format(Date())
        trayClockTv.text = "$timeStr\n$dateStr"
    }

    override fun applyDesktopTheme(theme: DesktopTheme) {
        ArchThemePrefs.setTheme(this, theme)
        desktopIconsGrid.visibility = if (ArchThemePrefs.showDesktopIcons(this)) View.VISIBLE else View.GONE

        mainColumn.removeAllViews()
        val lp = panelBar.layoutParams as LinearLayout.LayoutParams

        when (theme) {
            DesktopTheme.PLASMA -> {
                lp.setMargins(0, 0, 0, 0)
                panelBar.setBackgroundColor(Color.parseColor("#EB232629"))
                pinnedQuickBar.visibility = View.VISIBLE
                hyprDock.visibility = View.GONE

                // Desktop above, thin divider + KDE Plasma Panel at bottom
                mainColumn.addView(desktopLayer)
                mainColumn.addView(panelDivider)
                mainColumn.addView(panelBar)
            }
            DesktopTheme.HYPRLAND -> {
                lp.setMargins(dp(8), dp(6), dp(8), dp(4))
                panelBar.background = GradientDrawable().apply {
                    setColor(Color.parseColor("#DD121922"))
                    cornerRadius = dp(16).toFloat()
                    setStroke(dp(1), Color.parseColor("#33CCFF"))
                }
                pinnedQuickBar.visibility = View.GONE
                hyprDock.visibility = View.VISIBLE
                hyprDock.background = GradientDrawable().apply {
                    setColor(Color.parseColor("#DD121922"))
                    cornerRadius = dp(18).toFloat()
                    setStroke(dp(1), Color.parseColor("#1793D1"))
                }

                mainColumn.addView(panelBar)
                mainColumn.addView(desktopLayer)
                mainColumn.addView(hyprDock)
            }
            DesktopTheme.XFCE4 -> {
                lp.setMargins(0, 0, 0, 0)
                panelBar.setBackgroundColor(Color.parseColor("#161D24"))
                pinnedQuickBar.visibility = View.GONE
                hyprDock.visibility = View.GONE

                mainColumn.addView(panelBar)
                mainColumn.addView(desktopLayer)
            }
        }
        panelBar.layoutParams = lp
        if (::desktopWm.isInitialized) {
            desktopWm.applyThemeToAll()
            refreshPanelState()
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
            title = "Terminal — zsh",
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
            title = "Thunar — File Manager",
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
            title = "Connections — NetworkManager",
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
        val view = AppsDrawerView(this, this)
        desktopWm.openWindow(
            idPrefix = "apps",
            title = "Discover — Applications",
            iconRes = R.drawable.ic_apps,
            contentView = view
        )
    }

    override fun openAndroidAppWindow(app: AppEntry) {
        val prefix = "app_${app.packageName}"
        val existing = desktopWm.findWindowByIdPrefix(prefix)
        if (existing != null) {
            desktopWm.focusWindow(existing)
            return
        }
        val view = AndroidAppWindowView(this, app, this)
        desktopWm.openWindow(
            idPrefix = prefix,
            title = app.label,
            iconRes = R.drawable.ic_apps,
            contentView = view,
            iconDrawable = app.icon,
            onCloseCleanup = { view.cleanup() }
        )
    }

    override fun pickCustomWallpaper() {
        try {
            wallpaperPickerLauncher.launch(arrayOf("image/*"))
        } catch (t: Throwable) {
            Toast.makeText(this, "Cannot open photo picker: ${t.message}", Toast.LENGTH_SHORT).show()
        }
    }

    override fun refreshDesktopShortcuts() {
        renderDesktopShortcuts()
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
            title = "About this System — System Settings",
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
