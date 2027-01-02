import { describe, expect, it } from 'vitest';
import * as D from '../src/daily.js';

const T = '2026-12-31';
const task = (id, day, doneOn = null) => ({ id, text: id, day, doneOn });

describe('yapılacaklar', () => {
  it('yıl sonunda yarını bilir', () => {
    expect(D.dayKey(new Date(2026, 11, 31), 1)).toBe('2027-01-01');
    expect(D.taskLabel(task('a', '2027-01-01'), T)).toBe('Yarın');
  });
  it('günü geçeni ve bugünü öne alır', () => {
    const l = [task('ileri', '2027-01-05'), task('hergün', null), task('bugün', T), task('eski', '2026-12-29')];
    expect(D.sortTasks(l, T).map((t) => t.id)).toEqual(['eski', 'bugün', 'hergün', 'ileri']);
    expect(D.taskLabel(l[3], T)).toContain('gününden kaldı');
  });
  it('yapılan iş çıkar, her gün yapılan kalır ve geri alınabilir', () => {
    const l = [task('a', T), task('b', null)];
    expect(D.toggleDone(l, 'a', T).map((t) => t.id)).toEqual(['b']);
    const once = D.toggleDone(l, 'b', T);
    expect(once[1].doneOn).toBe(T);
    expect(D.toggleDone(once, 'b', T)[1].doneOn).toBe(null);
  });
});

describe('defter', () => {
  it('yalnızca seçilen ayı toplar, yeniden eskiye sıralar', () => {
    const trip = (y, m, d, km) => ({ start: new Date(y, m, d, 9).getTime(), m: km * 1000, liters: 1, cost: 70 });
    const l = [trip(2026, 11, 1, 10), trip(2026, 11, 30, 5), trip(2025, 11, 30, 99), trip(2026, 10, 30, 99)];
    const dec = D.monthTrips(l, 2026, 11);
    expect(dec.map((t) => t.m)).toEqual([5000, 10000]);
    expect(D.totals(dec)).toEqual({ m: 15000, liters: 2, cost: 140 });
  });
  it('virgüllü sayıyı okur, saçma değeri almaz', () => {
    expect(D.parseDecimal('4,7')).toBe(4.7);
    expect(D.parseDecimal('69.12')).toBe(69.12);
    for (const s of ['', '0', '-3', 'abc']) expect(D.parseDecimal(s)).toBe(null);
  });
  it('süreyi yazar', () => {
    expect(D.duration(20_000)).toBe('1 dk');
    expect(D.duration(75 * 60_000)).toBe('1 sa 15 dk');
  });
});

describe('sürüş verisi', () => {
  it('hız rengi ve aralık satırları', () => {
    expect(D.speedColor(0)).toBe(D.BAND_COLORS[0]);
    expect(D.speedColor(65)).toBe(D.BAND_COLORS[3]);
    expect(D.speedColor(130)).toBe(D.BAND_COLORS[6]);
    const rows = D.bandRows({ bandMs: [60_000, 0, 0, 180_000, 0, 0, 0], bandM: [0, 0, 0, 3000, 0, 0, 0] });
    expect(rows.map((r) => r.name)).toEqual(['Duruş', '50–70']);
    expect(rows[1].share).toBeCloseTo(0.75);
    expect(rows[1].km).toBe(3);
    expect(D.bandRows(null)).toEqual([]);
    expect(D.scoreWord(90)).toBe('Çok iyi');
  });

  it('aynı yol farklı saatlerde karşılaştırılır', () => {
    const at = (h, day = 1) => new Date(2027, 0, day, h, 0).getTime();
    const trip = (h, min, day) => ({
      start: at(h, day), end: at(h, day) + min * 60_000, m: 10_000, liters: 0.5,
      fromLat: 35.19, fromLng: 33.36, toLat: 35.33, toLng: 33.32,
    });
    const trips = [trip(8, 20, 1), trip(8, 22, 2), trip(13, 14, 3), { ...trip(13, 30, 4), toLat: 35.0 }];
    const r = D.sameRoute(trips, trips[0]);
    expect(r.count).toBe(3);
    expect(r.best.name).toBe('Öğlen');
    expect(r.worst.name).toBe('Sabah');
    expect(r.per100).toBeCloseTo(5);
    expect(D.sameRoute(trips, trips[3])).toBeNull();
  });

  it('iki depo-dolu arasından gerçek tüketim', () => {
    const fills = [
      { time: 1000, liters: 30, full: true },
      { time: 5000, liters: 10, full: false },
      { time: 9000, liters: 14, full: true },
    ];
    const trips = [
      { start: 2000, end: 3000, m: 300_000 },
      { start: 6000, end: 7000, m: 200_000 },
      { start: 9500, end: 9600, m: 50_000 },
    ];
    const r = D.realConsumption(fills, trips);
    expect(r.per100).toBeCloseTo(4.8);
    expect(r.km).toBe(500);
    expect(D.realConsumption(fills.slice(0, 2), trips)).toBeNull();
  });
});
