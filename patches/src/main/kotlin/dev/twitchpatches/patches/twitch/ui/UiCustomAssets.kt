package dev.twitchpatches.patches.twitch.ui

import dev.twitchpatches.patches.twitch.shared.assetSource
import dev.twitchpatches.patches.twitch.shared.hermes.HermesBundle
import dev.twitchpatches.patches.twitch.shared.hermes.MetroExport
import dev.twitchpatches.patches.twitch.shared.hermes.MetroExports

// Home, profile and player options that live in the React Native bundle.
internal fun renderUiCustom(bundle: HermesBundle): String {
    val exports = MetroExports(bundle)
    val continueWatching = exports.resolve("FollowingContinueWatching", setOf("enabled", "gatesAppLoad", "data"))
    val feed = exports.resolve("DiscoveryFeedScreen", setOf("useRoute", "params"), params = 1)
    exports.requireFunctionContract("DiscoveryFeedScreen", 1, setOf("recsContext", "params"))
    exports.requireNestedContract("DiscoveryFeedContent", setOf("initialTab", "TABS"))
    val profile = exports.resolve("ChannelProfileHeader", setOf("profile", "ownership", "banner"))
    exports.requireFunctionContract("OwnProfileActions", 2,
        setOf("channel-profile-stream-manager-button", "channel-profile-analytics-button"))
    val stories = exports.resolve("StoriesShelf", setOf("canCreateStories", "showEmptyState", "stories", "onPressMyStory"))
    val previews = exports.resolve("useStoryShelfPreviews", setOf("storyPreviewsWithOrder", "previews", "loading"), params = 3)
    val creation = exports.resolve("useStoriesCreationAccess", setOf("storiesCreationAccess", "eligibilities"), params = 3)
    val shelf = exports.resolve("useStoriesShelf", setOf("activeTab", "listRef", "onRefresh", "shelfPresent"))
    exports.requireNestedContract("DiscoveryFeedContent",
        setOf("useStoryShelfPreviews", "useStoriesCreationAccess", "useStoriesShelf", "FeedTopChrome"))
    val chrome = exports.resolveMemo("FeedTopChrome", "FeedTopChromeComponent",
        setOf("showStoriesShelf", "storyPreviews", "canCreateStories", "shelfHeight"))
    val skyline = exports.resolve("isSkylineEligible", setOf("flagEnabled", "isLoggedIn", "sourceGroups"))
    val chat = exports.resolve("ChatArea", setOf("channelID", "autoConnect", "socketFactory"))
    val targets = mapOf("CONTINUE" to continueWatching, "FEED" to feed, "PROFILE" to profile,
        "STORIES" to stories, "PREVIEWS" to previews, "CREATION" to creation,
        "SHELF" to shelf, "CHROME" to chrome, "SKYLINE" to skyline, "CHAT" to chat) + resolveNoChatPlayer(exports)
    return targets.entries.fold(assetSource("ui-custom.js")) { source, (key, target) ->
        source.replace("__TWITCH_CUSTOM_${key}_MODULE__", target.module.toString())
    }.also { require("__TWITCH_CUSTOM_" !in it) { "UI settings: unresolved custom UI module." } }
}

// Player surfaces that follow "Disable live chat", plus the fullscreen side buttons.
private fun resolveNoChatPlayer(exports: MetroExports): Map<String, MetroExport> {
    val layoutMode = exports.resolve("useTheatreLayoutMode",
        setOf("isPortrait", "initialChatMode", "persistedChatMode", "cycleableModes", "enabledModes"))
    exports.requireFunctionContract("useTheatreLayoutMode", 2, setOf("includes", "no-chat", "landscape-no-chat", "temp-column-chat"))
    val metadataState = exports.resolve("useMetadataVisibility", setOf("useMetadataStateValue"), params = 1)
    exports.requireFunctionContract("resolveMetadataState", 2, setOf("metadataOpened", "portrait", "partial", "full"))
    exports.requireFunctionContract("TheatreMetadataCard", 2, setOf("useMetadataVisibility", "partial", "ChannelMetadata"))
    val controls = exports.resolve("PlayerControlsOverlay", setOf("onChatModeCycle", "nextChatMode", "isLandscape"))
    exports.requireNestedContract("PlayerControlsOverlay", setOf("player-controls-chat-mode"))
    val oneChat = exports.resolve("OneChatOverlayHost", setOf("onSendChat", "controlsVisible", "onEnterColumnChat"))
    val overlayActions = exports.resolve("OverlayActionButtons", setOf("onSendChat", "onFollow", "onToggleExpanded", "testID"))
    val playback = exports.resolve("PlaybackSettingsSheet", setOf("chatModeShortcuts", "onToggleChatModeEnabled",
        "onOpenChatSettings", "showOverlayCustomizations", "chatOnly", "onChatOnlyChange"))
    exports.requireFunctionContract("ViewingOptionsSection", 2, setOf("onChatOnlyChange", "playback-chat-only"))
    exports.requireFunctionContract("ChatSection", 2, setOf("onOpenChatSettings", "showOverlayEntry", "playback-chat-card"))
    return mapOf("LAYOUT_MODE" to layoutMode, "METADATA_STATE" to metadataState, "CONTROLS" to controls,
        "ONE_CHAT" to oneChat, "OVERLAY_ACTIONS" to overlayActions, "PLAYBACK" to playback)
}
