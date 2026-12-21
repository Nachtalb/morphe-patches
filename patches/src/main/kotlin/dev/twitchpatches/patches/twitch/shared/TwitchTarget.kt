package dev.twitchpatches.patches.twitch.shared

import app.morphe.patcher.patch.ApkFileType
import app.morphe.patcher.patch.AppTarget
import app.morphe.patcher.patch.Compatibility

object TwitchTarget {
    const val PACKAGE_NAME = "tv.twitch.android.app"
    const val BASELINE_VERSION = "32.5.0"

    val compatibility = Compatibility(
        name = "Twitch",
        packageName = PACKAGE_NAME,
        apkFileType = ApkFileType.APKM,
        appIconColor = 0x9146FF,
        targets = listOf(
            AppTarget(
                version = BASELINE_VERSION,
                isExperimental = false,
                description = "Latest stable Twitch release. Every hook resolves against the ARM64 original.",
            ),
            AppTarget(
                version = "32.4.0",
                isExperimental = false,
                description = "Previous Twitch release. Every patch still applies.",
            ),
            AppTarget(
                version = "32.2.0",
                isExperimental = false,
                description = "Older Twitch release. Every patch still applies.",
            ),
        ),
    )
}
