import {Parser, Language, Query} from './web-tree-sitter.js';

const ready = Parser.init();
const grammars = new Map();
const cache = new Map();
let bytes = 0;

async function grammar(lang) {
  await ready;
  const [language, patterns] = await Promise.all([
    Language.load(new URL(`${lang}.wasm`, import.meta.url).href),
    fetch(`${lang}.scm`).then(r => r.text())
  ]);
  return [new Parser().setLanguage(language), new Query(language, patterns)];
}

// Return UTF-16 offsets, never HTML. Prefer the more specific capture on overlap.
function highlight(parser, query, text) {
  const tree = parser.parse(text);
  try {
    const lines = text.split('\n');
    const rows = lines.map(() => []);
    for (const {node, name} of query.captures(tree.rootNode)) {
      const kind = name.split('.')[0];
      if (!/^(keyword|operator|type|function|method|string|comment|constant|number|boolean|constructor|attribute|property|tag|variable|punctuation)$/.test(kind)) continue;
      const a = node.startPosition, b = node.endPosition;
      for (let i = a.row; i <= b.row; i++) {
        const start = i === a.row ? a.column : 0, end = i === b.row ? b.column : lines[i].length;
        const last = rows[i].at(-1);
        if (last && last[0] === start) rows[i].pop();
        if (start < end && (rows[i].at(-1)?.[1] ?? 0) <= start) rows[i].push([start, end, kind]);
      }
    }
    return rows;
  } finally { tree.delete(); }
}

const pending = new Set();
self.onmessage = async ({data: {id, lang, text, cancel}}) => {
  if (cancel) return pending.delete(cancel);
  pending.add(id);
  try {
    if (!grammars.has(lang)) grammars.set(lang, grammar(lang));
    const tools = await grammars.get(lang);
    if (!pending.has(id)) return;
    const key = lang + '\n' + text;
    let entry = cache.get(key);
    if (entry) cache.delete(key);
    else {
      const rows = highlight(...tools, text);
      const size = key.length * 2 + rows.reduce((n, line) => n + 64 + 128 * line.length, 0);
      entry = {rows, size};
      bytes += size;
    }
    cache.set(key, entry);
    while (bytes > 16 * 1024 * 1024) {
      const oldest = cache.keys().next().value;
      bytes -= cache.get(oldest).size;
      cache.delete(oldest);
    }
    self.postMessage({id, rows: entry.rows});
  } catch { self.postMessage({id}); }
  finally { pending.delete(id); }
};
