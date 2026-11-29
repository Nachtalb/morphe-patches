const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');
const root = path.resolve(__dirname, '../../patches/src/main/resources/reactnative');

// Minimal hook host: each component instance keeps its slots, effects run after each render.
function fixture() {
    const adapters = {}, preferences = {}, clock = {now: 1000}, calls = [];
    const rotation = {orientation: 'portrait', isStub: false,
        getOrientation() { return this.orientation; },
        toggle() { calls.push(this.orientation); return {then() {}}; }};
    const runtime = {ui: {useEnabled(React, key) { return preferences[key] === true; }}, log() {},
        decorate(id, name, adapter) { adapters[name] = adapter; }};
    let slots = null, index = 0;
    const React = {
        createContext(value) { return (React.context = {current: value, Provider: 'Provider'}); },
        useContext(context) { index++; return context.current; },
        useRef(value) { const i = index++; if (!(i in slots)) slots[i] = {current: value}; return slots[i]; },
        useEffect(effect, deps) {
            const i = index++, previous = slots[i];
            if (previous && deps.every((dep, at) => dep === previous.deps[at])) return;
            if (previous && previous.cleanup) previous.cleanup();
            slots[i] = {deps, cleanup: effect()};
        },
        createElement(type, props, ...children) {
            const {key = null, ...rest} = props || {};
            return {type, key, props: children.length ? {...rest, children: children[0]} : rest};
        },
        isValidElement(node) { return Boolean(node && node.type && node.props); },
        cloneElement(node, props) { return {type: node.type, key: node.key, props: {...node.props, ...props}}; }
    };
    const source = fs.readFileSync(path.join(root, 'ui-gestures.js'), 'utf8').replace(/__TWITCH_GESTURE_[A-Z_]+_MODULE__/g, '10');
    vm.runInNewContext(source, {globalThis: {__twitchPatchRuntime: runtime}, Date: {now: () => clock.now}, Math, Object, Infinity});
    const require = () => ({screenRotation: rotation});
    function instance(render) {
        const own = {};
        return function () {
            const outer = slots, outerIndex = index;
            slots = own; index = 0;
            try { return render.apply(this, arguments); } finally { slots = outer; index = outerIndex; }
        };
    }
    function adapt(name, original) { return instance(adapters[name](original, React, runtime, require)); }
    return {React, preferences, clock, calls, rotation, adapters, adapt, instance};
}

function player(f, options = {}) {
    let zoomed = options.zoomed === true;
    const useVideoZoom = f.adapters.useVideoZoom(() => ({isZoomed: zoomed}), f.React, {}, () => ({}));
    const minimized = [];
    const surface = {type: 'View', props: {testID: 'theatre-video-zoom'}};
    let seen;
    const layer = f.adapt('VideoZoomLayer', props => { seen = props; useVideoZoom(); return surface; });
    const toggles = [];
    const overlay = f.adapt('PlayerControlsOverlay', props => props);
    const props = {gesturesEnabled: true, slideEnabled: true, compact: false,
        onSlideDownMinimize() { minimized.push(true); return true; }, ...options.props};
    const controlsProps = {visible: false, onToggle() { toggles.push(true); }};
    let output, controls;
    function render() {
        output = layer(props);
        f.React.context.current = output.props.value;
        controls = overlay(controlsProps);
        return output;
    }
    render();
    return {
        render, surface, minimized, toggles,
        get root() { return output.props.children; },
        get seen() { return seen; },
        get controls() { return controls; },
        setZoom(value) { zoomed = value; render(); },
        swipe(from, to, duration = 200) {
            const h = output.props.children.props, at = (x, y, count) => ({nativeEvent: {pageX: x, pageY: y,
                touches: Array(count).fill({}), changedTouches: [{pageX: x, pageY: y}]}});
            h.onTouchStart(at(from[0], from[1], 1));
            f.clock.now += duration / 2;
            h.onTouchMove(at((from[0] + to[0]) / 2, (from[1] + to[1]) / 2, 1));
            f.clock.now += duration / 2;
            h.onTouchMove(at(to[0], to[1], 1));
            h.onTouchEnd(at(to[0], to[1], 0));
        }
    };
}

test('off leaves the surface, the slide callback and the tap callback untouched', () => {
    const f = fixture(), p = player(f);
    assert.equal(p.root, p.surface);
    assert.equal(p.seen.onSlideDownMinimize(), true);
    assert.equal(p.minimized.length, 1);
    assert.equal(p.controls.onToggle.name, 'onToggle');
    assert.equal(p.root.props.onTouchStart, undefined);
});

test('portrait swipe up rotates once and swallows the tap that ends it', () => {
    const f = fixture(), p = player(f);
    f.preferences.player_swipe_gestures = true;
    p.render();
    const handlers = p.root.props.onTouchStart;
    p.render();
    assert.equal(p.root.props.onTouchStart, handlers);
    assert.equal(p.root.props.testID, 'theatre-video-zoom');
    p.swipe([200, 150], [205, 60]);
    assert.deepEqual(f.calls, ['portrait']);
    p.controls.onToggle();
    assert.equal(p.toggles.length, 0);
    f.clock.now += 2000;
    p.controls.onToggle();
    assert.equal(p.toggles.length, 1);
});

test('portrait ignores downward, horizontal, short, slow and zoomed swipes', () => {
    const f = fixture(), p = player(f);
    f.preferences.player_swipe_gestures = true;
    p.render();
    p.swipe([200, 60], [200, 160]);
    p.swipe([100, 150], [260, 90]);
    p.swipe([200, 150], [200, 130]);
    p.swipe([200, 150], [200, 110], 1000);
    p.swipe([200, 150], [200, 60], 3000);
    p.setZoom(true);
    p.swipe([200, 150], [200, 60]);
    assert.deepEqual(f.calls, []);
    p.setZoom(false);
    p.swipe([200, 150], [200, 110], 40);
    assert.deepEqual(f.calls, ['portrait']);
});

test('second finger or cancel abandons the swipe', () => {
    const f = fixture(), p = player(f);
    f.preferences.player_swipe_gestures = true;
    p.render();
    const h = p.root.props, at = (y, count) => ({nativeEvent: {pageX: 200, pageY: y, touches: Array(count).fill({})}});
    h.onTouchStart(at(150, 1));
    h.onTouchMove(at(100, 2));
    h.onTouchEnd(at(40, 0));
    h.onTouchStart(at(150, 1));
    h.onTouchCancel();
    h.onTouchEnd(at(40, 0));
    assert.deepEqual(f.calls, []);
});

test('fullscreen slide down leaves fullscreen instead of minimizing', () => {
    const f = fixture(), p = player(f);
    f.preferences.player_swipe_gestures = true;
    f.rotation.orientation = 'landscape';
    p.render();
    assert.equal(p.seen.onSlideDownMinimize(), false);
    assert.deepEqual(f.calls, ['landscape']);
    assert.equal(p.minimized.length, 0);
    p.swipe([300, 60], [300, 200]);
    assert.deepEqual(f.calls, ['landscape']);
    f.rotation.orientation = 'portrait';
    assert.equal(p.seen.onSlideDownMinimize(), true);
    assert.equal(p.minimized.length, 1);
});

test('fullscreen without Twitch slide tracks the downward swipe itself', () => {
    const f = fixture(), p = player(f, {props: {gesturesEnabled: false}});
    f.preferences.player_swipe_gestures = true;
    f.rotation.orientation = 'landscape';
    p.render();
    p.swipe([300, 200], [300, 100]);
    assert.deepEqual(f.calls, []);
    p.swipe([300, 60], [300, 200]);
    assert.deepEqual(f.calls, ['landscape']);
});

test('needs classic controls, a full player and a real rotation controller', () => {
    const f = fixture();
    f.preferences.player_swipe_gestures = true;
    const compact = player(f, {props: {compact: true}});
    compact.swipe([200, 150], [200, 60]);
    const useVideoZoom = f.adapters.useVideoZoom(() => ({isZoomed: false}), f.React, {}, () => ({}));
    const layer = f.adapt('VideoZoomLayer', () => { useVideoZoom(); return {type: 'View', props: {}}; });
    const lone = layer({gesturesEnabled: true}).props.children.props;
    lone.onTouchStart({nativeEvent: {pageX: 0, pageY: 150, touches: [{}]}});
    lone.onTouchEnd({nativeEvent: {pageX: 0, pageY: 40, touches: []}});
    assert.deepEqual(f.calls, []);
    const stub = player(f);
    f.rotation.isStub = true;
    stub.swipe([200, 150], [200, 60]);
    assert.deepEqual(f.calls, []);
});
