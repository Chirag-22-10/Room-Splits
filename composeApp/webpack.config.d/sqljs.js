// Ship sql.js's WebAssembly binary next to the bundle so the SQLDelight worker can load it.
const CopyWebpackPlugin = require('copy-webpack-plugin');

config.plugins.push(
    new CopyWebpackPlugin({
        patterns: ['../../node_modules/sql.js/dist/sql-wasm.wasm'],
    }),
);

config.resolve = config.resolve || {};
config.resolve.fallback = Object.assign({}, config.resolve.fallback, { fs: false, path: false, crypto: false });
