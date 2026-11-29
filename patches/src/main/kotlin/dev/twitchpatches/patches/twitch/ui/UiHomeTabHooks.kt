package dev.twitchpatches.patches.twitch.ui

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.patch.BytecodePatchContext
import com.android.tools.smali.dexlib2.AccessFlags
import dev.twitchpatches.patches.twitch.shared.*

private const val FEED_PROPS = "Ltv/twitch/android/feature/discovery/feed/rn/feed/DiscoveryFeedRNInitialPropsBuilder;"
private const val SUBFEED_TAB = "Lcom/twitchrn/mountcontracts/TwitchRNFeedPageSubfeedTab;"

// Twitch always names the tab Home opens on ("live" on a plain launch) in the React Native feed's initial
// props, so the default has to change before those props are built. The same hook point is used by
// jordanwoodson/lurk-morphe-patches (GPLv3) for its startup tab.
internal fun BytecodePatchContext.injectHomeDefaultTab() {
    // Since 32.2 the props are a typed mount contract; the tab is still the fourth argument, mapped to an enum by its value.
    val build = classDefBy(FEED_PROPS).methods.filter { method ->
        val params = method.parameterTypes.map { it.toString() }
        method.name == "buildFeedMountProps" && !AccessFlags.STATIC.isSet(method.accessFlags) && params.size == 11 &&
            params[0] == "Z" && params.subList(1, 8).all { it == "Ljava/lang/String;" } &&
            method.references().any { it.toString().contains("$SUBFEED_TAB->getWireValue()") }
    }.uniqueHook("React Native feed initial props")
    mutableClassDefBy(FEED_PROPS).methods.single { it.reference == build.reference }.addInstructions(0, """
        invoke-static/range {p1 .. p4}, $UI_SETTINGS->feedTab(ZLjava/lang/String;Ljava/lang/String;Ljava/lang/String;)Ljava/lang/String;
        move-result-object p4
    """)
}
