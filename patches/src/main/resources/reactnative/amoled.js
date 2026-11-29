(function (runtime) {
    'use strict';
    // Twitch's two darkest surfaces (body and base) become pure black.
    var steps = {'#0e0e10': '#000000', '#18181b': '#000000'};
    function darken(theme) {
        if (!theme || typeof theme !== 'object' || !theme.colors) return theme;
        var colors = Object.assign({}, theme.colors);
        Object.keys(colors).forEach(function (key) {
            var value = colors[key];
            if (typeof value !== 'string' || key.indexOf('background') !== 0) return;
            var replacement = steps[value.toLowerCase()];
            if (replacement) colors[key] = replacement;
        });
        return Object.assign({}, theme, {colors: colors});
    }
    runtime.module(__TWITCH_PALETTE_MODULE__, function (exports) {
        ['darkTheme'].forEach(function (name) {
            var original = exports[name];
            if (!original || !original.colors) return;
            var black = darken(original);
            Object.defineProperty(exports, name, {configurable: true, enumerable: true,
                get: function () { return runtime.ui && runtime.ui.enabled('amoled_theme') ? black : original; },
                set: function (value) { original = value; black = darken(value); }});
        });
    });
})(globalThis.__twitchPatchRuntime);
