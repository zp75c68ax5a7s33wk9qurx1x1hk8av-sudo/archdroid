package com.archlinux.arm.apps

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.os.Environment
import android.util.TypedValue
import android.view.Gravity
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.io.File

class MousepadAppView(
    context: Context,
    initialPath: String? = null
) : LinearLayout(context) {

    private var currentFile: File
    private val pathTv: TextView
    private val editorEt: EditText

    private fun dp(v: Int): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), resources.displayMetrics).toInt()

    init {
        orientation = VERTICAL
        setBackgroundColor(Color.parseColor("#0E1419"))

        val defaultFile = File(
            Environment.getExternalStorageDirectory() ?: context.filesDir,
            "arch_notes.txt"
        )
        currentFile = if (!initialPath.isNullOrBlank()) File(initialPath) else defaultFile

        val bar = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(Color.parseColor("#182028"))
            setPadding(dp(8), dp(6), dp(8), dp(6))
        }

        pathTv = TextView(context).apply {
            text = currentFile.absolutePath
            textSize = 11.5f
            typeface = Typeface.MONOSPACE
            setTextColor(Color.parseColor("#33CCFF"))
            maxLines = 1
            layoutParams = LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f)
        }

        val saveBtn = TextView(context).apply {
            text = "Save"
            textSize = 12f
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.parseColor("#1793D1"))
            setPadding(dp(12), dp(5), dp(12), dp(5))
            setOnClickListener { saveFile() }
        }

        bar.addView(pathTv)
        bar.addView(saveBtn)
        addView(bar)

        val scroll = ScrollView(context).apply {
            isFillViewport = true
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f)
        }

        editorEt = EditText(context).apply {
            typeface = Typeface.MONOSPACE
            textSize = 12.5f
            setTextColor(Color.parseColor("#E6EDF3"))
            setHintTextColor(Color.parseColor("#6E7681"))
            hint = "# Arch Linux ARM Mousepad Editor..."
            gravity = Gravity.TOP or Gravity.START
            background = null
            setPadding(dp(10), dp(10), dp(10), dp(10))
        }
        scroll.addView(editorEt)
        addView(scroll)

        loadFile(currentFile)
    }

    fun loadFile(file: File) {
        currentFile = file
        pathTv.text = file.absolutePath
        if (file.exists() && file.isFile && file.canRead()) {
            try {
                val txt = file.readText()
                editorEt.setText(txt.take(200_000))
            } catch (t: Throwable) {
                Toast.makeText(context, "Read error: ${t.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun saveFile() {
        try {
            currentFile.parentFile?.mkdirs()
            currentFile.writeText(editorEt.text?.toString().orEmpty())
            Toast.makeText(context, "Saved: ${currentFile.name}", Toast.LENGTH_SHORT).show()
        } catch (t: Throwable) {
            Toast.makeText(context, "Save failed: ${t.message}", Toast.LENGTH_LONG).show()
        }
    }
}
