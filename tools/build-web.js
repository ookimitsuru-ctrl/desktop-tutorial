// game/ → game/dist (WIRED) と game/dist-texer (TEXER)。esbuild で 1 ファイルにバンドル
//   node tools/build-web.js [wired|texer] [--debug]   省略時は両方
const esbuild = require('esbuild');
const fs = require('fs');
const path = require('path');
const root = path.resolve(__dirname, '..');
const watch = process.argv.includes('--debug');
const only = process.argv.slice(2).filter((a) => !a.startsWith('--'));
const VARIANTS = {
  wired: { out: 'dist', title: 'WIRED', shatter: 'ワイヤーが砕け散ります', tex: false },
  texer: { out: 'dist-texer', title: 'TEXER', shatter: '装甲が砕け散ります', tex: true },
};
const assets = path.join(root, 'game/assets');
// file:// でも確実に読めるよう、BGM とテクスチャは base64 の JS として同梱する
function bgmJs() {
  let s = 'window.__BGM={};';
  for (const f of fs.readdirSync(assets).sort()) {
    const m = f.match(/^bgm_(.+)\.ogg$/);
    if (m) s += 'window.__BGM[' + JSON.stringify(m[1]) + ']="' + fs.readFileSync(path.join(assets, f)).toString('base64') + '";';
  }
  return s;
}
function texJs() {
  let s = 'window.__TEX={};';
  const dir = path.join(assets, 'tex');
  for (const f of fs.readdirSync(dir).sort()) if (f.endsWith('.webp')) s += 'window.__TEX[' + JSON.stringify(f.slice(0, -5)) + ']="data:image/webp;base64,' + fs.readFileSync(path.join(dir, f)).toString('base64') + '";';
  return s;
}
(async () => {
  for (const name of only.length ? only : Object.keys(VARIANTS)) {
    const v = VARIANTS[name]; if (!v) throw new Error('unknown variant: ' + name);
    const out = path.join(root, 'game', v.out);
    fs.rmSync(out, { recursive: true, force: true });
    fs.mkdirSync(out, { recursive: true });
    await esbuild.build({
      entryPoints: [path.join(root, 'game/src/main.js')],
      bundle: true, format: 'iife', target: ['chrome80'],
      minify: !watch, sourcemap: watch ? 'inline' : false,
      outfile: path.join(out, 'game.js'), legalComments: 'none',
      // TEXER: 描画の差し替え口 (variant.js) を tex/index.js に向ける
      plugins: v.tex ? [{ name: 'variant', setup(b) { b.onResolve({ filter: /variant\.js$/ }, () => ({ path: path.join(root, 'game/src/tex/index.js') })); } }] : [],
    });
    const html = fs.readFileSync(path.join(root, 'game/index.html'), 'utf8').split('%TITLE%').join(v.title).replace('%SHATTER%', v.shatter).replace('%TEXJS%', v.tex ? '<script src="tex.js"></script>\n' : '');
    fs.writeFileSync(path.join(out, 'index.html'), html);
    fs.writeFileSync(path.join(out, 'bgm.js'), bgmJs());
    if (v.tex) fs.writeFileSync(path.join(out, 'tex.js'), texJs());
    console.log('built', v.title, '→', path.relative(root, out), fs.statSync(path.join(out, 'game.js')).size, 'bytes');
  }
})().catch((e) => { console.error(e); process.exit(1); });
