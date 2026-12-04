package com.archlinux.arm.system

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.net.Uri
import android.view.View
import java.io.File
import java.io.FileOutputStream

enum class DesktopTheme(val id: String, val displayName: String) {
    PLASMA("plasma", "KDE Plasma 5.27 (Arch ARM)"),
    XFCE4("xfce4", "XFCE4 Arch ARM"),
    HYPRLAND("hyprland", "Hyprland Arch ARM");

    companion object {
        fun fromId(id: String?): DesktopTheme =
            values().firstOrNull { it.id == id } ?: PLASMA
    }
}

enum class WallpaperPreset(val id: String, val title: String) {
    PLASMA_MOUNTAIN("plasma_mountain", "Mountain Night (KDE Plasma)"),
    ARCH_DARK("arch_dark", "Arch Dark Crystal"),
    ARCH_BLUE_WAVE("arch_blue_wave", "Arch Blue Wave"),
    HYPRLAND_NEON("hyprland_neon", "Hyprland Cyber Cyan"),
    CUSTOM_IMAGE("custom_image", "Custom Photo (Ảnh từ máy)");

    companion object {
        fun fromId(id: String?): WallpaperPreset =
            values().firstOrNull { it.id == id } ?: PLASMA_MOUNTAIN
    }
}

object ArchThemePrefs {
    private const val PREFS = "arch_desktop_prefs_v2"
    private const val KEY_THEME = "desktop_theme"
    private const val KEY_WALLPAPER = "wallpaper_preset"
    private const val KEY_DESKTOP_ICONS = "show_desktop_icons"
    private const val CUSTOM_WALL_NAME = "custom_wallpaper.jpg"

    fun getTheme(context: Context): DesktopTheme {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return DesktopTheme.fromId(prefs.getString(KEY_THEME, DesktopTheme.PLASMA.id))
    }

    fun setTheme(context: Context, theme: DesktopTheme) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_THEME, theme.id)
            .apply()
    }

    fun getWallpaper(context: Context): WallpaperPreset {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return WallpaperPreset.fromId(prefs.getString(KEY_WALLPAPER, WallpaperPreset.PLASMA_MOUNTAIN.id))
    }

    fun setWallpaper(context: Context, preset: WallpaperPreset) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_WALLPAPER, preset.id)
            .apply()
    }

    fun showDesktopIcons(context: Context): Boolean {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return prefs.getBoolean(KEY_DESKTOP_ICONS, true)
    }

    fun setShowDesktopIcons(context: Context, show: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_DESKTOP_ICONS, show)
            .apply()
    }

    fun getCustomWallpaperFile(context: Context): File =
        File(context.filesDir, CUSTOM_WALL_NAME)

    fun saveCustomWallpaperFromUri(context: Context, uri: Uri): Boolean {
        return try {
            val raw = context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return false
            saveDecodedScaledBitmap(context, raw)
        } catch (_: Throwable) {
            false
        }
    }

    fun saveCustomWallpaperFromFile(context: Context, file: File): Boolean {
        return try {
            if (!file.exists() || !file.canRead()) return false
            val raw = file.readBytes()
            saveDecodedScaledBitmap(context, raw)
        } catch (_: Throwable) {
            false
        }
    }

    private fun saveDecodedScaledBitmap(context: Context, raw: ByteArray): Boolean {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(raw, 0, raw.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return false
        var sample = 1
        while (bounds.outWidth / sample > 1920 || bounds.outHeight / sample > 1920) {
            sample *= 2
        }
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        val bmp = BitmapFactory.decodeByteArray(raw, 0, raw.size, opts) ?: return false
        FileOutputStream(getCustomWallpaperFile(context)).use { fos ->
            bmp.compress(Bitmap.CompressFormat.JPEG, 92, fos)
        }
        bmp.recycle()
        setWallpaper(context, WallpaperPreset.CUSTOM_IMAGE)
        return true
    }
}

class ArchWallpaperView(context: Context) : View(context) {
    var preset: WallpaperPreset = ArchThemePrefs.getWallpaper(context)
        set(value) {
            field = value
            if (value == WallpaperPreset.CUSTOM_IMAGE) reloadCustomBitmap()
            invalidate()
        }

    private var customBitmap: Bitmap? = null
    private val bmpPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val starPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val mountainPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeWidth = 1.2f
        style = Paint.Style.STROKE
    }
    private val logoPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = android.graphics.Typeface.MONOSPACE
    }

    init {
        if (preset == WallpaperPreset.CUSTOM_IMAGE) reloadCustomBitmap()
    }

    fun reloadCustomBitmap() {
        val f = ArchThemePrefs.getCustomWallpaperFile(context)
        customBitmap = if (f.exists()) {
            try { BitmapFactory.decodeFile(f.absolutePath) } catch (_: Throwable) { null }
        } else null
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        if (preset == WallpaperPreset.CUSTOM_IMAGE) {
            val bmp = customBitmap
            if (bmp != null && !bmp.isRecycled) {
                val scale = maxOf(w / bmp.width.toFloat(), h / bmp.height.toFloat())
                val dw = bmp.width * scale
                val dh = bmp.height * scale
                val left = (w - dw) / 2f
                val top = (h - dh) / 2f
                canvas.drawBitmap(bmp, null, RectF(left, top, left + dw, top + dh), bmpPaint)
                return
            }
        }

        if (preset == WallpaperPreset.PLASMA_MOUNTAIN || preset == WallpaperPreset.CUSTOM_IMAGE) {
            drawPlasmaMountainWallpaper(canvas, w, h)
            return
        }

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
            else -> Quad(
                Color.parseColor("#0D0B1A"),
                Color.parseColor("#141E36"),
                Color.parseColor("#4433CCFF"),
                Color.parseColor("#33CCFF")
            )
        }

        bgPaint.shader = LinearGradient(0f, 0f, w, h, c1, c2, Shader.TileMode.CLAMP)
        canvas.drawRect(0f, 0f, w, h, bgPaint)

        glowPaint.shader = RadialGradient(
            w * 0.5f, h * 0.46f, minOf(w, h) * 0.55f,
            glowColor, Color.TRANSPARENT, Shader.TileMode.CLAMP
        )
        canvas.drawCircle(w * 0.5f, h * 0.46f, minOf(w, h) * 0.55f, glowPaint)

        gridPaint.color = Color.argb(18, 255, 255, 255)
        var gx = 0f
        while (gx < w) {
            canvas.drawLine(gx, 0f, gx, h, gridPaint)
            gx += 64f
        }
        var gy = 0f
        while (gy < h) {
            canvas.drawLine(0f, gy, w, gy, gridPaint)
            gy += 64f
        }

        drawArchWatermark(canvas, w, h, accentColor)
    }

    private fun drawPlasmaMountainWallpaper(canvas: Canvas, w: Float, h: Float) {
        bgPaint.shader = LinearGradient(
            0f, 0f, 0f, h * 0.85f,
            intArrayOf(
                Color.parseColor("#16232F"),
                Color.parseColor("#243949"),
                Color.parseColor("#425D6A"),
                Color.parseColor("#2A3A46")
            ),
            floatArrayOf(0f, 0.35f, 0.68f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, w, h, bgPaint)

        glowPaint.shader = RadialGradient(
            w * 0.36f, h * 0.66f, maxOf(w, h) * 0.42f,
            Color.parseColor("#559E7A66"),
            Color.TRANSPARENT,
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(w * 0.36f, h * 0.66f, maxOf(w, h) * 0.42f, glowPaint)

        var seed = 42197L
        for (i in 0 until 85) {
            seed = (seed * 1103515245L + 12345L) and 0x7FFFFFFFL
            val sx = ((seed % 10000L) / 10000f) * w
            seed = (seed * 1103515245L + 12345L) and 0x7FFFFFFFL
            val sy = ((seed % 10000L) / 10000f) * (h * 0.64f)
            seed = (seed * 1103515245L + 12345L) and 0x7FFFFFFFL
            val alpha = 70 + (seed % 140).toInt()
            val radius = if (i % 9 == 0) 2.2f else 1.2f
            starPaint.color = Color.argb(alpha, 232, 240, 248)
            canvas.drawCircle(sx, sy, radius, starPaint)
        }

        val farRidge = Path().apply {
            moveTo(0f, h * 0.72f)
            lineTo(w * 0.14f, h * 0.65f)
            lineTo(w * 0.28f, h * 0.56f)
            lineTo(w * 0.42f, h * 0.63f)
            lineTo(w * 0.58f, h * 0.69f)
            lineTo(w * 0.78f, h * 0.66f)
            lineTo(w, h * 0.71f)
            lineTo(w, h)
            lineTo(0f, h)
            close()
        }
        mountainPaint.shader = LinearGradient(
            0f, h * 0.55f, 0f, h,
            Color.parseColor("#334452"),
            Color.parseColor("#18212A"),
            Shader.TileMode.CLAMP
        )
        canvas.drawPath(farRidge, mountainPaint)

        val warmSlope = Path().apply {
            moveTo(w * 0.28f, h * 0.56f)
            lineTo(w * 0.36f, h * 0.66f)
            lineTo(w * 0.20f, h * 0.74f)
            lineTo(w * 0.15f, h * 0.67f)
            close()
        }
        mountainPaint.shader = LinearGradient(
            w * 0.28f, h * 0.56f, w * 0.22f, h * 0.74f,
            Color.parseColor("#755C50"),
            Color.parseColor("#2A353E"),
            Shader.TileMode.CLAMP
        )
        canvas.drawPath(warmSlope, mountainPaint)

        val foreRidge = Path().apply {
            moveTo(0f, h * 0.78f)
            lineTo(w * 0.22f, h * 0.72f)
            lineTo(w * 0.48f, h * 0.77f)
            lineTo(w * 0.74f, h * 0.73f)
            lineTo(w, h * 0.79f)
            lineTo(w, h)
            lineTo(0f, h)
            close()
        }
        mountainPaint.shader = LinearGradient(
            0f, h * 0.72f, 0f, h,
            Color.parseColor("#1C252E"),
            Color.parseColor("#10161C"),
            Shader.TileMode.CLAMP
        )
        canvas.drawPath(foreRidge, mountainPaint)
        mountainPaint.shader = null
    }

    private fun drawArchWatermark(canvas: Canvas, w: Float, h: Float, accentColor: Int) {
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
