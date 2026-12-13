// Konum matematiği: mesafe, yön (bearing), açı farkı.
const R = 6371000; // Dünya yarıçapı (metre)
const toRad = (d) => (d * Math.PI) / 180;
const toDeg = (r) => (r * 180) / Math.PI;

/** İki nokta arasındaki mesafe (metre). */
export function distance(a, b) {
  const dLat = toRad(b.lat - a.lat);
  const dLng = toRad(b.lng - a.lng);
  const h =
    Math.sin(dLat / 2) ** 2 +
    Math.cos(toRad(a.lat)) * Math.cos(toRad(b.lat)) * Math.sin(dLng / 2) ** 2;
  return 2 * R * Math.asin(Math.min(1, Math.sqrt(h)));
}

/** a noktasından b noktasına bakış yönü (0 = kuzey, 90 = doğu). */
export function bearing(a, b) {
  const y = Math.sin(toRad(b.lng - a.lng)) * Math.cos(toRad(b.lat));
  const x =
    Math.cos(toRad(a.lat)) * Math.sin(toRad(b.lat)) -
    Math.sin(toRad(a.lat)) * Math.cos(toRad(b.lat)) * Math.cos(toRad(b.lng - a.lng));
  return (toDeg(Math.atan2(y, x)) + 360) % 360;
}

/** İki yön arasındaki en küçük fark (0–180). */
export function angleDiff(a, b) {
  const d = Math.abs(((a - b) % 360) + 360) % 360;
  return d > 180 ? 360 - d : d;
}

/** Bir noktadan belirli yön ve mesafede yeni nokta (testler ve simülasyon için). */
export function offset(p, brg, meters) {
  const d = meters / R;
  const t = toRad(brg);
  const lat1 = toRad(p.lat);
  const lng1 = toRad(p.lng);
  const lat2 = Math.asin(Math.sin(lat1) * Math.cos(d) + Math.cos(lat1) * Math.sin(d) * Math.cos(t));
  const lng2 =
    lng1 + Math.atan2(Math.sin(t) * Math.sin(d) * Math.cos(lat1), Math.cos(d) - Math.sin(lat1) * Math.sin(lat2));
  return { lat: toDeg(lat2), lng: toDeg(lng2) };
}

const DIRS = ['Kuzey', 'Kuzeydoğu', 'Doğu', 'Güneydoğu', 'Güney', 'Güneybatı', 'Batı', 'Kuzeybatı'];
export function dirName(deg) {
  return DIRS[Math.round(deg / 45) % 8];
}

const DIRS_TO = ['Kuzeye', 'Kuzeydoğuya', 'Doğuya', 'Güneydoğuya', 'Güneye', 'Güneybatıya', 'Batıya', 'Kuzeybatıya'];
/** "Doğuya" gibi yönelme halinde yön adı. */
export function dirTo(deg) {
  return DIRS_TO[Math.round(deg / 45) % 8];
}
