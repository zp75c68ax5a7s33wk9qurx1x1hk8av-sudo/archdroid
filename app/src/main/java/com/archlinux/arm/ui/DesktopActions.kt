package com.archlinux.arm.ui

import com.archlinux.arm.system.AppEntry
import com.archlinux.arm.system.DesktopTheme
import com.archlinux.arm.system.WallpaperPreset

interface DesktopActions {
    fun openTerminal(initialDir: String? = null)
    fun openThunar(initialPath: String? = null)
    fun openFirefox(initialUrl: String? = null)
    fun openHtop()
    fun openWifiManager()
    fun openAppsDrawer()
    fun openSettings()
    fun openMousepad(filePath: String? = null)
    fun openAndroidAppWindow(app: AppEntry)
    fun pickCustomWallpaper()
    fun refreshDesktopShortcuts()
    fun applyDesktopTheme(theme: DesktopTheme)
    fun applyWallpaper(preset: WallpaperPreset)
}
