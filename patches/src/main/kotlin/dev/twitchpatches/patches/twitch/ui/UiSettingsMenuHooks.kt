package dev.twitchpatches.patches.twitch.ui

import app.morphe.patcher.extensions.InstructionExtensions.addInstructionsWithLabels
import app.morphe.patcher.patch.BytecodePatchContext
import app.morphe.patcher.patch.PatchException
import dev.twitchpatches.patches.twitch.settings.resolvedSettingsHooks
import dev.twitchpatches.patches.twitch.shared.*

private const val MENU = "Ldev/twitchpatches/extension/ui/SettingsMenuOptions;"

// Every entry of the native Settings page is drawn by one row function, keyed by its title.
internal fun BytecodePatchContext.injectSettingsMenuFilter() {
    val row = resolvedSettingsHooks?.row ?: throw PatchException("UI settings: native settings row is unresolved.")
    val implementation = requireNotNull(row.implementation)
    require(row.parameterTypes.first().toString() == "Ljava/lang/String;" &&
        implementation.registerCount - row.parameterTypes.size >= 1) { "UI settings: native settings row changed." }
    mutableClassDefBy(row.definingClass).methods.single { it.reference == row.reference }.addInstructionsWithLabels(0, """
        invoke-static/range {p0 .. p0}, $MENU->hidden(Ljava/lang/String;)Z
        move-result v0
        if-eqz v0, :twitch_patch_row
        return-void
        :twitch_patch_row
        nop
    """)
}
