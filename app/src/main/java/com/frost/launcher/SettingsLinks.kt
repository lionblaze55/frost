package com.frost.launcher

/** Settings pages search can jump to: Frost's own pages, Android's settings screens, and the web search engines. */
object SettingsLinks {
    /** a name to search for, and the settings page it opens (an id from SettingsActivity.page; null = the first page) */
    val frost =
        listOf(
            "Frost Settings" to null,
            "Home Screen & Icons" to "icons",
            "Blur & Materials" to "blur",
            "Animations" to "anim",
            "Search & Gestures" to "search",
            "Wallpaper" to "wallpaper",
            "Hidden Apps" to "hidden",
            "Notification Badges" to "badges",
            "Backup & Restore" to "backup",
            "Updates" to "updates",
        )
    /** Android's own settings: the name, the action that opens it, and other words that should find it */
    val system =
        listOf(
            Triple("Wi-Fi", "android.settings.WIFI_SETTINGS", "wifi wlan internet"),
            Triple("Bluetooth", "android.settings.BLUETOOTH_SETTINGS", "bt"),
            Triple("Mobile Network", "android.settings.DATA_ROAMING_SETTINGS", "cellular sim data"),
            Triple("Airplane Mode", "android.settings.AIRPLANE_MODE_SETTINGS", "flight"),
            Triple("Display", "android.settings.DISPLAY_SETTINGS", "brightness screen dark mode"),
            Triple("Sound & Vibration", "android.settings.SOUND_SETTINGS", "ringtone volume"),
            Triple("Battery", "android.intent.action.POWER_USAGE_SUMMARY", "power"),
            Triple("Apps", "android.settings.APPLICATION_SETTINGS", "applications"),
            Triple("Default Apps", "android.settings.MANAGE_DEFAULT_APPS_SETTINGS", "browser default"),
            Triple("Home App", "android.settings.HOME_SETTINGS", "launcher default"),
            Triple("Location", "android.settings.LOCATION_SOURCE_SETTINGS", "gps"),
            Triple("Storage", "android.settings.INTERNAL_STORAGE_SETTINGS", "space"),
            Triple("Date & Time", "android.settings.DATE_SETTINGS", "clock timezone"),
            Triple("Accessibility", "android.settings.ACCESSIBILITY_SETTINGS", ""),
            Triple("Security", "android.settings.SECURITY_SETTINGS", "lock screen password"),
            Triple("Privacy", "android.settings.PRIVACY_SETTINGS", ""),
            Triple("Developer Options", "android.settings.APPLICATION_DEVELOPMENT_SETTINGS", "usb debugging adb"),
            Triple("NFC", "android.settings.NFC_SETTINGS", "tap pay"),
            Triple("Language & Input", "android.settings.LOCALE_SETTINGS", "keyboard"),
            Triple("Keyboard", "android.settings.INPUT_METHOD_SETTINGS", ""),
            Triple("Do Not Disturb", "android.settings.ZEN_MODE_SETTINGS", "focus dnd"),
            Triple("Data Usage", "android.settings.DATA_USAGE_SETTINGS", ""),
            Triple("VPN", "android.settings.VPN_SETTINGS", ""),
            Triple("Cast", "android.settings.CAST_SETTINGS", "screen mirror"),
            Triple("Night Light", "android.settings.NIGHT_DISPLAY_SETTINGS", "blue light"),
            Triple("Notification Access", "android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS", "badges"),
            Triple("About Phone", "android.settings.DEVICE_INFO_SETTINGS", "version"),
            Triple("Settings", "android.settings.SETTINGS", "system"),
        )
    /** saved name to the name shown and the address the search text is added to. To add one, add a line; Settings lists them all */
    val engines =
        linkedMapOf(
            "google" to ("Google" to "https://www.google.com/search?q="),
            "ddg" to ("DuckDuckGo" to "https://duckduckgo.com/?q="),
            "brave" to ("Brave" to "https://search.brave.com/search?q="),
            "startpage" to ("Startpage" to "https://www.startpage.com/do/search?q="),
            "bing" to ("Bing" to "https://www.bing.com/search?q="),
            "kagi" to ("Kagi" to "https://kagi.com/search?q="),
            "ecosia" to ("Ecosia" to "https://www.ecosia.org/search?q="),
        )
}
