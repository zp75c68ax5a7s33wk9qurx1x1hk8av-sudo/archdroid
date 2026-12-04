package com.archlinux.arm.apps

import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.Editable
import android.text.TextUtils
import android.text.TextWatcher
import android.util.TypedValue
import android.view.Gravity
import android.widget.EditText
import android.widget.GridLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.archlinux.arm.system.AppEntry
import com.archlinux.arm.system.DeviceInfoHelper
import com.archlinux.arm.system.PinnedAppsPrefs
import com.archlinux.arm.ui.DesktopActions

class AppsDrawerView(
    context: Context,
    private val actions: DesktopActions
) : LinearLayout(context) {

    private val uiHandler = Handler(Looper.getMainLooper())
    private var allApps: List<AppEntry> = emptyList()
    private var query: String = ""
    private val grid: GridLayout
    private val countTv: TextView

    private fun dp(v: Int): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), resources.displayMetrics).toInt()

    init {
        orientation = VERTICAL
        setBackgroundColor(Color.parseColor("#262A2E"))

        val searchEt = EditText(context).apply {
            hint = "Search Android apps (Discord, PUBG, YouTube...)..."
            textSize = 13f
            setTextColor(Color.parseColor("#EFF0F1"))
            setHintTextColor(Color.parseColor("#7F8C8D"))
            setBackgroundColor(Color.parseColor("#1D2024"))
            setPadding(dp(12), dp(10), dp(12), dp(10))
            isSingleLine = true
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    query = s?.toString()?.trim().orEmpty()
                    renderGrid()
                }
                override fun afterTextChanged(s: Editable?) {}
            })
        }
        addView(searchEt)

        countTv = TextView(context).apply {
            text = "Loading installed applications..."
            textSize = 11f
            setTextColor(Color.parseColor("#8D99A6"))
            setPadding(dp(10), dp(5), dp(10), dp(5))
        }
        addView(countTv)

        val scroll = ScrollView(context).apply {
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f)
        }
        grid = GridLayout(context).apply {
            columnCount = 4
            setPadding(dp(6), dp(6), dp(6), dp(12))
        }
        scroll.addView(grid)
        addView(scroll)

        Thread {
            val loaded = DeviceInfoHelper.getInstalledApps(context)
            uiHandler.post {
                allApps = loaded
                renderGrid()
            }
        }.start()
    }

    private fun renderGrid() {
        grid.removeAllViews()
        val filtered = allApps.filter {
            query.isEmpty() ||
                it.label.contains(query, ignoreCase = true) ||
                it.packageName.contains(query, ignoreCase = true)
        }
        countTv.text = "${filtered.size} apps • Tap: Floating Window • Long-press: Fullscreen / Pin"

        for (app in filtered) {
            val cell = LinearLayout(context).apply {
                orientation = VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                setPadding(dp(6), dp(8), dp(6), dp(8))
                layoutParams = GridLayout.LayoutParams().apply {
                    width = 0
                    columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
                }
            }

            val iv = ImageView(context).apply {
                if (app.icon != null) setImageDrawable(app.icon)
                layoutParams = LayoutParams(dp(42), dp(42)).apply { bottomMargin = dp(4) }
            }

            val tv = TextView(context).apply {
                text = app.label
                textSize = 11f
                setTextColor(Color.parseColor("#EFF0F1"))
                gravity = Gravity.CENTER
                maxLines = 2
                ellipsize = TextUtils.TruncateAt.END
            }

            cell.addView(iv)
            cell.addView(tv)
            cell.setOnClickListener {
                actions.openAndroidAppWindow(app)
            }
            cell.setOnLongClickListener {
                val pinned = PinnedAppsPrefs.isPinned(context, app.packageName)
                AlertDialog.Builder(context)
                    .setTitle(app.label)
                    .setMessage("Package: ${app.packageName}")
                    .setPositiveButton("Fullscreen") { _, _ ->
                        if (!DeviceInfoHelper.launchAndroidApp(context, app.packageName)) {
                            Toast.makeText(context, "Cannot launch ${app.label}", Toast.LENGTH_SHORT).show()
                        }
                    }
                    .setNeutralButton(if (pinned) "Unpin Desktop" else "Pin to Desktop") { _, _ ->
                        PinnedAppsPrefs.togglePin(context, app.packageName)
                        actions.refreshDesktopShortcuts()
                    }
                    .setNegativeButton("App Info") { _, _ ->
                        val i = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${app.packageName}"))
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        context.startActivity(i)
                    }
                    .show()
                true
            }
            grid.addView(cell)
        }
    }
}
