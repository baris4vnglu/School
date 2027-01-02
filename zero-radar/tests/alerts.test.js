import { describe, it, expect } from 'vitest';
import { AlertEngine } from '../src/alerts.js';
import { offset, distance, bearing, angleDiff } from '../src/geo.js';
import { withLik, approachText } from '../src/speech-text.js';

const START = { lat: 35.3364, lng: 33.3199 }; // Girne civarı
const T0 = 1_700_000_000_000;

/** Belirli yön ve hızda sürüş simülasyonu: her saniye bir konum. */
function drive(engine, points, { from = START, brg = 90, kmh = 70, seconds = 60, useGpsHeading = true }) {
  const out = [];
  const v = kmh / 3.6;
  for (let s = 0; s <= seconds; s++) {
    const p = offset(from, brg, v * s);
    const r = engine.update(
      { ...p, speed: v, heading: useGpsHeading ? brg : null, time: T0 + s * 1000 },
      points,
    );
    for (const a of r.alerts) out.push({ ...a, s });
  }
  return out;
}

describe('geo', () => {
  it('mesafe ve yön tutarlı', () => {
    const b = offset(START, 90, 1000);
    expect(distance(START, b)).toBeCloseTo(1000, 0);
    expect(bearing(START, b)).toBeCloseTo(90, 0);
    expect(angleDiff(350, 10)).toBe(20);
  });
});

describe('Türkçe ekler', () => {
  it.each([
    [65, "65'lik"], [75, "75'lik"], [50, "50'lik"], [30, "30'luk"], [40, "40'lık"],
    [60, "60'lık"], [90, "90'lık"], [100, "100'lük"], [110, "110'luk"], [120, "120'lik"], [80, "80'lik"],
  ])('%i -> %s', (n, s) => expect(withLik(n)).toBe(s));

  it('metin', () => {
    expect(approachText({ type: 'camera', limit: 65 }, 310, 60, false)).toBe("300 metre ileride 65'lik kamera var.");
  });
});

describe('AlertEngine', () => {
  const cam = { id: 'c1', type: 'camera', limit: 65, ...offset(START, 90, 900) };

  it('kameraya doğru giderken bir kez uyarır', () => {
    const alerts = drive(new AlertEngine(), [cam], { kmh: 60, seconds: 70 });
    const approach = alerts.filter((a) => a.kind === 'approach');
    expect(approach).toHaveLength(1);
    expect(approach[0].distance).toBeLessThanOrEqual(500);
    expect(approach[0].distance).toBeGreaterThan(450);
  });

  it('300 m kala dıt dıt dıt; limit altındaysa konuşmaz', () => {
    const alerts = drive(new AlertEngine(), [cam], { kmh: 55, seconds: 70 });
    const beep = alerts.filter((a) => a.kind === 'beep');
    expect(beep).toHaveLength(1);
    expect(beep[0].distance).toBeLessThanOrEqual(300);
    expect(beep[0].distance).toBeGreaterThan(260);
    expect(beep[0].text).toBe('');
  });

  it('300 m kala hızlıysa hızını söyler (düzeltmeli hız)', () => {
    // GPS 79 km/sa + 6 = 85 > 65+3
    const alerts = drive(new AlertEngine(), [cam], { kmh: 79, seconds: 60 });
    const beep = alerts.find((a) => a.kind === 'beep');
    expect(beep.over).toBe(true);
    expect(beep.text).toBe('Yavaşlayın! Hızınız 85, limit 65.');
    expect(alerts.find((a) => a.kind === 'approach').text).toContain('Hızınız 85');
  });

  it('hız düzeltmesi kapatılabilir ve dururken eklenmez', () => {
    const e = new AlertEngine({ speedOffset: 0 });
    e.update({ ...START, speed: 22, heading: 90, time: T0 }, []);
    expect(Math.round(e.speed * 3.6)).toBe(79);
    const e2 = new AlertEngine();
    e2.update({ ...START, speed: 22, heading: 90, time: T0 }, []);
    expect(Math.round(e2.speed * 3.6)).toBe(85);
    e2.update({ ...START, speed: 0, heading: null, time: T0 + 1000 }, []);
    expect(e2.speed).toBe(0);
  });

  it('sinyal kapatılınca dıt dıt yok', () => {
    const alerts = drive(new AlertEngine({ beep: false }), [cam], { kmh: 55, seconds: 70 });
    expect(alerts.filter((a) => a.kind === 'beep')).toHaveLength(0);
  });

  it('hızlıyken daha erken uyarır ve yaklaşınca tekrar "yavaşlayın" der', () => {
    const alerts = drive(new AlertEngine(), [cam], { kmh: 100, seconds: 40 });
    const approach = alerts.find((a) => a.kind === 'approach');
    expect(approach.distance).toBeGreaterThan(380); // 100 km/s * 15 sn ≈ 416 m
    expect(approach.text).toContain('yavaşlayın');
    expect(alerts.some((a) => a.kind === 'overspeed')).toBe(true);
  });

  it('kameranın yanından geçince bir kez "geçildi" bildirir', () => {
    const alerts = drive(new AlertEngine(), [cam], { kmh: 60, seconds: 90 });
    const passed = alerts.filter((a) => a.kind === 'passed');
    expect(passed).toHaveLength(1);
    expect(passed[0].point.id).toBe('c1');
    // geçildi bildirimi, yaklaşma uyarısından sonra gelir
    expect(passed[0].s).toBeGreaterThan(alerts.find((a) => a.kind === 'approach').s);
  });

  it('uyarı verilmeyen noktada "geçildi" de yoktur', () => {
    const oneWay = { ...cam, dir: 270 };
    expect(drive(new AlertEngine(), [oneWay], { seconds: 90 }).filter((a) => a.kind === 'passed')).toHaveLength(0);
  });

  it('kameradan uzaklaşırken uyarmaz', () => {
    expect(drive(new AlertEngine(), [cam], { brg: 270, seconds: 60 })).toHaveLength(0);
  });

  it('kamera karşı yöne bakıyorsa uyarmaz', () => {
    const oneWay = { ...cam, dir: 270 };
    expect(drive(new AlertEngine(), [oneWay], { seconds: 70 })).toHaveLength(0);
    const sameWay = { ...cam, dir: 90 };
    expect(drive(new AlertEngine(), [sameWay], { seconds: 70 }).length).toBeGreaterThan(0);
  });

  it('GPS yön vermezse hareketten hesaplar', () => {
    const alerts = drive(new AlertEngine(), [cam], { kmh: 60, seconds: 70, useGpsHeading: false });
    expect(alerts.filter((a) => a.kind === 'approach')).toHaveLength(1);
  });

  it('dururken uyarmaz', () => {
    const e = new AlertEngine();
    const near = { ...cam, ...offset(START, 90, 100) };
    for (let s = 0; s < 10; s++) {
      const r = e.update({ ...START, speed: 0, heading: null, time: T0 + s * 1000 }, [near]);
      expect(r.alerts).toHaveLength(0);
    }
  });

  it('ev/iş gibi noktalar için uyarı vermez', () => {
    const home = { id: 'h', type: 'home', ...offset(START, 90, 300) };
    expect(drive(new AlertEngine(), [home], { seconds: 30 })).toHaveLength(0);
  });

  it('limit altındayken sessiz mod sadece sinyal verir', () => {
    const alerts = drive(new AlertEngine({ quietWhenUnder: true }), [cam], { kmh: 50, seconds: 70 });
    expect(alerts[0].kind).toBe('chime');
    expect(alerts.filter((a) => a.kind === 'beep')).toHaveLength(1);
  });
});

import { migrateSettings } from '../src/store.js';
describe('ayar taşıma', () => {
  it('eski 300 m ayarı 500 m olur, yeni ayarlar eklenir', () => {
    const s = migrateSettings({ warnDistance: 300, tolerance: 5 });
    expect(s.warnDistance).toBe(500);
    expect(s.tolerance).toBe(5);
    expect(s.speedOffset).toBe(6);
    expect(s.beep).toBe(true);
    expect(s.v).toBe(3);
  });
  it('taşındıktan sonra kullanıcının seçimine dokunmaz', () => {
    expect(migrateSettings({ warnDistance: 300, v: 2 }).warnDistance).toBe(300);
    expect(migrateSettings({ warnDistance: 400 }).warnDistance).toBe(400);
  });
  it('dünya ve teknoloji haberleri eski seçime eklenir, bir kez', () => {
    const s = migrateSettings({ v: 2, newsSources: ['Yenidüzen'], newsCount: 5 });
    expect(s.newsSources).toEqual(['Yenidüzen', 'TRT Dünya', 'TRT Bilim-Teknoloji']);
    expect(s.newsCount).toBe(8);
    expect(s.v).toBe(3);
    const off = migrateSettings({ v: 3, newsSources: ['Yenidüzen'], newsCount: 5 });
    expect(off.newsSources).toEqual(['Yenidüzen']);
    expect(off.newsCount).toBe(5);
  });
});
