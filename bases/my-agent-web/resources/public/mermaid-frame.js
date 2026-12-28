// Only the opaque-origin preview sees the SVG. Send dimensions, never markup,
// back over the private channel supplied by the owning code block.
window.addEventListener('message', async ({source, data, ports: [port]}) => {
  if (window.origin !== 'null' || source !== parent || !port || typeof data !== 'string') return;
  try {
    mermaid.initialize({startOnLoad: false, securityLevel: 'strict', theme: 'neutral'});
    const host = document.querySelector('main');
    const {svg} = await mermaid.render('diagram', data);
    host.innerHTML = svg;
    const measure = () => port.postMessage(Math.ceil(host.getBoundingClientRect().height));
    // Hidden frames can defer ResizeObserver until the preview is visible.
    measure();
    new ResizeObserver(measure).observe(host);
  } catch {
    port.postMessage(0);
  }
}, {once: true});
