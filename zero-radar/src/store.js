// Noktalar ve ayarlar bu cihazda (localStorage) saklanır. Hesap gerekmez.
import { DEFAULT_SETTINGS } from './alerts.js';

const KEY_POINTS = 'zr.points.v1';
const KEY_SETTINGS = 'zr.settings.v1';

export function uid() {
  return (crypto.randomUUID?.() || `${Date.now().toString(36)}-${Math.random().toString(36).slice(2)}`);
}

export function loadPoints() {
  try {
    const arr = JSON.parse(localStorage.getItem(KEY_POINTS) || '[]');
    return Array.isArray(arr) ? arr.filter(validPoint) : [];
  } catch {
    return [];
  }
}

export function savePoints(points) {
  localStorage.setItem(KEY_POINTS, JSON.stringify(points));
}

export function loadSettings() {
  try {
    return migrateSettings(JSON.parse(localStorage.getItem(KEY_SETTINGS) || '{}'));
  } catch {
    return { ...DEFAULT_SETTINGS };
  }
}

/** Eski ayarları yeni sürüme taşır: 300 m -> 500 m (v2), dünya ve teknoloji haberleri (v3). */
export function migrateSettings(saved) {
  const s = { ...DEFAULT_SETTINGS, ...saved };
  if (!saved.v || saved.v < 2) {
    if (!saved.warnDistance || saved.warnDistance <= 300) s.warnDistance = DEFAULT_SETTINGS.warnDistance;
    s.maxWarnDistance = Math.max(s.maxWarnDistance || 0, DEFAULT_SETTINGS.maxWarnDistance);
    s.v = 2;
  }
  if (s.v < 3) {
    // Sabah özetine dünya ve teknoloji/yapay zekâ haberleri eklendi
    const src = Array.isArray(s.newsSources) ? s.newsSources : [];
    s.newsSources = [...new Set([...src, 'TRT Dünya', 'TRT Bilim-Teknoloji'])];
    s.newsCount = Math.max(Number(s.newsCount) || 0, 8);
    s.v = 3;
  }
  return s;
}

export function saveSettings(s) {
  localStorage.setItem(KEY_SETTINGS, JSON.stringify(s));
}

export function validPoint(p) {
  return (
    p && typeof p === 'object' && Number.isFinite(p.lat) && Number.isFinite(p.lng) &&
    Math.abs(p.lat) <= 90 && Math.abs(p.lng) <= 180 && typeof p.type === 'string'
  );
}

/** Yedek dosyası: { app, version, exportedAt, points } */
export function exportJSON(points) {
  return JSON.stringify({ app: 'zero-radar', version: 1, exportedAt: new Date().toISOString(), points }, null, 2);
}

/** Yedek dosyasını içe aktarır; aynı yerde zaten olan noktaları tekrar eklemez. */
export function mergeImport(existing, text) {
  const data = JSON.parse(text);
  const incoming = (Array.isArray(data) ? data : data.points || []).filter(validPoint);
  const out = [...existing];
  let added = 0;
  for (const p of incoming) {
    const dup = out.some(
      (q) => q.type === p.type && Math.abs(q.lat - p.lat) < 0.0002 && Math.abs(q.lng - p.lng) < 0.0002,
    );
    if (dup) continue;
    out.push({
      id: uid(),
      type: p.type,
      lat: p.lat,
      lng: p.lng,
      limit: Number.isFinite(p.limit) ? p.limit : null,
      dir: Number.isFinite(p.dir) ? p.dir : null,
      name: typeof p.name === 'string' ? p.name.slice(0, 80) : '',
      createdAt: p.createdAt || Date.now(),
    });
    added++;
  }
  return { points: out, added };
}

// ---------------- KKTC paketi ----------------
// Paket, herkesin ortak kullandığı doğrulanmış uyarı noktalarıdır (public/packs/kktc.json).
// Her pakete ait nokta "packId" taşır; paket güncellenince eklenir/güncellenir/kaldırılır.

export const PACK_ALERT_TYPES = ['camera', 'school', 'bump', 'danger', 'police'];
const NEAR = 0.0004; // ~40 m

function near(a, b) {
  return Math.abs(a.lat - b.lat) < NEAR && Math.abs(a.lng - b.lng) < NEAR;
}

/**
 * Paketi kullanıcının noktalarına uygular.
 * dismissed: kullanıcının sildiği paket noktaları (tekrar eklenmez).
 */
export function applyPack(existing, pack, dismissed = new Set()) {
  const incoming = (pack?.points || []).filter((p) => validPoint(p) && p.id && PACK_ALERT_TYPES.includes(p.type));
  const ids = new Set(incoming.map((p) => p.id));
  let added = 0, updated = 0, removed = 0;
  // Paketten çıkarılan noktaları kaldır
  let out = existing.filter((p) => {
    if (p.packId && !ids.has(p.packId)) {
      removed++;
      return false;
    }
    return true;
  });
  for (const q of incoming) {
    if (dismissed.has(q.id)) continue;
    const data = {
      type: q.type,
      lat: q.lat,
      lng: q.lng,
      limit: Number.isFinite(q.limit) ? q.limit : null,
      dir: Number.isFinite(q.dir) ? q.dir : null,
    };
    const mine = out.find((p) => p.packId === q.id);
    if (mine) {
      const changed = ['type', 'lat', 'lng', 'limit', 'dir'].some((k) => mine[k] !== data[k]);
      if (changed && !mine.userEdited) {
        Object.assign(mine, data);
        updated++;
      }
      continue;
    }
    // Kullanıcı aynı yere zaten kendisi koyduysa tekrar ekleme
    if (out.some((p) => p.type === q.type && near(p, q))) continue;
    out.push({ id: uid(), packId: q.id, source: 'kktc', name: '', createdAt: Date.now(), ...data });
    added++;
  }
  return { points: out, added, updated, removed };
}

/**
 * Yedek dosyalarından paket üretir (scripts/add-to-pack.mjs kullanır).
 * Sadece uyarı türlerini alır, isim ve kişisel yerleri atar, birbirine çok yakın aynı türleri birleştirir.
 */
export function mergeIntoPack(pack, backupPoints, makeId) {
  const out = { ...pack, points: [...(pack.points || [])] };
  let added = 0;
  for (const p of backupPoints) {
    if (!validPoint(p) || !PACK_ALERT_TYPES.includes(p.type)) continue;
    if (p.packId) continue; // zaten paketten gelmiş
    if (out.points.some((q) => q.type === p.type && near(q, p))) continue;
    out.points.push({
      id: makeId(out.points.length),
      type: p.type,
      lat: Math.round(p.lat * 1e6) / 1e6,
      lng: Math.round(p.lng * 1e6) / 1e6,
      limit: Number.isFinite(p.limit) ? p.limit : null,
      dir: Number.isFinite(p.dir) ? Math.round(p.dir) : null,
    });
    added++;
  }
  if (added) out.version = (pack.version || 0) + 1;
  return { pack: out, added };
}
