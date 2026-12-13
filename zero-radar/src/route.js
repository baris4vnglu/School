// Rota: en hızlı rota ve "trafik ışıklarından kaçan" rota.
// Yol tarifi Valhalla (OpenStreetMap) servisinden gelir; ışıklar kullanıcının
// eklediği 🚦 noktaları ve isteğe bağlı olarak OpenStreetMap'teki trafik lambalarıdır.
import { distance, offset } from './geo.js';

export const VALHALLA_URL = 'https://valhalla1.openstreetmap.de/route';
export const OVERPASS_URL = 'https://overpass-api.de/api/interpreter';
export const NOMINATIM_URL = 'https://nominatim.openstreetmap.org/search';

const ON_ROUTE_M = 15; // ışık rotaya bu kadar yakınsa "rotada" sayılır
const CLUSTER_M = 40; // aynı kavşaktaki ışıklar tek ışık sayılır
const EXCLUDE_HALF_M = 10; // kaçınılacak ışığın etrafındaki kare (20x20 m)
const MAX_EXCLUDE = 80; // servisin sınırını aşmamak için
const NEAR_ENDS_M = 60; // başlangıç/varış noktasına çok yakın ışıktan kaçılamaz

/** Valhalla'nın 6 haneli polyline biçimini çözer. */
export function decodePolyline6(str) {
  const out = [];
  let i = 0;
  let lat = 0;
  let lng = 0;
  while (i < str.length) {
    for (const which of [0, 1]) {
      let shift = 0;
      let result = 0;
      let b;
      do {
        b = str.charCodeAt(i++) - 63;
        result |= (b & 0x1f) << shift;
        shift += 5;
      } while (b >= 0x20);
      const d = result & 1 ? ~(result >> 1) : result >> 1;
      if (which === 0) lat += d;
      else lng += d;
    }
    out.push({ lat: lat / 1e6, lng: lng / 1e6 });
  }
  return out;
}

/** Testler için: noktaları polyline6 metnine çevirir. */
export function encodePolyline6(points) {
  let out = '';
  let pLat = 0;
  let pLng = 0;
  const enc = (v) => {
    v = v < 0 ? ~(v << 1) : v << 1;
    let s = '';
    while (v >= 0x20) {
      s += String.fromCharCode((0x20 | (v & 0x1f)) + 63);
      v >>= 5;
    }
    return s + String.fromCharCode(v + 63);
  };
  for (const p of points) {
    const lat = Math.round(p.lat * 1e6);
    const lng = Math.round(p.lng * 1e6);
    out += enc(lat - pLat) + enc(lng - pLng);
    pLat = lat;
    pLng = lng;
  }
  return out;
}

// Kısa mesafelerde düzlem yaklaşımı (metre).
function toXY(ref, p) {
  const kx = 111320 * Math.cos((ref.lat * Math.PI) / 180);
  return { x: (p.lng - ref.lng) * kx, y: (p.lat - ref.lat) * 110540 };
}

/** p noktasının a-b doğru parçasına uzaklığı ve parça üzerindeki oranı (0–1). */
export function segmentDistance(p, a, b) {
  const A = toXY(p, a);
  const B = toXY(p, b);
  const dx = B.x - A.x;
  const dy = B.y - A.y;
  const len2 = dx * dx + dy * dy;
  let t = len2 ? -(A.x * dx + A.y * dy) / len2 : 0;
  t = Math.max(0, Math.min(1, t));
  const x = A.x + t * dx;
  const y = A.y + t * dy;
  return { d: Math.hypot(x, y), t };
}

/** Her şekil noktasına kadar olan toplam yol (metre). */
export function cumulative(line) {
  const cum = [0];
  for (let i = 1; i < line.length; i++) cum.push(cum[i - 1] + distance(line[i - 1], line[i]));
  return cum;
}

/** Yakın ışıkları kavşak kavşak gruplar. */
export function clusterLights(lights, radius = CLUSTER_M) {
  const groups = [];
  for (const l of lights) {
    const g = groups.find((x) => distance(x, l) < radius);
    if (g) g.members.push(l);
    else groups.push({ lat: l.lat, lng: l.lng, members: [l] });
  }
  return groups;
}

/** Rotanın üzerindeki ışıklar (tek tek) ve kavşak sayısı. */
export function lightsOnRoute(line, lights, radius = ON_ROUTE_M) {
  if (!line.length || !lights.length) return { lights: [], count: 0 };
  let s = 90, w = 180, n = -90, e = -180;
  for (const p of line) {
    s = Math.min(s, p.lat); n = Math.max(n, p.lat);
    w = Math.min(w, p.lng); e = Math.max(e, p.lng);
  }
  const pad = 0.001;
  const near = lights.filter((l) => l.lat > s - pad && l.lat < n + pad && l.lng > w - pad && l.lng < e + pad);
  const hit = [];
  for (const l of near) {
    for (let i = 1; i < line.length; i++) {
      if (segmentDistance(l, line[i - 1], line[i]).d <= radius) {
        hit.push(l);
        break;
      }
    }
  }
  return { lights: hit, count: clusterLights(hit).length };
}

/** Bir ışığın etrafında, servise "buradan geçme" demek için küçük kare. [lon, lat] halkası. */
export function excludeSquare(l, half = EXCLUDE_HALF_M) {
  const n = offset(l, 0, half).lat - l.lat;
  const e = offset(l, 90, half).lng - l.lng;
  return [
    [l.lng - e, l.lat - n],
    [l.lng + e, l.lat - n],
    [l.lng + e, l.lat + n],
    [l.lng - e, l.lat + n],
    [l.lng - e, l.lat - n],
  ];
}

export function valhallaRequest(from, to, exclude = [], { alternates = 2 } = {}) {
  const req = {
    locations: [
      { lat: from.lat, lon: from.lng, ...(Number.isFinite(from.heading) ? { heading: Math.round(from.heading), heading_tolerance: 60 } : {}) },
      { lat: to.lat, lon: to.lng },
    ],
    costing: 'auto',
    directions_options: { language: 'tr-TR', units: 'kilometers' },
    alternates,
  };
  if (exclude.length) req.exclude_polygons = exclude.map((l) => excludeSquare(l));
  return req;
}

/** Valhalla cevabındaki rotaları sade biçime çevirir. */
export function parseValhalla(json) {
  const trips = [json.trip, ...(json.alternates || []).map((a) => a.trip)].filter(Boolean);
  return trips.map((trip) => {
    const leg = trip.legs[0];
    return {
      line: decodePolyline6(leg.shape),
      time: trip.summary.time, // saniye
      length: trip.summary.length * 1000, // metre
      maneuvers: (leg.maneuvers || []).map((m) => ({
        type: m.type,
        text: m.instruction,
        alert: m.verbal_transition_alert_instruction || null,
        pre: m.verbal_pre_transition_instruction || m.instruction,
        post: m.verbal_post_transition_instruction || null,
        street: (m.street_names || [])[0] || '',
        begin: m.begin_shape_index,
        end: m.end_shape_index,
      })),
    };
  });
}

/** Valhalla'dan rota ister. Hata olursa Error fırlatır (err.noRoute: yol bulunamadı). */
export async function fetchValhalla(from, to, exclude = [], fetchFn = fetch) {
  const res = await fetchFn(VALHALLA_URL, {
    method: 'POST',
    // text/plain: tarayıcı ön kontrol (CORS preflight) yapmasın diye
    headers: { 'Content-Type': 'text/plain' },
    body: JSON.stringify(valhallaRequest(from, to, exclude)),
  });
  const json = await res.json().catch(() => ({}));
  if (!res.ok || json.error) {
    const err = new Error(json.error || `Rota servisi hata verdi (${res.status})`);
    err.noRoute = json.error_code === 442 || json.error_code === 443;
    throw err;
  }
  return parseValhalla(json);
}

function score(trip, lights) {
  const on = lightsOnRoute(trip.line, lights);
  return { ...trip, lights: on.lights, lightCount: on.count };
}

/**
 * Rotaları planlar.
 * Dönüş: { fastest, best, routes } — fastest: en hızlı rota, best: seçilen rota
 * (ışıktan kaçınma açıksa en az ışıklı olanlardan en hızlısı).
 */
export async function planRoutes({ from, to, lights = [], avoid = false, fetchRoute, maxRounds = 5 }) {
  const first = (await fetchRoute(from, to, [])).map((t) => score(t, lights));
  const fastest = first[0];
  const routes = [...first];
  if (avoid && lights.length) {
    const avoidable = (l) => distance(l, from) > NEAR_ENDS_M && distance(l, to) > NEAR_ENDS_M;
    let excluded = [];
    let current = pickBest(first);
    for (let round = 0; round < maxRounds && current.lightCount > 0; round++) {
      const fresh = current.lights.filter((l) => avoidable(l) && !excluded.includes(l));
      if (!fresh.length) break;
      const tryEx = [...excluded, ...fresh].slice(0, MAX_EXCLUDE);
      if (tryEx.length === excluded.length) break;
      let trips;
      try {
        trips = (await fetchRoute(from, to, tryEx)).map((t) => score(t, lights));
      } catch (e) {
        if (e.noRoute) break; // bu ışıklardan kaçan yol yok: elimizdekinin en iyisi
        throw e;
      }
      excluded = tryEx;
      routes.push(...trips);
      current = pickBest(trips);
    }
  }
  const best = avoid ? pickBest(routes) : fastest;
  return { fastest, best, routes };
}

/** En az ışıklı, eşitse en hızlı rota. */
export function pickBest(routes) {
  return [...routes].sort((a, b) => a.lightCount - b.lightCount || a.time - b.time)[0];
}

/** Rotayı yaklaşık takip etmesi için Google Maps bağlantısı (en fazla 8 ara nokta). */
export function googleMapsUrl(from, to, line, maxWaypoints = 8) {
  const f = (p) => `${p.lat.toFixed(6)},${p.lng.toFixed(6)}`;
  let url = `https://www.google.com/maps/dir/?api=1&travelmode=driving&origin=${f(from)}&destination=${f(to)}`;
  if (line && line.length > 2 && maxWaypoints > 0) {
    const cum = cumulative(line);
    const total = cum[cum.length - 1];
    const wps = [];
    for (let k = 1; k <= maxWaypoints; k++) {
      const target = (total * k) / (maxWaypoints + 1);
      const i = cum.findIndex((c) => c >= target);
      if (i > 0 && i < line.length - 1) wps.push(line[i]);
    }
    if (wps.length) url += `&waypoints=${wps.map(f).join('%7C')}`;
  }
  return url;
}

/** OpenStreetMap'teki trafik lambalarını getirir: [{id, lat, lng}] */
export async function fetchOsmLights(bbox, fetchFn = fetch) {
  const [s, w, n, e] = bbox.map((v) => v.toFixed(4));
  const q = `[out:json][timeout:25];(node["highway"="traffic_signals"](${s},${w},${n},${e});node["crossing"="traffic_signals"](${s},${w},${n},${e}););out;`;
  const res = await fetchFn(OVERPASS_URL, {
    method: 'POST',
    headers: { 'Content-Type': 'application/x-www-form-urlencoded' },
    body: 'data=' + encodeURIComponent(q),
  });
  if (!res.ok) throw new Error(`Işık listesi alınamadı (${res.status})`);
  const json = await res.json();
  return (json.elements || []).filter((x) => x.type === 'node').map((x) => ({ id: `osm-${x.id}`, lat: x.lat, lng: x.lon }));
}

/** İki noktayı kapsayan, kenarlardan biraz genişletilmiş kutu: [güney, batı, kuzey, doğu]. */
export function bboxAround(a, b, pad = 0.03) {
  return [
    Math.min(a.lat, b.lat) - pad,
    Math.min(a.lng, b.lng) - pad,
    Math.max(a.lat, b.lat) + pad,
    Math.max(a.lng, b.lng) + pad,
  ];
}

/** Adres / yer arama (OpenStreetMap Nominatim). */
export async function searchPlaces(q, fetchFn = fetch) {
  const url = `${NOMINATIM_URL}?format=jsonv2&limit=6&countrycodes=cy&accept-language=tr&q=${encodeURIComponent(q)}`;
  const res = await fetchFn(url);
  if (!res.ok) throw new Error('Arama yapılamadı');
  const arr = await res.json();
  return arr.map((r) => ({ name: r.display_name, lat: Number(r.lat), lng: Number(r.lon) }));
}

export function formatDuration(sec) {
  const m = Math.max(1, Math.round(sec / 60));
  if (m < 60) return `${m} dk`;
  return `${Math.floor(m / 60)} sa ${m % 60} dk`;
}

export function formatDistance(m) {
  if (m < 1000) return `${Math.round(m / 10) * 10} m`;
  return `${(m / 1000).toFixed(1).replace('.', ',')} km`;
}

/** Dokunulan yerin adı (ör. "Atatürk Caddesi", "Girne"). */
export async function reversePlace(p, fetchFn = fetch) {
  const url = `https://nominatim.openstreetmap.org/reverse?format=jsonv2&zoom=17&accept-language=tr&lat=${p.lat}&lon=${p.lng}`;
  const res = await fetchFn(url);
  if (!res.ok) return null;
  const j = await res.json();
  const a = j.address || {};
  const name = j.name || a.road || a.neighbourhood || a.suburb || a.village || a.town || a.city || 'İşaretli yer';
  const area = [a.suburb || a.neighbourhood || a.village, a.town || a.city || a.county].filter((x) => x && x !== name);
  return { name, address: [...new Set(area)].join(', ') };
}
