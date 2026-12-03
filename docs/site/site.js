'use strict';
const root = document.documentElement;
const storage = {
  get(key) { try { return localStorage.getItem(key); } catch (_) { return null; } },
  set(key, value) { try { localStorage.setItem(key, value); } catch (_) {} }
};
const language = document.getElementById('language');
const theme = document.getElementById('theme');
const mobile = document.querySelector('.mobile-contents');
const nav = document.querySelectorAll('nav a[href^="#"]');
const dark = matchMedia('(prefers-color-scheme: dark)');
function syncThemeLabel() {
  const isDark = root.dataset.theme ? root.dataset.theme === 'dark' : dark.matches;
  root.toggleAttribute('data-dark', isDark);
  theme.setAttribute('aria-label', root.lang === 'en'
    ? (isDark ? 'Switch to light theme' : 'Switch to dark theme')
    : (isDark ? '切换浅色模式' : '切换深色模式'));
}
function setLanguage(lang) {
  const zh = lang === 'zh-CN';
  root.lang = zh ? 'zh-CN' : 'en';
  document.title = zh ? '更新记录 · Pixel Gesture' : 'Changelog · Pixel Gesture';
  language.textContent = zh ? 'English' : '简中';
  language.setAttribute('aria-label', zh ? 'Switch to English' : '切换至简体中文');
  document.querySelectorAll('nav').forEach(el => el.setAttribute('aria-label', zh ? '版本目录' : 'Versions'));
  syncThemeLabel();
}
const remembered = storage.get('pg-changelog-theme');
if (remembered === 'dark' || remembered === 'light') root.dataset.theme = remembered;
setLanguage(storage.get('pg-changelog-language') || (navigator.language.startsWith('zh') ? 'zh-CN' : 'en'));
theme.hidden = language.hidden = false;
dark.addEventListener('change', syncThemeLabel);
theme.addEventListener('click', () => {
  const current = root.dataset.theme || (dark.matches ? 'dark' : 'light');
  root.dataset.theme = current === 'dark' ? 'light' : 'dark';
  storage.set('pg-changelog-theme', root.dataset.theme);
  syncThemeLabel();
});
language.addEventListener('click', () => {
  setLanguage(root.lang === 'en' ? 'zh-CN' : 'en');
  storage.set('pg-changelog-language', root.lang);
});
function syncAnchor() {
  const anchor = location.hash || '#overview';
  nav.forEach(link => {
    if (link.getAttribute('href') === anchor) link.setAttribute('aria-current', 'location');
    else link.removeAttribute('aria-current');
  });
}
nav.forEach(link => link.addEventListener('click', () => {
  mobile.open = false;
  const heading = document.getElementById(link.hash.slice(1));
  if (heading) heading.focus({preventScroll: true});
}));
window.addEventListener('hashchange', syncAnchor);
syncAnchor();
