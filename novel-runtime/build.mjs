import { build } from 'esbuild';

await build({
  entryPoints: ['src/index.js'],
  outfile: '../app/src/main/assets/novel-plugins/runtime.js',
  bundle: true,
  minify: true,
  // The engine of the app has no jobs queue of its own, so nothing may become a native async function
  target: 'es2016',
  platform: 'browser',
  format: 'iife',
  legalComments: 'none',
  charset: 'ascii',
});
