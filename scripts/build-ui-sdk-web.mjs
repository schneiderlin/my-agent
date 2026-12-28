import fs from 'node:fs';
import path from 'node:path';
import esbuild from 'esbuild';

// The `@ui-sdk/web` custom elements are ESM that Closure cannot parse (private
// class fields), so they cannot go through Shadow's npm pipeline. This bundles
// each component this repository uses into a plain ES module the browser loads
// at runtime; the owning ClojureScript namespace imports that URL instead of the
// package. See docs/decisions/ui-sdk-behaviors.md.
const root = process.cwd();
const outdir = path.join(root, 'components/re-frame-component/resources/public/re-frame-component/ui-sdk');

// One bundle per component, so a host that only renders a switch never downloads
// the token input's editor. A new ui-sdk component adds an entry here.
const entries = {
  // `ui-switch` / `ui-switch-thumb` — the controlled boolean setting.
  switch: 'import "@ui-sdk/web/switch"\n',
  command: 'import "@ui-sdk/web/command"\n',
  shortcuts: 'export { registerShortcut, formatShortcut } from "@ui-sdk/core/shortcuts"\n',
  // `ui-segmented-control` / `ui-segmented-control-item` — one answer on a
  // short scale, with the radiogroup keyboard model.
  'segmented-control': 'import "@ui-sdk/web/segmented-control"\n',
  combobox: 'import "@ui-sdk/web/combobox"\n',
  'hover-card': 'import "@ui-sdk/web/hover-card"\n',
  menu: 'import "@ui-sdk/web/menu"\n',
  select: 'import "@ui-sdk/web/select"\n',
  // `ui-collapsible` / `ui-collapsible-trigger` / `ui-collapsible-panel` — one
  // disclosure: the ARIA pattern, the trigger's press, and the open state a
  // caller paints from.
  collapsible: 'import "@ui-sdk/web/collapsible"\n',
  // `ui-tree` / `ui-tree-item` / `ui-tree-item-label` / `ui-tree-item-indicator`
  // / `ui-tree-group` — the keyboard model, expansion and selection of one
  // nested list.
  tree: 'import "@ui-sdk/web/tree"\n',
  // `ui-token-input` / `ui-token-input-editor` / `ui-token-input-token` plus the
  // `ui-trigger-menu` family it composes with.
  'token-input': 'import "@ui-sdk/web/token-input"\nimport "@ui-sdk/web/trigger-menu"\n',
};

fs.mkdirSync(outdir, { recursive: true });

for (const [name, contents] of Object.entries(entries)) {
  await esbuild.build({
    stdin: {
      contents,
      resolveDir: root,
      sourcefile: `ui-sdk-${name}-entry.js`,
    },
    bundle: true,
    format: 'esm',
    // Private fields and class static blocks are lowered, so the file parses in
    // the same browsers the rest of the app targets.
    target: 'es2019',
    // Keep the control bundles small without changing the other assets.
    minify: ['collapsible', 'command', 'combobox', 'hover-card', 'menu', 'select', 'shortcuts', 'tree'].includes(name),
    outfile: path.join(outdir, `${name}.js`),
    legalComments: 'none',
    logLevel: 'info',
  });
}
