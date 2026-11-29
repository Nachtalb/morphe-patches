package dev.twitchpatches.patches.twitch.ui

import dev.twitchpatches.patches.twitch.shared.assetSource
import dev.twitchpatches.patches.twitch.shared.hermes.HermesBundle
import dev.twitchpatches.patches.twitch.shared.hermes.MetroExports

// Player swipe gestures: the video surface, its zoom hook, the classic controls and the rotation controller.
internal fun renderUiGestures(bundle: HermesBundle): String {
    val exports = MetroExports(bundle)
    val layer = exports.resolve("VideoZoomLayer", setOf("slideEnabled", "onSlideDownMinimize", "compact", "useVideoZoom"))
    // Twitch's slide: claimed only for downward drags, minimizes through the callback and springs back when it returns false.
    exports.requireNestedContract("VideoZoomLayer",
        setOf("makeSlideGesture", "shouldClaimSlide", "minimize", "springBack", "setFollow", "panHandlers", "-gesture-surface"))
    exports.requireNestedContract("TheatreVideoComposition",
        setOf("VideoZoomLayer", "slideEnabled", "onSlideDownMinimize", "startMinimizeTheatre", "theatre-video-zoom"))
    val zoom = exports.resolve("useVideoZoom", setOf("useState", "scale", "translateX", "translateY"), params = 1)
    exports.requireFunctionContract("useVideoZoom", 1, setOf("transform", "isZoomed", "setTransform"))
    val controls = exports.resolve("PlayerControlsOverlay", setOf("onMuteToggle", "visible", "onToggle", "onRotateScreen"))
    exports.requireNestedContract("PlayerControlsOverlay", setOf("onToggle", "onDoubleTap", "player-controls-rotate"))
    // The rotate button and the theatre layout use the default controller that `useScreenRotation()` reads.
    val rotation = exports.resolve("useScreenRotation", setOf("useControllerState", "isStub"))
    exports.requireFunctionContract("useScreenRotation", 2, setOf("orientation", "toggle", "isStub"))
    require(bundle.metroIndex.factoriesExporting("screenRotation").any {
        runCatching { bundle.metroIndex.export(it, "screenRotation").module }.getOrNull() == rotation.module
    }) { "UI settings: screen rotation controller export changed." }
    exports.requireNestedContract("useTheatreTransportControls", setOf("rotation", "toggle", "screen_rotation_button"))
    exports.requireNestedContract("useTheatreLayout", setOf("useScreenRotation", "rotation"))
    return assetSource("ui-gestures.js")
        .replace("__TWITCH_GESTURE_ZOOM_LAYER_MODULE__", layer.module.toString())
        .replace("__TWITCH_GESTURE_ZOOM_HOOK_MODULE__", zoom.module.toString())
        .replace("__TWITCH_GESTURE_CONTROLS_MODULE__", controls.module.toString())
        .replace("__TWITCH_GESTURE_ROTATION_MODULE__", rotation.module.toString())
}
