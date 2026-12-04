package com.archlinux.arm.apps

import android.app.ActivityManager
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.Editable
import android.text.Spannable
import android.text.SpannableStringBuilder
import android.text.TextWatcher
import android.text.style.ForegroundColorSpan
import android.util.TypedValue
import android.view.Gravity
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.archlinux.arm.system.AppEntry
import com.archlinux.arm.system.DeviceInfoHelper
import java.util.Locale

class HtopAppView(
    context: Context,
    private val onRequestClose: () -> Unit
) : LinearLayout(context) {

    private val uiHandler = Handler(Looper.getMainLooper())
    private val metersTv: TextView
    private val processListContainer: LinearLayout
    private var paused = false
    private var filterText = ""
    private var cachedApps: List<AppEntry> = emptyList()
    private var sortMode = 0 // 0 = Name, 1 = Threads/State

    private val refreshRunnable = object : Runnable {
        override fun run() {
            if (!paused) updateStats()
            uiHandler.postDelayed(this, 1200L)
        }
    }

    private fun dp(v: Int): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), resources.displayMetrics).toInt()

    init {
        orientation = VERTICAL
        setBackgroundColor(Color.parseColor("#0A0E12"))

        metersTv = TextView(context).apply {
            typeface = Typeface.MONOSPACE
            textSize = 11.5f
            setBackgroundColor(Color.parseColor("#0D1319"))
            setPadding(dp(10), dp(8), dp(10), dp(8))
        }
        addView(metersTv)

        // Controls row
        val controls = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(Color.parseColor("#161D24"))
            setPadding(dp(8), dp(4), dp(8), dp(4))
        }

        val searchEt = EditText(context).apply {
            hint = "F4 Filter..."
            textSize = 11.5f
            typeface = Typeface.MONOSPACE
            setTextColor(Color.parseColor("#E6EDF3"))
            setHintTextColor(Color.parseColor("#6E7681"))
            setBackgroundColor(Color.parseColor("#0E1419"))
            setPadding(dp(8), dp(4), dp(8), dp(4))
            isSingleLine = true
            layoutParams = LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(6) }
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    filterText = s?.toString()?.trim().orEmpty()
                    updateStats()
                }
                override fun afterTextChanged(s: Editable?) {}
            })
        }

        val pauseBtn = TextView(context).apply {
            text = "Pause"
            textSize = 11f
            typeface = Typeface.MONOSPACE
            setTextColor(Color.parseColor("#D29922"))
            setBackgroundColor(Color.parseColor("#232E39"))
            setPadding(dp(8), dp(5), dp(8), dp(5))
            layoutParams = LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply { marginEnd = dp(4) }
            setOnClickListener {
                paused = !paused
                text = if (paused) "Resume" else "Pause"
            }
        }

        val sortBtn = TextView(context).apply {
            text = "F6 Sort"
            textSize = 11f
            typeface = Typeface.MONOSPACE
            setTextColor(Color.parseColor("#33CCFF"))
            setBackgroundColor(Color.parseColor("#232E39"))
            setPadding(dp(8), dp(5), dp(8), dp(5))
            layoutParams = LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply { marginEnd = dp(4) }
            setOnClickListener {
                sortMode = (sortMode + 1) % 2
                updateStats()
            }
        }

        val quitBtn = TextView(context).apply {
            text = "F10 Quit"
            textSize = 11f
            typeface = Typeface.MONOSPACE
            setTextColor(Color.parseColor("#F85149"))
            setBackgroundColor(Color.parseColor("#232E39"))
            setPadding(dp(8), dp(5), dp(8), dp(5))
            setOnClickListener { onRequestClose() }
        }

        controls.addView(searchEt)
        controls.addView(pauseBtn)
        controls.addView(sortBtn)
        controls.addView(quitBtn)
        addView(controls)

        // Column header
        val colHeader = TextView(context).apply {
            text = String.format(Locale.US, " %-6s %-18s %-6s %s", "TYPE", "PROCESS / APP", "STATE", "PACKAGE / THREAD")
            typeface = Typeface.MONOSPACE
            textSize = 11f
            setTextColor(Color.BLACK)
            setBackgroundColor(Color.parseColor("#39C5CF"))
            setPadding(dp(6), dp(3), dp(6), dp(3))
        }
        addView(colHeader)

        val scroll = ScrollView(context).apply {
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f)
        }
        processListContainer = LinearLayout(context).apply {
            orientation = VERTICAL
            setPadding(dp(4), dp(2), dp(4), dp(8))
        }
        scroll.addView(processListContainer)
        addView(scroll)

        Thread {
            val apps = DeviceInfoHelper.getInstalledApps(context)
            uiHandler.post {
                cachedApps = apps
                updateStats()
            }
        }.start()

        uiHandler.post(refreshRunnable)
    }

    fun cleanup() {
        uiHandler.removeCallbacks(refreshRunnable)
    }

    private fun appendColor(sb: SpannableStringBuilder, text: String, hex: String) {
        val start = sb.length
        sb.append(text)
        sb.setSpan(ForegroundColorSpan(Color.parseColor(hex)), start, sb.length, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
    }

    private fun updateStats() {
        val cores = DeviceInfoHelper.getCpuCoreStats()
        val mem = DeviceInfoHelper.getMemoryStats(context)
        val bat = DeviceInfoHelper.getBatteryStats(context)
        val sb = SpannableStringBuilder()

        for (c in cores) {
            val barWidth = 18
            val filled = ((c.usagePercent * barWidth) / 100).coerceIn(0, barWidth)
            val bar = "|".repeat(filled) + " ".repeat(barWidth - filled)
            val col = when {
                c.usagePercent >= 80 -> "#F85149"
                c.usagePercent >= 50 -> "#D29922"
                else -> "#3FB950"
            }
            appendColor(sb, String.format(Locale.US, "CPU%-2d [", c.coreIndex), "#33CCFF")
            appendColor(sb, bar, col)
            appendColor(sb, String.format(Locale.US, "] %3d%% %4dMHz\n", c.usagePercent, c.freqMhz), "#E6EDF3")
        }

        val memPct = if (mem.totalMb > 0) ((mem.usedMb * 100) / mem.totalMb).toInt() else 0
        val memFilled = ((memPct * 18) / 100).coerceIn(0, 18)
        val memBar = "|".repeat(memFilled) + " ".repeat(18 - memFilled)
        appendColor(sb, "Mem   [", "#33CCFF")
        appendColor(sb, memBar, "#3FB950")
        appendColor(
            sb,
            String.format(Locale.US, "] %.1fG/%.1fG (%d%%)\n", mem.usedMb / 1024.0, mem.totalMb / 1024.0, memPct),
            "#E6EDF3"
        )
        appendColor(
            sb,
            "Tasks: ${cachedApps.size} apps, ${Thread.activeCount()} threads | Load: ${DeviceInfoHelper.getLoadAverage()}\n",
            "#8B949E"
        )
        appendColor(
            sb,
            "Uptime: ${DeviceInfoHelper.getUptimeFormatted()} | Bat: ${bat.level}% (${bat.tempC}°C)",
            "#39C5CF"
        )
        metersTv.text = sb

        // Process / App rows
        processListContainer.removeAllViews()
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager

        val threads = Thread.getAllStackTraces().keys.toList()
            .filter { filterText.isEmpty() || it.name.contains(filterText, ignoreCase = true) }
            .take(12)

        for (t in threads) {
            val row = TextView(context).apply {
                typeface = Typeface.MONOSPACE
                textSize = 11f
                setTextColor(Color.parseColor("#3FB950"))
                setPadding(dp(4), dp(3), dp(4), dp(3))
                text = String.format(
                    Locale.US,
                    " %-6d %-18s %-6s %s",
                    t.id,
                    t.name.take(18),
                    t.state.name.take(5),
                    "arch-jvm-thread"
                )
            }
            processListContainer.addView(row)
        }

        val filteredApps = cachedApps
            .filter {
                filterText.isEmpty() ||
                    it.label.contains(filterText, ignoreCase = true) ||
                    it.packageName.contains(filterText, ignoreCase = true)
            }
            .let { list ->
                if (sortMode == 1) list.sortedBy { it.isSystem } else list
            }
            .take(60)

        for (app in filteredApps) {
            val row = TextView(context).apply {
                typeface = Typeface.MONOSPACE
                textSize = 11f
                setTextColor(if (app.isSystem) Color.parseColor("#8B949E") else Color.parseColor("#E6EDF3"))
                setPadding(dp(4), dp(4), dp(4), dp(4))
                text = String.format(
                    Locale.US,
                    " %-6s %-18s %-6s %s",
                    if (app.isSystem) "SYS" else "USR",
                    app.label.take(18),
                    "RUN",
                    app.packageName
                )
                setOnClickListener {
                    AlertDialog.Builder(context)
                        .setTitle(app.label)
                        .setMessage(app.packageName)
                        .setPositiveButton("Launch") { _, _ ->
                            DeviceInfoHelper.launchAndroidApp(context, app.packageName)
                        }
                        .setNeutralButton("Kill BG") { _, _ ->
                            am.killBackgroundProcesses(app.packageName)
                            Toast.makeText(context, "Sent kill signal to ${app.label}", Toast.LENGTH_SHORT).show()
                        }
                        .setNegativeButton("App Info") { _, _ ->
                            val i = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${app.packageName}"))
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            context.startActivity(i)
                        }
                        .show()
                }
            }
            processListContainer.addView(row)
        }
    }
}
