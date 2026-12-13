// Sesli yol tarifi: konuma göre rotadaki yeri bulur, dönüşleri zamanında söyler,
// rotadan çıkınca haber verir.
import { segmentDistance, cumulative, formatDistance } from './route.js';

const OFF_ROUTE_M = 45;
const OFF_ROUTE_FIXES = 3;
const ARRIVE_M = 30;
const ARRIVE_TYPES = [4, 5, 6]; // Valhalla: varış

function lowerFirst(s) {
  return s ? s.charAt(0).toLocaleLowerCase('tr-TR') + s.slice(1) : s;
}

/** Mesafeyi konuşmaya uygun yuvarlar: 380 -> 400, 1240 -> "1,2 kilometre". */
export function spokenDistance(m) {
  if (m >= 950) return `${(Math.round(m / 100) / 10).toString().replace('.', ',')} kilometre`;
  if (m >= 200) return `${Math.round(m / 100) * 100} metre`;
  return `${Math.max(50, Math.round(m / 50) * 50)} metre`;
}

export class Guide {
  constructor(route) {
    this.route = route;
    this.line = route.line;
    this.cum = cumulative(this.line);
    this.total = this.cum[this.cum.length - 1];
    this.seg = 1;
    this.offCount = 0;
    this.spoken = new Map(); // maneuver index -> 'alert' | 'pre'
    this.started = false;
    this.arrived = false;
  }

  /** Konum güncellemesi. Dönüş: { say: [metinler], offRoute, arrived, next, distToNext, remaining } */
  update(fix) {
    const out = { say: [], offRoute: false, arrived: false, next: null, distToNext: null, remaining: null };
    if (this.arrived) return { ...out, arrived: true };
    const ms = this.route.maneuvers;
    if (!this.started) {
      this.started = true;
      if (ms[0]) out.say.push(ms[0].pre || ms[0].text);
      if (ms[0]) this.spoken.set(0, 'pre');
    }
    // Rotadaki en yakın parçayı ara (geriye az, ileriye çok bak: kavşakta sıçramasın)
    let best = { d: Infinity, i: this.seg, t: 0 };
    const from = Math.max(1, this.seg - 3);
    const to = Math.min(this.line.length - 1, this.seg + 80);
    for (let i = from; i <= to; i++) {
      const r = segmentDistance(fix, this.line[i - 1], this.line[i]);
      if (r.d < best.d) best = { d: r.d, i, t: r.t };
    }
    if (best.d > OFF_ROUTE_M) {
      this.offCount++;
      if (this.offCount >= OFF_ROUTE_FIXES) out.offRoute = true;
      return out;
    }
    this.offCount = 0;
    this.seg = best.i;
    const along = this.cum[best.i - 1] + best.t * (this.cum[best.i] - this.cum[best.i - 1]);
    out.remaining = this.total - along;

    const idx = ms.findIndex((m, k) => k > 0 && this.cum[m.begin] > along + 5);
    const last = ms[ms.length - 1];
    if (out.remaining < ARRIVE_M || idx === -1) {
      this.arrived = true;
      out.arrived = true;
      if (this.spoken.get(ms.length - 1) !== 'pre') {
        out.say.push(last && ARRIVE_TYPES.includes(last.type) ? last.pre || last.text : 'Hedefinize vardınız.');
      }
      return out;
    }
    const m = ms[idx];
    const dist = this.cum[m.begin] - along;
    out.next = m;
    out.distToNext = dist;
    const speed = Number.isFinite(fix.speed) && fix.speed > 0 ? Math.min(fix.speed, 40) : 10;
    const alertAt = Math.max(350, speed * 22);
    const preAt = Math.max(70, speed * 7);
    const done = this.spoken.get(idx);
    if (dist <= preAt && done !== 'pre') {
      this.spoken.set(idx, 'pre');
      out.say.push(m.pre || m.text);
    } else if (dist <= alertAt && dist > preAt * 1.6 && !done) {
      this.spoken.set(idx, 'alert');
      out.say.push(`${spokenDistance(dist)} sonra ${lowerFirst(m.alert || m.pre || m.text)}`);
    }
    return out;
  }

  /** Ekranda gösterilecek kısa bilgi. */
  static label(next, dist) {
    if (!next) return '';
    return `${formatDistance(dist)} · ${next.text}`;
  }
}
