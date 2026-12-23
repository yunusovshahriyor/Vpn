"""The admin panel's page, script and styles (served by app/admin.py). No build step, no CDN."""

PAGE_HTML = """<!doctype html>
<html lang="tg">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1, viewport-fit=cover">
<meta name="robots" content="noindex">
<meta name="theme-color" content="#0a0f1f">
<title>Sipar — Админ</title>
<link rel="stylesheet" href="/admin/app.css">
</head>
<body>
<div id="app"></div>
<div id="toast" hidden></div>
<script src="/admin/app.js"></script>
</body>
</html>
"""

APP_CSS = r"""
:root {
  --bg: #0a0f1f; --card: #111832; --card2: #1a2244; --line: #263059;
  --text: #e3e7f4; --dim: #8c97bd; --mint: #2ee6a6; --violet: #7c5cff;
  --amber: #ffb547; --rose: #ff5c7a; --r: 16px;
}
* { box-sizing: border-box; }
html, body { margin: 0; background: var(--bg); color: var(--text);
  font: 15px/1.45 system-ui, -apple-system, "Segoe UI", Roboto, sans-serif; }
body { padding-bottom: calc(76px + env(safe-area-inset-bottom)); }
a { color: inherit; text-decoration: none; }
main { max-width: 720px; margin: 0 auto; padding: 18px 16px; }
h1 { font-size: 26px; margin: 4px 0 16px; letter-spacing: -.3px; }
h2 { font-size: 13px; text-transform: uppercase; letter-spacing: .08em; color: var(--dim); margin: 22px 4px 10px; font-weight: 600; }
.card { background: var(--card); border-radius: var(--r); padding: 14px 16px; margin-bottom: 10px; }
.grid { display: grid; grid-template-columns: 1fr 1fr; gap: 10px; }
.grid3 { display: grid; grid-template-columns: 1fr 1fr 1fr; gap: 10px; }
.stat { background: var(--card); border-radius: var(--r); padding: 14px 16px; }
.stat b { display: block; font-size: 26px; letter-spacing: -.5px; }
.stat span { color: var(--dim); font-size: 13px; }
.stat.accent b { color: var(--mint); }
.row { display: flex; align-items: center; gap: 12px; }
.row > .grow, .list .card > .grow { flex: 1; min-width: 0; }
.list .card { display: flex; align-items: center; gap: 12px; }
.muted { color: var(--dim); font-size: 13px; }
.mono { font-family: ui-monospace, "SF Mono", Menlo, monospace; }
.badge { display: inline-block; font-size: 11px; font-weight: 700; letter-spacing: .06em; padding: 3px 8px; border-radius: 99px;
  background: var(--card2); color: var(--dim); text-transform: uppercase; }
.badge.premium { background: rgba(255,181,71,.15); color: var(--amber); }
.badge.banned { background: rgba(255,92,122,.15); color: var(--rose); }
.badge.ok { background: rgba(46,230,166,.13); color: var(--mint); }
.err { color: var(--rose); font-size: 13px; }
input, select, textarea { width: 100%; background: var(--card2); color: var(--text); border: 1px solid var(--line); border-radius: 12px;
  padding: 12px 14px; font: inherit; outline: none; }
input:focus, textarea:focus { border-color: var(--violet); }
label.check { display: flex; align-items: center; gap: 10px; margin-top: 14px; color: var(--text); cursor: pointer; }
label.check input { width: 20px; height: 20px; margin: 0; padding: 0; flex: none; accent-color: var(--green, #2ee6a6); }
label { display: block; color: var(--dim); font-size: 13px; margin: 10px 2px 6px; }
button { font: inherit; font-weight: 600; border: 0; border-radius: 12px; padding: 12px 16px; cursor: pointer;
  background: var(--card2); color: var(--text); }
button.primary { background: var(--mint); color: #062a1e; }
button.violet { background: var(--violet); color: #fff; }
button.danger { background: rgba(255,92,122,.14); color: var(--rose); }
button.ghost { background: transparent; color: var(--dim); padding: 8px 10px; }
button:disabled { opacity: .5; }
.btns { display: grid; grid-template-columns: repeat(3, 1fr); gap: 8px; margin-top: 12px; }
.btns2 { display: grid; grid-template-columns: 1fr 1fr; gap: 8px; margin-top: 10px; }
.chips { display: flex; gap: 8px; margin: 10px 0 14px; }
.chip { padding: 8px 14px; border-radius: 99px; background: var(--card); color: var(--dim); font-size: 14px; }
.chip.on { background: rgba(124,92,255,.2); color: #fff; }
nav { position: fixed; left: 0; right: 0; bottom: 0; background: var(--card); border-top: 1px solid var(--line);
  display: flex; padding: 6px 6px calc(6px + env(safe-area-inset-bottom)); z-index: 5; }
nav a { flex: 1; text-align: center; padding: 8px 4px; border-radius: 12px; color: var(--dim); font-size: 12px; }
nav a i { display: block; font-style: normal; font-size: 20px; line-height: 1.2; }
nav a.on { color: var(--mint); background: rgba(46,230,166,.08); }
.login { max-width: 380px; margin: 12vh auto 0; }
.logo { width: 64px; height: 64px; border-radius: 20px; display: grid; place-items: center; font-size: 30px;
  background: linear-gradient(135deg, var(--violet), var(--mint)); margin-bottom: 14px; }
.kv { display: flex; justify-content: space-between; gap: 12px; padding: 6px 0; border-bottom: 1px solid var(--line); }
.kv:last-child { border-bottom: 0; }
.kv span:first-child { color: var(--dim); }
.code { display: flex; align-items: center; gap: 8px; }
.code .mono { flex: 1; font-size: 15px; letter-spacing: .03em; }
#toast { position: fixed; left: 50%; bottom: calc(90px + env(safe-area-inset-bottom)); transform: translateX(-50%);
  background: #fff; color: #111; padding: 10px 16px; border-radius: 12px; font-weight: 600; z-index: 9; max-width: 90vw; }
.back { display: inline-block; color: var(--dim); margin-bottom: 8px; }
.wide { width: 100%; }
.mt16 { margin-top: 16px; }
.mt8 { margin-top: 8px; }
.flag { font-size: 26px; }
.empty { text-align: center; color: var(--dim); padding: 30px 10px; }
"""

APP_JS = r"""
'use strict';
const app = document.getElementById('app');

// ---------- helpers ----------
function h(tag, attrs, ...kids) {
  const el = document.createElement(tag);
  for (const [k, v] of Object.entries(attrs || {})) {
    if (v === null || v === undefined || v === false) continue;
    if (k.startsWith('on')) el.addEventListener(k.slice(2), v);
    else if (k === 'class') el.className = v;
    else el.setAttribute(k, v === true ? '' : v);
  }
  for (const kid of kids.flat()) {
    if (kid === null || kid === undefined || kid === false) continue;
    el.append(kid instanceof Node ? kid : document.createTextNode(String(kid)));
  }
  return el;
}

function toast(msg) {
  const t = document.getElementById('toast');
  t.textContent = msg; t.hidden = false;
  clearTimeout(toast.timer); toast.timer = setTimeout(() => { t.hidden = true; }, 2600);
}

const pad = n => String(n).padStart(2, '0');
function fmtDate(ts) {
  if (!ts) return '—';
  const d = new Date(ts * 1000);
  return `${pad(d.getDate())}.${pad(d.getMonth() + 1)}.${d.getFullYear()} ${pad(d.getHours())}:${pad(d.getMinutes())}`;
}
function ago(ts) {
  if (!ts) return '—';
  const s = Math.max(0, Date.now() / 1000 - ts);
  if (s < 90) return 'ҳозир';
  if (s < 3600) return Math.round(s / 60) + ' дақ. пеш';
  if (s < 86400) return Math.round(s / 3600) + ' соат пеш';
  return Math.round(s / 86400) + ' рӯз пеш';
}
const money = n => (n || 0).toLocaleString('ru-RU') + ' ₽';
const flag = c => (c && c.length === 2) ? String.fromCodePoint(...[...c.toUpperCase()].map(ch => 0x1F1E6 + ch.charCodeAt(0) - 65)) : '🌐';

class ApiError extends Error { constructor(status, msg) { super(msg); this.status = status; } }

async function api(path, body) {
  const opts = { credentials: 'same-origin', headers: { 'X-Sipar': '1' } };
  if (body !== undefined) {
    opts.method = 'POST';
    opts.headers['Content-Type'] = 'application/json';
    opts.body = JSON.stringify(body);
  }
  const r = await fetch('/admin/api' + path, opts);
  let data = null;
  try { data = await r.json(); } catch (e) { /* empty body */ }
  if (r.status === 401 && path !== '/login') { showLogin(); throw new ApiError(401, 'login'); }
  if (!r.ok) {
    let msg = data && data.detail;
    if (Array.isArray(msg)) msg = 'Маълумоти нодуруст';
    throw new ApiError(r.status, msg || ('Хато ' + r.status));
  }
  return data;
}

function fail(e) { if (e.status !== 401) toast(e.message || 'Хато'); }

async function copy(text) {
  try { await navigator.clipboard.writeText(text); }
  catch (e) {
    const ta = h('textarea', {}, text); document.body.append(ta); ta.select();
    document.execCommand('copy'); ta.remove();
  }
  toast('Нусха гирифта шуд');
}

// ---------- layout ----------
const TABS = [['#/', '📊', 'Асосӣ'], ['#/users', '👥', 'Корбарон'], ['#/news', '📣', 'Эълонҳо'], ['#/codes', '🎟', 'Кодҳо'], ['#/servers', '🖧', 'Серверҳо']];

function layout(active, ...content) {
  app.replaceChildren(
    h('main', {}, ...content),
    h('nav', {}, TABS.map(([href, icon, label]) =>
      h('a', { href, class: href === active ? 'on' : null }, h('i', {}, icon), label))),
  );
}

function showLogin() {
  const user = h('input', { autocomplete: 'username', value: 'admin' });
  const pass = h('input', { type: 'password', autocomplete: 'current-password' });
  const err = h('div', { class: 'err' });
  const btn = h('button', { class: 'primary wide mt16', type: 'submit' }, 'Ворид шудан');
  const form = h('form', { class: 'login', onsubmit: async ev => {
    ev.preventDefault(); err.textContent = ''; btn.disabled = true;
    try {
      await api('/login', { username: user.value, password: pass.value });
      route();
    } catch (e) {
      err.textContent = e.status === 401 ? 'Логин ё парол нодуруст аст'
        : e.status === 429 ? 'Кӯшишҳо зиёд шуданд. 15 дақиқа интизор шавед.' : e.message;
    } finally { btn.disabled = false; }
  } },
    h('div', { class: 'logo' }, '🛡'),
    h('h1', {}, 'Sipar — Админ'),
    h('label', {}, 'Логин'), user,
    h('label', {}, 'Парол'), pass,
    btn, h('p', {}, err),
  );
  app.replaceChildren(h('main', {}, form));
  pass.focus();
}

// ---------- pages ----------
// Where the app's buttons lead: buying, support, and the download link in the invite text.
function linksCard(l) {
  const mk = (v, ph) => h('input', { type: 'url', value: v || '', placeholder: ph });
  const buy = mk(l.buy_url, 'https://t.me/номи_шумо');
  const support = mk(l.support_url, 'https://t.me/номи_дастгирӣ');
  const share = mk(l.share_url, 'https://t.me/канали_шумо');
  const field = (label, el) => h('div', {}, h('label', {}, label), el);
  return h('div', { class: 'card' },
    field('«Купить Премиум» (пардохт)', buy),
    field('«Поддержка»', support),
    field('Пайванди боргирӣ дар матни даъват', share),
    h('div', { class: 'btns2' }, h('span'), h('button', { class: 'primary', onclick: async () => {
      try {
        await api('/links', { buy_url: buy.value.trim(), support_url: support.value.trim(), share_url: share.value.trim() });
        toast('Сабт шуд');
      } catch (e) { fail(e); }
    } }, 'Сабт кардан')));
}

// The app compares this with its own version: newer = "update available"; below min = must update.
function updateCard(u) {
  u = u || {};
  const code = h('input', { type: 'number', inputmode: 'numeric', min: '0', placeholder: 'масалан 15', value: u.code || '' });
  const name = h('input', { placeholder: 'масалан 0.12.0', value: u.name || '' });
  const url = h('input', { type: 'url', placeholder: 'https://… (пайванди APK ё канали Telegram)', value: u.url || '' });
  const notes = h('textarea', { rows: '3', placeholder: 'Чӣ нав аст (ба забони корбарон)' }, u.notes || '');
  const min = h('input', { type: 'number', inputmode: 'numeric', min: '0', placeholder: 'холӣ = ҳатмӣ нест', value: u.min_code || '' });
  const field = (label, el) => h('div', {}, h('label', {}, label), el);
  return h('div', { class: 'card' },
    h('div', { class: 'muted' }, 'Вақте ки APK-и нав мебарояд, рақами versionCode-и онро ин ҷо нависед. Корбарони версияи кӯҳна паёми «Версияи нав» мебинанд.'),
    h('div', { class: 'grid' }, field('Рақами версия (versionCode)', code), field('Номи версия', name)),
    field('Пайванди боргирӣ', url),
    field('Чӣ нав аст', notes),
    field('Ҳатмӣ барои версияҳои пасттар аз (versionCode)', min),
    h('div', { class: 'btns2' },
      h('button', { class: 'ghost', onclick: async () => {
        if (!confirm('Паёми навсозиро хомӯш кунем?')) return;
        try { await api('/app-update', { code: 0 }); toast('Хомӯш шуд'); pageHome(); } catch (e) { fail(e); }
      } }, 'Хомӯш кардан'),
      h('button', { class: 'primary', onclick: async () => {
        try {
          await api('/app-update', { code: parseInt(code.value || '0', 10), name: name.value.trim(), url: url.value.trim(),
                                    notes: notes.value.trim(), min_code: parseInt(min.value || '0', 10) });
          toast('Сабт шуд');
        } catch (e) { fail(e); }
      } }, 'Сабт кардан')));
}

// Up to 4 plans; the app shows them on its Premium screen with the saving worked out.
function plansCard(plans, stars) {
  const hints = [[30, 99], [90, 249], [365, 799], [180, '']];
  const rate = stars.star_rub || 1.4;
  const rows = [0, 1, 2, 3].map(i => {
    const p = plans[i] || {};
    const days = h('input', { type: 'number', inputmode: 'numeric', min: '1', placeholder: hints[i][0] + ' рӯз', value: p.days || '' });
    const price = h('input', { type: 'number', inputmode: 'numeric', min: '0', placeholder: hints[i][1] ? hints[i][1] + ' ₽' : '₽', value: p.price ?? '' });
    const st = h('input', { type: 'number', inputmode: 'numeric', min: '0', value: p.stars || '' });
    const auto = () => { st.placeholder = price.value ? 'худкор ' + Math.max(1, Math.ceil(price.value / rate)) : 'худкор'; };
    price.addEventListener('input', auto); auto();
    return { days, price, st, el: h('div', { class: 'grid3' }, h('div', {}, h('label', {}, 'Рӯзҳо'), days),
      h('div', {}, h('label', {}, 'Нарх, ₽'), price), h('div', {}, h('label', {}, 'Нарх, ⭐'), st)) };
  });
  return h('div', { class: 'card' },
    h('div', { class: 'muted' }, 'Дар барнома ҳамин нархҳо нишон дода мешаванд. Тахфиф аз рӯи нархи кӯтоҳтарин ҳисоб мешавад. Сатри холӣ = нест.'),
    h('div', { class: 'muted' }, stars.bot
      ? `⭐ Боти пардохт: @${stars.bot} — Премиум баъд аз пардохт худкор фаъол мешавад. Агар «⭐» холӣ бошад, нарх аз рубл ҳисоб мешавад (1 ⭐ ≈ ${rate} ₽).`
      : '⭐ Боти пардохт хомӯш аст (SIPAR_BOT_TOKEN гузошта нашудааст).'),
    ...rows.map(r => r.el),
    h('div', { class: 'btns2' }, h('span'), h('button', { class: 'primary', onclick: async () => {
      const list = rows.filter(r => r.days.value && r.price.value !== '')
        .map(r => ({ days: parseInt(r.days.value, 10), price: parseInt(r.price.value, 10), stars: parseInt(r.st.value || '0', 10) }));
      try { await api('/plans', { plans: list }); toast('Нархҳо сабт шуданд'); } catch (e) { fail(e); }
    } }, 'Сабт кардан')));
}

async function pageHome() {
  const [s, pays, pl, up, links, stars] = await Promise.all([api('/stats'), api('/payments?limit=30'), api('/plans'), api('/app-update'), api('/links'), api('/stars')]);
  const stat = (v, label, accent) => h('div', { class: 'stat' + (accent ? ' accent' : '') }, h('b', {}, v), h('span', {}, label));
  layout('#/',
    h('div', { class: 'row' },
      h('h1', { class: 'grow' }, 'Асосӣ'),
      h('button', { class: 'ghost', onclick: async () => { await api('/logout', {}); showLogin(); } }, 'Баромадан')),
    h('div', { class: 'grid' },
      stat(money(s.revenue_month), 'Даромад дар ин моҳ', true),
      stat(s.payments_month, 'Пардохтҳо дар ин моҳ'),
      stat(s.premium, 'Премиум ҳозир'),
      stat(s.trial, 'Дар давраи ройгон'),
      stat(s.users, 'Ҳамаи корбарон'),
      stat(s.active_24h, 'Фаъол дар 24 соат'),
      stat(s.new_today, 'Нав дар 24 соат'),
      stat(s.active_30d, 'Фаъол дар 30 рӯз'),
      stat(money(s.revenue_total), 'Даромади умумӣ'),
    ),
    h('h2', {}, 'Пайвандҳо'),
    linksCard(links),
    h('h2', {}, 'Версияи нави барнома'),
    updateCard(up.update),
    h('h2', {}, 'Нархҳои Премиум'),
    plansCard(pl.plans, stars),
    h('h2', {}, 'Охирин амалҳо'),
    pays.length ? h('div', { class: 'list' }, pays.map(paymentRow))
      : h('div', { class: 'empty' }, 'Ҳанӯз пардохт нест'),
  );
}

function paymentRow(p) {
  const what = p.days > 0 ? `+${p.days} рӯз` : `${p.days} рӯз`;
  const src = { admin: 'панел', code: 'код', cli: 'терминал', referral: 'даъват', stars: '⭐ Telegram Stars' }[p.source] || p.source;
  return h('a', { class: 'card', href: '#/user/' + p.user_id },
    h('div', { class: 'grow' },
      h('div', {}, h('b', {}, '#' + p.user_id), ' · ', what, p.amount ? ' · ' + money(p.amount) : ''),
      h('div', { class: 'muted' }, fmtDate(p.created_at), ' · ', src, p.note ? ' · ' + p.note : '')),
  );
}

// Stars payments of this user that can still be refunded (Telegram returns the Stars, Premium is taken back).
function starRefunds(u, id) {
  const list = u.payments.filter(p => p.charge_id && !p.refunded_at && p.days > 0);
  if (!list.length) return '';
  return h('div', {}, h('h2', {}, 'Пардохтҳои ⭐'), h('div', { class: 'list' }, list.map(p => h('div', { class: 'card' },
    h('div', { class: 'grow' }, h('b', {}, `${p.stars} ⭐ · +${p.days} рӯз`), h('div', { class: 'muted' }, fmtDate(p.created_at))),
    h('button', { class: 'ghost', onclick: async () => {
      if (!confirm(`${p.stars} ⭐-ро ба корбар баргардонем? ${p.days} рӯзи Премиум бекор мешавад.`)) return;
      try { await api(`/stars/${encodeURIComponent(p.charge_id)}/refund`, {}); toast('Баргардонида шуд'); pageUser(id); } catch (e) { fail(e); }
    } }, 'Баргардонидан')))));
}

function planBadge(u) {
  if (u.banned) return h('span', { class: 'badge banned' }, 'Блок');
  if (u.trial) return h('span', { class: 'badge ok' }, 'Озмоишӣ');
  if (u.premium_until) return h('span', { class: 'badge premium' }, 'Премиум');
  return h('span', { class: 'badge' }, 'Ройгон');
}

const userState = { q: '', filter: 'all' };

async function pageUsers() {
  const input = h('input', { type: 'search', placeholder: 'ID (масалан 1042), почта ё эзоҳ', value: userState.q, inputmode: 'search' });
  const list = h('div', { class: 'list' });
  let timer;
  async function load() {
    const params = new URLSearchParams({ q: userState.q, filter: userState.filter });
    const data = await api('/users?' + params);
    list.replaceChildren(...(data.users.length ? data.users.map(u =>
      h('a', { class: 'card', href: '#/user/' + u.id },
        h('div', { class: 'grow' },
          h('div', {}, h('b', {}, '#' + u.id), u.email ? ' · ' + u.email : '', u.note ? ' · ' + u.note : ''),
          h('div', { class: 'muted' }, 'Охирин бор: ', ago(u.last_seen),
            u.premium_until ? ' · то ' + fmtDate(u.premium_until).slice(0, 10) : '')),
        planBadge(u)))
      : [h('div', { class: 'empty' }, 'Ёфт нашуд')]));
  }
  input.addEventListener('input', () => {
    userState.q = input.value; clearTimeout(timer); timer = setTimeout(() => load().catch(fail), 300);
  });
  const chips = h('div', { class: 'chips' }, [['all', 'Ҳама'], ['premium', 'Премиум'], ['trial', 'Озмоишӣ'], ['banned', 'Блок']].map(([k, label]) =>
    h('a', { class: 'chip' + (userState.filter === k ? ' on' : ''), href: '#/users', onclick: ev => {
      ev.preventDefault(); userState.filter = k;
      chips.querySelectorAll('.chip').forEach(c => c.classList.toggle('on', c === ev.currentTarget));
      load().catch(fail);
    } }, label)));
  layout('#/users', h('h1', {}, 'Корбарон'), input, chips, list);
  await load();
  if (!userState.q) input.focus({ preventScroll: true });
}

async function pageUser(id) {
  const u = await api('/users/' + id);
  const amount = h('input', { type: 'number', inputmode: 'numeric', min: '0', placeholder: 'масалан 199' });
  const note = h('input', { placeholder: 'масалан СБП, Сбербанк' });
  const custom = h('input', { type: 'number', inputmode: 'numeric', min: '1', placeholder: 'рӯз' });
  const userNote = h('input', { value: u.note, placeholder: 'номи Telegram, телефон…' });

  async function grant(days, price) {
    days = parseInt(days, 10);
    if (!days || days < 1) { toast('Шумораи рӯзҳоро нависед'); return; }
    // A plan button brings its price unless an amount was typed.
    const sum = parseInt(amount.value || '0', 10) || price || 0;
    if (!confirm(`Ба #${u.id} ${days} рӯз премиум диҳем?` + (sum ? `\nМаблағ: ${money(sum)}` : ''))) return;
    try {
      await api(`/users/${u.id}/premium`, { days, amount: sum, note: note.value });
      toast(`+${days} рӯз дода шуд`); pageUser(id);
    } catch (e) { fail(e); }
  }
  const act = (path, body, question, done) => async () => {
    if (question && !confirm(question)) return;
    try { await api(`/users/${u.id}/${path}`, body); toast(done); pageUser(id); } catch (e) { fail(e); }
  };

  layout('#/users',
    h('a', { class: 'back', href: '#/users' }, '← Корбарон'),
    h('div', { class: 'row' }, h('h1', { class: 'grow' }, '#' + u.id), planBadge(u)),
    h('div', { class: 'card' },
      h('div', { class: 'kv' }, h('span', {}, 'Премиум то'), h('span', {}, u.premium_until ? fmtDate(u.premium_until) : '—')),
      h('div', { class: 'kv' }, h('span', {}, 'Охирин бор'), h('span', {}, ago(u.last_seen))),
      h('div', { class: 'kv' }, h('span', {}, 'Сабт шудааст'), h('span', {}, fmtDate(u.created_at))),
      h('div', { class: 'kv' }, h('span', {}, 'Google'), h('span', {}, u.email || '—')),
      h('div', { class: 'kv' }, h('span', {}, 'Коди даъват'), h('span', {}, (u.ref_code || '—') + ' · даъват кард: ' + (u.invited || 0))),
      h('div', { class: 'kv' }, h('span', {}, 'Даъват шуд аз'), h('span', {}, u.referred_by ? '#' + u.referred_by : '—')),
    ),
    h('h2', {}, 'Додани премиум'),
    h('div', { class: 'card' },
      h('div', { class: 'grid' },
        h('div', {}, h('label', {}, 'Маблағ, ₽'), amount),
        h('div', {}, h('label', {}, 'Эзоҳ'), note)),
      h('div', { class: 'btns' }, (u.plans && u.plans.length ? u.plans : [{ days: 30 }, { days: 90 }, { days: 365 }]).map(p =>
        h('button', { class: 'primary', onclick: () => grant(p.days, p.price) }, `+${p.days} рӯз` + (p.price ? ` · ${money(p.price)}` : '')))),
      h('div', { class: 'btns2' }, custom, h('button', { class: 'violet', onclick: () => grant(custom.value) }, 'Додан')),
    ),
    h('h2', {}, 'Эзоҳ дар бораи корбар'),
    h('div', { class: 'card' },
      userNote,
      h('div', { class: 'btns2' }, h('span'), h('button', { onclick: async () => {
        try { await api(`/users/${u.id}/note`, { note: userNote.value }); toast('Сабт шуд'); } catch (e) { fail(e); }
      } }, 'Сабт кардан'))),
    h('h2', {}, 'Амалҳо'),
    h('div', { class: 'btns2' },
      h('button', { class: 'danger', disabled: !u.premium_until,
        onclick: act('revoke', {}, `Премиуми #${u.id}-ро бекор кунем?`, 'Премиум бекор шуд') }, 'Бекор кардани премиум'),
      u.banned
        ? h('button', { onclick: act('ban', { banned: false }, null, 'Аз блок баровардем') }, 'Аз блок баровардан')
        : h('button', { class: 'danger', onclick: act('ban', { banned: true }, `#${u.id}-ро блок кунем? VPN барояш қатъ мешавад.`, 'Блок шуд') }, 'Блок кардан')),
    u.deleted ? h('div', { class: 'muted mt16' }, 'Маълумоти ин корбар бо дархосташ нест карда шудааст.')
      : h('button', { class: 'ghost wide mt16', onclick: act('erase', {},
          `Маълумоти #${u.id}-ро НЕСТ кунем? Калиди VPN, e-mail, Google ва Премиум пурра нест мешаванд. Инро баргардонидан мумкин нест.`,
          'Маълумот нест карда шуд') }, 'Нест кардани маълумот (бо дархости корбар)'),
    starRefunds(u, id),
    h('h2', {}, 'Таърих'),
    u.payments.length ? h('div', { class: 'list' }, u.payments.map(paymentRow)) : h('div', { class: 'empty' }, 'Ҳанӯз чизе нест'),
  );
}

const AUDIENCE = { all: 'Ҳама', free: 'Танҳо ройгон', premium: 'Танҳо Премиум' };

async function pageNews() {
  const list = await api('/announcements');
  const title = h('input', { placeholder: 'Сарлавҳа, масалан «Скидка 50% на год»', maxlength: '120' });
  const body = h('textarea', { rows: '4', placeholder: 'Матн (ба забони корбарон)' });
  const btnText = h('input', { placeholder: 'масалан «Купить»', maxlength: '40' });
  const btnUrl = h('input', { type: 'url', placeholder: 'https://t.me/…' });
  const audience = h('select', {}, Object.entries(AUDIENCE).map(([k, v]) => h('option', { value: k }, v)));
  const days = h('input', { type: 'number', inputmode: 'numeric', min: '1', max: '365', value: '7' });
  const push = h('input', { type: 'checkbox', checked: true });
  const field = (label, el) => h('div', {}, h('label', {}, label), el);
  const row = a => h('div', { class: 'card' }, h('div', { class: 'grow' },
    h('div', { class: 'row' },
      h('b', { class: 'grow' }, a.title),
      h('span', { class: 'badge' + (a.running ? ' premium' : '') }, a.running ? 'Фаъол' : 'Хомӯш')),
    a.body ? h('div', { class: 'muted' }, a.body) : '',
    h('div', { class: 'muted' }, AUDIENCE[a.audience] + ' · то ' + fmtDate(a.expires_at) + (a.button_text ? ' · тугма: ' + a.button_text : '') + (a.push ? ' · 🔔 уведомление' : '')),
    a.running ? h('div', { class: 'btns2' }, h('span'), h('button', { class: 'ghost', onclick: async () => {
      if (!confirm('Ин эълонро хомӯш кунем?')) return;
      try { await api(`/announcements/${a.id}/stop`, {}); toast('Хомӯш шуд'); pageNews(); } catch (e) { fail(e); }
    } }, 'Хомӯш кардан')) : ''));
  layout('#/news',
    h('h1', {}, 'Эълонҳо'),
    h('div', { class: 'card' },
      h('div', { class: 'muted' }, 'Корбар эълонро як бор мебинад: ҳангоми кушодани барнома ё, агар «уведомление» интихоб шуда бошад, дар уведомленияҳои телефон (дар давоми ~3 соат).'),
      field('Сарлавҳа', title), field('Матн', body),
      h('div', { class: 'grid' }, field('Матни тугма (ихтиёрӣ)', btnText), field('Пайванди тугма', btnUrl)),
      h('div', { class: 'grid' }, field('Ба кӣ', audience), field('Чанд рӯз', days)),
      h('label', { class: 'check' }, push, ' Ба уведомленияҳои телефон ҳам фиристодан'),
      h('div', { class: 'btns2' }, h('span'), h('button', { class: 'primary', onclick: async () => {
        if (!title.value.trim()) { toast('Сарлавҳаро нависед'); return; }
        if (!confirm(`Эълонро ба «${AUDIENCE[audience.value]}» фиристем?`)) return;
        try {
          await api('/announcements', { title: title.value, body: body.value, button_text: btnText.value, button_url: btnUrl.value,
                                       audience: audience.value, days: parseInt(days.value || '7', 10), push: push.checked });
          toast('Фиристода шуд'); pageNews();
        } catch (e) { fail(e); }
      } }, 'Фиристодан'))),
    h('h2', {}, 'Пештара'),
    list.length ? h('div', { class: 'list' }, list.map(row)) : h('div', { class: 'empty' }, 'Ҳанӯз эълон нест'));
}

async function pageCodes() {
  const days = h('input', { type: 'number', inputmode: 'numeric', value: '30', min: '1' });
  const count = h('input', { type: 'number', inputmode: 'numeric', value: '5', min: '1', max: '200' });
  const note = h('input', { placeholder: 'масалан «барои Telegram»' });
  const made = h('div');
  const list = h('div', { class: 'list' });

  const codeRow = (c, extra) => h('div', { class: 'card code' },
    h('div', { class: 'grow' }, h('div', { class: 'mono' }, c.code),
      h('div', { class: 'muted' }, c.days + ' рӯз', c.note ? ' · ' + c.note : '', extra || '')),
    h('button', { class: 'ghost', onclick: () => copy(c.code) }, 'Нусха'));

  async function loadList() {
    const codes = await api('/codes?unused=true');
    list.replaceChildren(...(codes.length ? codes.map(c => codeRow(c)) : [h('div', { class: 'empty' }, 'Коди истифоданашуда нест')]));
  }
  layout('#/codes',
    h('h1', {}, 'Кодҳои премиум'),
    h('div', { class: 'card' },
      h('div', { class: 'grid' }, h('div', {}, h('label', {}, 'Рӯзҳо'), days), h('div', {}, h('label', {}, 'Шумора'), count)),
      h('label', {}, 'Эзоҳ'), note,
      h('button', { class: 'primary wide mt16', onclick: async () => {
        try {
          const r = await api('/codes', { days: +days.value, count: +count.value, note: note.value });
          made.replaceChildren(h('h2', {}, 'Кодҳои нав'),
            h('div', { class: 'list' }, r.codes.map(code => codeRow({ code, days: r.days, note: note.value }))),
            r.codes.length > 1 ? h('button', { class: 'wide', onclick: () => copy(r.codes.join('\n')) }, 'Нусхаи ҳамааш') : null);
          loadList().catch(fail);
        } catch (e) { fail(e); }
      } }, 'Сохтани кодҳо')),
    made,
    h('h2', {}, 'Истифода нашудаанд'),
    list,
  );
  await loadList();
}

async function pageServers() {
  const nodes = await api('/nodes');
  layout('#/servers',
    h('h1', {}, 'Серверҳо'),
    nodes.length ? h('div', {}, nodes.map(n => h('div', { class: 'card' },
      h('div', { class: 'row' },
        h('div', { class: 'flag' }, flag(n.country)),
        h('div', { class: 'grow' },
          h('div', {}, h('b', {}, n.name), ' ', h('span', { class: 'badge' + (n.tier === 'premium' ? ' premium' : '') }, n.tier)),
          h('div', { class: 'muted mono' }, `${n.host}:${n.port} · ${n.network}`)),
        h('span', { class: 'badge ' + (!n.enabled ? 'banned' : n.error ? 'banned' : 'ok') },
          !n.enabled ? 'хомӯш' : n.error ? 'хато' : 'кор мекунад')),
      h('div', { class: 'kv mt8' }, h('span', {}, 'Корбарон'), h('span', {}, n.users)),
      h('div', { class: 'kv' }, h('span', {}, 'Ҳамоҳангсозӣ'), h('span', {}, ago(n.last_sync))),
      n.error ? h('div', { class: 'err' }, n.error) : null,
      n.relays.map(r => h('div', { class: 'kv' }, h('span', {}, 'Relay: ' + r.name), h('span', { class: 'mono' }, `${r.host}:${r.port}` + (r.enabled ? '' : ' (хомӯш)')))),
    ))) : h('div', { class: 'empty' }, 'Ҳанӯз сервер нест. Дар терминал: sipar-admin add-node …'),
  );
}

// ---------- router ----------
async function route() {
  const hash = location.hash || '#/';
  document.getElementById('toast').hidden = true;
  try {
    if (hash.startsWith('#/user/')) await pageUser(parseInt(hash.slice(7), 10));
    else if (hash === '#/users') await pageUsers();
    else if (hash === '#/codes') await pageCodes();
    else if (hash === '#/news') await pageNews();
    else if (hash === '#/servers') await pageServers();
    else await pageHome();
    window.scrollTo(0, 0);
  } catch (e) { fail(e); }
}
window.addEventListener('hashchange', route);
route();
"""
