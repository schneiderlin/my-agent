# Shared math rendering

`com.zihao.math-rendering.interface` owns the self-hosted MathJax runtime.
Consumers hand it semantic nodes with `data-math` equal to `inline` or `display`
and one raw TeX text child; in chat those nodes come from the browser Markdown
projection (`markdown-rendering.interface/parse` scanning authored `$…$`, `$$…$$`,
`\(…\)` and `\[…\]`), and a host or scene may also supply the tree itself. Raw
HTML stays text. Streaming content stays plain text until its final projection
arrives.

Each chat formula has an empty Reagent host whose children belong to MathJax.
The host is one `span` for both modes — a display formula can start inside a
paragraph — and `display: block` gives it its own line. Changing its source
replaces only that island. Typesetting is serialized and scoped to connected
roots; unmount invalidates queued work and clears only that root.
Loading/rendering errors preserve readable source. Display formulas and
oversized inline formulas scroll within their own width.

Serve `resources/public/math-rendering` at `/math-rendering/`. Knowledge Base
and the BAML Server do this explicitly; the Tauri staging build and static
export copy the same resources. No CDN is required. The legacy Knowledge Base
vendor copy has been replaced by this shared resource directory.

## Third-party resources

- `tex-svg.js`: MathJax 4.1.2, extracted unchanged from the existing Knowledge
  Base self-hosted distribution; https://github.com/mathjax/MathJax/tree/4.1.2
- `svg/dynamic/*.js`: SVG dynamic font data extracted unchanged from
  `@mathjax/mathjax-newcm-font@4.1.2` (`package/svg/dynamic`),
  https://github.com/mathjax/MathJax-fonts
- Both packages declare Apache-2.0. The full license is retained in
  `resources/public/math-rendering/LICENSE`; preserve bundled copyright notices.

Only base, AMS, newcommand and noundefined TeX packages are enabled. Dynamic
TeX extension loading, `require`, HTML and link-producing extensions are not
enabled for untrusted chat TeX. The separate speech engine/maps and menu are
disabled so the bundle cannot fetch unshipped accessibility resources.
