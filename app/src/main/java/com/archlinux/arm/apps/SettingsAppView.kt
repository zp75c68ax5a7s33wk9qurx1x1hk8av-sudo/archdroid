package com.archlinux.arm.apps

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.os.Build
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import com.archlinux.arm.system.ArchThemePrefs
import com.archlinux.arm.system.DesktopTheme
import com.archlinux.arm.system.PermissionHelper
import com.archlinux.arm.system.WallpaperPreset
import com.archlinux.arm.ui.DesktopActions

class SettingsAppView(
    context: Context,
    private val activity: Activity,
    private val actions: DesktopActions
) : ScrollView(context) {

    private val rootCol: LinearLayout
    private var torchOn = false

    private fun dp(v: Int): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), resources.displayMetrics).toInt()

    init {
        setBackgroundColor(Color.parseColor("#11171D"))
        rootCol = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(10), dp(12), dp(20))
        }
        addView(rootCol)
        render()
    }

    fun render() {
        rootCol.removeAllViews()
        val currentTheme = ArchThemePrefs.getTheme(context)
        val currentWall = ArchThemePrefs.getWallpaper(context)

        fun sectionHeader(title: String) {
            rootCol.addView(TextView(context).apply {
                text = title
                textSize = 13.5f
                typeface = Typeface.MONOSPACE
                setTextColor(Color.parseColor("#33CCFF"))
                setTypeface(typeface, Typeface.BOLD)
                setPadding(0, dp(12), 0, dp(6))
            })
        }

        fun actionButton(label: String, bgHex: String, onClick: () -> Unit): TextView {
            return TextView(context).apply {
                text = label
                textSize = 12f
                setTextColor(Color.WHITE)
                setBackgroundColor(Color.parseColor(bgHex))
                gravity = Gravity.CENTER
                setPadding(dp(12), dp(9), dp(12), dp(9))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(6) }
                setOnClickListener { onClick() }
            }
        }

        // 1. Home Launcher Setting
        sectionHeader("1. Default Home Screen (Màn hình chính)")
        val isHome = PermissionHelper.isDefaultHomeLauncher(context)
        rootCol.addView(TextView(context).apply {
            text = if (isHome) {
                "Status: Arch Linux IS currently your Default Home App."
            } else {
                "Status: Not yet set as Default Home App. Tap below to choose 'Arch Linux'."
            }
            textSize = 12f
            setTextColor(Color.parseColor(if (isHome) "#3FB950" else "#D29922"))
            setPadding(0, 0, 0, dp(6))
        })
        rootCol.addView(actionButton("Set Arch Linux as Default Home Launcher", "#1793D1") {
            PermissionHelper.openHomeLauncherSettings(activity)
        })

        // 2. Desktop Theme Switcher (XFCE4 <-> Hyprland)
        sectionHeader("2. Arch Linux ARM Desktop Theme")
        val themeRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(6) }
        }
        for (theme in DesktopTheme.values()) {
            val active = theme == currentTheme
            themeRow.addView(TextView(context).apply {
                text = theme.displayName
                textSize = 12f
                setTextColor(Color.WHITE)
                setBackgroundColor(Color.parseColor(if (active) "#1793D1" else "#232E39"))
                gravity = Gravity.CENTER
                setPadding(dp(10), dp(9), dp(10), dp(9))
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginEnd = dp(6)
                }
                setOnClickListener {
                    actions.applyDesktopTheme(theme)
                    render()
                }
            })
        }
        rootCol.addView(themeRow)

        // 3. Wallpaper Switcher
        sectionHeader("3. Desktop Wallpaper")
        for (wp in WallpaperPreset.values()) {
            val active = wp == currentWall
            rootCol.addView(actionButton(
                "${if (active) "✓ " else ""}${wp.title}",
                if (active) "#1F4F6E" else "#1C252E"
            ) {
                actions.applyWallpaper(wp)
                render()
            })
        }

        // 4. Control Center (Volume, Brightness, Flashlight, Wi-Fi/BT)
        sectionHeader("4. Control Center")
        val audioMgr = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val maxVol = audioMgr.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val curVol = audioMgr.getStreamVolume(AudioManager.STREAM_MUSIC)
        rootCol.addView(TextView(context).apply {
            text = "Media Volume ($curVol / $maxVol)"
            textSize = 11.5f
            setTextColor(Color.parseColor("#C9D1D9"))
        })
        rootCol.addView(SeekBar(context).apply {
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

        val curBright = try {
            Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, 128)
        } catch (_: Throwable) { 128 }
        rootCol.addView(TextView(context).apply {
            text = "Screen Brightness (requires Modify System Settings)"
            textSize = 11.5f
            setTextColor(Color.parseColor("#C9D1D9"))
            setPadding(0, dp(6), 0, 0)
        })
        rootCol.addView(SeekBar(context).apply {
            max = 255
            progress = curBright
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {
                    if (fromUser && PermissionHelper.canWriteSettings(context)) {
                        try {
                            Settings.System.putInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, p.coerceIn(10, 255))
                        } catch (_: Throwable) {
                        }
                    }
                }
                override fun onStartTrackingTouch(sb: SeekBar?) {
                    if (!PermissionHelper.canWriteSettings(context)) {
                        PermissionHelper.openWriteSettings(context)
                    }
                }
                override fun onStopTrackingTouch(sb: SeekBar?) {}
            })
        })

        val quickGrid = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(8); bottomMargin = dp(6) }
        }
        quickGrid.addView(TextView(context).apply {
            text = if (torchOn) "Flashlight: ON" else "Flashlight: OFF"
            textSize = 11.5f
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.parseColor("#232E39"))
            gravity = Gravity.CENTER
            setPadding(dp(8), dp(8), dp(8), dp(8))
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(6) }
            setOnClickListener {
                try {
                    val cm = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
                    val camId = cm.cameraIdList.firstOrNull()
                    if (camId != null) {
                        torchOn = !torchOn
                        cm.setTorchMode(camId, torchOn)
                        text = if (torchOn) "Flashlight: ON" else "Flashlight: OFF"
                    }
                } catch (t: Throwable) {
                    Toast.makeText(context, "Torch error: ${t.message}", Toast.LENGTH_SHORT).show()
                }
            }
        })
        quickGrid.addView(TextView(context).apply {
            text = "Bluetooth Settings"
            textSize = 11.5f
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.parseColor("#232E39"))
            gravity = Gravity.CENTER
            setPadding(dp(8), dp(8), dp(8), dp(8))
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            setOnClickListener {
                context.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
        })
        rootCol.addView(quickGrid)

        // 5. All Android Permissions
        sectionHeader("5. Android Permissions Center")
        rootCol.addView(actionButton("Grant All Runtime Permissions (Location, Camera, Mic, BT, Contacts...)", "#238636") {
            PermissionHelper.requestAllRuntimePermissions(activity)
            postDelayed({ render() }, 1000)
        })

        val specialChecks = listOf(
            Triple("All Files Access (Thunar)", PermissionHelper.hasAllFilesAccess(context)) {
                PermissionHelper.openAllFilesAccessSettings(context)
            },
            Triple("Display Over Other Apps (Overlay)", PermissionHelper.canDrawOverlays(context)) {
                PermissionHelper.openOverlaySettings(context)
            },
            Triple("Modify System Settings (Brightness)", PermissionHelper.canWriteSettings(context)) {
                PermissionHelper.openWriteSettings(context)
            }
        )

        for ((name, ok, opener) in specialChecks) {
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setBackgroundColor(Color.parseColor("#182028"))
                setPadding(dp(10), dp(8), dp(10), dp(8))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(4) }
            }
            row.addView(TextView(context).apply {
                text = name
                textSize = 12f
                setTextColor(Color.parseColor("#E6EDF3"))
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            })
            row.addView(TextView(context).apply {
                text = if (ok) "GRANTED" else "GRANT"
                textSize = 11f
                setTextColor(Color.WHITE)
                setBackgroundColor(Color.parseColor(if (ok) "#238636" else "#1793D1"))
                setPadding(dp(10), dp(5), dp(10), dp(5))
                setOnClickListener { opener() }
            })
            rootCol.addView(row)
        }

        val runtimeList = listOf(
            "Location (Wi-Fi Scan)" to Manifest.permission.ACCESS_FINE_LOCATION,
            "Camera" to Manifest.permission.CAMERA,
            "Microphone" to Manifest.permission.RECORD_AUDIO,
            "Contacts" to Manifest.permission.READ_CONTACTS,
            "Phone State" to Manifest.permission.READ_PHONE_STATE,
            "Calendar" to Manifest.permission.READ_CALENDAR
        ).toMutableList()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            runtimeList.add("Bluetooth Connect" to Manifest.permission.BLUETOOTH_CONNECT)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            runtimeList.add("Notifications" to Manifest.permission.POST_NOTIFICATIONS)
            runtimeList.add("Nearby Wi-Fi" to Manifest.permission.NEARBY_WIFI_DEVICES)
        }

        for ((label, perm) in runtimeList) {
            val granted = ContextCompat.checkSelfPermission(context, perm) == PackageManager.PERMISSION_GRANTED
            val tv = TextView(context).apply {
                text = "  • $label : ${if (granted) "GRANTED" else "DENIED"}"
                textSize = 11.5f
                typeface = Typeface.MONOSPACE
                setTextColor(Color.parseColor(if (granted) "#3FB950" else "#F85149"))
                setPadding(0, dp(2), 0, dp(2))
            }
            rootCol.addView(tv)
        }

        rootCol.addView(actionButton("Refresh Permission Status", "#232E39") { render() }.apply {
            (layoutParams as LinearLayout.LayoutParams).topMargin = dp(8)
        })
    }
}
