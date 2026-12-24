package com.geozen.live

internal fun resolveAppTab(requestedTab: String?): String? = when (requestedTab) {
    "Stream", "Output" -> "Output"
    "Studio", "Editor", "Songs", "Account Management" -> requestedTab
    "Settings" -> "Output"
    else -> null
}
