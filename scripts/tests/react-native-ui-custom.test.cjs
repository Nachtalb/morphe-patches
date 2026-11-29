const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');
const root = path.resolve(__dirname, '../../patches/src/main/resources/reactnative');

function fixture() {
    const adapters = {}, preferences = {};
    const runtime = {ui: {useEnabled(React, key) { return preferences[key] === true; },
        enabled(key) { return preferences[key] === true; }}, log() {},
        decorate(id, name, adapter) { adapters[name] = adapter; },
        decorateType(id, name, adapter) { adapters[name] = adapter; }};
    const React = {
        createElement(type, props, ...children) {
            const {key = null, ...rest} = props || {};
            return {type, key, props: children.length ? {...rest, children: children.length === 1 ? children[0] : children} : rest};
        },
        isValidElement(node) { return Boolean(node && node.type && node.props); },
        cloneElement(node, props) { return {type: node.type, key: node.key, props: {...node.props, ...props}}; }
    };
    const source = fs.readFileSync(path.join(root, 'ui-custom.js'), 'utf8').replace(/__TWITCH_CUSTOM_[A-Z_]+_MODULE__/g, '10');
    vm.runInNewContext(source, {globalThis: {__twitchPatchRuntime: runtime}, WeakMap, Object, Array});
    return {React, preferences, adapt(name, original) { return adapters[name](original, React, runtime, () => ({})); }};
}

test('Continue Watching keeps its hooks but renders nothing when hidden', () => {
    const f = fixture(), seen = [];
    const render = f.adapt('FollowingContinueWatching', props => { seen.push(props.enabled); return 'shelf'; });
    assert.equal(render({enabled: true, data: 1}), 'shelf');
    f.preferences.home_hide_continue_watching = true;
    assert.equal(render({enabled: true, data: 1}), null);
    assert.deepEqual(seen, [true, false]);
});

test('Home opens on Following only when no tab was requested', () => {
    const f = fixture(), e = f.React.createElement;
    const Content = () => {};
    const tree = params => e('Provider', {children: e('Store', {children: [e('Bridge', {}), e(Content, {recsContext: 'r', params})]})});
    const content = result => result.props.children.props.children[1];
    let params;
    const render = f.adapt('DiscoveryFeedScreen', () => tree(params));
    assert.equal(content(render()).props.params, undefined);
    f.preferences.home_default_following = true;
    assert.equal(content(render()).props.params.initialTab, 'following');
    assert.equal(content(render()).type, Content);
    params = {subfeedSlug: 's'};
    const first = content(render()).props.params;
    assert.deepEqual({...first}, {subfeedSlug: 's', initialTab: 'following'});
    assert.equal(content(render()).props.params, first);
    params = {initialTab: 'clips'};
    assert.equal(content(render()).props.params, params);
});

test('own profile loses only its creator actions', () => {
    const f = fixture(), e = f.React.createElement;
    function ProfileAnalyticsAction() {}
    function ProfileAction() {}
    function OwnProfileActions() {
        return e('View', {children: [
            e('View', {children: [e(ProfileAction, {testID: 'channel-profile-stream-manager-button'}),
                e(ProfileAnalyticsAction, {profileID: '1'})]}),
            e('View', {children: e(ProfileAction, {testID: 'channel-profile-turbo-button'})})]});
    }
    const header = e('View', {children: [e('Banner', {}), e(OwnProfileActions, {profile: {id: '1'}})]});
    const render = f.adapt('ChannelProfileHeader', () => header);
    const actions = () => render({}).props.children[1];
    const wrapped = actions();
    assert.notEqual(wrapped.type, OwnProfileActions);
    assert.equal(actions().type, wrapped.type);
    assert.deepEqual(wrapped.props, {profile: {id: '1'}});
    assert.equal(wrapped.type(wrapped.props).props.children.length, 2);
    f.preferences.hide_creator_tools = true;
    const rows = wrapped.type(wrapped.props).props.children;
    assert.equal(rows.length, 1);
    assert.equal(rows[0].props.children.props.testID, 'channel-profile-turbo-button');
});

test('stories shelf drops only its create slot', () => {
    const f = fixture(), Shelf = () => {};
    const render = f.adapt('StoriesShelf', Shelf), props = {canCreateStories: true, stories: []};
    assert.deepEqual(render(props).props, props);
    f.preferences.hide_create_button = true;
    assert.deepEqual(render(props).props, {canCreateStories: false, stories: []});
    assert.equal(render(props).type, Shelf);
    f.preferences.hide_create_button = false;
    f.preferences.home_hide_stories_placeholder = true;
    assert.deepEqual(render({...props, showEmptyState: true}).props, {canCreateStories: true, stories: [], showEmptyState: false});
});

test('empty stories shelf collapses to the no-shelf layout', () => {
    const f = fixture();
    let previews = [], canCreateStories = false;
    const load = f.adapt('useStoryShelfPreviews', () => ({previews, loading: false}));
    const access = f.adapt('useStoriesCreationAccess', () => ({canCreateStories}));
    const hook = f.adapt('useStoriesShelf', props => props.shelfPresent);
    const chrome = f.adapt('FeedTopChrome', props => props.showStoriesShelf);
    const render = (present = true) => {
        load(); access();
        return [hook({shelfPresent: present}), chrome({showStoriesShelf: present, storyPreviews: previews, canCreateStories})];
    };
    assert.deepEqual(render(), [true, true]);
    f.preferences.home_hide_stories_placeholder = true;
    assert.deepEqual(render(), [false, false]);
    previews = [{story: null}];
    assert.deepEqual(render(), [false, false]);
    previews = [{story: {id: '1'}}];
    assert.deepEqual(render(), [true, true]);
    assert.deepEqual(render(false), [false, false]);
    previews = [];
    canCreateStories = true;
    assert.deepEqual(render(), [true, true]);
    f.preferences.hide_create_button = true;
    assert.deepEqual(render(), [false, false]);
    previews = undefined;
    assert.deepEqual(render(), [true, true]);
});

test('Vertical View eligibility and chat follow their switches', () => {
    const f = fixture();
    const eligible = f.adapt('isSkylineEligible', input => input.flagEnabled);
    assert.equal(eligible({flagEnabled: true}), true);
    f.preferences.disable_vertical_view = true;
    assert.equal(eligible({flagEnabled: true}), false);
    const Chat = () => {};
    const chat = f.adapt('ChatArea', Chat);
    assert.equal(chat({channelID: '1'}).type, Chat);
    f.preferences.disable_chat = true;
    assert.equal(chat({channelID: '1'}), null);
});

test('AMOLED palette blackens dark surfaces and leaves other themes alone', () => {
    let adapter;
    let enabled = false;
    const runtime = {module(id, value) { adapter = value; }, ui: {enabled(key) { return enabled && key === 'amoled_theme'; }}};
    vm.runInNewContext(fs.readFileSync(path.join(root, 'amoled.js'), 'utf8').replace('__TWITCH_PALETTE_MODULE__', '7'),
        {globalThis: {__twitchPatchRuntime: runtime}, Object});
    const exports = {darkTheme: {name: 'dark', colors: {backgroundBody: '#0E0E10', backgroundBase: '#18181b',
        backgroundAlt: '#1f1f23', textBase: '#0e0e10'}}, lightTheme: {colors: {backgroundBody: '#ffffff'}}};
    const light = exports.lightTheme;
    const dark = exports.darkTheme;
    adapter(exports);
    assert.equal(exports.darkTheme, dark);
    enabled = true;
    assert.deepEqual({...exports.darkTheme.colors},
        {backgroundBody: '#000000', backgroundBase: '#000000', backgroundAlt: '#1f1f23', textBase: '#0e0e10'});
    assert.equal(exports.darkTheme.name, 'dark');
    assert.equal(exports.lightTheme, light);
});

test('chat disabled forces the landscape no-chat mode and leaves portrait alone', () => {
    const f = fixture(), seen = [];
    const temp = {mode: 'landscape-column-chat', chatMode: 'temp-column-chat', cycleChatMode() {}};
    let output;
    const hook = f.adapt('useTheatreLayoutMode', input => { seen.push(input); return output; });
    const input = {isPortrait: false, persistedChatMode: 'one-chat', cycleableModes: ['column-chat', 'one-chat', 'no-chat']};
    output = {mode: 'landscape-one-chat', chatMode: 'one-chat'};
    assert.equal(hook(input), output);
    assert.equal(seen[0], input);
    f.preferences.disable_chat = true;
    output = {mode: 'landscape-no-chat', chatMode: 'no-chat'};
    assert.equal(hook(input), output);
    assert.deepEqual([...seen[1].cycleableModes], ['no-chat']);
    assert.deepEqual([...seen[1].enabledModes], ['no-chat']);
    assert.equal(seen[1].persistedChatMode, 'one-chat');
    output = temp;
    const forced = hook(input);
    assert.equal(seen[2].cycleableModes, seen[1].cycleableModes);
    assert.equal(forced.mode, 'landscape-no-chat');
    assert.equal(forced.chatMode, 'no-chat');
    assert.equal(forced.cycleChatMode, temp.cycleChatMode);
    assert.equal(hook(input), forced);
    assert.equal(temp.mode, 'landscape-column-chat');
    const portrait = {isPortrait: true, cycleableModes: ['column-chat']};
    output = {mode: 'portrait', chatMode: 'column-chat'};
    assert.equal(hook(portrait), output);
    assert.equal(seen[seen.length - 1], portrait);
});

test('chat disabled keeps the portrait channel header expanded', () => {
    const f = fixture();
    let value = 'partial';
    const visibility = f.adapt('useMetadataVisibility', () => value);
    assert.equal(visibility(), 'partial');
    f.preferences.disable_chat = true;
    assert.equal(visibility(), 'full');
    value = 'hidden';
    assert.equal(visibility(), 'hidden');
    value = 'full';
    assert.equal(visibility(), 'full');
});

test('chat disabled removes the chat mode button callback only', () => {
    const f = fixture(), cycle = () => {};
    const controls = f.adapt('PlayerControlsOverlay', props => props);
    const props = {onChatModeCycle: cycle, isLandscape: true, visible: true};
    assert.equal(controls(props), props);
    f.preferences.disable_chat = true;
    assert.deepEqual({...controls(props)}, {onChatModeCycle: undefined, isLandscape: true, visible: true});
    assert.equal(props.onChatModeCycle, cycle);
    const plain = {isLandscape: true};
    assert.equal(controls(plain), plain);
});

test('fullscreen overlay chat and side buttons follow their switches', () => {
    const f = fixture(), Host = () => {}, Actions = () => {};
    const host = f.adapt('OneChatOverlayHost', Host);
    const actions = f.adapt('OverlayActionButtons', Actions);
    assert.equal(host({width: 1}).type, Host);
    assert.equal(actions({testID: 'a'}).type, Actions);
    assert.deepEqual(actions({testID: 'a'}).props, {testID: 'a'});
    f.preferences.disable_chat = true;
    assert.equal(host({width: 1}), null);
    assert.equal(actions({testID: 'a'}).type, Actions);
    f.preferences.fullscreen_hide_side_actions = true;
    assert.equal(actions({testID: 'a'}), null);
});

test('chat disabled removes chat rows from stream settings', () => {
    const f = fixture(), toggle = () => {}, chatSettings = () => {};
    const sheet = f.adapt('PlaybackSettingsSheet', props => props);
    const props = {visible: true, chatModeShortcuts: {cycleableModes: []}, onToggleChatModeEnabled: toggle,
        onOpenChatSettings: chatSettings, showOverlayCustomizations: true, chatOnly: false, onChatOnlyChange: toggle};
    assert.equal(sheet(props), props);
    f.preferences.disable_chat = true;
    const next = sheet(props);
    assert.equal(next.visible, true);
    for (const key of ['chatModeShortcuts', 'onToggleChatModeEnabled', 'onOpenChatSettings', 'onChatOnlyChange'])
        assert.equal(next[key], undefined, key);
    assert.equal(next.showOverlayCustomizations, false);
    assert.equal(props.onOpenChatSettings, chatSettings);
    assert.equal(sheet({...props, chatOnly: true}).onChatOnlyChange, toggle);
});
