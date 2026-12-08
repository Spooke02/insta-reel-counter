package com.akshat.reelscounter

object SupportedApps {
    data class AppDef(
        val pkg: String,
        val label: String,
        val shortName: String, // "Reel", "Short", etc.
        val icon: String,      // emoji for display
        val avgDurationSec: Int // avg duration of one short video
    )

    val ALL = listOf(
        AppDef("com.instagram.android", "Instagram", "Reel", "📷", 20),
        AppDef("com.google.android.youtube", "YouTube", "Short", "▶️", 30),
        AppDef("com.snapchat.android", "Snapchat", "Spotlight", "👻", 15),
    )

    val BY_PKG: Map<String, AppDef> = ALL.associateBy { it.pkg }
    val PACKAGES: Set<String> = ALL.map { it.pkg }.toSet()
}
