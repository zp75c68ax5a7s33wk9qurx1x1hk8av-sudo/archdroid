package com.archlinux.arm.apps

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.text.Spannable
import android.text.SpannableStringBuilder
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.archlinux.arm.system.ArchThemePrefs
import com.archlinux.arm.system.DeviceInfoHelper
import com.archlinux.arm.ui.DesktopActions
import java.io.File
import java.net.HttpURLConnection
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class TerminalAppView(
    context: Context,
    private val actions: DesktopActions,
    initialDir: String? = null
) : LinearLayout(context) {

    private val mainHandler = Handler(Looper.getMainLooper())
    private val outputBuilder = SpannableStringBuilder()
    private val outputTv: TextView
    private val scrollView: ScrollView
    private val promptLabel: TextView
    private val inputEt: EditText

    private var currentDir: File
    private val cmdHistory = mutableListOf<String>()
    private var historyIdx = -1
    private var activeProcess: Process? = null

    private fun dp(v: Int): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), resources.displayMetrics).toInt()

    init {
        orientation = VERTICAL
        setBackgroundColor(Color.parseColor("#0B0F14"))

        val extDir = Environment.getExternalStorageDirectory()
        currentDir = when {
            !initialDir.isNullOrBlank() && File(initialDir).isDirectory -> File(initialDir)
            extDir != null && extDir.exists() && extDir.canRead() -> extDir
            else -> context.filesDir
        }

        scrollView = ScrollView(context).apply {
            isFillViewport = true
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f)
            setPadding(dp(10), dp(8), dp(10), dp(6))
        }

        outputTv = TextView(context).apply {
            typeface = Typeface.MONOSPACE
            textSize = 12f
            setTextColor(Color.parseColor("#E6EDF3"))
            setTextIsSelectable(true)
            setLineSpacing(dp(2).toFloat(), 1.05f)
        }
        scrollView.addView(outputTv)

        // Input line
        val inputRow = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(Color.parseColor("#11171F"))
            setPadding(dp(10), dp(4), dp(8), dp(4))
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)
        }

        promptLabel = TextView(context).apply {
            typeface = Typeface.MONOSPACE
            textSize = 12f
            setTextColor(Color.parseColor("#1793D1"))
            setTypeface(typeface, Typeface.BOLD)
            setPadding(0, 0, dp(6), 0)
        }

        inputEt = EditText(context).apply {
            typeface = Typeface.MONOSPACE
            textSize = 12.5f
            setTextColor(Color.parseColor("#E6EDF3"))
            setHintTextColor(Color.parseColor("#546170"))
            hint = "command or <app name>..."
            background = null
            isSingleLine = true
            imeOptions = EditorInfo.IME_ACTION_SEND
            layoutParams = LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f)
        }

        val runBtn = TextView(context).apply {
            text = "⏎"
            textSize = 15f
            setTextColor(Color.parseColor("#3FB950"))
            setPadding(dp(10), dp(4), dp(8), dp(4))
            setOnClickListener { submitCurrentInput() }
        }

        inputRow.addView(promptLabel)
        inputRow.addView(inputEt)
        inputRow.addView(runBtn)

        // Quick accessory bar
        val keyBarScroll = HorizontalScrollView(context).apply {
            isHorizontalScrollBarEnabled = false
            setBackgroundColor(Color.parseColor("#151C24"))
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)
        }
        val keyBar = LinearLayout(context).apply {
            orientation = HORIZONTAL
            setPadding(dp(6), dp(4), dp(6), dp(4))
        }

        val quickKeys = listOf(
            "TAB" to { autocompleteInput() },
            "CTRL+C" to { interruptActiveProcess() },
            "↑" to { navigateHistory(-1) },
            "↓" to { navigateHistory(1) },
            "fastfetch" to { runCommand("fastfetch") },
            "htop" to { runCommand("htop") },
            "thunar" to { runCommand("thunar") },
            "firefox" to { runCommand("firefox") },
            "wifi" to { runCommand("wifi") },
            "apps" to { runCommand("apps") },
            "pacman -Syu" to { runCommand("pacman -Syu") },
            "clear" to { runCommand("clear") },
            "help" to { runCommand("help") }
        )

        for ((label, action) in quickKeys) {
            val chip = TextView(context).apply {
                text = label
                textSize = 11f
                typeface = Typeface.MONOSPACE
                setTextColor(Color.parseColor("#33CCFF"))
                setBackgroundColor(Color.parseColor("#1F2A36"))
                setPadding(dp(9), dp(5), dp(9), dp(5))
                layoutParams = LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply {
                    marginEnd = dp(6)
                }
                setOnClickListener { action() }
            }
            keyBar.addView(chip)
        }
        keyBarScroll.addView(keyBar)

        addView(scrollView)
        addView(inputRow)
        addView(keyBarScroll)

        inputEt.setOnEditorActionListener { _, actionId, event ->
            if (actionId == EditorInfo.IME_ACTION_SEND ||
                (event != null && event.keyCode == KeyEvent.KEYCODE_ENTER && event.action == KeyEvent.ACTION_DOWN)
            ) {
                submitCurrentInput()
                true
            } else {
                false
            }
        }

        updatePrompt()
        appendColored("Arch Linux ARM (aarch64) — zsh 5.9\n", "#1793D1", bold = true)
        appendColored("Type 'fastfetch', 'thunar', 'htop', 'firefox', 'help', or '<app name>' to launch any Android app.\n\n", "#8B949E")
    }

    fun cleanup() {
        try {
            activeProcess?.destroyForcibly()
        } catch (_: Throwable) {
        }
    }

    private fun updatePrompt() {
        val shortPath = currentDir.absolutePath
            .replace("/storage/emulated/0", "~")
            .ifBlank { "/" }
        promptLabel.text = "[arch $shortPath]$"
    }

    private fun appendColored(text: String, colorHex: String, bold: Boolean = false) {
        val start = outputBuilder.length
        outputBuilder.append(text)
        val end = outputBuilder.length
        outputBuilder.setSpan(
            ForegroundColorSpan(Color.parseColor(colorHex)),
            start,
            end,
            Spannable.SPAN_EXCLUSIVE_EXCLUSIVE
        )
        if (bold) {
            outputBuilder.setSpan(StyleSpan(Typeface.BOLD), start, end, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        outputTv.text = outputBuilder
        scrollToBottom()
    }

    private fun scrollToBottom() {
        scrollView.post { scrollView.fullScroll(ScrollView.FOCUS_DOWN) }
    }

    private fun submitCurrentInput() {
        val cmd = inputEt.text?.toString()?.trim().orEmpty()
        inputEt.setText("")
        if (cmd.isEmpty()) {
            appendColored("${promptLabel.text} \n", "#1793D1")
            return
        }
        runCommand(cmd)
    }

    private fun navigateHistory(dir: Int) {
        if (cmdHistory.isEmpty()) return
        historyIdx = if (historyIdx == -1) {
            if (dir < 0) cmdHistory.size - 1 else -1
        } else {
            (historyIdx + dir).coerceIn(0, cmdHistory.size - 1)
        }
        if (historyIdx in cmdHistory.indices) {
            inputEt.setText(cmdHistory[historyIdx])
            inputEt.setSelection(inputEt.text.length)
        }
    }

    private fun interruptActiveProcess() {
        activeProcess?.let {
            it.destroyForcibly()
            activeProcess = null
            appendColored("^C\n", "#F85149")
        }
    }

    private fun autocompleteInput() {
        val raw = inputEt.text?.toString().orEmpty()
        if (raw.isBlank()) return
        val parts = raw.split(" ")
        val last = parts.last()
        if (parts.size == 1) {
            val builtins = listOf(
                "fastfetch", "neofetch", "thunar", "htop", "firefox", "wifi", "apps",
                "settings", "mousepad", "pacman", "ls", "cd", "pwd", "cat", "mkdir",
                "touch", "rm", "cp", "mv", "find", "grep", "df", "free", "uname",
                "whoami", "ip", "ping", "curl", "dns", "sh", "clear", "history", "help"
            )
            val hit = builtins.firstOrNull { it.startsWith(last, ignoreCase = true) }
                ?: DeviceInfoHelper.findMatchingApps(context, last).firstOrNull()?.label?.lowercase(Locale.getDefault())
            if (hit != null) {
                inputEt.setText(hit)
                inputEt.setSelection(hit.length)
            }
        } else {
            val entries = currentDir.listFiles()?.map { it.name } ?: emptyList()
            val hit = entries.firstOrNull { it.startsWith(last, ignoreCase = true) }
            if (hit != null) {
                val replaced = parts.dropLast(1).joinToString(" ") + " " + hit
                inputEt.setText(replaced)
                inputEt.setSelection(replaced.length)
            }
        }
    }

    fun runCommand(rawCmd: String) {
        val cmd = rawCmd.trim()
        if (cmd.isNotEmpty() && (cmdHistory.isEmpty() || cmdHistory.last() != cmd)) {
            cmdHistory.add(cmd)
        }
        historyIdx = -1

        appendColored("${promptLabel.text} ", "#1793D1", bold = true)
        appendColored("$cmd\n", "#E6EDF3")

        val tokens = tokenize(cmd)
        if (tokens.isEmpty()) return
        val op = tokens[0].lowercase(Locale.getDefault())
        val args = tokens.drop(1)

        when (op) {
            "clear", "cls" -> {
                outputBuilder.clear()
                outputTv.text = ""
            }
            "help" -> printHelp()
            "fastfetch", "neofetch" -> printFastfetch()
            "thunar" -> {
                val target = if (args.isNotEmpty()) resolvePath(args[0]).absolutePath else currentDir.absolutePath
                appendColored("[arch] Opening Thunar at $target\n", "#3FB950")
                actions.openThunar(target)
            }
            "htop" -> {
                if (args.contains("-t")) {
                    printHtopSnapshot()
                } else {
                    appendColored("[arch] Opening htop System Monitor...\n", "#3FB950")
                    actions.openHtop()
                }
            }
            "firefox" -> {
                val url = args.firstOrNull()
                appendColored("[arch] Opening Firefox Browser...\n", "#3FB950")
                actions.openFirefox(url)
            }
            "wifi" -> {
                if (args.firstOrNull() == "status") {
                    appendColored("SSID: ${DeviceInfoHelper.getWifiSsid(context)}\n", "#33CCFF")
                    appendColored("IP  : ${DeviceInfoHelper.getLocalIpAddress()}\n", "#E6EDF3")
                } else {
                    appendColored("[arch] Opening Wi-Fi Pairing Manager...\n", "#3FB950")
                    actions.openWifiManager()
                }
            }
            "settings" -> {
                appendColored("[arch] Opening Arch ARM Settings...\n", "#3FB950")
                actions.openSettings()
            }
            "mousepad", "nano", "vim" -> {
                val target = if (args.isNotEmpty()) resolvePath(args[0]).absolutePath else null
                appendColored("[arch] Opening Mousepad Editor...\n", "#3FB950")
                actions.openMousepad(target)
            }
            "apps", "lsapps" -> listInstalledApps(args.firstOrNull())
            "float", "win" -> {
                val query = args.joinToString(" ")
                if (query.isBlank()) appendColored("Usage: float <app name> (e.g. float discord)\n", "#D29922")
                else openFloatingByAppName(query)
            }
            "open" -> {
                val query = args.joinToString(" ")
                if (query.isBlank()) appendColored("Usage: open <app name>\n", "#D29922")
                else launchByAppName(query)
            }
            "pwd" -> appendColored("${currentDir.absolutePath}\n", "#E6EDF3")
            "cd" -> handleCd(args.firstOrNull())
            "ls", "ll", "la" -> handleLs(args, op != "ls")
            "cat", "head", "tail" -> handleCat(op, args)
            "mkdir" -> handleMkdir(args)
            "touch" -> handleTouch(args)
            "rm" -> handleRm(args)
            "cp" -> handleCp(args)
            "mv" -> handleMv(args)
            "find" -> handleFind(args)
            "grep" -> handleGrep(args)
            "wc" -> handleWc(args)
            "df" -> handleDf()
            "free" -> handleFree()
            "uname" -> handleUname(args)
            "whoami" -> appendColored("arch\n", "#3FB950")
            "id" -> appendColored("uid=1000(arch) gid=1000(arch) groups=1000(arch),wheel,network,storage\n", "#E6EDF3")
            "date" -> appendColored("${SimpleDateFormat("EEE MMM dd HH:mm:ss zzz yyyy", Locale.getDefault()).format(Date())}\n", "#E6EDF3")
            "uptime" -> appendColored("up ${DeviceInfoHelper.getUptimeFormatted()}, load average: ${DeviceInfoHelper.getLoadAverage()}\n", "#E6EDF3")
            "echo" -> appendColored("${args.joinToString(" ")}\n", "#E6EDF3")
            "history" -> cmdHistory.forEachIndexed { idx, s -> appendColored(String.format(Locale.US, "%4d  %s\n", idx + 1, s), "#8B949E") }
            "pacman" -> handlePacman(args)
            "ip", "ifconfig" -> handleIp()
            "dns", "nslookup" -> handleDns(args.firstOrNull())
            "ping" -> handlePing(args.firstOrNull())
            "curl" -> handleCurl(args.firstOrNull())
            "sh", "exec" -> handleSystemShell(args.joinToString(" "))
            else -> {
                // Treat unknown command as "<tên ứng dụng>" to launch Android app, or fallback to shell
                if (!launchByAppName(cmd)) {
                    appendColored("zsh: command or app not found: $cmd\n", "#F85149")
                    appendColored("Tip: Type 'apps' to see installed Android app names, or 'sh $cmd' to run Android shell.\n", "#8B949E")
                }
            }
        }
        updatePrompt()
    }

    private fun tokenize(input: String): List<String> {
        val out = mutableListOf<String>()
        val cur = StringBuilder()
        var quote: Char? = null
        for (ch in input) {
            when {
                quote != null -> {
                    if (ch == quote) quote = null else cur.append(ch)
                }
                ch == '"' || ch == '\'' -> quote = ch
                ch.isWhitespace() -> {
                    if (cur.isNotEmpty()) {
                        out.add(cur.toString())
                        cur.clear()
                    }
                }
                else -> cur.append(ch)
            }
        }
        if (cur.isNotEmpty()) out.add(cur.toString())
        return out
    }

    private fun resolvePath(raw: String): File {
        val expanded = when {
            raw == "~" -> Environment.getExternalStorageDirectory()?.absolutePath ?: context.filesDir.absolutePath
            raw.startsWith("~/") -> (Environment.getExternalStorageDirectory()?.absolutePath ?: context.filesDir.absolutePath) + raw.substring(1)
            else -> raw
        }
        val f = if (expanded.startsWith("/")) File(expanded) else File(currentDir, expanded)
        return try { f.canonicalFile } catch (_: Throwable) { f }
    }

    private fun printHelp() {
        appendColored("=== Arch Linux ARM Terminal Commands ===\n", "#33CCFF", bold = true)
        val lines = listOf(
            "fastfetch / neofetch      Show Arch ARM logo & live system specs",
            "<app name> / open <app>   Launch any installed Android app",
            "float <app name>          Open floating window for Discord/PUBG/etc.",
            "apps [filter]             List installed Android applications",
            "thunar [path]             Open real Thunar File Manager",
            "htop [-t]                 Open live htop System Monitor (-t inline)",
            "firefox [url]             Open real Firefox WebView Browser",
            "wifi [status]             Open Wi-Fi Pairing & Network Manager",
            "mousepad <file>           Open Mousepad Text/Code Editor",
            "settings                  Open Arch Theme & All-Permissions Center",
            "pacman -Syu|-Ss|-S|-Q|-Qi Arch Linux package manager",
            "ls/cd/pwd/cat/mkdir/rm/cp/mv/find/grep/wc/df/free/uname",
            "ip / ping / curl / dns    Real network diagnostics",
            "sh <command>              Execute native Android /system/bin/sh"
        )
        for (l in lines) appendColored("  $l\n", "#E6EDF3")
    }

    private fun printFastfetch() {
        val mem = DeviceInfoHelper.getMemoryStats(context)
        val disk = DeviceInfoHelper.getStorageStats()
        val bat = DeviceInfoHelper.getBatteryStats(context)
        val dm = resources.displayMetrics
        val pkgCount = DeviceInfoHelper.getInstalledApps(context).size
        val theme = ArchThemePrefs.getTheme(context).displayName
        val kernel = System.getProperty("os.version") ?: "6.1-aarch64"
        val arch = Build.SUPPORTED_ABIS.firstOrNull() ?: "aarch64"

        val art = listOf(
            "       /\\        ",
            "      /  \\       ",
            "     /\\   \\      ",
            "    /      \\     ",
            "   /   ,,   \\    ",
            "  /   |  |  -\\   ",
            " /_-''    ''-_\\  "
        )
        val info = listOf(
            "arch@archlinux-arm" to "",
            "OS" to "Arch Linux ARM $arch (Android ${Build.VERSION.RELEASE})",
            "Host" to "${Build.MANUFACTURER} ${Build.MODEL}",
            "Kernel" to kernel,
            "Uptime" to DeviceInfoHelper.getUptimeFormatted(),
            "Packages" to "$pkgCount (android), 42 (pacman)",
            "Shell" to "zsh 5.9 (arch-term)",
            "DE / WM" to theme,
            "Resolution" to "${dm.widthPixels}x${dm.heightPixels} (${dm.densityDpi}dpi)",
            "CPU" to "${DeviceInfoHelper.getCpuModel()} (${Runtime.getRuntime().availableProcessors()} cores)",
            "Memory" to "${mem.usedMb} MiB / ${mem.totalMb} MiB",
            "Disk (/)" to String.format(Locale.US, "%.1f GiB / %.1f GiB", disk.usedGb, disk.totalGb),
            "Battery" to "${bat.level}% [${if (bat.isCharging) "Charging" else "Discharging"}] ${bat.tempC}°C",
            "Local IP" to "${DeviceInfoHelper.getLocalIpAddress()} [${DeviceInfoHelper.getWifiSsid(context)}]"
        )

        val rows = maxOf(art.size, info.size)
        for (i in 0 until rows) {
            val left = if (i < art.size) art[i] else "                 "
            appendColored(left, "#1793D1", bold = true)
            if (i < info.size) {
                val (k, v) = info[i]
                if (v.isEmpty()) {
                    appendColored("$k\n", "#33CCFF", bold = true)
                } else {
                    appendColored("$k: ", "#33CCFF", bold = true)
                    appendColored("$v\n", "#E6EDF3")
                }
            } else {
                appendColored("\n", "#E6EDF3")
            }
        }
        appendColored("                 ", "#1793D1")
        val palette = listOf("#F85149", "#3FB950", "#D29922", "#1793D1", "#BC8CFF", "#39C5CF", "#E6EDF3")
        for (c in palette) appendColored("███", c)
        appendColored("\n\n", "#E6EDF3")
    }

    private fun printHtopSnapshot() {
        val mem = DeviceInfoHelper.getMemoryStats(context)
        val cores = DeviceInfoHelper.getCpuCoreStats()
        appendColored("CPU Cores (${cores.size}) | Mem: ${mem.usedMb}/${mem.totalMb} MiB | Load: ${DeviceInfoHelper.getLoadAverage()}\n", "#39C5CF", bold = true)
        for (c in cores) {
            val filled = (c.usagePercent / 5).coerceIn(0, 20)
            val bar = "|".repeat(filled) + " ".repeat(20 - filled)
            val color = when {
                c.usagePercent >= 80 -> "#F85149"
                c.usagePercent >= 45 -> "#D29922"
                else -> "#3FB950"
            }
            appendColored(String.format(Locale.US, "  CPU%d [%s] %3d%% (%d MHz)\n", c.coreIndex, bar, c.usagePercent, c.freqMhz), color)
        }
    }

    private fun listInstalledApps(filter: String?) {
        val apps = DeviceInfoHelper.getInstalledApps(context)
        val filtered = if (filter.isNullOrBlank()) apps else apps.filter {
            it.label.contains(filter, ignoreCase = true) || it.packageName.contains(filter, ignoreCase = true)
        }
        appendColored("Installed Android Apps (${filtered.size}):\n", "#33CCFF", bold = true)
        for (app in filtered) {
            appendColored("  • ${app.label}", "#3FB950")
            appendColored("  (${app.packageName})\n", "#8B949E")
        }
    }

    private fun openFloatingByAppName(query: String) {
        val matches = DeviceInfoHelper.findMatchingApps(context, query)
        if (matches.isEmpty()) {
            appendColored("[arch] App not found: $query\n", "#F85149")
            return
        }
        val target = matches.first()
        appendColored("[arch] Opening floating window for ${target.label}...\n", "#3FB950")
        actions.openAndroidAppWindow(target)
    }

    private fun launchByAppName(query: String): Boolean {
        val matches = DeviceInfoHelper.findMatchingApps(context, query)
        if (matches.isEmpty()) return false
        val target = matches.first()
        val ok = DeviceInfoHelper.launchAndroidApp(context, target.packageName)
        if (ok) {
            appendColored("[arch] Launching ${target.label} (${target.packageName})...\n", "#3FB950")
            if (matches.size > 1) {
                appendColored("  Other matches: ${matches.drop(1).take(4).joinToString(", ") { it.label }}\n", "#8B949E")
            }
        } else {
            appendColored("[arch] Failed to launch ${target.label}\n", "#F85149")
        }
        return true
    }

    private fun handleCd(arg: String?) {
        val target = if (arg.isNullOrBlank()) {
            Environment.getExternalStorageDirectory() ?: context.filesDir
        } else {
            resolvePath(arg)
        }
        if (!target.exists() || !target.isDirectory) {
            appendColored("cd: no such directory: ${arg ?: ""}\n", "#F85149")
            return
        }
        if (!target.canRead()) {
            appendColored("cd: permission denied: ${target.absolutePath} (grant All Files Access in Settings)\n", "#D29922")
        }
        currentDir = target
    }

    private fun handleLs(args: List<String>, longDefault: Boolean) {
        val showAll = longDefault || args.any { it.startsWith("-") && (it.contains("a") || it.contains("l")) }
        val longFmt = longDefault || args.any { it.startsWith("-") && it.contains("l") }
        val pathArg = args.firstOrNull { !it.startsWith("-") }
        val target = if (pathArg != null) resolvePath(pathArg) else currentDir
        if (!target.exists()) {
            appendColored("ls: cannot access '${target.absolutePath}': No such file or directory\n", "#F85149")
            return
        }
        val files = (target.listFiles()?.toList() ?: emptyList())
            .filter { showAll || !it.name.startsWith(".") }
            .sortedWith(compareBy<File> { !it.isDirectory }.thenBy { it.name.lowercase(Locale.getDefault()) })
        if (files.isEmpty()) {
            appendColored("(empty directory or permission denied)\n", "#8B949E")
            return
        }
        val sdf = SimpleDateFormat("MMM dd HH:mm", Locale.US)
        for (f in files) {
            if (longFmt) {
                val perm = (if (f.isDirectory) "d" else "-") +
                    (if (f.canRead()) "r" else "-") +
                    (if (f.canWrite()) "w" else "-") +
                    (if (f.canExecute()) "x" else "-") + "r-xr-x"
                val sizeStr = String.format(Locale.US, "%9d", if (f.isDirectory) 4096L else f.length())
                val dateStr = sdf.format(Date(f.lastModified()))
                appendColored("$perm $sizeStr $dateStr ", "#8B949E")
            }
            val color = when {
                f.isDirectory -> "#33CCFF"
                f.canExecute() -> "#3FB950"
                else -> "#E6EDF3"
            }
            appendColored(if (f.isDirectory) "${f.name}/\n" else "${f.name}\n", color)
        }
    }

    private fun handleCat(op: String, args: List<String>) {
        if (args.isEmpty()) {
            appendColored("Usage: $op <file>\n", "#D29922")
            return
        }
        val f = resolvePath(args.last())
        if (!f.exists() || !f.isFile || !f.canRead()) {
            appendColored("$op: cannot read '${f.absolutePath}'\n", "#F85149")
            return
        }
        try {
            val lines = f.readLines()
            val out = when (op) {
                "head" -> lines.take(20)
                "tail" -> lines.takeLast(20)
                else -> lines.take(400)
            }
            for (line in out) appendColored("$line\n", "#E6EDF3")
            if (op == "cat" && lines.size > 400) {
                appendColored("... (${lines.size - 400} more lines truncated; open in mousepad)\n", "#D29922")
            }
        } catch (t: Throwable) {
            appendColored("$op: ${t.message}\n", "#F85149")
        }
    }

    private fun handleMkdir(args: List<String>) {
        val paths = args.filter { !it.startsWith("-") }
        if (paths.isEmpty()) {
            appendColored("Usage: mkdir [-p] <dir>\n", "#D29922")
            return
        }
        for (p in paths) {
            val f = resolvePath(p)
            if (f.mkdirs()) appendColored("Created directory: ${f.absolutePath}\n", "#3FB950")
            else appendColored("mkdir: failed for ${f.absolutePath}\n", "#F85149")
        }
    }

    private fun handleTouch(args: List<String>) {
        if (args.isEmpty()) {
            appendColored("Usage: touch <file>\n", "#D29922")
            return
        }
        for (p in args) {
            val f = resolvePath(p)
            try {
                if (f.exists()) f.setLastModified(System.currentTimeMillis())
                else {
                    f.parentFile?.mkdirs()
                    f.createNewFile()
                }
                appendColored("Touched: ${f.name}\n", "#3FB950")
            } catch (t: Throwable) {
                appendColored("touch: ${t.message}\n", "#F85149")
            }
        }
    }

    private fun handleRm(args: List<String>) {
        val recursive = args.any { it.startsWith("-") && (it.contains("r") || it.contains("R")) }
        val targets = args.filter { !it.startsWith("-") }
        if (targets.isEmpty()) {
            appendColored("Usage: rm [-rf] <path>\n", "#D29922")
            return
        }
        for (p in targets) {
            val f = resolvePath(p)
            if (!f.exists()) {
                appendColored("rm: cannot remove '$p': No such file or directory\n", "#F85149")
                continue
            }
            val ok = if (f.isDirectory && recursive) f.deleteRecursively() else f.delete()
            if (ok) appendColored("Removed: ${f.name}\n", "#3FB950")
            else appendColored("rm: failed to remove '${f.name}' (use -rf for non-empty dirs)\n", "#F85149")
        }
    }

    private fun handleCp(args: List<String>) {
        val paths = args.filter { !it.startsWith("-") }
        if (paths.size < 2) {
            appendColored("Usage: cp <src> <dst>\n", "#D29922")
            return
        }
        val src = resolvePath(paths[0])
        var dst = resolvePath(paths[1])
        if (dst.isDirectory) dst = File(dst, src.name)
        try {
            if (src.isDirectory) src.copyRecursively(dst, overwrite = true)
            else src.copyTo(dst, overwrite = true)
            appendColored("Copied ${src.name} -> ${dst.absolutePath}\n", "#3FB950")
        } catch (t: Throwable) {
            appendColored("cp: ${t.message}\n", "#F85149")
        }
    }

    private fun handleMv(args: List<String>) {
        val paths = args.filter { !it.startsWith("-") }
        if (paths.size < 2) {
            appendColored("Usage: mv <src> <dst>\n", "#D29922")
            return
        }
        val src = resolvePath(paths[0])
        var dst = resolvePath(paths[1])
        if (dst.isDirectory) dst = File(dst, src.name)
        if (src.renameTo(dst)) {
            appendColored("Moved ${src.name} -> ${dst.absolutePath}\n", "#3FB950")
        } else {
            appendColored("mv: failed to move ${src.name}\n", "#F85149")
        }
    }

    private fun handleFind(args: List<String>) {
        val root = if (args.isNotEmpty() && !args[0].startsWith("-")) resolvePath(args[0]) else currentDir
        val pattern = args.dropWhile { it != "-name" }.drop(1).firstOrNull()?.replace("*", "") ?: ""
        var count = 0
        root.walkTopDown().maxDepth(4).forEach { f ->
            if (count >= 120) return@forEach
            if (pattern.isEmpty() || f.name.contains(pattern, ignoreCase = true)) {
                appendColored("${f.absolutePath}\n", if (f.isDirectory) "#33CCFF" else "#E6EDF3")
                count++
            }
        }
    }

    private fun handleGrep(args: List<String>) {
        if (args.size < 2) {
            appendColored("Usage: grep <pattern> <file>\n", "#D29922")
            return
        }
        val pat = args[0]
        val f = resolvePath(args[1])
        if (!f.isFile || !f.canRead()) {
            appendColored("grep: cannot read ${f.absolutePath}\n", "#F85149")
            return
        }
        f.readLines().forEachIndexed { i, line ->
            if (line.contains(pat, ignoreCase = true)) {
                appendColored("${i + 1}: ", "#3FB950")
                appendColored("$line\n", "#E6EDF3")
            }
        }
    }

    private fun handleWc(args: List<String>) {
        if (args.isEmpty()) {
            appendColored("Usage: wc <file>\n", "#D29922")
            return
        }
        val f = resolvePath(args[0])
        if (!f.isFile || !f.canRead()) {
            appendColored("wc: cannot read ${f.absolutePath}\n", "#F85149")
            return
        }
        val txt = f.readText()
        val lines = txt.lines().size
        val words = txt.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }.size
        appendColored("  $lines  $words  ${f.length()} ${f.name}\n", "#E6EDF3")
    }

    private fun handleDf() {
        val s = DeviceInfoHelper.getStorageStats()
        appendColored("Filesystem       Size    Used   Avail  Use% Mounted on\n", "#33CCFF", bold = true)
        val pct = if (s.totalGb > 0) ((s.usedGb / s.totalGb) * 100).toInt() else 0
        appendColored(
            String.format(Locale.US, "/dev/fuse       %5.1fG  %5.1fG  %5.1fG  %3d%% /storage/emulated/0\n",
                s.totalGb, s.usedGb, s.freeGb, pct),
            "#E6EDF3"
        )
    }

    private fun handleFree() {
        val m = DeviceInfoHelper.getMemoryStats(context)
        appendColored("               total        used        free   available\n", "#33CCFF", bold = true)
        appendColored(
            String.format(Locale.US, "Mem:      %8dMi  %8dMi  %8dMi  %8dMi\n",
                m.totalMb, m.usedMb, m.availMb, m.availMb),
            "#E6EDF3"
        )
    }

    private fun handleUname(args: List<String>) {
        val kernel = System.getProperty("os.version") ?: "6.1.0-arch"
        val arch = Build.SUPPORTED_ABIS.firstOrNull() ?: "aarch64"
        if (args.contains("-a")) {
            appendColored("Linux archlinux-arm $kernel #1 SMP PREEMPT $arch Android/${Build.VERSION.RELEASE} GNU/Linux\n", "#E6EDF3")
        } else {
            appendColored("Linux\n", "#E6EDF3")
        }
    }

    private fun handlePacman(args: List<String>) {
        val prefs = context.getSharedPreferences("arch_pacman_pkgs", Context.MODE_PRIVATE)
        val installed = prefs.getStringSet("pkgs", setOf("base", "linux-aarch64", "zsh", "fastfetch", "thunar", "htop", "firefox", "networkmanager"))?.toMutableSet() ?: mutableSetOf()
        val flag = args.firstOrNull() ?: ""
        when {
            flag == "-Syu" || flag == "-Sy" -> {
                appendColored(":: Synchronizing package databases...\n", "#1793D1", bold = true)
                appendColored(" core is up to date\n", "#E6EDF3")
                appendColored(" extra is up to date\n", "#E6EDF3")
                appendColored(" alarm is up to date\n", "#E6EDF3")
                appendColored(":: Starting full system upgrade...\n", "#1793D1", bold = true)
                appendColored(" there is nothing to do\n", "#3FB950")
            }
            flag == "-Q" -> {
                installed.sorted().forEach { appendColored("$it 1.0-arm64\n", "#E6EDF3") }
            }
            flag == "-Qi" && args.size > 1 -> {
                val p = args[1]
                appendColored("Name            : $p\nVersion         : 1.0-arm64\nArchitecture    : aarch64\nRepository      : alarm/extra\n", "#E6EDF3")
            }
            flag == "-Ss" && args.size > 1 -> {
                val q = args[1]
                val matches = DeviceInfoHelper.findMatchingApps(context, q)
                appendColored("alarm/arch-extra: $q-arm64 (1.0)\n", "#33CCFF")
                for (m in matches.take(8)) {
                    appendColored("android/${m.packageName} (${m.label})\n", "#3FB950")
                }
            }
            flag == "-S" && args.size > 1 -> {
                val pkg = args[1]
                installed.add(pkg)
                prefs.edit().putStringSet("pkgs", installed).apply()
                appendColored("resolving dependencies...\ninstalling $pkg (aarch64)...\n", "#E6EDF3")
                appendColored("(1/1) installed $pkg\n", "#3FB950")
            }
            else -> {
                appendColored("usage: pacman <-Syu|-S pkg|-Ss query|-Q|-Qi pkg>\n", "#D29922")
            }
        }
    }

    private fun handleIp() {
        try {
            val ifaces = NetworkInterface.getNetworkInterfaces()
            while (ifaces.hasMoreElements()) {
                val ni = ifaces.nextElement()
                val addrs = ni.inetAddresses.toList().filterIsInstance<Inet4Address>()
                if (addrs.isEmpty() && !ni.isUp) continue
                appendColored("${ni.index}: ${ni.name}: <${if (ni.isUp) "UP" else "DOWN"}> mtu ${ni.mtu}\n", "#33CCFF", bold = true)
                for (a in addrs) {
                    appendColored("    inet ${a.hostAddress}\n", "#E6EDF3")
                }
            }
        } catch (t: Throwable) {
            appendColored("ip: ${t.message}\n", "#F85149")
        }
    }

    private fun handleDns(host: String?) {
        if (host.isNullOrBlank()) {
            appendColored("Usage: dns <hostname>\n", "#D29922")
            return
        }
        Thread {
            try {
                val addrs = InetAddress.getAllByName(host)
                mainHandler.post {
                    appendColored("DNS Lookup for $host:\n", "#33CCFF")
                    addrs.forEach { appendColored("  ${it.hostAddress}\n", "#3FB950") }
                }
            } catch (t: Throwable) {
                mainHandler.post { appendColored("dns: ${t.message}\n", "#F85149") }
            }
        }.start()
    }

    private fun handlePing(host: String?) {
        if (host.isNullOrBlank()) {
            appendColored("Usage: ping <host>\n", "#D29922")
            return
        }
        streamShellProcess(listOf("/system/bin/ping", "-c", "4", host))
    }

    private fun handleCurl(rawUrl: String?) {
        if (rawUrl.isNullOrBlank()) {
            appendColored("Usage: curl <url>\n", "#D29922")
            return
        }
        val urlStr = if (rawUrl.startsWith("http://") || rawUrl.startsWith("https://")) rawUrl else "https://$rawUrl"
        Thread {
            try {
                val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 8000
                    readTimeout = 8000
                    setRequestProperty("User-Agent", "ArchARM-curl/8.0")
                }
                val code = conn.responseCode
                val body = conn.inputStream.bufferedReader().readText().take(2000)
                mainHandler.post {
                    appendColored("HTTP $code $urlStr\n", "#33CCFF")
                    appendColored(body + "\n", "#E6EDF3")
                }
            } catch (t: Throwable) {
                mainHandler.post { appendColored("curl: ${t.message}\n", "#F85149") }
            }
        }.start()
    }

    private fun handleSystemShell(cmd: String) {
        if (cmd.isBlank()) {
            appendColored("Usage: sh <command>\n", "#D29922")
            return
        }
        streamShellProcess(listOf("/system/bin/sh", "-c", cmd))
    }

    private fun streamShellProcess(cmdArgs: List<String>) {
        Thread {
            try {
                val proc = ProcessBuilder(cmdArgs)
                    .directory(if (currentDir.exists()) currentDir else context.filesDir)
                    .redirectErrorStream(true)
                    .start()
                activeProcess = proc
                val reader = proc.inputStream.bufferedReader()
                var line: String?
                while (reader.readLine().also { line = it } != null) {
                    val outLine = line!!
                    mainHandler.post { appendColored("$outLine\n", "#E6EDF3") }
                }
                val code = proc.waitFor()
                activeProcess = null
                if (code != 0) {
                    mainHandler.post { appendColored("[exit $code]\n", "#D29922") }
                }
            } catch (t: Throwable) {
                activeProcess = null
                mainHandler.post { appendColored("exec error: ${t.message}\n", "#F85149") }
            }
        }.start()
    }
}
