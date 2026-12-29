// Canlı trafik: rotayı TomTom'a verip "şu an kaç dakika sürer, nerede sıkışık" sorar.
// Kullanıcının kendi ücretsiz TomTom anahtarı gerekir (Ayarlar); anahtar yoksa süreler trafiksizdir.
import { cumulative, segmentDistance } from './route.js';

const URL_BASE = 'https://api.tomtom.com/routing/1/calculateRoute';
const TIMEOUT_MS = 8000;
const MAX_POINTS = 1500; // uzun rotada gövde büyümesin
const FAR_M = 80; // TomTom'un yolu bizimkinden bu kadar ayrıysa o parça gösterilmez
export const REFRESH_MS = 3 * 60_000;

const at = (p) => `${p.lat.toFixed(6)},${p.lng.toFixed(6)}`;

/** Çizgiyi en fazla max noktaya indirir; uçlar kalır. */
export function thin(line, max = MAX_POINTS) {
  if (line.length <= max) return line;
  const step = (line.length - 1) / (max - 1);
  return Array.from({ length: max }, (_, i) => line[Math.round(i * step)]);
}

/** Bir noktanın rota başından uzaklığı (metre); yoldan uzaksa null. */
function alongOf(p, line, cum, start) {
  let best = { d: Infinity, m: 0 };
  for (let i = 1; i < line.length; i++) {
    if (cum[i] < start - 50) continue; // geri dönüşlü yolda ileriye bak
    const r = segmentDistance(p, line[i - 1], line[i]);
    if (r.d < best.d) best = { d: r.d, m: cum[i - 1] + r.t * (cum[i] - cum[i - 1]) };
    if (best.d < 15 && r.d > 300) break;
  }
  return best.d <= FAR_M ? best.m : null;
}

/** TomTom cevabı -> { time, delay, jams: [{from, to, level}] } (metreler verilen çizginin başından). */
export function parseTraffic(json, line) {
  const r = json.routes?.[0];
  if (!r || !Number.isFinite(r.summary?.travelTimeInSeconds)) throw new Error('Trafik cevabı okunamadı');
  const pts = r.legs.flatMap((l) => l.points).map((p) => ({ lat: p.latitude, lng: p.longitude }));
  const cum = cumulative(line);
  const jams = [];
  let last = 0;
  for (const s of r.sections || []) {
    if (s.sectionType !== 'TRAFFIC') continue;
    const level = s.simpleCategory === 'ROAD_CLOSURE' ? 3 : Math.max(1, Math.min(3, s.magnitudeOfDelay || 1));
    const from = pts[s.startPointIndex] && alongOf(pts[s.startPointIndex], line, cum, last);
    const to = from != null && pts[s.endPointIndex] ? alongOf(pts[s.endPointIndex], line, cum, from) : null;
    if (to == null || to <= from) continue;
    jams.push({ from, to, level });
    last = from;
  }
  return { time: r.summary.travelTimeInSeconds, delay: r.summary.trafficDelayInSeconds || 0, jams };
}

/** Verilen yolun şu anki trafiği. err.badKey: anahtar yanlış ya da kotası bitti. */
export async function fetchTraffic(line, key, fetchFn = fetch) {
  const pts = thin(line);
  const q = new URLSearchParams({ key, traffic: 'true', sectionType: 'traffic', reconstructionMode: 'track' });
  const res = await fetchFn(`${URL_BASE}/${at(pts[0])}:${at(pts[pts.length - 1])}/json?${q}`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ supportingPoints: pts.map((p) => ({ latitude: p.lat, longitude: p.lng })) }),
    signal: AbortSignal.timeout(TIMEOUT_MS),
  });
  if (!res.ok) {
    const err = new Error(`Trafik alınamadı (${res.status})`);
    err.badKey = res.status === 401 || res.status === 403 || res.status === 429;
    throw err;
  }
  return parseTraffic(await res.json(), line);
}

/** Rotalara trafik bilgisini işler; trafiği alınamayan rota olduğu gibi kalır. İlk hatayı döner. */
export async function addTraffic(routes, key, fetchFn = fetch) {
  const got = await Promise.allSettled(routes.map((r) => fetchTraffic(r.line, key, fetchFn)));
  got.forEach((g, i) => {
    if (g.status === 'fulfilled') routes[i].traffic = g.value;
  });
  // Bir kısmı trafikli bir kısmı trafiksiz süreler karşılaştırılamaz.
  const all = got.every((g) => g.status === 'fulfilled');
  if (all) for (const r of routes) r.time = r.traffic.time;
  return { all, error: got.find((g) => g.status === 'rejected')?.reason || null };
}

/** Kalan yol için saniye. left: varışa kalan metre. */
export function secondsLeft(route, left) {
  const t = route.traffic;
  return t ? (left * t.time) / Math.max(1, t.length ?? route.length) : (left * route.time) / Math.max(1, route.length);
}

/** Yoldayken yalnızca kalan parça sorulur; sonuç bütün rotanın metresine çevrilir. */
export async function refreshTraffic(route, along, key, fetchFn = fetch) {
  const cum = cumulative(route.line);
  const i = cum.findIndex((c) => c > along);
  const rest = i < 1 ? route.line : route.line.slice(i - 1);
  if (rest.length < 2) return null;
  const start = i < 1 ? 0 : cum[i - 1];
  const t = await fetchTraffic(rest, key, fetchFn);
  return {
    ...t,
    length: cum[cum.length - 1] - start,
    jams: t.jams.map((j) => ({ ...j, from: j.from + start, to: j.to + start })),
  };
}

/** Çizginin from–to metreleri arasındaki noktaları (harita üzerinde trafiği boyamak için). */
export function slice(line, from, to) {
  const cum = cumulative(line);
  const point = (m) => {
    const i = Math.max(1, cum.findIndex((c) => c >= m));
    const len = cum[i] - cum[i - 1];
    const t = len ? Math.max(0, Math.min(1, (m - cum[i - 1]) / len)) : 0;
    const [a, b] = [line[i - 1], line[i]];
    return { lat: a.lat + (b.lat - a.lat) * t, lng: a.lng + (b.lng - a.lng) * t };
  };
  const end = Math.min(to, cum[cum.length - 1]);
  return [point(from), ...line.filter((_, i) => cum[i] > from && cum[i] < end), point(end)];
}

/** Araba ekranına (RouteTrack.java) gönderilen biçim. */
export function carRoute(route, name) {
  return {
    name,
    line: route.line.flatMap((p) => [p.lat, p.lng]),
    steps: route.maneuvers.map((m) => ({ type: m.type, begin: m.begin, text: m.text, street: m.street })),
    secPerM: secondsLeft(route, 1),
    traffic: !!route.traffic,
    delay: route.traffic?.delay || 0,
    jams: route.traffic?.jams || [],
  };
}
