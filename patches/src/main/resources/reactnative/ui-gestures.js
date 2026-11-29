(function (runtime) {
    'use strict';
    // Classic Split player: a vertical swipe on the video enters (up, portrait) or leaves (down, landscape)
    // fullscreen through Twitch's own screen-rotation controller, the one its rotate button toggles.
    var ui = runtime.ui, KEY = 'player_swipe_gestures';
    // React Native layout units (dp) and milliseconds.
    var DISTANCE = 64, FLING_DISTANCE = 32, FLING_VELOCITY = 0.5, MAX_DURATION = 1500,
        DOMINANCE = 2, REVERSAL = 16, TAP_GUARD = 700, COOLDOWN = 1200;
    var context = null, rendering = null, load = null, controller, lastRotation = -Infinity;

    function contextOf(React) { return context || (context = React.createContext(null)); }

    function rotation() {
        if (controller !== undefined) return controller;
        controller = null;
        try {
            var value = load && load(__TWITCH_GESTURE_ROTATION_MODULE__).screenRotation;
            if (value && typeof value.toggle === 'function' && typeof value.getOrientation === 'function') controller = value;
            else runtime.log('swipe rotation contract failed');
        } catch (error) { runtime.log('swipe rotation unavailable'); }
        return controller;
    }

    function orientation() {
        var target = rotation();
        if (!target) return null;
        try {
            if (target.isStub === true) return null;
            var value = target.getOrientation();
            return value === 'portrait' || value === 'landscape' ? value : null;
        } catch (error) { return null; }
    }

    function rotate(state) {
        var target = rotation(), time = Date.now();
        state.guard = time + TAP_GUARD;
        if (!target || time - lastRotation < COOLDOWN) return;
        lastRotation = time;
        try {
            var pending = target.toggle();
            if (pending && typeof pending.then === 'function')
                pending.then(undefined, function () { runtime.log('swipe rotation failed'); });
        } catch (error) { runtime.log('swipe rotation failed'); }
    }

    // Twitch's own slide gesture claims downward drags while it is active and reports them here.
    function slideActive(props) {
        return props.gesturesEnabled === true && props.slideEnabled === true && typeof props.onSlideDownMinimize === 'function';
    }

    function eligible(state) {
        return state.enabled && state.classic > 0 && state.props.compact !== true;
    }

    // The direction this layer tracks itself: up in portrait, down in landscape when Twitch's slide is off.
    function wanted(state) {
        if (!eligible(state)) return null;
        var current = orientation();
        if (current === 'portrait') return state.zoomKnown && !state.zoomed ? 'up' : null;
        if (current === 'landscape') return slideActive(state.props) ? null : 'down';
        return null;
    }

    function classify(track, x, y, time) {
        var dx = x - track.x, dy = y - track.y, elapsed = Math.max(1, time - track.time), distance = Math.abs(dy);
        if (elapsed > MAX_DURATION || distance < DOMINANCE * Math.abs(dx)) return null;
        if (distance < DISTANCE && (distance < FLING_DISTANCE || distance / elapsed < FLING_VELOCITY)) return null;
        if (dy < 0 ? track.down > REVERSAL : track.up > REVERSAL) return null;
        return dy < 0 ? 'up' : 'down';
    }

    function point(event) {
        var native = event && event.nativeEvent;
        if (!native) return null;
        var touch = native.changedTouches && native.changedTouches[0] || native;
        return typeof touch.pageX === 'number' && typeof touch.pageY === 'number' ? touch : null;
    }

    function touches(event) {
        var list = event && event.nativeEvent && event.nativeEvent.touches;
        return list ? list.length : -1;
    }

    function follow(track, touch) {
        var dy = touch.pageY - track.y;
        track.up = Math.max(track.up, -dy);
        track.down = Math.max(track.down, dy);
        return classify(track, touch.pageX, touch.pageY, Date.now()) === track.direction;
    }

    // Passive observers: bubbling touch events never take the responder from Twitch's handlers.
    function handlers(state) {
        return {
            onTouchStart: function (event) {
                var touch = point(event);
                state.track = null;
                if (!touch || touches(event) !== 1) return;
                var direction = wanted(state);
                if (direction) state.track = {x: touch.pageX, y: touch.pageY, time: Date.now(), up: 0, down: 0, direction: direction};
            },
            onTouchMove: function (event) {
                var track = state.track, touch = point(event);
                if (!track) return;
                if (!touch || touches(event) !== 1) { state.track = null; return; }
                if (follow(track, touch)) state.guard = Date.now() + TAP_GUARD;
            },
            onTouchEnd: function (event) {
                var track = state.track, touch = point(event);
                state.track = null;
                if (!track || !touch || touches(event) > 0) return;
                if (follow(track, touch) && wanted(state) === track.direction) rotate(state);
            },
            onTouchCancel: function () { state.track = null; }
        };
    }

    function createState() {
        var state = {props: {}, enabled: false, classic: 0, zoomed: false, zoomKnown: false, guard: 0, track: null};
        state.handlers = handlers(state);
        state.slideDown = function () {
            var props = state.props;
            if (eligible(state) && orientation() === 'landscape') {
                rotate(state);
                return false; // Twitch resets the slide offset instead of minimizing.
            }
            return typeof props.onSlideDownMinimize === 'function' ? props.onSlideDownMinimize.apply(this, arguments) : undefined;
        };
        state.toggleAllowed = function () { return !state.enabled || Date.now() >= state.guard; };
        return state;
    }

    var touchProps = ['onTouchStart', 'onTouchMove', 'onTouchEnd', 'onTouchCancel'];

    runtime.decorate(__TWITCH_GESTURE_ZOOM_HOOK_MODULE__, 'useVideoZoom', function (original) {
        return function () {
            var result = original.apply(this, arguments);
            if (rendering && result && typeof result.isZoomed === 'boolean') {
                rendering.zoomed = result.isZoomed;
                rendering.zoomKnown = true;
            }
            return result;
        };
    });

    runtime.decorate(__TWITCH_GESTURE_ZOOM_LAYER_MODULE__, 'VideoZoomLayer', function (original, React, policy, require) {
        var Context = contextOf(React);
        if (!load) load = require;
        return function (props) {
            var enabled = ui.useEnabled(React, KEY);
            var holder = React.useRef(null);
            if (!holder.current) holder.current = createState();
            var state = holder.current;
            state.props = props;
            state.enabled = enabled;
            var next = enabled && typeof props.onSlideDownMinimize === 'function' ?
                Object.assign({}, props, {onSlideDownMinimize: state.slideDown}) : props;
            var outer = rendering, result;
            rendering = state;
            try { result = original.call(this, next); }
            finally { rendering = outer; }
            if (enabled && React.isValidElement(result) && result.props &&
                !touchProps.some(function (name) { return result.props[name] !== undefined; }))
                result = React.cloneElement(result, state.handlers);
            // Always present so toggling the option never remounts the video surface.
            return React.createElement(Context.Provider, {value: state}, result);
        };
    });

    // Classic controls mark their zoom layer as Classic Split and ignore the tap that ends a swipe.
    runtime.decorate(__TWITCH_GESTURE_CONTROLS_MODULE__, 'PlayerControlsOverlay', function (original, React) {
        var Context = contextOf(React);
        return function (props) {
            var gesture = React.useContext(Context);
            var enabled = ui.useEnabled(React, KEY);
            var latest = React.useRef(null);
            latest.current = {props: props, gesture: gesture};
            var toggle = React.useRef(null);
            if (!toggle.current) toggle.current = function () {
                var current = latest.current;
                if (current.gesture && !current.gesture.toggleAllowed()) return undefined;
                var callback = current.props.onToggle;
                return typeof callback === 'function' ? callback.apply(this, arguments) : undefined;
            };
            React.useEffect(function () {
                if (!gesture) return undefined;
                gesture.classic++;
                return function () { gesture.classic--; };
            }, [gesture]);
            var next = enabled && gesture && typeof props.onToggle === 'function' ?
                Object.assign({}, props, {onToggle: toggle.current}) : props;
            return original.call(this, next);
        };
    });
})(globalThis.__twitchPatchRuntime);
