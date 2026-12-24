// Google Play graphics: node docs/play/make_graphics.js  (from the repo root; needs Playwright)
// Makes icon-512.png, feature-<lang>.png (1024x500) and screenshots <lang>-N.png (1080x1920)
// from docs/telegram/avatar.svg and the app's Paparazzi snapshots.
const { chromium } = require('playwright');
const fs = require('fs');
const path = require('path');

const root = path.resolve(__dirname, '..', '..');
const out = path.join(__dirname, 'graphics');
const snaps = path.join(root, 'app/src/test/snapshots/images');
fs.mkdirSync(out, { recursive: true });
const svg = fs.readFileSync(path.join(root, 'docs/telegram/avatar.svg'), 'utf8');
const shield = svg.match(/<g transform[\s\S]*?<\/g>/)[0];
const defs = svg.match(/<defs>[\s\S]*?<\/defs>/)[0];
const img = f => 'data:image/png;base64,' + fs.readFileSync(path.join(snaps, `tj.sipar.vpn_DesignScreenshotTest_${f}.png`)).toString('base64');

const TEXT = {
  ru: {
    tagline: 'Быстрый и надёжный VPN', sub: 'Шифрование · Без регистрации · Без журналов',
    shots: ['Подключение\nв одно касание', 'VPN только для\nнужных приложений', 'Премиум без рекламы\nи ограничений', 'Автозапуск\nи удобные настройки'],
  },
  en: {
    tagline: 'Fast & secure VPN', sub: 'Encryption · No sign-up · No logs',
    shots: ['Connect\nin one tap', 'VPN only for\nthe apps you choose', 'Premium: no ads,\nno limits', 'Auto-connect\nand handy settings'],
  },
};
const SHOTS = ['store_1_home', 'store_2_apps', 'store_3_premium', 'store_4_settings'];
const BG = 'radial-gradient(circle at 70% 20%, rgba(124,92,255,.35), transparent 55%), linear-gradient(160deg, #1A2244, #0A0F1F)';
const FONT = `font-family: Inter, Roboto, 'DejaVu Sans', sans-serif;`;

async function shot(page, w, h, html, file) {
  await page.setViewportSize({ width: w, height: h });
  await page.setContent(`<html><body style="margin:0;width:${w}px;height:${h}px;overflow:hidden;${FONT}">${html}</body></html>`);
  await page.screenshot({ path: path.join(out, file) });
}

(async () => {
  const b = await chromium.launch();
  const p = await b.newPage();
  await shot(p, 512, 512, svg.replace('width="640" height="640"', 'width="512" height="512"'), 'icon-512.png');
  for (const [lang, t] of Object.entries(TEXT)) {
    await shot(p, 1024, 500, `
      <div style="width:1024px;height:500px;background:${BG};display:flex;align-items:center;gap:56px;padding:0 80px;box-sizing:border-box;color:#fff">
        <svg width="260" height="260" viewBox="0 0 108 108">${defs}${shield}</svg>
        <div><div style="font-size:76px;font-weight:800;letter-spacing:-1px">Sipar VPN</div>
          <div style="font-size:40px;font-weight:600;margin-top:10px;color:#2EE6A6">${t.tagline}</div>
          <div style="font-size:24px;margin-top:18px;color:#AEB6D6;white-space:nowrap">${t.sub}</div></div>
      </div>`, `feature-${lang}.png`);
    for (let i = 0; i < SHOTS.length; i++) {
      await shot(p, 1080, 1920, `
        <div style="width:1080px;height:1920px;background:${BG};color:#fff;text-align:center;position:relative">
          <div style="padding-top:110px;font-size:72px;font-weight:800;line-height:1.15;white-space:pre-line">${t.shots[i]}</div>
          <img src="${img(SHOTS[i] + '_' + lang)}" style="position:absolute;left:50%;top:440px;transform:translateX(-50%);width:720px;
            border-radius:48px;border:10px solid #232c52;box-shadow:0 30px 80px rgba(0,0,0,.55)">
        </div>`, `${lang}-${i + 1}.png`);
    }
  }
  await b.close();
  console.log('done:', fs.readdirSync(out).join(' '));
})();
