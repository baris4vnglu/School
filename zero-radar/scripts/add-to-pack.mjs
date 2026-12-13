// Kullanıcı yedeklerindeki kameraları KKTC paketine ekler.
// Kullanım: node scripts/add-to-pack.mjs yedek1.json [yedek2.json ...]
// Sadece uyarı türleri alınır (kamera, okul, kasis, tehlike, çevirme); isim/not ve ev/iş gibi yerler ATILIR.
import fs from 'node:fs';
import { mergeIntoPack } from '../src/store.js';

const PACK = new URL('../public/packs/kktc.json', import.meta.url);
const files = process.argv.slice(2);
if (!files.length) {
  console.error('Kullanım: node scripts/add-to-pack.mjs yedek.json [...]');
  process.exit(1);
}
let pack = JSON.parse(fs.readFileSync(PACK, 'utf8'));
const maxNum = () => Math.max(0, ...pack.points.map((p) => Number(String(p.id).replace(/\D/g, '')) || 0));
let total = 0;
for (const f of files) {
  const data = JSON.parse(fs.readFileSync(f, 'utf8'));
  const pts = Array.isArray(data) ? data : data.points || [];
  const start = maxNum();
  const r = mergeIntoPack(pack, pts, (n) => `kktc-${start + 1 + (n - pack.points.length)}`);
  pack = r.pack;
  total += r.added;
  console.log(`${f}: ${r.added} yeni nokta`);
}
if (total) pack.updated = new Date().toISOString().slice(0, 10);
fs.writeFileSync(PACK, JSON.stringify(pack, null, 2) + '\n');
console.log(`Toplam ${total} yeni nokta. Paket sürümü: ${pack.version}, nokta sayısı: ${pack.points.length}`);
