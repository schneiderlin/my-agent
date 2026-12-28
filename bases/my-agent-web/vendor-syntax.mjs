// Regenerate the offline Worker assets: node bases/my-agent-web/vendor-syntax.mjs
import {execFileSync} from 'node:child_process';
import {copyFileSync, mkdirSync, mkdtempSync, readFileSync, rmSync, writeFileSync} from 'node:fs';
import {tmpdir} from 'node:os';

const out = new URL('resources/public/syntax/', import.meta.url);
const tmp = mkdtempSync(`${tmpdir()}/reader-`);
const languages = ['java', 'clojure', 'javascript', 'typescript', 'tsx'];
mkdirSync(out, {recursive: true});
try {
  execFileSync('npm', ['install', '--prefix', tmp, '--ignore-scripts', '--no-audit', '--no-fund',
    'web-tree-sitter@0.26.10', ...languages.map(l => `@lumis-sh/wasm-${l}@0.26.${l === 'javascript' ? 6 : 5}`)]);
  const copy = (src, dest) => copyFileSync(`${tmp}/node_modules/${src}`, new URL(dest, out));
  for (const file of ['web-tree-sitter.js', 'web-tree-sitter.wasm', 'LICENSE']) copy(`web-tree-sitter/${file}`, file);
  for (const lang of languages) {
    const dir = `@lumis-sh/wasm-${lang}`;
    copy(`${dir}/tree-sitter-${lang}.wasm`, `${lang}.wasm`);
    copy(`${dir}/LICENSE`, `${lang}.LICENSE`);
    const pkg = JSON.parse(readFileSync(`${tmp}/node_modules/${dir}/lumis.json`));
    writeFileSync(new URL(`${lang}.scm`, out), pkg.languages[lang].highlights);
  }
} finally {
  rmSync(tmp, {recursive: true, force: true});
}
