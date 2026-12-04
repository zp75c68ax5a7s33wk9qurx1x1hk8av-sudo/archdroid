package com.archlinux.arm.apps

import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.os.Environment
import android.text.Editable
import android.text.TextWatcher
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.webkit.MimeTypeMap
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.FileProvider
import com.archlinux.arm.R
import com.archlinux.arm.system.ArchThemePrefs
import com.archlinux.arm.system.PermissionHelper
import com.archlinux.arm.system.WallpaperPreset
import com.archlinux.arm.ui.DesktopActions
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class ThunarAppView(
    context: Context,
    private val actions: DesktopActions,
    initialPath: String? = null
) : LinearLayout(context) {

    private val backStack = ArrayDeque<File>()
    private val forwardStack = ArrayDeque<File>()
    private var currentDir: File
    private var searchQuery: String = ""

    private var clipboardFile: File? = null
    private var clipboardCut: Boolean = false

    private val permBanner: LinearLayout
    private val pathBtn: TextView
    private val pasteBtn: TextView
    private val statusTv: TextView
    private val listContainer: LinearLayout

    private fun dp(v: Int): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), resources.displayMetrics).toInt()

    init {
        orientation = VERTICAL
        setBackgroundColor(Color.parseColor("#11171D"))

        val ext = Environment.getExternalStorageDirectory()
        currentDir = when {
            !initialPath.isNullOrBlank() && File(initialPath).isDirectory -> File(initialPath)
            ext != null && ext.exists() -> ext
            else -> context.filesDir
        }

        // Storage permission banner (shown if All Files Access missing)
        permBanner = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(Color.parseColor("#1E3A5F"))
            setPadding(dp(10), dp(6), dp(10), dp(6))
            val msg = TextView(context).apply {
                text = "Grant 'All Files Access' to manage /sdcard files"
                textSize = 11.5f
                setTextColor(Color.parseColor("#E6EDF3"))
                layoutParams = LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f)
            }
            val grantBtn = TextView(context).apply {
                text = "GRANT"
                textSize = 11f
                setTextColor(Color.WHITE)
                setBackgroundColor(Color.parseColor("#1793D1"))
                setPadding(dp(10), dp(5), dp(10), dp(5))
                setOnClickListener { PermissionHelper.openAllFilesAccessSettings(context) }
            }
            addView(msg)
            addView(grantBtn)
        }
        addView(permBanner)

        // Navigation Toolbar
        val toolbar = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(Color.parseColor("#182028"))
            setPadding(dp(6), dp(5), dp(6), dp(5))
        }

        fun navBtn(label: String, onClick: () -> Unit): TextView = TextView(context).apply {
            text = label
            textSize = 13f
            typeface = Typeface.MONOSPACE
            setTextColor(Color.parseColor("#E6EDF3"))
            setBackgroundColor(Color.parseColor("#232E39"))
            gravity = Gravity.CENTER
            setPadding(dp(8), dp(5), dp(8), dp(5))
            layoutParams = LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply {
                marginEnd = dp(4)
            }
            setOnClickListener { onClick() }
        }

        pathBtn = TextView(context).apply {
            textSize = 12f
            typeface = Typeface.MONOSPACE
            setTextColor(Color.parseColor("#33CCFF"))
            setBackgroundColor(Color.parseColor("#0E1419"))
            setPadding(dp(8), dp(6), dp(8), dp(6))
            maxLines = 1
            layoutParams = LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = dp(4)
            }
            setOnClickListener { promptGoToPath() }
        }

        pasteBtn = navBtn("Paste") { performPaste() }.apply {
            setTextColor(Color.parseColor("#3FB950"))
            visibility = View.GONE
        }

        toolbar.addView(navBtn("◀") { goBack() })
        toolbar.addView(navBtn("▶") { goForward() })
        toolbar.addView(navBtn("▲") { goUp() })
        toolbar.addView(pathBtn)
        toolbar.addView(navBtn("↻") { refresh() })
        toolbar.addView(navBtn("+Dir") { promptCreate(isDir = true) })
        toolbar.addView(navBtn("+File") { promptCreate(isDir = false) })
        toolbar.addView(pasteBtn)
        addView(toolbar)

        // Places bar + Search
        val placesScroll = HorizontalScrollView(context).apply {
            isHorizontalScrollBarEnabled = false
            setBackgroundColor(Color.parseColor("#141B22"))
        }
        val placesRow = LinearLayout(context).apply {
            orientation = HORIZONTAL
            setPadding(dp(6), dp(4), dp(6), dp(4))
        }

        val sdRoot = Environment.getExternalStorageDirectory()
        val places = listOf(
            "Internal" to (sdRoot ?: context.filesDir),
            "Downloads" to File(sdRoot, "Download"),
            "Pictures" to File(sdRoot, "Pictures"),
            "DCIM" to File(sdRoot, "DCIM"),
            "Documents" to File(sdRoot, "Documents"),
            "Music" to File(sdRoot, "Music"),
            "App Home" to context.filesDir,
            "Root /" to File("/")
        )
        for ((name, dir) in places) {
            val chip = TextView(context).apply {
                text = name
                textSize = 11f
                setTextColor(Color.parseColor("#C9D1D9"))
                setBackgroundColor(Color.parseColor("#1E2833"))
                setPadding(dp(9), dp(4), dp(9), dp(4))
                layoutParams = LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply {
                    marginEnd = dp(6)
                }
                setOnClickListener { navigateTo(dir) }
            }
            placesRow.addView(chip)
        }
        placesScroll.addView(placesRow)
        addView(placesScroll)

        // Search filter input
        val searchEt = EditText(context).apply {
            hint = "Filter files in current folder..."
            textSize = 12f
            setTextColor(Color.parseColor("#E6EDF3"))
            setHintTextColor(Color.parseColor("#6E7681"))
            setBackgroundColor(Color.parseColor("#0D1218"))
            setPadding(dp(10), dp(6), dp(10), dp(6))
            isSingleLine = true
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    searchQuery = s?.toString()?.trim().orEmpty()
                    refresh()
                }
                override fun afterTextChanged(s: Editable?) {}
            })
        }
        addView(searchEt)

        // File list scroll
        val scroll = ScrollView(context).apply {
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f)
        }
        listContainer = LinearLayout(context).apply {
            orientation = VERTICAL
            setPadding(dp(4), dp(4), dp(4), dp(8))
        }
        scroll.addView(listContainer)
        addView(scroll)

        statusTv = TextView(context).apply {
            textSize = 11f
            typeface = Typeface.MONOSPACE
            setTextColor(Color.parseColor("#8B949E"))
            setBackgroundColor(Color.parseColor("#161D24"))
            setPadding(dp(10), dp(5), dp(10), dp(5))
        }
        addView(statusTv)

        refresh()
    }

    fun navigateTo(dir: File, recordHistory: Boolean = true) {
        if (!dir.exists()) {
            Toast.makeText(context, "Directory does not exist: ${dir.absolutePath}", Toast.LENGTH_SHORT).show()
            return
        }
        if (recordHistory && currentDir.absolutePath != dir.absolutePath) {
            backStack.addLast(currentDir)
            forwardStack.clear()
        }
        currentDir = dir
        refresh()
    }

    private fun goBack() {
        val prev = backStack.removeLastOrNull() ?: return
        forwardStack.addLast(currentDir)
        currentDir = prev
        refresh()
    }

    private fun goForward() {
        val next = forwardStack.removeLastOrNull() ?: return
        backStack.addLast(currentDir)
        currentDir = next
        refresh()
    }

    private fun goUp() {
        val parent = currentDir.parentFile ?: return
        navigateTo(parent)
    }

    fun refresh() {
        permBanner.visibility = if (PermissionHelper.hasAllFilesAccess(context)) View.GONE else View.VISIBLE
        pasteBtn.visibility = if (clipboardFile != null) View.VISIBLE else View.GONE
        pathBtn.text = currentDir.absolutePath

        listContainer.removeAllViews()
        val rawFiles = currentDir.listFiles()?.toList()
        if (rawFiles == null) {
            statusTv.text = "Cannot read ${currentDir.absolutePath} (check All Files Access)"
            val emptyTv = TextView(context).apply {
                text = "Permission denied or unreadable directory.\nTap GRANT above or choose 'App Home' / 'Internal'."
                setTextColor(Color.parseColor("#D29922"))
                setPadding(dp(16), dp(20), dp(16), dp(20))
            }
            listContainer.addView(emptyTv)
            return
        }

        val items = rawFiles
            .filter { searchQuery.isEmpty() || it.name.contains(searchQuery, ignoreCase = true) }
            .sortedWith(compareBy<File> { !it.isDirectory }.thenBy { it.name.lowercase(Locale.getDefault()) })

        val sdf = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US)
        for (file in items) {
            val row = LinearLayout(context).apply {
                orientation = HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(8), dp(8), dp(6), dp(8))
                setBackgroundColor(Color.parseColor("#161D24"))
                layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
                    bottomMargin = dp(2)
                }
            }

            val icon = ImageView(context).apply {
                setImageResource(if (file.isDirectory) R.drawable.ic_folder else R.drawable.ic_file)
                layoutParams = LayoutParams(dp(22), dp(22)).apply { marginEnd = dp(10) }
            }

            val infoCol = LinearLayout(context).apply {
                orientation = VERTICAL
                layoutParams = LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f)
            }
            val nameTv = TextView(context).apply {
                text = file.name
                textSize = 13f
                setTextColor(if (file.isDirectory) Color.parseColor("#33CCFF") else Color.parseColor("#E6EDF3"))
                maxLines = 1
            }
            val metaTv = TextView(context).apply {
                val sizeStr = if (file.isDirectory) {
                    val count = file.listFiles()?.size ?: 0
                    "$count items"
                } else {
                    formatSize(file.length())
                }
                text = "$sizeStr  •  ${sdf.format(Date(file.lastModified()))}"
                textSize = 10.5f
                setTextColor(Color.parseColor("#8B949E"))
            }
            infoCol.addView(nameTv)
            infoCol.addView(metaTv)

            val moreBtn = TextView(context).apply {
                text = "⋮"
                textSize = 16f
                setTextColor(Color.parseColor("#8B949E"))
                setPadding(dp(12), dp(4), dp(10), dp(4))
                setOnClickListener { showItemMenu(file) }
            }

            row.addView(icon)
            row.addView(infoCol)
            row.addView(moreBtn)

            row.setOnClickListener {
                if (file.isDirectory) navigateTo(file) else openFile(file)
            }
            row.setOnLongClickListener {
                showItemMenu(file)
                true
            }
            listContainer.addView(row)
        }

        val dirsCount = items.count { it.isDirectory }
        val filesCount = items.size - dirsCount
        statusTv.text = "${items.size} items ($dirsCount folders, $filesCount files) | ${currentDir.absolutePath}"
    }

    private fun openFile(file: File) {
        val ext = file.extension.lowercase(Locale.getDefault())
        val textExts = setOf("txt", "md", "json", "xml", "kt", "java", "py", "sh", "conf", "cfg", "ini", "log", "yaml", "yml", "html", "css", "js")
        if (ext in textExts || file.length() < 64 * 1024 && ext.isEmpty()) {
            actions.openMousepad(file.absolutePath)
            return
        }
        try {
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            val mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "*/*"
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, mime)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        } catch (_: Throwable) {
            actions.openMousepad(file.absolutePath)
        }
    }

    private fun showItemMenu(file: File) {
        val options = mutableListOf(
            if (file.isDirectory) "Open Folder" else "Open",
            "Copy",
            "Cut",
            "Rename",
            "Delete",
            "Properties"
        )
        if (!file.isDirectory) {
            options.add(1, "Edit in Mousepad")
            val ext = file.extension.lowercase(Locale.getDefault())
            if (ext in setOf("jpg", "jpeg", "png", "webp")) {
                options.add(2, "Set as Desktop Wallpaper")
            }
        } else {
            options.add(1, "Open Terminal Here")
        }

        AlertDialog.Builder(context)
            .setTitle(file.name)
            .setItems(options.toTypedArray()) { _, which ->
                when (options[which]) {
                    "Open Folder", "Open" -> if (file.isDirectory) navigateTo(file) else openFile(file)
                    "Edit in Mousepad" -> actions.openMousepad(file.absolutePath)
                    "Set as Desktop Wallpaper" -> {
                        if (ArchThemePrefs.saveCustomWallpaperFromFile(context, file)) {
                            actions.applyWallpaper(WallpaperPreset.CUSTOM_IMAGE)
                            Toast.makeText(context, "Wallpaper updated!", Toast.LENGTH_SHORT).show()
                        } else {
                            Toast.makeText(context, "Failed to load image", Toast.LENGTH_SHORT).show()
                        }
                    }
                    "Open Terminal Here" -> actions.openTerminal(file.absolutePath)
                    "Copy" -> {
                        clipboardFile = file
                        clipboardCut = false
                        Toast.makeText(context, "Copied: ${file.name}", Toast.LENGTH_SHORT).show()
                        refresh()
                    }
                    "Cut" -> {
                        clipboardFile = file
                        clipboardCut = true
                        Toast.makeText(context, "Cut: ${file.name}", Toast.LENGTH_SHORT).show()
                        refresh()
                    }
                    "Rename" -> promptRename(file)
                    "Delete" -> confirmDelete(file)
                    "Properties" -> showProperties(file)
                }
            }
            .show()
    }

    private fun performPaste() {
        val src = clipboardFile ?: return
        var dst = File(currentDir, src.name)
        if (dst.exists()) {
            dst = File(currentDir, "copy_${src.name}")
        }
        try {
            if (clipboardCut) {
                val moved = src.renameTo(dst)
                if (!moved) {
                    if (src.isDirectory) src.copyRecursively(dst, overwrite = true)
                    else src.copyTo(dst, overwrite = true)
                    src.deleteRecursively()
                }
                clipboardFile = null
            } else {
                if (src.isDirectory) src.copyRecursively(dst, overwrite = true)
                else src.copyTo(dst, overwrite = true)
            }
            Toast.makeText(context, "Done -> ${dst.name}", Toast.LENGTH_SHORT).show()
            refresh()
        } catch (t: Throwable) {
            Toast.makeText(context, "Paste failed: ${t.message}", Toast.LENGTH_LONG).show()
        }
    }

    private fun promptCreate(isDir: Boolean) {
        val et = EditText(context).apply {
            hint = if (isDir) "Folder name" else "File name (e.g. notes.txt)"
        }
        AlertDialog.Builder(context)
            .setTitle(if (isDir) "Create New Folder" else "Create New File")
            .setView(et)
            .setPositiveButton("Create") { _, _ ->
                val name = et.text?.toString()?.trim().orEmpty()
                if (name.isEmpty()) return@setPositiveButton
                val f = File(currentDir, name)
                val ok = try {
                    if (isDir) f.mkdirs() else f.createNewFile()
                } catch (_: Throwable) {
                    false
                }
                Toast.makeText(context, if (ok) "Created $name" else "Failed (check permissions)", Toast.LENGTH_SHORT).show()
                refresh()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun promptRename(file: File) {
        val et = EditText(context).apply { setText(file.name) }
        AlertDialog.Builder(context)
            .setTitle("Rename")
            .setView(et)
            .setPositiveButton("Rename") { _, _ ->
                val newName = et.text?.toString()?.trim().orEmpty()
                if (newName.isNotEmpty()) {
                    val ok = file.renameTo(File(file.parentFile, newName))
                    Toast.makeText(context, if (ok) "Renamed" else "Rename failed", Toast.LENGTH_SHORT).show()
                    refresh()
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun confirmDelete(file: File) {
        AlertDialog.Builder(context)
            .setTitle("Delete ${file.name}?")
            .setMessage("This will permanently remove ${file.absolutePath}.")
            .setPositiveButton("Delete") { _, _ ->
                val ok = if (file.isDirectory) file.deleteRecursively() else file.delete()
                Toast.makeText(context, if (ok) "Deleted" else "Delete failed", Toast.LENGTH_SHORT).show()
                refresh()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showProperties(file: File) {
        val info = buildString {
            append("Name: ${file.name}\n")
            append("Path: ${file.absolutePath}\n")
            append("Type: ${if (file.isDirectory) "Directory" else "File"}\n")
            append("Size: ${formatSize(file.length())} (${file.length()} bytes)\n")
            append("Readable: ${file.canRead()} | Writable: ${file.canWrite()}\n")
            append("Modified: ${Date(file.lastModified())}")
        }
        AlertDialog.Builder(context)
            .setTitle("Properties")
            .setMessage(info)
            .setPositiveButton("OK", null)
            .show()
    }

    private fun promptGoToPath() {
        val et = EditText(context).apply { setText(currentDir.absolutePath) }
        AlertDialog.Builder(context)
            .setTitle("Go to Path")
            .setView(et)
            .setPositiveButton("Open") { _, _ ->
                val p = et.text?.toString()?.trim().orEmpty()
                if (p.isNotEmpty()) navigateTo(File(p))
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun formatSize(bytes: Long): String {
        if (bytes < 1024) return "$bytes B"
        val kb = bytes / 1024.0
        if (kb < 1024) return String.format(Locale.US, "%.1f KB", kb)
        val mb = kb / 1024.0
        if (mb < 1024) return String.format(Locale.US, "%.1f MB", mb)
        return String.format(Locale.US, "%.2f GB", mb / 1024.0)
    }
}
