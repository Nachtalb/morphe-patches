(function (runtime) {
    'use strict';
    runtime.target(__TWITCH_TARGET_MODULE__, '__TWITCH_TARGET_EXPORT__', function (original, React) {
        var wrappers = new WeakMap();
        // The button lives inside a private component, so its element is re-created around a filtering wrapper.
        function wrap(type) {
            if (!wrappers.has(type)) wrappers.set(type, function (props) {
                var result = type.apply(this, arguments);
                var id = (props.testID === undefined ? 'highlight-drops' : String(props.testID)) + '-turbo';
                return runtime.policyHook(React, 1) && result && result.props && result.props.testID === id ? null : result;
            });
            return wrappers.get(type);
        }
        function visit(node, featured, depth) {
            if (depth > 8) return node;
            if (Array.isArray(node)) {
                var next = node.map(function (child) { return visit(child, featured, depth + 1); });
                return next.some(function (child, index) { return child !== node[index]; }) ? next : node;
            }
            if (!React.isValidElement(node)) return node;
            if (typeof node.type === 'function' && featured && node.props.featured === featured && 'openSurface' in node.props)
                return React.createElement(wrap(node.type), node.key === null ? node.props : Object.assign({}, node.props, {key: node.key}));
            if (node.props.children === undefined) return node;
            var children = visit(node.props.children, featured, depth + 1);
            return children === node.props.children ? node : React.cloneElement(node, {children: children});
        }
        return function (props) {
            var result = original.apply(this, arguments);
            return runtime.policyHook(React, 1) ? visit(result, props && props.featured, 0) : result;
        };
    }, false);
})(globalThis.__twitchPatchRuntime);
