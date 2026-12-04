package com.archlinux.arm

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.annotation.SuppressLint
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.Editable
import android.text.TextUtils
import android.text.TextWatcher
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.animation.AccelerateInterpolator
import android.view.animation.DecelerateInterpolator
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.GridLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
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
import com.archlinux.arm.system.DesktopShortcutEntry
import com.archlinux.arm.system.DesktopShortcutPrefs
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
import kotlin.math.abs

class MainActivity : AppCompatActivity(), DesktopActions {

    private val handler = Handler(Looper.getMainLooper())
    private lateinit var rootFrame: FrameLayout
    private lateinit var mainColumn: LinearLayout
    private lateinit var wallpaperView: ArchWallpaperView
    private lateinit var desktopLayer: FrameLayout
    private lateinit var desktopIconsCanvas: FrameLayout
    private lateinit var windowsContainer: FrameLayout
    private lateinit var panelBar: LinearLayout
    private lateinit var panelDivider: View
    private lateinit var pinnedQuickBar: LinearLayout
    private lateinit var taskbarContainer: LinearLayout
    private lateinit var trayClockTv: TextView

    // KDE Kickoff Menu
    private lateinit var kickoffOverlay: FrameLayout
    private lateinit var kickoffCard: LinearLayout
    private lateinit var kickoffCategoryList: LinearLayout
    private lateinit var kickoffRightGrid: GridLayout
    private lateinit var kickoffTabApps: LinearLayout
    private lateinit var kickoffTabPlaces: LinearLayout
    private lateinit var kickoffTabAppsTv: TextView
    private lateinit var kickoffTabPlacesTv: TextView

    // KDE System Tray Popup
    private lateinit var trayPopupOverlay: FrameLayout
    private lateinit var trayPopupCard: LinearLayout

    private lateinit var desktopWm: DesktopWindowManager

    private var cachedAndroidApps: List<AppEntry> = emptyList()
    private var kickoffQuery: String = ""
    private var kickoffCategory: String = "Favorites"
    private var kickoffModePlaces: Boolean = false

    private val trayTick = object : Runnable {
        override fun run() {
            updateClock()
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

    private fun dp(v: Int): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), resources.displayMetrics).toInt()

    private fun pxToDp(px: Float): Float =
        px / resources.displayMetrics.density

    private fun animateTap(v: View) {
        v.animate().scaleX(0.90f).scaleY(0.90f).setDuration(70L).withEndAction {
            v.animate().scaleX(1f).scaleY(1f).setDuration(105L).setInterpolator(DecelerateInterpolator()).start()
        }.start()
    }

    private fun hideSystemBars() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
        val ctrl = WindowInsetsControllerCompat(window, window.decorView)
        ctrl.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        ctrl.hide(WindowInsetsCompat.Type.statusBars())
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideSystemBars()
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        hideSystemBars()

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

        // Keep bottom panel cleanly above Android navigation gestures while top status bar stays hidden
        ViewCompat.setOnApplyWindowInsetsListener(mainColumn) { v, insets ->
            val nav = insets.getInsets(WindowInsetsCompat.Type.navigationBars())
            v.setPadding(nav.left, 0, nav.right, nav.bottom)
            insets
        }

        desktopLayer = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
        }

        desktopIconsCanvas = FrameLayout(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        }
        desktopIconsCanvas.setOnLongClickListener {
            showDesktopBackgroundMenu()
            true
        }

        windowsContainer = FrameLayout(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        }

        desktopLayer.addView(desktopIconsCanvas)
        desktopLayer.addView(windowsContainer)

        panelDivider = View(this).apply {
            setBackgroundColor(Color.parseColor("#3B4045"))
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(1))
        }
        panelBar = buildPanelBar()

        mainColumn.addView(desktopLayer)
        mainColumn.addView(panelDivider)
        mainColumn.addView(panelBar)

        rootFrame.addView(mainColumn)

        kickoffOverlay = buildKickoffMenu()
        kickoffOverlay.visibility = View.GONE
        rootFrame.addView(kickoffOverlay)

        trayPopupOverlay = buildTrayPopup()
        trayPopupOverlay.visibility = View.GONE
        rootFrame.addView(trayPopupOverlay)

        setContentView(rootFrame)

        desktopWm = DesktopWindowManager(this, windowsContainer) {
            refreshTaskbarWindows()
        }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (kickoffOverlay.visibility == View.VISIBLE) {
                    hideKickoffMenu()
                    return
                }
                if (trayPopupOverlay.visibility == View.VISIBLE) {
                    hideTrayPopup()
                    return
                }
                val active = desktopWm.windows.firstOrNull { it.id == desktopWm.activeWindowId }
                if (active != null && !active.isMinimized) {
                    desktopWm.minimizeWindow(active)
                }
            }
        })

        applyWallpaper(ArchThemePrefs.getWallpaper(this))
        refreshDesktopAndPanel()
        loadAppsAsync()
        updateClock()

        val prefs = getSharedPreferences("arch_boot_prefs", Context.MODE_PRIVATE)
        if (!prefs.getBoolean("asked_perms_once", false)) {
            prefs.edit().putBoolean("asked_perms_once", true).apply()
            PermissionHelper.requestAllRuntimePermissions(this)
        }

        if (!prefs.getBoolean("shown_about_once", false)) {
            prefs.edit().putBoolean("shown_about_once", true).apply()
            windowsContainer.post { openSettings("about") }
        }

        handler.post(trayTick)
    }

    override fun onResume() {
        super.onResume()
        hideSystemBars()
        updateClock()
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
                refreshDesktopAndPanel()
                renderKickoffRight()
            }
        }.start()
    }

    private fun buildPanelBar(): LinearLayout {
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(Color.parseColor("#EB232629"))
            setPadding(dp(6), dp(2), dp(8), dp(2))
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(44))
        }

        // Left: Official KDE Plasma Start icon
        val startBtn = ImageView(this).apply {
            setImageResource(R.drawable.ic_plasma_start)
            setPadding(dp(7), dp(8), dp(8), dp(8))
            layoutParams = LinearLayout.LayoutParams(dp(38), dp(38))
            setOnClickListener {
                animateTap(this)
                toggleKickoffMenu()
            }
        }
        bar.addView(startBtn)

        // Pinned Quick-Launch Icons
        pinnedQuickBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        bar.addView(pinnedQuickBar)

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

        // Right: Monochrome KDE Breeze System Tray Icons (NO emojis, NO text!)
        fun trayIcon(res: Int, onClick: () -> Unit): ImageView = ImageView(this).apply {
            setImageResource(res)
            setPadding(dp(4), dp(8), dp(4), dp(8))
            layoutParams = LinearLayout.LayoutParams(dp(24), dp(34))
            setOnClickListener {
                animateTap(this)
                onClick()
            }
        }

        bar.addView(trayIcon(R.drawable.ic_tray_user) { openSettings("users") })
        bar.addView(trayIcon(R.drawable.ic_tray_volume) { toggleTrayPopup() })
        bar.addView(trayIcon(R.drawable.ic_tray_bluetooth) { toggleTrayPopup() })
        bar.addView(trayIcon(R.drawable.ic_tray_wifi) { toggleTrayPopup() })
        bar.addView(trayIcon(R.drawable.ic_tray_battery) { toggleTrayPopup() })
        bar.addView(trayIcon(R.drawable.ic_tray_chevron) { toggleTrayPopup() })

        trayClockTv = TextView(this).apply {
            text = "9:31 PM\n12/05/26"
            textSize = 10f
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
            setTextColor(Color.parseColor("#EFF0F1"))
            setPadding(dp(6), dp(2), dp(2), dp(2))
            setOnClickListener { toggleTrayPopup() }
        }
        bar.addView(trayClockTv)
        return bar
    }

    override fun refreshDesktopAndPanel() {
        renderPanelPins()
        renderDesktopShortcuts()
        refreshTaskbarWindows()
    }

    private fun renderPanelPins() {
        pinnedQuickBar.removeAllViews()
        val pins = DesktopShortcutPrefs.getPanelPins(this)
        for (id in pins) {
            val resolved = resolveShortcutVisual(id) ?: continue
            val iv = ImageView(this).apply {
                if (resolved.drawable != null) setImageDrawable(resolved.drawable)
                else setImageResource(resolved.iconRes)
                setPadding(dp(5), dp(6), dp(5), dp(6))
                layoutParams = LinearLayout.LayoutParams(dp(34), dp(34))
                setOnClickListener {
                    animateTap(this)
                    launchShortcutById(id, this)
                }
                setOnLongClickListener {
                    AlertDialog.Builder(this@MainActivity)
                        .setTitle(resolved.label)
                        .setItems(arrayOf("Open", "Unpin from Bottom Panel")) { _, w ->
                            if (w == 0) launchShortcutById(id, this)
                            else {
                                DesktopShortcutPrefs.togglePanelPin(this@MainActivity, id)
                                refreshDesktopAndPanel()
                            }
                        }
                        .show()
                    true
                }
            }
            pinnedQuickBar.addView(iv)
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun renderDesktopShortcuts() {
        desktopIconsCanvas.visibility = if (ArchThemePrefs.showDesktopIcons(this)) View.VISIBLE else View.GONE
        desktopIconsCanvas.removeAllViews()

        val shortcuts = DesktopShortcutPrefs.getDesktopShortcuts(this)
        for (entry in shortcuts) {
            val resolved = resolveShortcutVisual(entry.id) ?: continue

            val cell = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                setPadding(dp(6), dp(6), dp(6), dp(6))
                layoutParams = FrameLayout.LayoutParams(dp(76), FrameLayout.LayoutParams.WRAP_CONTENT).apply {
                    leftMargin = dp(entry.xDp.toInt()).coerceAtLeast(0)
                    topMargin = dp(entry.yDp.toInt()).coerceAtLeast(0)
                }
            }

            val iv = ImageView(this).apply {
                if (resolved.drawable != null) setImageDrawable(resolved.drawable)
                else setImageResource(resolved.iconRes)
                layoutParams = LinearLayout.LayoutParams(dp(40), dp(40)).apply { bottomMargin = dp(4) }
            }
            val tv = TextView(this).apply {
                text = resolved.label
                textSize = 10.5f
                setTextColor(Color.parseColor("#EFF0F1"))
                setShadowLayer(5f, 0f, 1.5f, Color.BLACK)
                gravity = Gravity.CENTER
                maxLines = 2
                ellipsize = TextUtils.TruncateAt.END
            }
            cell.addView(iv)
            cell.addView(tv)

            // Drag to place anywhere + tap to open + long-press menu
            var downRawX = 0f
            var downRawY = 0f
            var startMarginX = 0
            var startMarginY = 0
            var isDragging = false
            var longPressed = false
            val longPressRunnable = Runnable {
                if (!isDragging) {
                    longPressed = true
                    showShortcutContextMenu(entry, resolved)
                }
            }

            cell.setOnTouchListener { v, ev ->
                val lp = v.layoutParams as FrameLayout.LayoutParams
                when (ev.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        downRawX = ev.rawX
                        downRawY = ev.rawY
                        startMarginX = lp.leftMargin
                        startMarginY = lp.topMargin
                        isDragging = false
                        longPressed = false
                        handler.postDelayed(longPressRunnable, 480L)
                        true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val dx = ev.rawX - downRawX
                        val dy = ev.rawY - downRawY
                        if (!isDragging && (abs(dx) > dp(10) || abs(dy) > dp(10))) {
                            isDragging = true
                            handler.removeCallbacks(longPressRunnable)
                            v.alpha = 0.85f
                        }
                        if (isDragging) {
                            val maxX = (desktopIconsCanvas.width - v.width).coerceAtLeast(0)
                            val maxY = (desktopIconsCanvas.height - v.height).coerceAtLeast(0)
                            lp.leftMargin = (startMarginX + dx.toInt()).coerceIn(0, maxX)
                            lp.topMargin = (startMarginY + dy.toInt()).coerceIn(0, maxY)
                            v.layoutParams = lp
                        }
                        true
                    }
                    MotionEvent.ACTION_UP -> {
                        handler.removeCallbacks(longPressRunnable)
                        v.alpha = 1f
                        if (isDragging) {
                            DesktopShortcutPrefs.updateShortcutPosition(
                                this,
                                entry.id,
                                pxToDp(lp.leftMargin.toFloat()),
                                pxToDp(lp.topMargin.toFloat())
                            )
                        } else if (!longPressed) {
                            animateTap(v)
                            launchShortcutById(entry.id, v)
                        }
                        true
                    }
                    MotionEvent.ACTION_CANCEL -> {
                        handler.removeCallbacks(longPressRunnable)
                        v.alpha = 1f
                        true
                    }
                    else -> false
                }
            }

            desktopIconsCanvas.addView(cell)
        }
    }

    private fun showShortcutContextMenu(entry: DesktopShortcutEntry, visual: ShortcutVisual) {
        val isPanelPinned = DesktopShortcutPrefs.isPanelPinned(this, entry.id)
        val isPkg = entry.id.startsWith("pkg:")
        val pkgName = entry.id.removePrefix("pkg:")

        val items = mutableListOf(
            "Open ${visual.label}",
            if (isPanelPinned) "Unpin from Bottom Panel" else "Pin to Bottom Panel",
            "Remove from Desktop"
        )
        if (isPkg) {
            items.add("App Info")
            items.add("Uninstall App")
        }

        AlertDialog.Builder(this)
            .setTitle(visual.label)
            .setItems(items.toTypedArray()) { _, which ->
                when (items[which]) {
                    "Open ${visual.label}" -> launchShortcutById(entry.id, null)
                    "Pin to Bottom Panel", "Unpin from Bottom Panel" -> {
                        DesktopShortcutPrefs.togglePanelPin(this, entry.id)
                        refreshDesktopAndPanel()
                    }
                    "Remove from Desktop" -> {
                        DesktopShortcutPrefs.removeShortcut(this, entry.id)
                        refreshDesktopAndPanel()
                    }
                    "App Info" -> {
                        val i = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$pkgName"))
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        startActivity(i)
                    }
                    "Uninstall App" -> {
                        val del = Intent(Intent.ACTION_DELETE, Uri.parse("package:$pkgName"))
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        startActivity(del)
                    }
                }
            }
            .show()
    }

    private fun showDesktopBackgroundMenu() {
        val options = arrayOf(
            "Add App to Desktop...",
            "Configure Desktop & Wallpaper...",
            "Open Konsole Terminal",
            "Auto-Align Desktop Icons",
            if (ArchThemePrefs.showDesktopIcons(this)) "Hide Desktop Icons" else "Show Desktop Icons"
        )
        AlertDialog.Builder(this)
            .setTitle("Desktop — Arch Linux ARM")
            .setItems(options) { _, which ->
                when (which) {
                    0 -> showAddAppToDesktopPicker()
                    1 -> openSettings("display")
                    2 -> openTerminal(null)
                    3 -> {
                        DesktopShortcutPrefs.alignShortcutsGrid(this)
                        refreshDesktopAndPanel()
                    }
                    4 -> {
                        val cur = ArchThemePrefs.showDesktopIcons(this)
                        ArchThemePrefs.setShowDesktopIcons(this, !cur)
                        refreshDesktopAndPanel()
                    }
                }
            }
            .show()
    }

    private fun showAddAppToDesktopPicker() {
        val allChoices = mutableListOf<Pair<String, String>>(
            "builtin:konsole" to "Konsole Terminal",
            "builtin:dolphin" to "Dolphin File Manager",
            "builtin:firefox" to "Firefox Web Browser",
            "builtin:htop" to "htop System Monitor",
            "builtin:wifi" to "Connections (Wi-Fi)",
            "builtin:discover" to "Discover (Apps)",
            "builtin:settings" to "System Settings"
        )
        for (app in cachedAndroidApps) {
            allChoices.add("pkg:${app.packageName}" to app.label)
        }
        val labels = allChoices.map { it.second }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("Add App to Desktop")
            .setItems(labels) { _, idx ->
                val (id, label) = allChoices[idx]
                if (DesktopShortcutPrefs.addShortcut(this, id, label)) {
                    refreshDesktopAndPanel()
                    Toast.makeText(this, "Added $label to Desktop", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(this, "$label is already on Desktop", Toast.LENGTH_SHORT).show()
                }
            }
            .show()
    }

    private data class ShortcutVisual(
        val label: String,
        val iconRes: Int,
        val drawable: Drawable?
    )

    private fun resolveShortcutVisual(id: String): ShortcutVisual? {
        return when (id) {
            "builtin:dolphin" -> ShortcutVisual("Dolphin", R.drawable.ic_thunar, null)
            "builtin:konsole" -> ShortcutVisual("Konsole", R.drawable.ic_terminal, null)
            "builtin:firefox" -> ShortcutVisual("Firefox", R.drawable.ic_firefox, null)
            "builtin:discover" -> ShortcutVisual("Discover", R.drawable.ic_apps, null)
            "builtin:settings" -> ShortcutVisual("System Settings", R.drawable.ic_settings, null)
            "builtin:htop" -> ShortcutVisual("htop", R.drawable.ic_htop, null)
            "builtin:wifi" -> ShortcutVisual("Connections", R.drawable.ic_wifi, null)
            "builtin:mousepad" -> ShortcutVisual("Kate / Notes", R.drawable.ic_editor, null)
            else -> {
                if (!id.startsWith("pkg:")) return null
                val pkg = id.removePrefix("pkg:")
                val app = cachedAndroidApps.firstOrNull { it.packageName == pkg } ?: return null
                ShortcutVisual(app.label, R.drawable.ic_apps, app.icon)
            }
        }
    }

    private fun launchShortcutById(id: String, anchor: View?) {
        when (id) {
            "builtin:dolphin" -> openThunar(null)
            "builtin:konsole" -> openTerminal(null)
            "builtin:firefox" -> openFirefox(null)
            "builtin:discover" -> openAppsDrawer()
            "builtin:settings" -> openSettings("about")
            "builtin:htop" -> openHtop()
            "builtin:wifi" -> openWifiManager()
            "builtin:mousepad" -> openMousepad(null)
            else -> if (id.startsWith("pkg:")) {
                val pkg = id.removePrefix("pkg:")
                val app = cachedAndroidApps.firstOrNull { it.packageName == pkg }
                if (app != null) {
                    val r = Rect()
                    anchor?.getGlobalVisibleRect(r)
                    launchAndroidAppDirect(app, if (r.isEmpty) null else r)
                }
            }
        }
    }

    private fun buildKickoffMenu(): FrameLayout {
        val backdrop = FrameLayout(this).apply {
            setBackgroundColor(Color.parseColor("#44000000"))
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
                cornerRadius = dp(4).toFloat()
                setStroke(dp(1), Color.parseColor("#454A50"))
            }
            elevation = dp(14).toFloat()
            layoutParams = FrameLayout.LayoutParams(
                (resources.displayMetrics.widthPixels * 0.94f).toInt(),
                (resources.displayMetrics.heightPixels * 0.62f).toInt(),
                Gravity.BOTTOM or Gravity.START
            ).apply {
                leftMargin = dp(6)
                bottomMargin = dp(50)
            }
            setOnClickListener { /* absorb */ }
        }

        // Top Avatar + Username + Search + Filter/Pin icons (exact screenshot header)
        val topHeader = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(Color.parseColor("#232629"))
            setPadding(dp(10), dp(8), dp(8), dp(8))
        }
        val avatar = TextView(this).apply {
            text = "a"
            textSize = 13f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#D85C8A"))
            }
            layoutParams = LinearLayout.LayoutParams(dp(24), dp(24)).apply { marginEnd = dp(8) }
        }
        val userLabel = TextView(this).apply {
            text = "arch"
            textSize = 12f
            setTextColor(Color.parseColor("#EFF0F1"))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { marginEnd = dp(10) }
        }
        val searchEt = EditText(this).apply {
            hint = "Search..."
            textSize = 11.5f
            setTextColor(Color.parseColor("#EFF0F1"))
            setHintTextColor(Color.parseColor("#7F8C8D"))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#1B1E20"))
                cornerRadius = dp(3).toFloat()
                setStroke(dp(1), Color.parseColor("#3B4045"))
            }
            setPadding(dp(10), dp(5), dp(10), dp(5))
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
        val configBtn = ImageView(this).apply {
            setImageResource(R.drawable.ic_settings)
            setPadding(dp(6), dp(4), dp(4), dp(4))
            layoutParams = LinearLayout.LayoutParams(dp(26), dp(26))
            setOnClickListener {
                hideKickoffMenu()
                openSettings("applications")
            }
        }
        topHeader.addView(avatar)
        topHeader.addView(userLabel)
        topHeader.addView(searchEt)
        topHeader.addView(configBtn)
        kickoffCard.addView(topHeader)

        kickoffCard.addView(View(this).apply {
            setBackgroundColor(Color.parseColor("#35393E"))
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(1))
        })

        // Two-column Body
        val bodyRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
        }

        val leftScroll = ScrollView(this).apply {
            setBackgroundColor(Color.parseColor("#232629"))
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 0.37f)
        }
        kickoffCategoryList = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(4), dp(4), dp(4), dp(6))
        }
        leftScroll.addView(kickoffCategoryList)

        val midDivider = View(this).apply {
            setBackgroundColor(Color.parseColor("#35393E"))
            layoutParams = LinearLayout.LayoutParams(dp(1), LinearLayout.LayoutParams.MATCH_PARENT)
        }

        val rightScroll = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 0.63f)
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

        // Footer with custom vector icons (Applications | Places  ...  Sleep | Restart | Shut Down)
        val footer = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(Color.parseColor("#232629"))
            setPadding(dp(6), dp(5), dp(8), dp(5))
        }

        kickoffTabApps = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(6), dp(4), dp(8), dp(4))
            setOnClickListener {
                kickoffModePlaces = false
                renderKickoffCategories()
                renderKickoffRight()
            }
        }
        kickoffTabApps.addView(ImageView(this).apply {
            setImageResource(R.drawable.ic_cat_all_apps)
            layoutParams = LinearLayout.LayoutParams(dp(14), dp(14)).apply { marginEnd = dp(5) }
        })
        kickoffTabAppsTv = TextView(this).apply {
            text = "Applications"
            textSize = 11f
        }
        kickoffTabApps.addView(kickoffTabAppsTv)

        kickoffTabPlaces = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(6), dp(4), dp(8), dp(4))
            setOnClickListener {
                kickoffModePlaces = true
                renderKickoffCategories()
                renderKickoffRight()
            }
        }
        kickoffTabPlaces.addView(ImageView(this).apply {
            setImageResource(R.drawable.ic_kickoff_places)
            layoutParams = LinearLayout.LayoutParams(dp(14), dp(14)).apply { marginEnd = dp(5) }
        })
        kickoffTabPlacesTv = TextView(this).apply {
            text = "Places"
            textSize = 11f
        }
        kickoffTabPlaces.addView(kickoffTabPlacesTv)

        val spacer = View(this).apply {
            layoutParams = LinearLayout.LayoutParams(0, 1, 1f)
        }

        fun powerBtn(iconRes: Int, label: String, onClick: () -> Unit): LinearLayout =
            LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(5), dp(4), dp(5), dp(4))
                addView(ImageView(this@MainActivity).apply {
                    setImageResource(iconRes)
                    layoutParams = LinearLayout.LayoutParams(dp(13), dp(13)).apply { marginEnd = dp(4) }
                })
                addView(TextView(this@MainActivity).apply {
                    text = label
                    textSize = 10.5f
                    setTextColor(Color.parseColor("#BDC3C7"))
                })
                setOnClickListener {
                    hideKickoffMenu()
                    onClick()
                }
            }

        footer.addView(kickoffTabApps)
        footer.addView(kickoffTabPlaces)
        footer.addView(spacer)
        footer.addView(powerBtn(R.drawable.ic_power_sleep, "Sleep") {
            desktopWm.windows.forEach { desktopWm.minimizeWindow(it) }
        })
        footer.addView(powerBtn(R.drawable.ic_power_restart, "Restart") {
            recreate()
        })
        footer.addView(powerBtn(R.drawable.ic_power_shutdown, "Shut Down") {
            PermissionHelper.openAndroidSystemHomePickerOrSettings(this)
        })

        kickoffCard.addView(footer)
        backdrop.addView(kickoffCard)

        renderKickoffCategories()
        renderKickoffRight()
        return backdrop
    }

    private fun renderKickoffCategories() {
        kickoffTabAppsTv.setTextColor(Color.parseColor(if (!kickoffModePlaces) "#3DAEE9" else "#BDC3C7"))
        kickoffTabPlacesTv.setTextColor(Color.parseColor(if (kickoffModePlaces) "#3DAEE9" else "#BDC3C7"))

        val categories = listOf(
            "Favorites" to R.drawable.ic_cat_favorites,
            "All Applications" to R.drawable.ic_cat_all_apps,
            "Development" to R.drawable.ic_cat_dev,
            "Games" to R.drawable.ic_cat_games,
            "Internet" to R.drawable.ic_cat_internet,
            "Multimedia" to R.drawable.ic_cat_multimedia,
            "Office" to R.drawable.ic_cat_office,
            "Settings" to R.drawable.ic_settings,
            "System" to R.drawable.ic_set_display,
            "Utilities" to R.drawable.ic_cat_utilities
        )
        kickoffCategoryList.removeAllViews()
        for ((cat, iconRes) in categories) {
            val active = !kickoffModePlaces && kickoffCategory == cat
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = if (active) {
                    GradientDrawable().apply {
                        setColor(Color.parseColor("#224E6A"))
                        cornerRadius = dp(3).toFloat()
                        setStroke(dp(1), Color.parseColor("#3DAEE9"))
                    }
                } else null
                setPadding(dp(8), dp(6), dp(6), dp(6))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(1) }
                setOnClickListener {
                    kickoffModePlaces = false
                    kickoffCategory = cat
                    renderKickoffCategories()
                    renderKickoffRight()
                }
            }
            row.addView(ImageView(this).apply {
                setImageResource(iconRes)
                layoutParams = LinearLayout.LayoutParams(dp(16), dp(16)).apply { marginEnd = dp(8) }
            })
            row.addView(TextView(this).apply {
                text = cat
                textSize = 11.5f
                setTextColor(Color.parseColor(if (active) "#FFFFFF" else "#D5DCE2"))
            })
            kickoffCategoryList.addView(row)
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
                addKickoffGridTile(name, R.drawable.ic_folder, null, false, null) {
                    openThunar(dir.absolutePath)
                }
            }
            return
        }

        val archItems = listOf(
            QuadItem("Discover", R.drawable.ic_apps, "All Applications") { openAppsDrawer() },
            QuadItem("Dolphin", R.drawable.ic_thunar, "System") { openThunar(null) },
            QuadItem("Konsole", R.drawable.ic_terminal, "Development") { openTerminal(null) },
            QuadItem("System Settings", R.drawable.ic_settings, "Settings") { openSettings("about") },
            QuadItem("Firefox Web Browser", R.drawable.ic_firefox, "Internet") { openFirefox(null) },
            QuadItem("System Monitor", R.drawable.ic_htop, "System") { openHtop() },
            QuadItem("Connections", R.drawable.ic_wifi, "Internet") { openWifiManager() },
            QuadItem("Kate Notes", R.drawable.ic_editor, "Office") { openMousepad(null) }
        )

        val matchedBuiltins = if (kickoffQuery.isNotEmpty()) {
            archItems.filter { it.label.contains(kickoffQuery, ignoreCase = true) }
        } else {
            when (kickoffCategory) {
                "Favorites" -> archItems.take(5)
                "All Applications" -> archItems
                else -> archItems.filter { it.cat == kickoffCategory }
            }
        }

        for ((idx, item) in matchedBuiltins.withIndex()) {
            addKickoffGridTile(
                item.label,
                item.iconRes,
                null,
                idx == 0 && kickoffCategory == "Favorites" && kickoffQuery.isEmpty(),
                null
            ) {
                item.action()
            }
        }

        if (kickoffQuery.isNotEmpty() || kickoffCategory == "All Applications" ||
            kickoffCategory in listOf("Games", "Internet", "Multimedia", "Utilities")
        ) {
            val filteredApps = cachedAndroidApps.filter { app ->
                if (kickoffQuery.isNotEmpty()) {
                    app.label.contains(kickoffQuery, ignoreCase = true) ||
                        app.packageName.contains(kickoffQuery, ignoreCase = true)
                } else if (kickoffCategory == "Games") {
                    val s = "${app.label} ${app.packageName}".lowercase(Locale.US)
                    s.contains("pubg") || s.contains("game") || s.contains("freefire") ||
                        s.contains("garena") || s.contains("mobile") || s.contains("genshin")
                } else {
                    true
                }
            }.take(45)

            for (app in filteredApps) {
                addKickoffGridTile(app.label, R.drawable.ic_apps, app.icon, false, app) {
                    val r = Rect()
                    kickoffCard.getGlobalVisibleRect(r)
                    launchAndroidAppDirect(app, if (r.isEmpty) null else r)
                }
            }
        }
    }

    private fun addKickoffGridTile(
        label: String,
        iconRes: Int,
        drawableIcon: Drawable?,
        highlight: Boolean,
        androidApp: AppEntry?,
        onClick: () -> Unit
    ) {
        val cell = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(6), dp(8), dp(6), dp(8))
            if (highlight) {
                background = GradientDrawable().apply {
                    setColor(Color.parseColor("#224E6A"))
                    cornerRadius = dp(3).toFloat()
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
            if (androidApp != null) {
                setOnLongClickListener {
                    val id = "pkg:${androidApp.packageName}"
                    val onDesk = DesktopShortcutPrefs.getDesktopShortcuts(this@MainActivity).any { it.id == id }
                    val onPan = DesktopShortcutPrefs.isPanelPinned(this@MainActivity, id)
                    val menu = arrayOf(
                        "Open ${androidApp.label}",
                        if (onDesk) "Remove from Desktop" else "Pin to Desktop",
                        if (onPan) "Unpin from Bottom Panel" else "Pin to Bottom Panel",
                        "App Info",
                        "Uninstall App"
                    )
                    AlertDialog.Builder(this@MainActivity)
                        .setTitle(androidApp.label)
                        .setItems(menu) { _, w ->
                            when (w) {
                                0 -> {
                                    hideKickoffMenu()
                                    launchAndroidAppDirect(androidApp, null)
                                }
                                1 -> {
                                    if (onDesk) DesktopShortcutPrefs.removeShortcut(this@MainActivity, id)
                                    else DesktopShortcutPrefs.addShortcut(this@MainActivity, id, androidApp.label)
                                    refreshDesktopAndPanel()
                                }
                                2 -> {
                                    DesktopShortcutPrefs.togglePanelPin(this@MainActivity, id)
                                    refreshDesktopAndPanel()
                                }
                                3 -> {
                                    startActivity(
                                        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${androidApp.packageName}"))
                                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    )
                                }
                                4 -> {
                                    startActivity(
                                        Intent(Intent.ACTION_DELETE, Uri.parse("package:${androidApp.packageName}"))
                                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    )
                                }
                            }
                        }
                        .show()
                    true
                }
            }
        }

        val iv = ImageView(this).apply {
            if (drawableIcon != null) setImageDrawable(drawableIcon)
            else setImageResource(iconRes)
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
        hideTrayPopup()
        if (kickoffOverlay.visibility == View.VISIBLE) {
            hideKickoffMenu()
        } else {
            kickoffOverlay.visibility = View.VISIBLE
            kickoffOverlay.bringToFront()
            kickoffOverlay.alpha = 0f
            kickoffOverlay.animate().alpha(1f).setDuration(140L).start()
            kickoffCard.translationY = dp(24).toFloat()
            kickoffCard.alpha = 0f
            kickoffCard.animate()
                .translationY(0f)
                .alpha(1f)
                .setDuration(170L)
                .setInterpolator(DecelerateInterpolator())
                .start()
        }
    }

    private fun hideKickoffMenu() {
        if (kickoffOverlay.visibility != View.VISIBLE) return
        kickoffCard.animate()
            .translationY(dp(20).toFloat())
            .alpha(0f)
            .setDuration(120L)
            .setInterpolator(AccelerateInterpolator())
            .start()
        kickoffOverlay.animate()
            .alpha(0f)
            .setDuration(120L)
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

    private fun buildTrayPopup(): FrameLayout {
        val backdrop = FrameLayout(this).apply {
            setBackgroundColor(Color.TRANSPARENT)
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
            setOnClickListener { hideTrayPopup() }
        }

        trayPopupCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#2A2E32"))
                cornerRadius = dp(4).toFloat()
                setStroke(dp(1), Color.parseColor("#454A50"))
            }
            elevation = dp(14).toFloat()
            setPadding(dp(12), dp(10), dp(12), dp(12))
            layoutParams = FrameLayout.LayoutParams(
                dp(290),
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM or Gravity.END
            ).apply {
                rightMargin = dp(6)
                bottomMargin = dp(50)
            }
            setOnClickListener { /* absorb */ }
        }
        backdrop.addView(trayPopupCard)
        return backdrop
    }

    private fun toggleTrayPopup() {
        hideKickoffMenu()
        if (trayPopupOverlay.visibility == View.VISIBLE) {
            hideTrayPopup()
            return
        }
        renderTrayPopupContent()
        trayPopupOverlay.visibility = View.VISIBLE
        trayPopupOverlay.bringToFront()
        trayPopupCard.translationY = dp(20).toFloat()
        trayPopupCard.alpha = 0f
        trayPopupCard.animate()
            .translationY(0f)
            .alpha(1f)
            .setDuration(160L)
            .setInterpolator(DecelerateInterpolator())
            .start()
    }

    private fun hideTrayPopup() {
        if (trayPopupOverlay.visibility != View.VISIBLE) return
        trayPopupCard.animate()
            .translationY(dp(16).toFloat())
            .alpha(0f)
            .setDuration(110L)
            .setListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    trayPopupCard.animate().setListener(null)
                    trayPopupOverlay.visibility = View.GONE
                    trayPopupCard.alpha = 1f
                    trayPopupCard.translationY = 0f
                }
            })
            .start()
    }

    private fun renderTrayPopupContent() {
        trayPopupCard.removeAllViews()
        val bat = DeviceInfoHelper.getBatteryStats(this)
        val ssid = DeviceInfoHelper.getWifiSsid(this)
        val ip = DeviceInfoHelper.getLocalIpAddress()

        trayPopupCard.addView(TextView(this).apply {
            text = "System Tray — Arch Linux ARM"
            textSize = 12.5f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor("#EFF0F1"))
            setPadding(0, 0, 0, dp(8))
        })

        val audioMgr = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val maxVol = audioMgr.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val curVol = audioMgr.getStreamVolume(AudioManager.STREAM_MUSIC)
        trayPopupCard.addView(TextView(this).apply {
            text = "Volume ($curVol/$maxVol)"
            textSize = 11f
            setTextColor(Color.parseColor("#BDC3C7"))
        })
        trayPopupCard.addView(SeekBar(this).apply {
            max = maxVol
            progress = curVol
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {
                    if (fromUser) audioMgr.setStreamVolume(AudioManager.STREAM_MUSIC, p, 0)
                }
                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {}
            })
        })

        trayPopupCard.addView(TextView(this).apply {
            text = "Wi-Fi: $ssid ($ip)\nBattery: ${bat.level}% (${if (bat.isCharging) "Charging" else "Discharging"}) • ${bat.tempC}°C"
            textSize = 11f
            setTextColor(Color.parseColor("#D5DCE2"))
            setPadding(0, dp(8), 0, dp(8))
        })

        fun trayBtn(label: String, onClick: () -> Unit): TextView = TextView(this).apply {
            text = label
            textSize = 11.5f
            setTextColor(Color.parseColor("#EFF0F1"))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#31363B"))
                cornerRadius = dp(3).toFloat()
                setStroke(dp(1), Color.parseColor("#4D5359"))
            }
            gravity = Gravity.CENTER
            setPadding(dp(8), dp(7), dp(8), dp(7))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(5) }
            setOnClickListener {
                hideTrayPopup()
                onClick()
            }
        }

        trayPopupCard.addView(trayBtn("Manage Wi-Fi Connections") { openWifiManager() })
        trayPopupCard.addView(trayBtn("Bluetooth Settings") {
            startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        })
        trayPopupCard.addView(trayBtn("Open System Monitor (htop)") { openHtop() })
    }

    private fun refreshTaskbarWindows() {
        taskbarContainer.removeAllViews()
        for (w in desktopWm.windows) {
            val isActive = w.id == desktopWm.activeWindowId && !w.isMinimized
            val item = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(dp(6), dp(2), dp(6), dp(2))
                setBackgroundColor(if (isActive) Color.parseColor("#313840") else Color.TRANSPARENT)
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                ).apply { marginEnd = dp(3) }
                setOnClickListener {
                    if (isActive) desktopWm.minimizeWindow(w)
                    else desktopWm.focusWindow(w)
                }
                setOnLongClickListener {
                    AlertDialog.Builder(this@MainActivity)
                        .setTitle(w.title)
                        .setItems(arrayOf("Focus / Restore", "Minimize", "Maximize", "Close Window")) { _, which ->
                            when (which) {
                                0 -> desktopWm.focusWindow(w)
                                1 -> desktopWm.minimizeWindow(w)
                                2 -> desktopWm.toggleMaximize(w)
                                3 -> desktopWm.closeWindow(w)
                            }
                        }
                        .show()
                    true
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
                text = w.title.take(12)
                textSize = 10.5f
                setTextColor(Color.parseColor(if (isActive) "#EFF0F1" else "#BDC3C7"))
            })
            item.addView(row)
            taskbarContainer.addView(item)
        }
    }

    private fun updateClock() {
        val timeStr = SimpleDateFormat("h:mm a", Locale.US).format(Date())
        val dateStr = SimpleDateFormat("M/d/yy", Locale.US).format(Date())
        trayClockTv.text = "$timeStr\n$dateStr"
    }

    override fun applyWallpaper(preset: WallpaperPreset) {
        ArchThemePrefs.setWallpaper(this, preset)
        wallpaperView.preset = preset
    }

    override fun pickCustomWallpaper() {
        try {
            wallpaperPickerLauncher.launch(arrayOf("image/*"))
        } catch (t: Throwable) {
            Toast.makeText(this, "Cannot open photo picker: ${t.message}", Toast.LENGTH_SHORT).show()
        }
    }

    override fun launchAndroidAppDirect(app: AppEntry, anchorBounds: Rect?) {
        val bounds = anchorBounds ?: Rect(
            dp(28),
            dp(64),
            resources.displayMetrics.widthPixels - dp(28),
            resources.displayMetrics.heightPixels - dp(120)
        )
        val ok = DeviceInfoHelper.launchAndroidAppFreeform(this, app.packageName, bounds)
        if (!ok) {
            Toast.makeText(this, "Cannot launch ${app.label}", Toast.LENGTH_SHORT).show()
        }
    }

    override fun openTerminal(initialDir: String?) {
        val view = TerminalAppView(this, this, initialDir)
        desktopWm.openWindow(
            idPrefix = "term",
            title = "Konsole — zsh",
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
            title = "Dolphin — File Manager",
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

    override fun openSettings(sectionId: String?) {
        val existing = desktopWm.findWindowByIdPrefix("settings")
        if (existing != null) {
            val sv = existing.contentContainer.getChildAt(0) as? SettingsAppView
            if (sectionId != null) sv?.selectSection(sectionId) else sv?.render()
            desktopWm.focusWindow(existing)
            return
        }
        val view = SettingsAppView(this, this, this, sectionId)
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
            title = "Kate — $name",
            iconRes = R.drawable.ic_editor,
            contentView = view
        )
    }
}
