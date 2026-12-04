package com.archlinux.arm.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.archlinux.arm.system.ArchThemePrefs
import com.archlinux.arm.system.DesktopTheme

class DesktopWindow(
    val id: String,
    var title: String,
    val iconRes: Int,
    val workspaceIndex: Int,
    val rootView: FrameLayout,
    val titleBar: LinearLayout,
    val titleTextView: TextView,
    val contentContainer: FrameLayout,
    val resizeGrip: View,
    val btnMin: TextView,
    val btnMax: TextView,
    val btnClose: TextView,
    var isMaximized: Boolean = false,
    var isMinimized: Boolean = false,
    var restoreX: Int = 24,
    var restoreY: Int = 24,
    var restoreW: Int = 600,
    var restoreH: Int = 700,
    var onCloseCleanup: (() -> Unit)? = null
)

class DesktopWindowManager(
    private val context: Context,
    private val desktopContainer: FrameLayout,
    private val onWindowsChanged: () -> Unit
) {
    val windows = mutableListOf<DesktopWindow>()
    var activeWorkspace: Int = 0
        private set
    var activeWindowId: String? = null
        private set
    private var seqCounter = 0

    private fun dp(v: Int): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), context.resources.displayMetrics).toInt()

    fun setWorkspace(index: Int) {
        activeWorkspace = index.coerceIn(0, 3)
        for (w in windows) {
            w.rootView.visibility =
                if (w.workspaceIndex == activeWorkspace && !w.isMinimized) View.VISIBLE else View.GONE
        }
        onWindowsChanged()
    }

    fun findWindowByIdPrefix(prefix: String): DesktopWindow? =
        windows.lastOrNull { it.id.startsWith(prefix) && it.workspaceIndex == activeWorkspace }
            ?: windows.lastOrNull { it.id.startsWith(prefix) }

    @SuppressLint("ClickableViewAccessibility")
    fun openWindow(
        idPrefix: String,
        title: String,
        iconRes: Int,
        contentView: View,
        startMaximized: Boolean = false,
        onCloseCleanup: (() -> Unit)? = null
    ): DesktopWindow {
        seqCounter++
        val id = "${idPrefix}_$seqCounter"

        val parentW = desktopContainer.width.takeIf { it > 0 } ?: context.resources.displayMetrics.widthPixels
        val parentH = desktopContainer.height.takeIf { it > 0 } ?: (context.resources.displayMetrics.heightPixels - dp(80))

        val offset = ((windows.count { it.workspaceIndex == activeWorkspace } % 5) * dp(18))
        val initW = (parentW * 0.94f).toInt().coerceAtLeast(dp(280))
        val initH = (parentH * 0.80f).toInt().coerceAtLeast(dp(260))
        val initX = ((parentW - initW) / 2 + offset / 3).coerceIn(0, (parentW - initW).coerceAtLeast(0))
        val initY = ((parentH - initH) / 5 + offset / 3).coerceIn(0, (parentH - initH).coerceAtLeast(0))

        val root = FrameLayout(context).apply {
            elevation = dp(10).toFloat()
            clipToOutline = true
        }

        val inner = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        }

        val titleBar = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(10), 0, dp(6), 0)
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(34))
        }

        val iconView = ImageView(context).apply {
            setImageResource(iconRes)
            layoutParams = LinearLayout.LayoutParams(dp(17), dp(17)).apply {
                marginEnd = dp(8)
            }
        }

        val titleTv = TextView(context).apply {
            text = title
            setTextColor(Color.parseColor("#EFF0F1"))
            textSize = 12.5f
            gravity = Gravity.CENTER
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }

        fun makeWinBtn(symbol: String, colorHex: String): TextView {
            return TextView(context).apply {
                text = symbol
                setTextColor(Color.parseColor(colorHex))
                textSize = 13.5f
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(dp(28), dp(28)).apply {
                    marginStart = dp(2)
                }
            }
        }

        val btnMin = makeWinBtn("⌄", "#BDC3C7")
        val btnMax = makeWinBtn("⌃", "#BDC3C7")
        val btnClose = makeWinBtn("✕", "#EFF0F1")

        val contentContainer = FrameLayout(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        }
        contentContainer.addView(
            contentView,
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
        )

        val resizeGrip = View(context).apply {
            val gripBg = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#663DAEE9"))
            }
            background = gripBg
            layoutParams = FrameLayout.LayoutParams(dp(18), dp(18), Gravity.BOTTOM or Gravity.END).apply {
                setMargins(0, 0, dp(4), dp(4))
            }
        }

        val win = DesktopWindow(
            id = id,
            title = title,
            iconRes = iconRes,
            workspaceIndex = activeWorkspace,
            rootView = root,
            titleBar = titleBar,
            titleTextView = titleTv,
            contentContainer = contentContainer,
            resizeGrip = resizeGrip,
            btnMin = btnMin,
            btnMax = btnMax,
            btnClose = btnClose,
            isMaximized = startMaximized,
            restoreX = initX,
            restoreY = initY,
            restoreW = initW,
            restoreH = initH,
            onCloseCleanup = onCloseCleanup
        )

        btnMin.setOnClickListener { minimizeWindow(win) }
        btnMax.setOnClickListener { toggleMaximize(win) }
        btnClose.setOnClickListener { closeWindow(win) }

        titleBar.addView(iconView)
        titleBar.addView(titleTv)
        titleBar.addView(btnMin)
        titleBar.addView(btnMax)
        titleBar.addView(btnClose)

        inner.addView(titleBar)
        inner.addView(contentContainer)
        root.addView(inner)
        root.addView(resizeGrip)

        val lp = if (startMaximized) {
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
        } else {
            FrameLayout.LayoutParams(initW, initH).apply {
                leftMargin = initX
                topMargin = initY
            }
        }
        root.layoutParams = lp

        contentContainer.setOnTouchListener { _, ev ->
            if (ev.action == MotionEvent.ACTION_DOWN) {
                focusWindow(win)
            }
            false
        }

        var dragStartX = 0f
        var dragStartY = 0f
        var startMarginX = 0
        var startMarginY = 0
        var lastTapTime = 0L
        titleBar.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    focusWindow(win)
                    val now = System.currentTimeMillis()
                    if (now - lastTapTime < 260) {
                        toggleMaximize(win)
                        lastTapTime = 0L
                        return@setOnTouchListener true
                    }
                    lastTapTime = now
                    dragStartX = event.rawX
                    dragStartY = event.rawY
                    val params = root.layoutParams as FrameLayout.LayoutParams
                    startMarginX = params.leftMargin
                    startMarginY = params.topMargin
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    if (!win.isMaximized) {
                        val dx = (event.rawX - dragStartX).toInt()
                        val dy = (event.rawY - dragStartY).toInt()
                        val params = root.layoutParams as FrameLayout.LayoutParams
                        val maxX = (desktopContainer.width - params.width).coerceAtLeast(0)
                        val maxY = (desktopContainer.height - dp(40)).coerceAtLeast(0)
                        params.leftMargin = (startMarginX + dx).coerceIn(-params.width / 2, maxX + params.width / 2)
                        params.topMargin = (startMarginY + dy).coerceIn(0, maxY)
                        win.restoreX = params.leftMargin
                        win.restoreY = params.topMargin
                        root.layoutParams = params
                    }
                    true
                }
                else -> false
            }
        }

        var resStartX = 0f
        var resStartY = 0f
        var startW = 0
        var startH = 0
        resizeGrip.setOnTouchListener { _, event ->
            if (win.isMaximized) return@setOnTouchListener false
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    focusWindow(win)
                    resStartX = event.rawX
                    resStartY = event.rawY
                    startW = root.width
                    startH = root.height
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dw = (event.rawX - resStartX).toInt()
                    val dh = (event.rawY - resStartY).toInt()
                    val params = root.layoutParams as FrameLayout.LayoutParams
                    params.width = (startW + dw).coerceIn(dp(240), desktopContainer.width.coerceAtLeast(dp(300)))
                    params.height = (startH + dh).coerceIn(dp(200), desktopContainer.height.coerceAtLeast(dp(260)))
                    win.restoreW = params.width
                    win.restoreH = params.height
                    root.layoutParams = params
                    true
                }
                else -> false
            }
        }

        windows.add(win)
        desktopContainer.addView(root)
        focusWindow(win)
        applyThemeToAll()
        onWindowsChanged()
        return win
    }

    fun focusWindow(win: DesktopWindow) {
        if (win.workspaceIndex != activeWorkspace) {
            setWorkspace(win.workspaceIndex)
        }
        win.isMinimized = false
        win.rootView.visibility = View.VISIBLE
        win.rootView.bringToFront()
        activeWindowId = win.id
        applyThemeToAll()
        onWindowsChanged()
    }

    fun minimizeWindow(win: DesktopWindow) {
        win.isMinimized = true
        win.rootView.visibility = View.GONE
        if (activeWindowId == win.id) {
            activeWindowId = windows.lastOrNull { it.workspaceIndex == activeWorkspace && !it.isMinimized }?.id
        }
        onWindowsChanged()
    }

    fun toggleMaximize(win: DesktopWindow) {
        val params = win.rootView.layoutParams as FrameLayout.LayoutParams
        if (win.isMaximized) {
            win.isMaximized = false
            params.width = win.restoreW
            params.height = win.restoreH
            params.leftMargin = win.restoreX
            params.topMargin = win.restoreY
            win.resizeGrip.visibility = View.VISIBLE
        } else {
            win.restoreW = params.width.takeIf { it > 0 } ?: win.restoreW
            win.restoreH = params.height.takeIf { it > 0 } ?: win.restoreH
            win.restoreX = params.leftMargin
            win.restoreY = params.topMargin
            win.isMaximized = true
            params.width = ViewGroup.LayoutParams.MATCH_PARENT
            params.height = ViewGroup.LayoutParams.MATCH_PARENT
            params.leftMargin = 0
            params.topMargin = 0
            win.resizeGrip.visibility = View.GONE
        }
        win.rootView.layoutParams = params
        applyThemeToAll()
        onWindowsChanged()
    }

    fun closeWindow(win: DesktopWindow) {
        try {
            win.onCloseCleanup?.invoke()
        } catch (_: Throwable) {
        }
        desktopContainer.removeView(win.rootView)
        windows.remove(win)
        if (activeWindowId == win.id) {
            activeWindowId = windows.lastOrNull { it.workspaceIndex == activeWorkspace && !it.isMinimized }?.id
        }
        onWindowsChanged()
    }

    fun applyThemeToAll() {
        val theme = ArchThemePrefs.getTheme(context)
        val radius = when (theme) {
            DesktopTheme.PLASMA -> dp(6).toFloat()
            DesktopTheme.HYPRLAND -> dp(14).toFloat()
            DesktopTheme.XFCE4 -> dp(3).toFloat()
        }
        for (w in windows) {
            val isActive = w.id == activeWindowId
            val borderColor = when {
                theme == DesktopTheme.PLASMA && isActive -> Color.parseColor("#4D5359")
                theme == DesktopTheme.PLASMA -> Color.parseColor("#35393E")
                theme == DesktopTheme.HYPRLAND && isActive -> Color.parseColor("#33CCFF")
                theme == DesktopTheme.HYPRLAND -> Color.parseColor("#2A3B4C")
                isActive -> Color.parseColor("#1793D1")
                else -> Color.parseColor("#2E3C4B")
            }
            val borderWidth = if (theme == DesktopTheme.HYPRLAND && isActive) dp(2) else dp(1)

            w.rootView.background = GradientDrawable().apply {
                setColor(Color.parseColor(if (theme == DesktopTheme.PLASMA) "#2A2E32" else "#12181F"))
                cornerRadius = if (w.isMaximized) 0f else radius
                setStroke(borderWidth, borderColor)
            }
            w.titleBar.setBackgroundColor(
                when {
                    theme == DesktopTheme.PLASMA && isActive -> Color.parseColor("#31363B")
                    theme == DesktopTheme.PLASMA -> Color.parseColor("#232629")
                    theme == DesktopTheme.HYPRLAND && isActive -> Color.parseColor("#1A2736")
                    theme == DesktopTheme.HYPRLAND -> Color.parseColor("#131C26")
                    isActive -> Color.parseColor("#1B2836")
                    else -> Color.parseColor("#161D24")
                }
            )
            w.titleTextView.setTextColor(
                if (isActive) Color.parseColor("#EFF0F1") else Color.parseColor("#8B949E")
            )
            w.titleTextView.gravity = if (theme == DesktopTheme.PLASMA) Gravity.CENTER else Gravity.START or Gravity.CENTER_VERTICAL
            w.titleTextView.typeface = if (theme == DesktopTheme.PLASMA) Typeface.SANS_SERIF else Typeface.MONOSPACE

            if (theme == DesktopTheme.PLASMA) {
                w.btnMin.text = "⌄"
                w.btnMax.text = "⌃"
                w.btnClose.text = "✕"
            } else {
                w.btnMin.text = "—"
                w.btnMax.text = "□"
                w.btnClose.text = "✕"
            }
        }
    }
}
