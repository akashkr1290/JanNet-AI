// Behaviour of the first page. It talks to the app around it with JSON messages:
//   page -> app: {type:'ready', texts:[English texts]}, {type:'no3d'},
//                {type:'civic'|'society'|'signin'|'privacy'|'terms'}, {type:'theme', value}, {type:'language', value}
//   app -> page: {type:'setup', signedIn, theme, language, languages:[{code,name}], texts:{English: translated}}
(() => {
  'use strict';
  const root = document.documentElement;
  const page = document.getElementById('page');
  const select = document.getElementById('language');
  const post = (message) => {
    if (window.parent !== window) window.parent.postMessage(JSON.stringify(message), window.location.origin);
  };

  // Every text on the page, with its English original.
  const texts = [];
  const walker = document.createTreeWalker(page, NodeFilter.SHOW_TEXT);
  while (walker.nextNode()) {
    const node = walker.currentNode;
    const english = node.data.trim();
    if (/[a-z]/i.test(english) && !node.parentElement.closest('[translate="no"]')) {
      texts.push({ english, set: (value) => { node.data = value; } });
    }
  }
  page.querySelectorAll('[aria-label]').forEach((element) => {
    texts.push({ english: element.getAttribute('aria-label'), set: (value) => element.setAttribute('aria-label', value) });
  });

  // 3D scenes. Without WebGL the app shows its own drawn first page instead.
  let scene = null;
  const mode = () => (page.dataset.mode === 'society' ? 1 : 0);
  const start = () => {
    if (scene) scene.destroy();
    scene = window.CityGlass ? window.CityGlass.mount(page, { theme: root.dataset.theme === 'dark' ? 'night' : 'blue', mode: mode() }) : null;
    return scene !== null;
  };
  const useTheme = (theme) => {
    if (theme !== 'light' && theme !== 'dark') return;
    if (root.dataset.theme === theme) return;
    root.dataset.theme = theme;
    if (scene) start();
  };

  window.addEventListener('message', (event) => {
    if (event.source !== window.parent || event.origin !== window.location.origin || typeof event.data !== 'string') return;
    let data;
    try { data = JSON.parse(event.data); } catch (_) { return; }
    if (!data || data.type !== 'setup') return;
    root.lang = data.language.toLowerCase();
    texts.forEach((text) => text.set(data.texts[text.english] || text.english));
    select.replaceChildren(...data.languages.map((l) => new Option(l.name, l.code, false, l.code === data.language)));
    useTheme(data.theme);
    page.querySelector('.signin').style.display = data.signedIn ? 'none' : '';
    page.classList.remove('wait');
  });

  page.addEventListener('click', (event) => {
    const button = event.target.closest('button');
    const card = event.target.closest('.cat');
    if (button && button.dataset.mode) {
      page.dataset.mode = button.dataset.mode;
      page.querySelectorAll('.pick').forEach((b) => b.setAttribute('aria-pressed', String(b === button)));
      if (scene) scene.setMode(mode());
    } else if (button && button.dataset.scroll) {
      document.getElementById(button.dataset.scroll).scrollIntoView();
    } else if (button && button.dataset.act === 'theme') {
      const theme = root.dataset.theme === 'dark' ? 'light' : 'dark';
      useTheme(theme);
      post({ type: 'theme', value: theme });
    } else if (button && button.dataset.act) {
      post({ type: button.dataset.act });
    } else if (card) {
      const tip = card.querySelector('.tip');
      tip.hidden = !tip.hidden;
      card.querySelector('.tipb').setAttribute('aria-expanded', String(!tip.hidden));
    }
  });
  select.addEventListener('change', () => post({ type: 'language', value: select.value }));

  if (start()) post({ type: 'ready', texts: [...new Set(texts.map((text) => text.english))] });
  else post({ type: 'no3d' });
  // Never stay blank if the app does not answer.
  setTimeout(() => page.classList.remove('wait'), 2500);
})();
