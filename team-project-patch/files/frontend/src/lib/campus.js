/**
 * Campus map helpers: classroom -> building code, distances.
 * Owner: Barış Avanoğlu (20220194)
 */

// Near East University campus, Nicosia (used before buildings load).
export const CAMPUS_CENTER = [35.2265, 33.3266];

// "FE-101" -> "FE", "Amfi-2" -> "AMFI" (same rule as the backend seed data).
export function buildingCodeFor(classroom) {
  return String(classroom || "").split("-")[0].trim().toUpperCase();
}

// Great-circle distance in metres between two [lat, lng] points.
export function distanceInMetres([lat1, lng1], [lat2, lng2]) {
  const toRad = (deg) => (deg * Math.PI) / 180;
  const dLat = toRad(lat2 - lat1);
  const dLng = toRad(lng2 - lng1);
  const a =
    Math.sin(dLat / 2) ** 2 +
    Math.cos(toRad(lat1)) * Math.cos(toRad(lat2)) * Math.sin(dLng / 2) ** 2;
  return 2 * 6371000 * Math.asin(Math.sqrt(a));
}

export function formatDistance(metres) {
  if (metres < 1000) return `${Math.round(metres)} m`;
  return `${(metres / 1000).toFixed(1)} km`;
}

export function buildingPosition(building) {
  return [Number(building.latitude), Number(building.longitude)];
}
