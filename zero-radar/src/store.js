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
    return { ...DEFAULT_SETTINGS, ...JSON.parse(localStorage.getItem(KEY_SETTINGS) || '{}') };
  } catch {
    return { ...DEFAULT_SETTINGS };
  }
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
