package com.archlinux.arm.ui

import android.graphics.Rect
import com.archlinux.arm.system.AppEntry
import com.archlinux.arm.system.WallpaperPreset

interface DesktopActions {
    fun openTerminal(initialDir: String? = null)
    fun openThunar(initialPath: String? = null)
    fun openFirefox(initialUrl: String? = null)
    fun openHtop()
    fun openWifiManager()
    fun openAppsDrawer()
    fun openSettings(sectionId: String? = null)
    fun openMousepad(filePath: String? = null)
    fun launchAndroidAppDirect(app: AppEntry, anchorBounds: Rect? = null)
    fun pickCustomWallpaper()
    fun refreshDesktopAndPanel()
    fun applyWallpaper(preset: WallpaperPreset)
}
