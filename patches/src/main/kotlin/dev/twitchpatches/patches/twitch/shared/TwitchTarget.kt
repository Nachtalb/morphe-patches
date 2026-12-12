package dev.twitchpatches.patches.twitch.shared

import app.morphe.patcher.patch.ApkFileType
import app.morphe.patcher.patch.AppTarget
import app.morphe.patcher.patch.Compatibility

object TwitchTarget {
    const val PACKAGE_NAME = "tv.twitch.android.app"
    const val BASELINE_VERSION = "32.2.0"

    val compatibility = Compatibility(
        name = "Twitch",
        packageName = PACKAGE_NAME,
        apkFileType = ApkFileType.APKM,
        appIconColor = 0x9146FF,
        targets = listOf(
            AppTarget(
                version = BASELINE_VERSION,
                isExperimental = false,
                description = "Recommended Twitch release. Every hook resolves against the ARM64 original.",
            ),
            AppTarget(
                version = "32.4.0",
                isExperimental = true,
                description = "Newer Twitch release. Every patch applies; not yet tested on a device.",
            ),
        ),
    )
}
