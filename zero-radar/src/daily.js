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
