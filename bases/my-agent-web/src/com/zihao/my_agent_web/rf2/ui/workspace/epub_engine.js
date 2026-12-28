import { Book, EpubCFI } from 'epubjs';

const origin = 'https://epub.invalid';
const elements = new Set('div section article aside hgroup h1 h2 h3 h4 h5 h6 p blockquote ul ol li dl dt dd figure figcaption em strong b i small sup sub code pre span br hr table thead tbody tr th td ruby rt rp'.split(' '));
const discard = new Set('script style link meta base iframe object embed form input button audio video canvas math template'.split(' '));
const rasterTypes = new Set(['image/jpeg', 'image/png', 'image/gif', 'image/webp', 'image/avif', 'image/bmp']);
const subheads = ['boxsubh', 'boxsubh1', 'boxsubh1b', 'listh', 'listh1'];

function archiveUrl(value, base = '/') {
  if (!value) return null;
  try {
    const url = new URL(value, new URL(base, origin));
    return url.origin === origin ? url : null;
  } catch (_) { return null; }
}

function noteLink(book, href, path) {
  const url = archiveUrl(href, path);
  if (!url?.hash) return null;
  const section = book.spine.spineItems.find(candidate => archiveUrl(candidate.url)?.pathname === url.pathname);
  if (!section) return null;
  try { return { 'chapter': section.index, 'fragment': decodeURIComponent(url.hash.slice(1)) }; }
  catch (_) { return null; }
}

function hasType(node, type) {
  return (node?.getAttribute('role') || '').split(/\s+/).includes(`doc-${type}`) ||
    (node?.getAttributeNS('http://www.idpf.org/2007/ops', 'type') || '').split(/\s+/).includes(type);
}

function contents(book, items, depth = 0) {
  const base = book.packaging.navPath || book.packaging.ncxPath || '/';
  return items.flatMap(item => {
    const url = archiveUrl(item.href, base);
    const section = url && (book.spine.get(url.pathname.slice(1)) || book.spine.get(item.href) ||
      book.spine.spineItems.find(candidate => archiveUrl(candidate.url)?.pathname === url.pathname));
    let fragment = '';
    try { fragment = url ? decodeURIComponent(url.hash.slice(1)) : ''; } catch (_) { /* Ignore malformed fragments. */ }
    const entry = section ? [{ 'label': item.label.trim(), 'chapter': section.index, 'fragment': fragment, 'depth': depth }] : [];
    return entry.concat(contents(book, item.subitems || [], depth + 1));
  });
}

export function openBook(data) {
  const book = new Book({ replacements: 'none', requestMethod: () => Promise.reject(new Error('Offline EPUB')) });
  const images = new Map();
  const objectUrls = new Set();
  let disposed = false;
  let timer;
  const opened = Promise.all([book.open(data, 'base64'), book.ready]);
  const ready = Promise.race([opened, new Promise((_, reject) => {
    timer = setTimeout(() => reject(new Error('EPUB archive timed out')), 12000);
  })]).finally(() => clearTimeout(timer));

  function image(path) {
    if (!path) return null;
    if (!images.has(path)) {
      images.set(path, Promise.resolve(book.archive.getBlob(path)).then(async blob => {
        if (disposed || !rasterTypes.has(blob?.type)) return null;
        const url = URL.createObjectURL(blob);
        objectUrls.add(url);
        // Reserve the real aspect ratio before restoring the reading position.
        const raster = new Image();
        raster.src = url;
        await raster.decode();
        return { 'src': url, 'width': raster.naturalWidth, 'height': raster.naturalHeight };
      }).catch(() => null));
    }
    return images.get(path);
  }

  return {
    'info': ready.then(() => ({
      'chapters': book.spine.spineItems.map(section => section.href),
      'toc': contents(book, book.navigation.toc),
    })),
    'chapter': async (index, legacyCfi) => {
      const section = book.spine.get(index);
      const path = archiveUrl(section?.url)?.pathname;
      const source = path && await book.archive.getText(path);
      if (!source || disposed) throw new Error('EPUB chapter is unavailable');
      // XML is never inserted into the host. Only this data projection reaches React.
      const doc = new DOMParser().parseFromString(source, 'application/xhtml+xml');
      const body = doc.querySelector('body');
      if (!body || doc.querySelector('parsererror')) throw new Error('Invalid EPUB chapter');
      let legacyNode, legacyFragment;
      if (legacyCfi) {
        try { legacyNode = new EpubCFI(legacyCfi).toRange(doc)?.startContainer; } catch (_) { /* Old position is optional. */ }
      }
      function project(node, key, depth, inNotes = false) {
        if (node.nodeType === 3 || node.nodeType === 4) return node.data;
        if (node.nodeType !== 1 || depth > 80) return null;
        const tag = node.localName.toLowerCase();
        if (discard.has(tag)) return null;
        const has = type => hasType(node, type);
        const notes = has('footnotes') || has('endnotes');
        const note = has('footnote') || has('endnote');
        const noteref = tag === 'a' && has('noteref');
        const backlink = tag === 'a' && has('backlink');
        const target = tag === 'a' && (noteref || backlink || inNotes) && noteLink(book, node.getAttribute('href'), path);
        const kind = target ? (noteref ? 'noteref' : 'backlink') :
          notes ? 'notes' : note ? 'note' : has('subtitle') ? 'subtitle' :
          tag === 'p' && subheads.some(name => node.classList.contains(name)) ? 'subheading' :
          tag === 'ol' && inNotes && node.classList.contains('fnlist') ? 'numbered-notes' :
          tag === 'span' && /^h[1-6]$/.test(node.parentElement?.localName) &&
            ['heading_breakp', 'heading_breakf'].some(name => node.classList.contains(name)) ? 'heading-line' :
          tag === 'span' && node.classList.contains('heading_breakb') && hasType(node.parentElement, 'subtitle') ? 'heading-line' : null;
        let fragment = node.getAttribute('id');
        if (legacyNode?.parentNode === node) {
          fragment = fragment || `my-agent-legacy-${key}`;
          legacyFragment = fragment;
        }
        if (tag === 'img' || tag === 'image') {
          const src = node.getAttribute('src') || node.getAttribute('href') || node.getAttribute('xlink:href');
          const alt = node.getAttribute('alt') || '';
          return Promise.resolve(image(archiveUrl(src, path)?.pathname)).then(raster =>
            raster ? { ...raster, 'tag': 'img', 'fragment': fragment, 'alt': alt, 'children': [] } : alt);
        }
        const children = Array.from(node.childNodes, (child, i) => project(child, `${key}.${i}`, depth + 1, inNotes || notes || note));
        // Never pass source attributes or hrefs through. Note links carry only a book-local position.
        return Promise.all(children).then(nodes => ({ 'tag': elements.has(tag) ? tag : tag === 'svg' ? 'div' : 'span',
          'kind': kind, 'target': target || null, 'fragment': fragment, 'children': nodes.filter(value => value != null) }));
      }
      const tree = await project(body, '', 0);
      return { 'tree': tree['children'], 'legacyFragment': legacyFragment };
    },
    'legacyChapter': cfi => {
      try { return new EpubCFI(cfi).spinePos; } catch (_) { return null; }
    },
    'dispose': () => {
      disposed = true;
      for (const url of objectUrls) URL.revokeObjectURL(url);
      // Archive initialization may still be in flight when a tab closes.
      opened.then(() => book.destroy(), () => book.destroy());
    },
  };
}
