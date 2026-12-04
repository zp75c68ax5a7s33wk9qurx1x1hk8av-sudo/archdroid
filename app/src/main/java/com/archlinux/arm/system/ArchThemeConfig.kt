package com.archlinux.arm.system

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import android.view.View

enum class DesktopTheme(val id: String, val displayName: String) {
    XFCE4("xfce4", "XFCE4 Arch ARM"),
    HYPRLAND("hyprland", "Hyprland Arch ARM");

    companion object {
        fun fromId(id: String?): DesktopTheme =
            values().firstOrNull { it.id == id } ?: XFCE4
    }
}

enum class WallpaperPreset(val id: String, val title: String) {
    ARCH_DARK("arch_dark", "Arch Dark Crystal"),
    ARCH_BLUE_WAVE("arch_blue_wave", "Arch Blue Wave"),
    HYPRLAND_NEON("hyprland_neon", "Hyprland Cyber Cyan"),
    MATRIX_TERMINAL("matrix_terminal", "Terminal Grid");

    companion object {
        fun fromId(id: String?): WallpaperPreset =
            values().firstOrNull { it.id == id } ?: ARCH_DARK
    }
}

object ArchThemePrefs {
    private const val PREFS = "arch_desktop_prefs"
    private const val KEY_THEME = "desktop_theme"
    private const val KEY_WALLPAPER = "wallpaper_preset"

    fun getTheme(context: Context): DesktopTheme {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return DesktopTheme.fromId(prefs.getString(KEY_THEME, DesktopTheme.XFCE4.id))
    }

    fun setTheme(context: Context, theme: DesktopTheme) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_THEME, theme.id)
            .apply()
    }

    fun getWallpaper(context: Context): WallpaperPreset {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return WallpaperPreset.fromId(prefs.getString(KEY_WALLPAPER, WallpaperPreset.ARCH_DARK.id))
    }

    fun setWallpaper(context: Context, preset: WallpaperPreset) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_WALLPAPER, preset.id)
            .apply()
    }
}

class ArchWallpaperView(context: Context) : View(context) {
    var preset: WallpaperPreset = ArchThemePrefs.getWallpaper(context)
        set(value) {
            field = value
            invalidate()
        }

    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeWidth = 1.2f
        style = Paint.Style.STROKE
    }
    private val logoPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = android.graphics.Typeface.MONOSPACE
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val (c1, c2, glowColor, accentColor) = when (preset) {
            WallpaperPreset.ARCH_DARK -> Quad(
                Color.parseColor("#0A0F14"),
                Color.parseColor("#13202E"),
                Color.parseColor("#331793D1"),
                Color.parseColor("#1793D1")
            )
            WallpaperPreset.ARCH_BLUE_WAVE -> Quad(
                Color.parseColor("#081B2B"),
                Color.parseColor("#0F4C75"),
                Color.parseColor("#4433CCFF"),
                Color.parseColor("#33CCFF")
            )
            WallpaperPreset.HYPRLAND_NEON -> Quad(
                Color.parseColor("#0D0B1A"),
                Color.parseColor("#141E36"),
                Color.parseColor("#4433CCFF"),
                Color.parseColor("#33CCFF")
            )
            WallpaperPreset.MATRIX_TERMINAL -> Quad(
                Color.parseColor("#07110C"),
                Color.parseColor("#0D1B14"),
                Color.parseColor("#333FB950"),
                Color.parseColor("#3FB950")
            )
        }

        bgPaint.shader = LinearGradient(0f, 0f, w, h, c1, c2, Shader.TileMode.CLAMP)
        canvas.drawRect(0f, 0f, w, h, bgPaint)

        glowPaint.shader = RadialGradient(
            w * 0.5f, h * 0.46f, minOf(w, h) * 0.55f,
            glowColor, Color.TRANSPARENT, Shader.TileMode.CLAMP
        )
        canvas.drawCircle(w * 0.5f, h * 0.46f, minOf(w, h) * 0.55f, glowPaint)

        // Subtle desktop grid lines
        gridPaint.color = Color.argb(18, 255, 255, 255)
        val step = 64f
        var gx = 0f
        while (gx < w) {
            canvas.drawLine(gx, 0f, gx, h, gridPaint)
            gx += step
        }
        var gy = 0f
        while (gy < h) {
            canvas.drawLine(0f, gy, w, gy, gridPaint)
            gy += step
        }

        // Draw crisp centered Arch Linux 'A' watermark
        val size = minOf(w, h) * 0.28f
        val cx = w * 0.5f
        val cy = h * 0.45f
        val path = Path().apply {
            moveTo(cx, cy - size * 0.62f)
            lineTo(cx + size * 0.14f, cy - size * 0.28f)
            lineTo(cx + size * 0.44f, cy + size * 0.26f)
            lineTo(cx + size * 0.26f, cy + size * 0.17f)
            lineTo(cx + size * 0.52f, cy + size * 0.34f)
            lineTo(cx + size * 0.65f, cy + size * 0.58f)
            lineTo(cx + size * 0.35f, cy + size * 0.43f)
            lineTo(cx + size * 0.16f, cy + size * 0.36f)
            lineTo(cx + size * 0.17f, cy + size * 0.20f)
            lineTo(cx + size * 0.09f, cy + size * 0.08f)
            lineTo(cx, cy + size * 0.06f)
            lineTo(cx - size * 0.09f, cy + size * 0.08f)
            lineTo(cx - size * 0.17f, cy + size * 0.20f)
            lineTo(cx - size * 0.16f, cy + size * 0.36f)
            lineTo(cx - size * 0.35f, cy + size * 0.43f)
            lineTo(cx - size * 0.65f, cy + size * 0.58f)
            lineTo(cx - size * 0.15f, cy - size * 0.30f)
            lineTo(cx + size * 0.03f, cy - size * 0.17f)
            lineTo(cx - size * 0.19f, cy - size * 0.37f)
            close()
        }
        logoPaint.color = accentColor
        logoPaint.alpha = 55
        canvas.drawPath(path, logoPaint)

        textPaint.color = Color.argb(115, 230, 237, 243)
        textPaint.textSize = (minOf(w, h) * 0.024f).coerceIn(20f, 36f)
        canvas.drawText("ARCH LINUX ARM • aarch64", cx, cy + size * 0.78f, textPaint)
    }

    private data class Quad(val c1: Int, val c2: Int, val glow: Int, val accent: Int)
}
