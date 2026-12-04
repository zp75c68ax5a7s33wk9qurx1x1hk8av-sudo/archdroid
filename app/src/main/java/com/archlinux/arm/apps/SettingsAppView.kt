package com.archlinux.arm.apps

import android.Manifest
import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.os.Build
import android.provider.Settings
import android.text.Editable
import android.text.TextWatcher
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import com.archlinux.arm.R
import com.archlinux.arm.system.ArchThemePrefs
import com.archlinux.arm.system.DesktopShortcutPrefs
import com.archlinux.arm.system.DeviceInfoHelper
import com.archlinux.arm.system.PermissionHelper
import com.archlinux.arm.system.WallpaperPreset
import com.archlinux.arm.ui.DesktopActions
import java.util.Locale

class SettingsAppView(
    context: Context,
    private val activity: Activity,
    private val actions: DesktopActions,
    initialSectionId: String? = null
) : LinearLayout(context) {

    private enum class Section(
        val id: String,
        val title: String,
        val group: String,
        val iconRes: Int,
        val hasArrow: Boolean = false
    ) {
        NOTIFICATIONS("notifications", "Notifications", "Personalization", R.drawable.ic_set_bell),
        USERS("users", "Users", "Personalization", R.drawable.ic_tray_user),
        APPLICATIONS("applications", "Applications", "Personalization", R.drawable.ic_cat_all_apps, true),
        CONNECTIONS("connections", "Connections", "Network", R.drawable.ic_cat_internet),
        DISPLAY("display", "Display and Monitor", "Hardware", R.drawable.ic_set_display, true),
        AUDIO("audio", "Audio", "Hardware", R.drawable.ic_tray_volume),
        POWER("power", "Power Management", "Hardware", R.drawable.ic_set_power, true),
        BLUETOOTH("bluetooth", "Bluetooth", "Hardware", R.drawable.ic_set_bt),
        ABOUT("about", "About this System", "System Administration", R.drawable.ic_set_about),
        PERMISSIONS("permissions", "Android Permissions", "System Administration", R.drawable.ic_set_perm),
        HOME("home", "Default Home Screen", "System Administration", R.drawable.ic_home_exit)
    }

    private var activeSection = Section.values().firstOrNull { it.id == initialSectionId } ?: Section.ABOUT
    private var sidebarQuery = ""
    private var torchOn = false

    private val sidebarList: LinearLayout
    private val rightHeaderTv: TextView
    private val rightContent: LinearLayout
    private val rightFooterBar: LinearLayout

    private fun dp(v: Int): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), resources.displayMetrics).toInt()

    init {
        orientation = HORIZONTAL
        setBackgroundColor(Color.parseColor("#2A2E32"))

        // Left KDE Breeze Sidebar (#232629)
        val leftPane = LinearLayout(context).apply {
            orientation = VERTICAL
            setBackgroundColor(Color.parseColor("#232629"))
            layoutParams = LayoutParams(0, LayoutParams.MATCH_PARENT, 0.39f)
        }

        val topSearchRow = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(6), dp(6), dp(6), dp(6))
        }
        val homeBtn = ImageView(context).apply {
            setImageResource(R.drawable.ic_home_exit)
            setPadding(dp(4), dp(4), dp(4), dp(4))
            layoutParams = LayoutParams(dp(26), dp(26))
            setOnClickListener {
                activeSection = Section.ABOUT
                render()
            }
        }
        val searchEt = EditText(context).apply {
            hint = "Search..."
            textSize = 11.5f
            setTextColor(Color.parseColor("#EFF0F1"))
            setHintTextColor(Color.parseColor("#7F8C8D"))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#1B1E20"))
                cornerRadius = dp(3).toFloat()
                setStroke(dp(1), Color.parseColor("#3B4045"))
            }
            setPadding(dp(8), dp(5), dp(8), dp(5))
            isSingleLine = true
            layoutParams = LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = dp(4)
                marginEnd = dp(4)
            }
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    sidebarQuery = s?.toString()?.trim().orEmpty()
                    renderSidebar()
                }
                override fun afterTextChanged(s: Editable?) {}
            })
        }
        val menuBtn = ImageView(context).apply {
            setImageResource(R.drawable.ic_win_menu)
            setPadding(dp(4), dp(4), dp(4), dp(4))
            layoutParams = LayoutParams(dp(24), dp(24))
        }
        topSearchRow.addView(homeBtn)
        topSearchRow.addView(searchEt)
        topSearchRow.addView(menuBtn)
        leftPane.addView(topSearchRow)

        val leftScroll = ScrollView(context).apply {
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f)
        }
        sidebarList = LinearLayout(context).apply {
            orientation = VERTICAL
            setPadding(dp(4), dp(2), dp(4), dp(12))
        }
        leftScroll.addView(sidebarList)
        leftPane.addView(leftScroll)

        // Vertical divider
        val divider = View(context).apply {
            setBackgroundColor(Color.parseColor("#35393E"))
            layoutParams = LayoutParams(dp(1), LayoutParams.MATCH_PARENT)
        }

        // Right Pane (#2A2E32)
        val rightPane = LinearLayout(context).apply {
            orientation = VERTICAL
            setBackgroundColor(Color.parseColor("#2A2E32"))
            layoutParams = LayoutParams(0, LayoutParams.MATCH_PARENT, 0.61f)
        }

        rightHeaderTv = TextView(context).apply {
            textSize = 14.5f
            setTextColor(Color.parseColor("#EFF0F1"))
            setPadding(dp(14), dp(9), dp(14), dp(9))
        }
        rightPane.addView(rightHeaderTv)
        rightPane.addView(View(context).apply {
            setBackgroundColor(Color.parseColor("#35393E"))
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, dp(1))
        })

        val rightScroll = ScrollView(context).apply {
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f)
        }
        rightContent = LinearLayout(context).apply {
            orientation = VERTICAL
            setPadding(dp(14), dp(10), dp(14), dp(14))
        }
        rightScroll.addView(rightContent)
        rightPane.addView(rightScroll)

        // Anchored Bottom Footer Bar (Copy to Clipboard, exact KDE About System layout)
        rightFooterBar = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(Color.parseColor("#232629"))
            setPadding(dp(10), dp(7), dp(10), dp(7))
        }
        rightPane.addView(View(context).apply {
            setBackgroundColor(Color.parseColor("#35393E"))
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, dp(1))
        })
        rightPane.addView(rightFooterBar)

        addView(leftPane)
        addView(divider)
        addView(rightPane)

        render()
    }

    fun selectSection(id: String) {
        activeSection = Section.values().firstOrNull { it.id == id } ?: Section.ABOUT
        render()
    }

    fun render() {
        renderSidebar()
        renderRightPane()
    }

    private fun renderSidebar() {
        sidebarList.removeAllViews()
        var lastGroup = ""
        for (sec in Section.values()) {
            if (sidebarQuery.isNotEmpty() && !sec.title.contains(sidebarQuery, ignoreCase = true)) {
                continue
            }
            if (sec.group != lastGroup) {
                lastGroup = sec.group
                sidebarList.addView(TextView(context).apply {
                    text = sec.group
                    textSize = 10.5f
                    setTextColor(Color.parseColor("#8D99A6"))
                    setPadding(dp(8), dp(9), dp(6), dp(4))
                })
            }

            val selected = sec == activeSection
            val row = LinearLayout(context).apply {
                orientation = HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = if (selected) {
                    GradientDrawable().apply {
                        setColor(Color.parseColor("#224E6A"))
                        cornerRadius = dp(3).toFloat()
                        setStroke(dp(1), Color.parseColor("#3DAEE9"))
                    }
                } else null
                setPadding(dp(8), dp(6), dp(6), dp(6))
                layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
                    bottomMargin = dp(1)
                }
                setOnClickListener {
                    activeSection = sec
                    render()
                }
            }
            row.addView(ImageView(context).apply {
                setImageResource(sec.iconRes)
                layoutParams = LayoutParams(dp(16), dp(16)).apply { marginEnd = dp(8) }
            })
            row.addView(TextView(context).apply {
                text = sec.title
                textSize = 11.5f
                setTextColor(Color.parseColor(if (selected) "#FFFFFF" else "#D5DCE2"))
                layoutParams = LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f)
            })
            if (sec.hasArrow) {
                row.addView(TextView(context).apply {
                    text = "›"
                    textSize = 13f
                    setTextColor(Color.parseColor("#8D99A6"))
                })
            }
            sidebarList.addView(row)
        }
    }

    private fun renderRightPane() {
        rightHeaderTv.text = activeSection.title
        rightContent.removeAllViews()
        rightFooterBar.removeAllViews()
        rightFooterBar.visibility = if (activeSection == Section.ABOUT) View.VISIBLE else View.GONE

        when (activeSection) {
            Section.ABOUT -> renderAboutSystem()
            Section.PERMISSIONS -> renderPermissions()
            Section.HOME -> renderDefaultHome()
            Section.DISPLAY -> renderDisplayMonitor()
            Section.AUDIO -> renderAudio()
            Section.POWER -> renderPower()
            Section.BLUETOOTH -> renderBluetooth()
            Section.CONNECTIONS -> renderConnections()
            Section.APPLICATIONS -> renderApplications()
            Section.USERS -> renderUsers()
            Section.NOTIFICATIONS -> renderNotifications()
        }
    }

    private fun renderAboutSystem() {
        val mem = DeviceInfoHelper.getMemoryStats(context)
        val disk = DeviceInfoHelper.getStorageStats()
        val kernel = System.getProperty("os.version") ?: "6.3.0-arch"
        val arch = Build.SUPPORTED_ABIS.firstOrNull() ?: "aarch64"
        val cores = Runtime.getRuntime().availableProcessors()
        val cpu = DeviceInfoHelper.getCpuModel()
        val ip = DeviceInfoHelper.getLocalIpAddress()
        val ssid = DeviceInfoHelper.getWifiSsid(context)

        // Hero Arch Logo + Title + Link (exact screenshot layout)
        val heroRow = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(0, dp(8), 0, dp(14))
        }
        heroRow.addView(ImageView(context).apply {
            setImageResource(R.drawable.ic_arch_logo)
            layoutParams = LayoutParams(dp(58), dp(58)).apply { marginEnd = dp(14) }
        })
        val heroTextCol = LinearLayout(context).apply { orientation = VERTICAL }
        heroTextCol.addView(TextView(context).apply {
            text = "Arch Linux ARM"
            textSize = 17.5f
            setTextColor(Color.parseColor("#EFF0F1"))
        })
        heroTextCol.addView(TextView(context).apply {
            text = "https://archlinuxarm.org/"
            textSize = 11.5f
            setTextColor(Color.parseColor("#3DAEE9"))
            setOnClickListener { actions.openFirefox("https://archlinuxarm.org/") }
        })
        heroRow.addView(heroTextCol)
        rightContent.addView(heroRow)

        fun sectionTitle(label: String) {
            rightContent.addView(TextView(context).apply {
                text = label
                textSize = 12.5f
                setTypeface(null, Typeface.BOLD)
                setTextColor(Color.parseColor("#EFF0F1"))
                gravity = Gravity.CENTER
                setPadding(0, dp(6), 0, dp(5))
            })
            rightContent.addView(View(context).apply {
                setBackgroundColor(Color.parseColor("#3D4248"))
                layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, dp(1)).apply { bottomMargin = dp(7) }
            })
        }

        fun kvRow(k: String, v: String) {
            val row = LinearLayout(context).apply {
                orientation = HORIZONTAL
                setPadding(0, dp(2), 0, dp(2))
            }
            row.addView(TextView(context).apply {
                text = "$k:"
                textSize = 11f
                setTextColor(Color.parseColor("#BDC3C7"))
                gravity = Gravity.END
                layoutParams = LayoutParams(0, LayoutParams.WRAP_CONTENT, 0.45f).apply { marginEnd = dp(8) }
            })
            row.addView(TextView(context).apply {
                text = v
                textSize = 11f
                setTextColor(Color.parseColor("#EFF0F1"))
                layoutParams = LayoutParams(0, LayoutParams.WRAP_CONTENT, 0.55f)
            })
            rightContent.addView(row)
        }

        sectionTitle("Software")
        kvRow("KDE Plasma Version", "5.27.6")
        kvRow("KDE Frameworks Version", "5.107.0")
        kvRow("Android Version", "${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})")
        kvRow("Kernel Version", "$kernel-ARCH ($arch)")
        kvRow("Graphics Platform", "Wayland")

        sectionTitle("Hardware")
        kvRow("Processors", "$cores × $cpu")
        kvRow("Memory", String.format(Locale.US, "%.1f GiB of RAM", mem.totalMb / 1024.0))
        kvRow("Graphics Processor", Build.HARDWARE)
        kvRow("Product Name", "${Build.MANUFACTURER} ${Build.MODEL}")
        kvRow("Disk Storage", String.format(Locale.US, "%.1f / %.1f GiB", disk.usedGb, disk.totalGb))
        kvRow("Network", "$ip ($ssid)")

        // Centered "Show More Information" button under Hardware (matching screenshot)
        val moreWrap = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(0, dp(16), 0, dp(6))
        }
        val moreBtn = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#31363B"))
                cornerRadius = dp(3).toFloat()
                setStroke(dp(1), Color.parseColor("#4D5359"))
            }
            setPadding(dp(12), dp(6), dp(12), dp(6))
            setOnClickListener { actions.openHtop() }
        }
        moreBtn.addView(ImageView(context).apply {
            setImageResource(R.drawable.ic_htop)
            layoutParams = LayoutParams(dp(15), dp(15)).apply { marginEnd = dp(6) }
        })
        moreBtn.addView(TextView(context).apply {
            text = "Show More Information"
            textSize = 11.5f
            setTextColor(Color.parseColor("#EFF0F1"))
        })
        moreWrap.addView(moreBtn)
        rightContent.addView(moreWrap)

        // Bottom-left "Copy to Clipboard" inside footer bar (exact screenshot placement)
        val copyBtn = TextView(context).apply {
            text = "Copy to Clipboard"
            textSize = 11.5f
            setTextColor(Color.parseColor("#EFF0F1"))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#31363B"))
                cornerRadius = dp(3).toFloat()
                setStroke(dp(1), Color.parseColor("#4D5359"))
            }
            setPadding(dp(12), dp(5), dp(12), dp(5))
            setOnClickListener {
                val summary = "OS: Arch Linux ARM ($arch)\nKDE Plasma: 5.27.6\nKernel: $kernel\nDevice: ${Build.MANUFACTURER} ${Build.MODEL}\nCPU: $cores x $cpu\nMemory: ${mem.usedMb}/${mem.totalMb} MiB"
                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("Arch Linux ARM System Info", summary))
                Toast.makeText(context, "Copied system info to clipboard", Toast.LENGTH_SHORT).show()
            }
        }
        rightFooterBar.addView(copyBtn)
    }

    private fun renderDisplayMonitor() {
        val currentWall = ArchThemePrefs.getWallpaper(context)
        val showIcons = ArchThemePrefs.showDesktopIcons(context)

        rightContent.addView(labelText("Desktop Wallpaper:", "#BDC3C7"))
        rightContent.addView(breezeButton("Choose Photo from Phone (Chọn ảnh nền)", "#224E6A") {
            actions.pickCustomWallpaper()
        })
        for (wp in WallpaperPreset.values()) {
            val active = wp == currentWall
            rightContent.addView(breezeButton(
                "${if (active) "✓ " else ""}${wp.title}",
                if (active) "#224E6A" else "#31363B"
            ) {
                actions.applyWallpaper(wp)
                renderRightPane()
            })
        }

        rightContent.addView(labelText("Desktop Icons:", "#BDC3C7").apply { setPadding(0, dp(8), 0, dp(4)) })
        rightContent.addView(breezeButton(
            if (showIcons) "Desktop Icons: VISIBLE (Tap to Hide)" else "Desktop Icons: HIDDEN (Tap to Show)",
            "#31363B"
        ) {
            ArchThemePrefs.setShowDesktopIcons(context, !showIcons)
            actions.refreshDesktopAndPanel()
            renderRightPane()
        })
        rightContent.addView(breezeButton("Auto-Align Desktop Icons to Grid", "#31363B") {
            DesktopShortcutPrefs.alignShortcutsGrid(context)
            actions.refreshDesktopAndPanel()
            Toast.makeText(context, "Desktop icons aligned", Toast.LENGTH_SHORT).show()
        })
    }

    private fun renderDefaultHome() {
        val isHome = PermissionHelper.isDefaultHomeLauncher(context)
        rightContent.addView(labelText(
            if (isHome) "Arch Linux is currently your Default Home Screen."
            else "Arch Linux is NOT set as Default Home Screen yet.\nTap below and choose 'Arch Linux'.",
            if (isHome) "#3FB950" else "#F39C12"
        ))
        rightContent.addView(breezeButton("Set Arch Linux as Default Home Launcher", "#224E6A") {
            PermissionHelper.openHomeLauncherSettings(activity)
        })
    }

    private fun renderPermissions() {
        rightContent.addView(breezeButton("Grant All Runtime Permissions (Location, Camera, Mic, BT, Contacts...)", "#238636") {
            PermissionHelper.requestAllRuntimePermissions(activity)
            postDelayed({ renderRightPane() }, 900)
        })

        val specialChecks = listOf(
            Triple("All Files Access (Dolphin / Thunar)", PermissionHelper.hasAllFilesAccess(context)) {
                PermissionHelper.openAllFilesAccessSettings(context)
            },
            Triple("Display Over Other Apps", PermissionHelper.canDrawOverlays(context)) {
                PermissionHelper.openOverlaySettings(context)
            },
            Triple("Modify System Settings (Brightness)", PermissionHelper.canWriteSettings(context)) {
                PermissionHelper.openWriteSettings(context)
            }
        )
        for ((name, ok, opener) in specialChecks) {
            val row = LinearLayout(context).apply {
                orientation = HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setBackgroundColor(Color.parseColor("#232629"))
                setPadding(dp(10), dp(8), dp(10), dp(8))
                layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(4) }
            }
            row.addView(TextView(context).apply {
                text = name
                textSize = 11.5f
                setTextColor(Color.parseColor("#EFF0F1"))
                layoutParams = LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f)
            })
            row.addView(TextView(context).apply {
                text = if (ok) "GRANTED" else "GRANT"
                textSize = 11f
                setTextColor(Color.WHITE)
                setBackgroundColor(Color.parseColor(if (ok) "#238636" else "#224E6A"))
                setPadding(dp(10), dp(5), dp(10), dp(5))
                setOnClickListener { opener() }
            })
            rightContent.addView(row)
        }

        val perms = listOf(
            "Location (Wi-Fi Scan)" to Manifest.permission.ACCESS_FINE_LOCATION,
            "Camera" to Manifest.permission.CAMERA,
            "Microphone" to Manifest.permission.RECORD_AUDIO,
            "Contacts" to Manifest.permission.READ_CONTACTS,
            "Phone State" to Manifest.permission.READ_PHONE_STATE,
            "Calendar" to Manifest.permission.READ_CALENDAR
        ).toMutableList()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            perms.add("Bluetooth Connect" to Manifest.permission.BLUETOOTH_CONNECT)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            perms.add("Notifications" to Manifest.permission.POST_NOTIFICATIONS)
            perms.add("Nearby Wi-Fi" to Manifest.permission.NEARBY_WIFI_DEVICES)
        }
        for ((label, p) in perms) {
            val granted = ContextCompat.checkSelfPermission(context, p) == PackageManager.PERMISSION_GRANTED
            rightContent.addView(TextView(context).apply {
                text = "• $label: ${if (granted) "GRANTED" else "DENIED"}"
                textSize = 11f
                typeface = Typeface.MONOSPACE
                setTextColor(Color.parseColor(if (granted) "#3FB950" else "#E74C3C"))
                setPadding(0, dp(2), 0, dp(2))
            })
        }
    }

    private fun renderAudio() {
        val audioMgr = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val maxVol = audioMgr.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val curVol = audioMgr.getStreamVolume(AudioManager.STREAM_MUSIC)
        rightContent.addView(labelText("Media Volume: $curVol / $maxVol", "#EFF0F1"))
        rightContent.addView(SeekBar(context).apply {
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
    }

    private fun renderPower() {
        val bat = DeviceInfoHelper.getBatteryStats(context)
        rightContent.addView(labelText("Battery: ${bat.level}% (${if (bat.isCharging) "Charging" else "Discharging"}) • ${bat.tempC}°C", "#3DAEE9"))
        val curBright = try {
            Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, 128)
        } catch (_: Throwable) { 128 }
        rightContent.addView(labelText("Screen Brightness (requires Write Settings):", "#BDC3C7"))
        rightContent.addView(SeekBar(context).apply {
            max = 255
            progress = curBright
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {
                    if (fromUser && PermissionHelper.canWriteSettings(context)) {
                        try {
                            Settings.System.putInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, p.coerceIn(10, 255))
                        } catch (_: Throwable) {}
                    }
                }
                override fun onStartTrackingTouch(sb: SeekBar?) {
                    if (!PermissionHelper.canWriteSettings(context)) PermissionHelper.openWriteSettings(context)
                }
                override fun onStopTrackingTouch(sb: SeekBar?) {}
            })
        })
        rightContent.addView(breezeButton(if (torchOn) "Flashlight: ON" else "Flashlight: OFF", "#31363B") {
            try {
                val cm = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
                val id = cm.cameraIdList.firstOrNull()
                if (id != null) {
                    torchOn = !torchOn
                    cm.setTorchMode(id, torchOn)
                    renderRightPane()
                }
            } catch (t: Throwable) {
                Toast.makeText(context, "Torch error: ${t.message}", Toast.LENGTH_SHORT).show()
            }
        })
    }

    private fun renderBluetooth() {
        rightContent.addView(labelText("Manage Bluetooth devices and pairing via Android Bluetooth settings.", "#BDC3C7"))
        rightContent.addView(breezeButton("Open Bluetooth Settings", "#224E6A") {
            context.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        })
    }

    private fun renderConnections() {
        rightContent.addView(labelText("Current SSID: ${DeviceInfoHelper.getWifiSsid(context)}\nLocal IP: ${DeviceInfoHelper.getLocalIpAddress()}", "#EFF0F1"))
        rightContent.addView(breezeButton("Open Wi-Fi Pairing & Scanner", "#224E6A") {
            actions.openWifiManager()
        })
    }

    private fun renderApplications() {
        rightContent.addView(labelText("Browse, launch, pin to desktop/panel, or uninstall Android apps.", "#BDC3C7"))
        rightContent.addView(breezeButton("Open Discover (Applications)", "#224E6A") {
            actions.openAppsDrawer()
        })
    }

    private fun renderUsers() {
        rightContent.addView(labelText("Active User: arch (uid=1000)\nHost: ${Build.MANUFACTURER} ${Build.MODEL}", "#EFF0F1"))
    }

    private fun renderNotifications() {
        rightContent.addView(labelText("Manage app notification permissions.", "#BDC3C7"))
        rightContent.addView(breezeButton("Grant Notification Permission", "#224E6A") {
            PermissionHelper.requestAllRuntimePermissions(activity)
        })
    }

    private fun labelText(txt: String, hex: String): TextView = TextView(context).apply {
        text = txt
        textSize = 11.5f
        setTextColor(Color.parseColor(hex))
        setPadding(0, dp(4), 0, dp(8))
    }

    private fun breezeButton(label: String, bgHex: String, onClick: () -> Unit): TextView = TextView(context).apply {
        text = label
        textSize = 11.5f
        setTextColor(Color.parseColor("#EFF0F1"))
        background = GradientDrawable().apply {
            setColor(Color.parseColor(bgHex))
            cornerRadius = dp(3).toFloat()
            setStroke(dp(1), Color.parseColor("#4D5359"))
        }
        gravity = Gravity.CENTER
        setPadding(dp(10), dp(8), dp(10), dp(8))
        layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = dp(6)
        }
        setOnClickListener { onClick() }
    }
}
