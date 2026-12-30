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
