// SVG logodan PNG ikonlar üretir (web + Android). Kullanım: node scripts/render-icons.cjs
const { chromium } = require('playwright');
const fs = require('fs');
const path = require('path');
const root = path.join(__dirname, '..');
const svg = fs.readFileSync(path.join(root, 'public/icons/icon.svg'), 'utf8');
// Maskeli ikon/Android adaptive için: köşesiz arka plan, logo ortada küçültülmüş.
const inner = svg.replace(/<svg[^>]*>/, '').replace('</svg>', '').replace(/<rect[^>]*\/>/, '');
const full = `<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 512 512"><rect width="512" height="512" fill="#0b1220"/><g transform="translate(76.8 76.8) scale(0.7)">${inner}</g></svg>`;
const fg = `<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 512 512"><g transform="translate(128 128) scale(0.5)">${inner}</g></svg>`;

const outputs = [
  ['public/icons/icon-192.png', svg, 192],
  ['public/icons/icon-512.png', svg, 512],
  ['public/icons/icon-maskable-512.png', full, 512],
];
const dens = { mdpi: 1, hdpi: 1.5, xhdpi: 2, xxhdpi: 3, xxxhdpi: 4 };
const res = 'android/app/src/main/res';
if (fs.existsSync(path.join(root, res))) {
  for (const [d, m] of Object.entries(dens)) {
    outputs.push([`${res}/mipmap-${d}/ic_launcher.png`, svg, 48 * m]);
    outputs.push([`${res}/mipmap-${d}/ic_launcher_round.png`, svg.replace('rx="112"', 'rx="256"'), 48 * m]);
    outputs.push([`${res}/mipmap-${d}/ic_launcher_foreground.png`, fg, 108 * m]);
  }
}
(async () => {
  const b = await chromium.launch();
  const p = await b.newPage();
  for (const [out, src, size] of outputs) {
    await p.setViewportSize({ width: size, height: size });
    await p.setContent(`<html><body style="margin:0;background:transparent">${src.replace('<svg ', `<svg width="${size}" height="${size}" `)}</body></html>`);
    await p.screenshot({ path: path.join(root, out), omitBackground: true, clip: { x: 0, y: 0, width: size, height: size } });
  }
  await b.close();
  console.log('ikonlar:', outputs.length);
})();

// Splash ekranları (Android): koyu zemin + ortada logo
(async () => {
  const files = require('child_process').execSync(`ls ${path.join(root, res)}/drawable*/splash.png 2>/dev/null || true`).toString().trim().split('\n').filter(Boolean);
  if (!files.length) return;
  const { execSync } = require('child_process');
  const b = await chromium.launch();
  const p = await b.newPage();
  for (const f of files) {
    const dim = execSync(`python3 -c "from PIL import Image;print(*Image.open('${f}').size)"`).toString().trim().split(' ').map(Number);
    const [w, h] = dim;
    const s = Math.round(Math.min(w, h) * 0.35);
    await p.setViewportSize({ width: w, height: h });
    await p.setContent(`<html><body style="margin:0;background:#0b1220;display:flex;align-items:center;justify-content:center;height:${h}px">${svg.replace('<svg ', `<svg width="${s}" height="${s}" `)}</body></html>`);
    await p.screenshot({ path: f, clip: { x: 0, y: 0, width: w, height: h } });
  }
  await b.close();
  console.log('splash:', files.length);
})();
