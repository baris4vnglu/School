// "Bugün" ve "Defter" sekmelerinin mantığı (saf, testli). Ekran kısmı: daily-ui.js

const KEY_TASKS = 'zr.tasks.v1';
/** Şehir sırası Hava.java, kaynak adları Kaynak.java ile aynı olmalı. */
export const CITIES = ['Girne', 'Lefkoşa', 'Gazimağusa', 'Güzelyurt', 'İskele', 'Lefke'];
export const SOURCES = [
  'Gündem Kıbrıs', 'Kıbrıs Gazetesi', 'Yenidüzen', 'Havadis', 'TRT Haber',
  'TRT Dünya', 'BBC Türkçe', 'TRT Bilim-Teknoloji', 'Webtekno',
];

/** Yerel tarihi YYYY-AA-GG olarak verir (toISOString UTC'ye kaydığı için kullanılmaz). */
export function dayKey(d = new Date(), plus = 0) {
  const x = new Date(d.getFullYear(), d.getMonth(), d.getDate() + plus);
  return `${x.getFullYear()}-${String(x.getMonth() + 1).padStart(2, '0')}-${String(x.getDate()).padStart(2, '0')}`;
}

function shortDate(key) {
  const [y, m, d] = key.split('-').map(Number);
  return new Date(y, m - 1, d).toLocaleDateString('tr-TR', { day: 'numeric', month: 'long', weekday: 'long' });
}

/** İş: { id, text, day: 'YYYY-AA-GG' | null (her gün), doneOn: 'YYYY-AA-GG' | null } */
export function loadTasks() {
  try {
    const arr = JSON.parse(localStorage.getItem(KEY_TASKS) || '[]');
    return Array.isArray(arr) ? arr.filter((t) => t && typeof t.text === 'string') : [];
  } catch {
    return [];
  }
}
export function saveTasks(tasks) {
  localStorage.setItem(KEY_TASKS, JSON.stringify(tasks));
}

/** Önce günü geçenler ve bugün, sonra her gün yapılanlar, sonra ileri tarihliler. */
export function sortTasks(tasks, today = dayKey()) {
  const rank = (t) => (t.day == null ? 1 : t.day <= today ? 0 : 2);
  return [...tasks].sort((a, b) => rank(a) - rank(b) || (a.day || '').localeCompare(b.day || ''));
}

export function taskLabel(t, today = dayKey()) {
  if (t.day == null) return t.doneOn === today ? 'Her gün, bugün yapıldı' : 'Her gün';
  if (t.day === today) return 'Bugün';
  const [y, m, d] = today.split('-').map(Number);
  if (t.day === dayKey(new Date(y, m - 1, d), 1)) return 'Yarın';
  return t.day < today ? `${shortDate(t.day)} gününden kaldı` : shortDate(t.day);
}

/** Yapılan iş listeden çıkar; her gün yapılan yalnızca bugün için işaretlenir (yeniden dokununca geri alınır). */
export function toggleDone(tasks, id, today = dayKey()) {
  return tasks.flatMap((t) => {
    if (t.id !== id) return [t];
    return t.day == null ? [{ ...t, doneOn: t.doneOn === today ? null : today }] : [];
  });
}

/** "4,7" ya da "4.7"; geçersizse null */
export function parseDecimal(s) {
  const v = Number(String(s).trim().replace(',', '.'));
  return Number.isFinite(v) && v > 0 && v < 10000 ? v : null;
}

export function monthTrips(trips, year, month) {
  return trips
    .filter((t) => {
      const d = new Date(t.start);
      return d.getFullYear() === year && d.getMonth() === month;
    })
    .sort((a, b) => b.start - a.start);
}

export function totals(trips) {
  return trips.reduce((s, t) => ({ m: s.m + t.m, liters: s.liters + t.liters, cost: s.cost + t.cost }), { m: 0, liters: 0, cost: 0 });
}

const num = (v, digits) => v.toLocaleString('tr-TR', { minimumFractionDigits: digits, maximumFractionDigits: digits });
export const km = (m) => num(m / 1000, m < 100_000 ? 1 : 0);
export const liters = (l) => num(l, 1);
export const money = (tl) => num(tl, 0);

export function duration(ms) {
  const min = Math.max(1, Math.round(ms / 60_000));
  return min < 60 ? `${min} dk` : `${Math.floor(min / 60)} sa ${min % 60} dk`;
}

// ---------- Sürüş verisi ----------
/** Surus.java BAND_NAMES ile aynı sıra. */
export const BAND_NAMES = ['Duruş', '2–30', '30–50', '50–70', '70–90', '90–110', '110+'];
export const BAND_COLORS = ['#8a94a6', '#2ad18b', '#5fd35f', '#b5d334', '#ffd23f', '#ff9a3d', '#ff4d4d'];

/** Haritadaki hız çizgisinin rengi. */
export function speedColor(kmh) {
  const limits = [2, 30, 50, 70, 90, 110];
  const i = limits.findIndex((l) => kmh < l);
  return BAND_COLORS[i < 0 ? limits.length : i];
}

/** Hız aralıkları: yalnızca süresi olanlar, süre ve yüzdesiyle. */
export function bandRows(stats) {
  const ms = stats?.bandMs || [];
  const total = ms.reduce((a, b) => a + b, 0);
  if (!total) return [];
  return ms
    .map((v, i) => ({ name: BAND_NAMES[i], color: BAND_COLORS[i], ms: v, km: (stats.bandM?.[i] || 0) / 1000, share: v / total }))
    .filter((r) => r.ms >= 1000);
}

export function scoreWord(score) {
  return score >= 85 ? 'Çok iyi' : score >= 70 ? 'İyi' : score >= 50 ? 'Orta' : 'Geliştirilebilir';
}

const near = (aLat, aLng, bLat, bLng, m) => {
  const dy = (aLat - bLat) * 111_195;
  const dx = (aLng - bLng) * 111_195 * Math.cos((aLat * Math.PI) / 180);
  return Math.hypot(dx, dy) <= m;
};

const PARTS = [
  ['Sabah', 6, 10],
  ['Öğlen', 10, 16],
  ['Akşam', 16, 20],
  ['Gece', 20, 30],
];
function partOfDay(time) {
  let h = new Date(time).getHours();
  if (h < 6) h += 24;
  return (PARTS.find(([, a, b]) => h >= a && h < b) || PARTS[3])[0];
}

/**
 * Aynı yerden aynı yere (400 m içinde) yapılan yolculukları karşılaştırır: ortalama süre, yakıt,
 * günün hangi bölümünde daha hızlı/az yakıtlı. En az 2 yolculuk (bu dahil) gerekir.
 */
export function sameRoute(trips, t, radius = 400) {
  if (t.fromLat == null) return null;
  const same = trips.filter(
    (o) => o.fromLat != null && near(o.fromLat, o.fromLng, t.fromLat, t.fromLng, radius) && near(o.toLat, o.toLng, t.toLat, t.toLng, radius),
  );
  if (same.length < 2) return null;
  const avg = (l, f) => l.reduce((s, x) => s + f(x), 0) / l.length;
  const minutes = (x) => (x.end - x.start) / 60_000;
  const per100 = (x) => (x.m > 0 ? (x.liters / x.m) * 100_000 : 0);
  const parts = PARTS.map(([name]) => {
    const l = same.filter((x) => partOfDay(x.start) === name);
    return l.length ? { name, count: l.length, minutes: avg(l, minutes), per100: avg(l, per100) } : null;
  }).filter(Boolean);
  const byTime = [...parts].sort((a, b) => a.minutes - b.minutes);
  return {
    count: same.length,
    minutes: avg(same, minutes),
    per100: avg(same, per100),
    best: byTime.length > 1 ? byTime[0] : null,
    worst: byTime.length > 1 ? byTime[byTime.length - 1] : null,
    thisMinutes: minutes(t),
  };
}

// ---------- Yakıt alımları: gerçek tüketim ----------
const KEY_FILLS = 'zr.fills.v1';
/** Dolum: { id, time, liters, cost, full } */
export function loadFills() {
  try {
    const a = JSON.parse(localStorage.getItem(KEY_FILLS) || '[]');
    return Array.isArray(a) ? a.filter((f) => f && f.liters > 0) : [];
  } catch {
    return [];
  }
}
export function saveFills(fills) {
  localStorage.setItem(KEY_FILLS, JSON.stringify(fills));
}

/**
 * Depo-dolu yöntemi: iki "depo doldu" arasında alınan yakıt / o arada defterdeki km.
 * İlk dolumun litresi sayılmaz (o, öncesinde yakılanı doldurur).
 */
export function realConsumption(fills, trips) {
  const full = fills.filter((f) => f.full).sort((a, b) => a.time - b.time);
  if (full.length < 2) return null;
  const from = full[0].time;
  const to = full[full.length - 1].time;
  const liters = fills.filter((f) => f.time > from && f.time <= to).reduce((s, f) => s + f.liters, 0);
  const m = trips.filter((t) => t.start >= from && t.end <= to).reduce((s, t) => s + t.m, 0);
  if (m < 50_000 || liters <= 0) return null; // 50 km'den kısa aralık yanıltır
  return { per100: (liters / m) * 100_000, km: m / 1000, liters, fills: full.length };
}
