package com.archlinux.arm.system

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

data class DesktopShortcutEntry(
    val id: String,       // "builtin:konsole" or "pkg:com.discord"
    val label: String,
    val xDp: Float,
    val yDp: Float
)

object DesktopShortcutPrefs {
    private const val PREFS = "kde_plasma_desktop_v3"
    private const val KEY_SHORTCUTS = "desktop_shortcuts_json"
    private const val KEY_PANEL_PINS = "panel_pinned_ids_json"

    private val DEFAULT_BUILTINS = listOf(
        DesktopShortcutEntry("builtin:dolphin", "Dolphin", 14f, 14f),
        DesktopShortcutEntry("builtin:konsole", "Konsole", 14f, 96f),
        DesktopShortcutEntry("builtin:firefox", "Firefox", 14f, 178f),
        DesktopShortcutEntry("builtin:discover", "Discover", 14f, 260f),
        DesktopShortcutEntry("builtin:settings", "System Settings", 14f, 342f)
    )

    private val DEFAULT_PANEL_PINS = listOf(
        "builtin:settings",
        "builtin:discover",
        "builtin:dolphin",
        "builtin:firefox"
    )

    fun getDesktopShortcuts(context: Context): MutableList<DesktopShortcutEntry> {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_SHORTCUTS, null)
        if (raw.isNullOrBlank()) {
            val init = DEFAULT_BUILTINS.toMutableList()
            saveDesktopShortcuts(context, init)
            return init
        }
        return try {
            val arr = JSONArray(raw)
            val out = mutableListOf<DesktopShortcutEntry>()
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                out.add(
                    DesktopShortcutEntry(
                        id = o.getString("id"),
                        label = o.getString("label"),
                        xDp = o.getDouble("x").toFloat(),
                        yDp = o.getDouble("y").toFloat()
                    )
                )
            }
            out
        } catch (_: Throwable) {
            DEFAULT_BUILTINS.toMutableList()
        }
    }

    fun saveDesktopShortcuts(context: Context, list: List<DesktopShortcutEntry>) {
        val arr = JSONArray()
        for (item in list) {
            arr.put(JSONObject().apply {
                put("id", item.id)
                put("label", item.label)
                put("x", item.xDp.toDouble())
                put("y", item.yDp.toDouble())
            })
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_SHORTCUTS, arr.toString())
            .apply()
    }

    fun updateShortcutPosition(context: Context, id: String, xDp: Float, yDp: Float) {
        val list = getDesktopShortcuts(context)
        val idx = list.indexOfFirst { it.id == id }
        if (idx >= 0) {
            list[idx] = list[idx].copy(xDp = xDp, yDp = yDp)
            saveDesktopShortcuts(context, list)
        }
    }

    fun addShortcut(context: Context, id: String, label: String): Boolean {
        val list = getDesktopShortcuts(context)
        if (list.any { it.id == id }) return false
        val col = list.size / 6
        val row = list.size % 6
        list.add(DesktopShortcutEntry(id, label, 14f + col * 86f, 14f + row * 82f))
        saveDesktopShortcuts(context, list)
        return true
    }

    fun removeShortcut(context: Context, id: String) {
        val list = getDesktopShortcuts(context).filterNot { it.id == id }
        saveDesktopShortcuts(context, list)
    }

    fun alignShortcutsGrid(context: Context) {
        val list = getDesktopShortcuts(context)
        val aligned = list.mapIndexed { i, item ->
            val col = i / 6
            val row = i % 6
            item.copy(xDp = 14f + col * 86f, yDp = 14f + row * 82f)
        }
        saveDesktopShortcuts(context, aligned)
    }

    fun getPanelPins(context: Context): MutableList<String> {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_PANEL_PINS, null)
        if (raw.isNullOrBlank()) {
            savePanelPins(context, DEFAULT_PANEL_PINS)
            return DEFAULT_PANEL_PINS.toMutableList()
        }
        return try {
            val arr = JSONArray(raw)
            val out = mutableListOf<String>()
            for (i in 0 until arr.length()) out.add(arr.getString(i))
            out
        } catch (_: Throwable) {
            DEFAULT_PANEL_PINS.toMutableList()
        }
    }

    fun savePanelPins(context: Context, pins: List<String>) {
        val arr = JSONArray()
        pins.forEach { arr.put(it) }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_PANEL_PINS, arr.toString())
            .apply()
    }

    fun isPanelPinned(context: Context, id: String): Boolean = id in getPanelPins(context)

    fun togglePanelPin(context: Context, id: String): Boolean {
        val pins = getPanelPins(context)
        val added = if (id in pins) {
            pins.remove(id)
            false
        } else {
            pins.add(id)
            true
        }
        savePanelPins(context, pins)
        return added
    }
}
