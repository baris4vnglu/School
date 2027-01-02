// Uyarı motoru: her yeni konumda çağrılır, hangi uyarıların söyleneceğine karar verir.
// Tamamen saf mantık (tarayıcı/telefon bağımsız), bu yüzden testlerle doğrulanabiliyor.
import { distance, bearing, angleDiff } from './geo.js';
import { typeOf } from './types.js';
import { approachText, overspeedText } from './speech-text.js';

export const DEFAULT_SETTINGS = {
  warnDistance: 500, // en az bu kadar metre kala uyar
  leadSeconds: 15, // hızlıysan: kameraya bu kadar saniye kala uyar
  maxWarnDistance: 900,
  beep: true, // kameraya beepDistance kala "dıt dıt dıt" sinyali (+ hızlıysan hız uyarısı)
  beepDistance: 300,
  speedOffset: 6, // GPS hızına eklenen km/sa (araç göstergesiyle uyuşsun diye)
  tolerance: 3, // limitin kaç km/s üstü "hız aşımı" sayılır
  quietWhenUnder: false, // limitin altındaysan konuşma, sadece kısa sinyal ver
  overspeedRepeat: true, // kameraya çok yaklaşınca hâlâ hızlıysan tekrar uyar
  askConfirm: true, // kameranın yanından geçince "hâlâ orada mı?" diye sor
  // Aşağıdakileri yalnızca Android uygulaması kullanır (ZiroStore.java)
  pauseMusic: true, // konuşurken müziği durdur (kapalıysa yalnızca kısar)
  voiceBoost: 1, // 0 normal, 1 yüksek, 2 çok yüksek
  digest: true, // günün ilk bağlantısında sabah özeti
  city: 0,
  newsCount: 8,
  newsSources: ['Gündem Kıbrıs', 'TRT Haber', 'TRT Dünya', 'TRT Bilim-Teknoloji'],
  calendar: false,
  consumption: 4.7, // L/100 km; Yaris 1.5 hibrit sahiplerinin ortalamasına yakın bir başlangıç
  fuelPrice: 69.12, // TL/litre, KKTC 95 oktan (3 Aralık 2026)
};

const SCAN_RADIUS = 2000;
const MIN_MOVING_SPEED = 2; // m/s (~7 km/s): bunun altında yön güvenilmez
const COOLDOWN_MS = 90_000;
const BEEP_TYPES = ['camera', 'school', 'police'];

export class AlertEngine {
  constructor(settings = {}) {
    this.settings = { ...DEFAULT_SETTINGS, ...settings };
    this.state = new Map(); // nokta id -> { stage, lastAt }
    this.prev = null;
    this.heading = null;
    this.speed = null;
  }

  setSettings(s) {
    this.settings = { ...DEFAULT_SETTINGS, ...s };
  }

  reset() {
    this.state.clear();
    this.prev = null;
    this.heading = null;
    this.speed = null;
  }

  /** GPS'in verdiği hız/yönü kullanır; yoksa önceki konumdan hesaplar. */
  _motion(fix) {
    let speed = Number.isFinite(fix.speed) && fix.speed >= 0 ? fix.speed : null;
    let heading = Number.isFinite(fix.heading) ? fix.heading : null;
    if (this.prev) {
      const d = distance(this.prev, fix);
      const dt = (fix.time - this.prev.time) / 1000;
      if (speed == null && dt > 0 && dt < 30) speed = d / dt;
      if (heading == null && d >= 8) heading = bearing(this.prev, fix);
    }
    if (heading != null && (speed == null || speed >= MIN_MOVING_SPEED)) this.heading = heading;
    if (speed != null && speed < MIN_MOVING_SPEED && heading == null) this.heading = null;
    if (!this.prev || distance(this.prev, fix) >= 8 || fix.time - this.prev.time > 10_000) this.prev = fix;
    // Hız düzeltmesi: hareket halindeyken GPS hızına sabit km/sa ekle
    const off = Number(this.settings.speedOffset) || 0;
    this.speed = speed != null && speed > 1.4 && off ? speed + off / 3.6 : speed;
  }

  warnDistanceFor(speed) {
    const s = this.settings;
    const bySpeed = (speed || 0) * s.leadSeconds;
    return Math.min(s.maxWarnDistance, Math.max(s.warnDistance, bySpeed));
  }

  /**
   * @param fix {lat,lng,speed(m/s)|null,heading(derece)|null,time(ms)}
   * @param points kayıtlı noktalar
   * @returns { alerts: [{point, kind, text, distance}], next: {point, distance}|null, speedKmh }
   */
  update(fix, points) {
    this._motion(fix);
    const now = fix.time;
    const speed = this.speed;
    const speedKmh = speed != null ? speed * 3.6 : null;
    const heading = this.heading;
    const warnDist = this.warnDistanceFor(speed);
    const alerts = [];
    let next = null;

    for (const p of points) {
      if (!typeOf(p).alert) continue;
      const d = distance(fix, p);
      if (d > SCAN_RADIUS) {
        this.state.delete(p.id);
        continue;
      }
      let st = this.state.get(p.id);
      if (!st) {
        st = { stage: 0, lastAt: 0, minD: Infinity, passed: false };
        this.state.set(p.id, st);
      }

      // Uzaklaştıysak tekrar uyarılabilir hale gelir.
      if (st.stage > 0 && d > warnDist + 300 && now - st.lastAt > 20_000) {
        st.stage = 0;
        st.minD = Infinity;
        st.passed = false;
      }

      // Uyardığımız noktanın yanından geçtik mi? (en çok 80 m yaklaşıp sonra uzaklaşmaya başladıysak)
      if (st.stage > 0) {
        st.minD = Math.min(st.minD, d);
        if (!st.passed && st.minD < 80 && d > st.minD + 40) {
          st.passed = true;
          alerts.push({ point: p, kind: 'passed', distance: d, text: '' });
        }
      }

      if (heading == null) continue;
      const toPoint = bearing(fix, p);
      const cone = d < 150 ? 60 : 40;
      let approaching = angleDiff(heading, toPoint) <= cone;
      // Kameranın yönü kayıtlıysa sadece o yönde giderken uyar.
      if (approaching && Number.isFinite(p.dir) && angleDiff(heading, p.dir) > 60) approaching = false;
      if (!approaching) continue;

      if (!next || d < next.distance) next = { point: p, distance: d };

      const over = p.limit && speedKmh != null && speedKmh > p.limit + this.settings.tolerance;
      if (st.stage === 0 && d <= warnDist && now - st.lastAt > COOLDOWN_MS) {
        st.stage = 1;
        st.lastAt = now;
        const quiet = this.settings.quietWhenUnder && p.limit && !over;
        alerts.push({
          point: p,
          kind: quiet ? 'chime' : 'approach',
          distance: d,
          text: approachText(p, d, speedKmh, over),
        });
      } else if (
        st.stage === 1 &&
        this.settings.beep &&
        BEEP_TYPES.includes(p.type) &&
        d <= this.settings.beepDistance &&
        now - st.lastAt > 3000
      ) {
        // 300 m: dıt dıt dıt (+ hızlıysan hızını söyle)
        st.stage = 2;
        st.lastAt = now;
        alerts.push({ point: p, kind: 'beep', distance: d, over: !!over, text: over ? overspeedText(p, speedKmh) : '' });
      } else if (
        st.stage >= 1 &&
        st.stage < 3 &&
        this.settings.overspeedRepeat &&
        over &&
        d <= 130 &&
        now - st.lastAt > 4000
      ) {
        st.stage = 3;
        st.lastAt = now;
        alerts.push({ point: p, kind: 'overspeed', distance: d, text: overspeedText(p, speedKmh) });
      }
    }
    return { alerts, next, speedKmh, heading };
  }
}
