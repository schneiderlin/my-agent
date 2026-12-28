(() => {
  const revision = document.currentScript.dataset.revision;
  async function check() {
    try {
      const response = await fetch('/articles/_revision', { cache: 'no-store' });
      if (response.ok && (await response.text()) !== revision) {
        location.reload();
        return;
      }
    } catch {
      // The local server can briefly disappear during a devctl restart.
    }
    setTimeout(check, 1000);
  }
  setTimeout(check, 1000);
})();
