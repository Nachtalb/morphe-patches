(function (runtime) {
    'use strict';
    var ui = runtime.ui;

    // Bounded element-tree rewrite. `visitor` returns undefined to descend, or a replacement (null removes).
    function rewrite(React, root, visitor, prune) {
        var count = 0, limit = {};
        function visit(node, depth) {
            if (++count > 512 || depth > 24) throw limit;
            if (Array.isArray(node)) {
                var next = node.map(function (child) { return visit(child, depth + 1); });
                if (next.every(function (child, index) { return child === node[index]; })) return node;
                return next.filter(function (child) { return child !== null; });
            }
            if (!React.isValidElement(node)) return node;
            var replaced = visitor(node);
            if (replaced !== undefined) return replaced;
            var children = node.props.children;
            if (children === undefined || typeof children === 'function') return node;
            var updated = visit(children, depth + 1);
            if (updated === children) return node;
            if (prune && (updated === null || Array.isArray(updated) && !updated.length)) return null;
            return React.cloneElement(node, {children: updated});
        }
        try { return visit(root, 0); }
        catch (error) { if (error !== limit) throw error; runtime.log('custom UI tree limit'); return root; }
    }

    // Home > Following: Continue Watching shelf. The shelf keeps its hooks but stops fetching.
    runtime.decorate(__TWITCH_CUSTOM_CONTINUE_MODULE__, 'FollowingContinueWatching', function (original, React) {
        return function (props) {
            var hidden = ui.useEnabled(React, 'home_hide_continue_watching');
            var result = original.call(this, hidden ? Object.assign({}, props, {enabled: false}) : props);
            return hidden ? null : result;
        };
    });

    // Home: open on Following unless a link asks for a specific tab.
    runtime.decorate(__TWITCH_CUSTOM_FEED_MODULE__, 'DiscoveryFeedScreen', function (original, React) {
        var patched = new WeakMap(), fallback = Object.freeze({initialTab: 'following'});
        return function () {
            var enabled = ui.useEnabled(React, 'home_default_following');
            var result = original.apply(this, arguments);
            if (!enabled) return result;
            return rewrite(React, result, function (node) {
                var props = node.props;
                if (!props || !('recsContext' in props) || !('params' in props)) return undefined;
                var params = props.params;
                if (params != null && params.initialTab != null) return node;
                var next = params == null ? fallback : patched.get(params);
                if (!next) {
                    next = Object.assign({}, params, {initialTab: 'following'});
                    patched.set(params, next);
                }
                return React.cloneElement(node, {params: next});
            });
        };
    });

    // Own profile: Stream Manager and Analytics actions.
    var creatorActions = /^channel-profile-(stream-manager|analytics)-button$/;
    runtime.decorate(__TWITCH_CUSTOM_PROFILE_MODULE__, 'ChannelProfileHeader', function (original, React) {
        var wrappers = new WeakMap();
        function wrap(type) {
            var wrapper = wrappers.get(type);
            if (wrapper) return wrapper;
            wrapper = function (props) {
                var hidden = ui.useEnabled(React, 'hide_creator_tools');
                var result = type.apply(this, arguments);
                if (!hidden) return result;
                return rewrite(React, result, function (node) {
                    var id = node.props.testID;
                    if (typeof id === 'string' && creatorActions.test(id)) return null;
                    if (typeof node.type === 'function' && node.type.name === 'ProfileAnalyticsAction') return null;
                    return undefined;
                }, true);
            };
            wrappers.set(type, wrapper);
            return wrapper;
        }
        return function () {
            var result = original.apply(this, arguments);
            return rewrite(React, result, function (node) {
                if (typeof node.type !== 'function' || node.type.name !== 'OwnProfileActions') return undefined;
                var props = node.key == null ? node.props : Object.assign({key: node.key}, node.props);
                return React.createElement(wrap(node.type), props);
            });
        };
    });

    // Following: the "create a story" slot and the empty-state message of the stories shelf.
    runtime.decorate(__TWITCH_CUSTOM_STORIES_MODULE__, 'StoriesShelf', function (original, React) {
        return function (props) {
            var noCreate = ui.useEnabled(React, 'hide_create_button') && props.canCreateStories;
            var noPlaceholder = ui.useEnabled(React, 'home_hide_stories_placeholder') && props.showEmptyState;
            if (!noCreate && !noPlaceholder) return React.createElement(original, props);
            var next = Object.assign({}, props);
            if (noCreate) next.canCreateStories = false;
            if (noPlaceholder) next.showEmptyState = false;
            return React.createElement(original, next);
        };
    });

    // Home: an empty stories shelf switches to Twitch's own no-shelf layout. Twitch ignores a measured height
    // of 0, so a shelf that empties after loading would otherwise keep its space. DiscoveryFeedContent calls the
    // three hooks below in this order while rendering; they have no other caller.
    var shelf = {previews: null, canCreate: false};
    function isShelfEmpty(previews, canCreate, createHidden) {
        return Array.isArray(previews) && !(canCreate === true && !createHidden) &&
            !previews.some(function (preview) { return preview && preview.story != null; });
    }
    runtime.decorate(__TWITCH_CUSTOM_PREVIEWS_MODULE__, 'useStoryShelfPreviews', function (original) {
        return function () {
            var result = original.apply(this, arguments);
            shelf.previews = result ? result.previews : null;
            return result;
        };
    });
    runtime.decorate(__TWITCH_CUSTOM_CREATION_MODULE__, 'useStoriesCreationAccess', function (original) {
        return function () {
            var result = original.apply(this, arguments);
            shelf.canCreate = Boolean(result && result.canCreateStories);
            return result;
        };
    });
    runtime.decorate(__TWITCH_CUSTOM_SHELF_MODULE__, 'useStoriesShelf', function (original, React) {
        return function (props) {
            var hide = ui.useEnabled(React, 'home_hide_stories_placeholder');
            var createHidden = ui.useEnabled(React, 'hide_create_button');
            if (!hide || !props || props.shelfPresent === false || !isShelfEmpty(shelf.previews, shelf.canCreate, createHidden))
                return original.apply(this, arguments);
            return original.call(this, Object.assign({}, props, {shelfPresent: false}));
        };
    });
    runtime.decorateType(__TWITCH_CUSTOM_CHROME_MODULE__, 'FeedTopChrome', function (original, React) {
        return function (props) {
            var hide = ui.useEnabled(React, 'home_hide_stories_placeholder');
            var createHidden = ui.useEnabled(React, 'hide_create_button');
            var next = hide && props.showStoriesShelf && isShelfEmpty(props.storyPreviews, props.canCreateStories, createHidden) ?
                Object.assign({}, props, {showStoriesShelf: false}) : props;
            return original.call(this, next);
        };
    });

    // Player: Vertical View eligibility.
    runtime.decorate(__TWITCH_CUSTOM_SKYLINE_MODULE__, 'isSkylineEligible', function (original) {
        return function () {
            return ui.enabled('disable_vertical_view') ? false : original.apply(this, arguments);
        };
    });

    // Player: live chat.
    runtime.decorate(__TWITCH_CUSTOM_CHAT_MODULE__, 'ChatArea', function (original, React) {
        return function (props) {
            var hidden = ui.useEnabled(React, 'disable_chat');
            return hidden ? null : React.createElement(original, props);
        };
    });

    // Calls `original` with the first argument's props merged with `changes`.
    function withProps(original, self, args, changes) {
        var next = Array.prototype.slice.call(args);
        next[0] = Object.assign({}, args[0], changes);
        return original.apply(self, next);
    }

    // Player, chat disabled: landscape uses Twitch's own no-chat mode, so the overlay chat,
    // its Send chat button and the mode button are never laid out. Portrait is untouched.
    var noChatModes = Object.freeze(['no-chat']), noChatCycle = Object.freeze({cycleableModes: noChatModes, enabledModes: noChatModes});
    runtime.decorate(__TWITCH_CUSTOM_LAYOUT_MODE_MODULE__, 'useTheatreLayoutMode', function (original, React) {
        var forced = new WeakMap();
        return function (input) {
            var hidden = ui.useEnabled(React, 'disable_chat');
            if (!hidden || !input || input.isPortrait) return original.apply(this, arguments);
            var result = withProps(original, this, arguments, noChatCycle);
            // A temporary column chat keeps its own state; report it as no chat as well.
            if (!result || typeof result.mode !== 'string' || result.mode.indexOf('landscape-') !== 0 ||
                result.mode === 'landscape-no-chat') return result;
            var next = forced.get(result);
            if (!next) {
                next = Object.assign({}, result, {mode: 'landscape-no-chat', chatMode: 'no-chat'});
                forced.set(result, next);
            }
            return next;
        };
    });

    // Player, chat disabled: the portrait channel header stays expanded instead of collapsing with the controls.
    runtime.decorate(__TWITCH_CUSTOM_METADATA_STATE_MODULE__, 'useMetadataVisibility', function (original, React) {
        return function () {
            var pinned = ui.useEnabled(React, 'disable_chat');
            var visibility = original.apply(this, arguments);
            return pinned && visibility === 'partial' ? 'full' : visibility;
        };
    });

    // Player controls, chat disabled: no chat mode button.
    var noCycle = Object.freeze({onChatModeCycle: undefined});
    runtime.decorate(__TWITCH_CUSTOM_CONTROLS_MODULE__, 'PlayerControlsOverlay', function (original, React) {
        return function (props) {
            var hidden = ui.useEnabled(React, 'disable_chat');
            if (!hidden || !props || props.onChatModeCycle == null) return original.apply(this, arguments);
            return withProps(original, this, arguments, noCycle);
        };
    });

    // Fullscreen overlay chat, chat disabled. Normally never mounted because of the no-chat mode above.
    runtime.decorate(__TWITCH_CUSTOM_ONE_CHAT_MODULE__, 'OneChatOverlayHost', function (original, React) {
        return function (props) {
            var hidden = ui.useEnabled(React, 'disable_chat');
            return hidden ? null : React.createElement(original, props);
        };
    });

    // Fullscreen side buttons (follow, subscribe, gift, Bits, emotes, Send chat). Wraps the Classic Split
    // button filter from ui-controls.js, which owns this export's target.
    runtime.decorate(__TWITCH_CUSTOM_OVERLAY_ACTIONS_MODULE__, 'OverlayActionButtons', function (original, React) {
        return function (props) {
            var hidden = ui.useEnabled(React, 'fullscreen_hide_side_actions');
            return hidden ? null : React.createElement(original, props);
        };
    });

    // Stream settings, chat disabled: chat mode shortcuts, the CHAT card and Chat Only (kept while active so it can be turned off).
    var noChatSettings = Object.freeze({chatModeShortcuts: undefined, onToggleChatModeEnabled: undefined,
        onOpenChatSettings: undefined, showOverlayCustomizations: false});
    var noChatOnly = Object.freeze(Object.assign({onChatOnlyChange: undefined}, noChatSettings));
    runtime.decorate(__TWITCH_CUSTOM_PLAYBACK_MODULE__, 'PlaybackSettingsSheet', function (original, React) {
        return function (props) {
            var hidden = ui.useEnabled(React, 'disable_chat');
            if (!hidden || !props) return original.apply(this, arguments);
            return withProps(original, this, arguments, props.chatOnly === true ? noChatSettings : noChatOnly);
        };
    });
})(globalThis.__twitchPatchRuntime);
