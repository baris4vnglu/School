import { describe, it, expect } from 'vitest';
import { applyPack, mergeIntoPack } from '../src/store.js';
import { HINTS, HINT_STATUS } from '../src/hints.js';
import fs from 'node:fs';

const pack = (points, version = 1) => ({ version, points });
const cam = (id, lat, lng, limit = 65) => ({ id, type: 'camera', lat, lng, limit, dir: null });

describe('KKTC paketi', () => {
  it('yeni noktaları ekler', () => {
    const r = applyPack([], pack([cam('k1', 35.2, 33.3), cam('k2', 35.3, 33.4)]));
    expect(r.added).toBe(2);
    expect(r.points.every((p) => p.packId && p.source === 'kktc')).toBe(true);
  });

  it('tekrar uygulanınca çift eklemez', () => {
    const first = applyPack([], pack([cam('k1', 35.2, 33.3)]));
    const second = applyPack(first.points, pack([cam('k1', 35.2, 33.3)]));
    expect(second.added).toBe(0);
    expect(second.points).toHaveLength(1);
  });

  it('kullanıcının aynı yerdeki kendi kamerasını korur', () => {
    const mine = [{ id: 'u1', type: 'camera', lat: 35.20001, lng: 33.30001, limit: 65 }];
    const r = applyPack(mine, pack([cam('k1', 35.2, 33.3)]));
    expect(r.added).toBe(0);
    expect(r.points).toEqual(mine);
  });

  it('paketten çıkan noktayı kaldırır, güncellenen noktayı günceller', () => {
    const first = applyPack([], pack([cam('k1', 35.2, 33.3), cam('k2', 35.3, 33.4)]));
    const r = applyPack(first.points, pack([cam('k1', 35.2, 33.3, 75)], 2));
    expect(r.removed).toBe(1);
    expect(r.updated).toBe(1);
    expect(r.points[0].limit).toBe(75);
  });

  it('kullanıcının sildiği paket noktasını geri getirmez', () => {
    const r = applyPack([], pack([cam('k1', 35.2, 33.3)]), new Set(['k1']));
    expect(r.added).toBe(0);
  });

  it('ev/iş gibi kişisel yerleri asla almaz', () => {
    const r = applyPack([], pack([{ id: 'x', type: 'home', lat: 35.2, lng: 33.3 }]));
    expect(r.added).toBe(0);
    const m = mergeIntoPack(pack([]), [
      { type: 'home', lat: 35.1, lng: 33.1, name: 'Evim' },
      { type: 'camera', lat: 35.2, lng: 33.3, limit: 50, name: 'gizli not' },
    ], (n) => `k${n + 1}`);
    expect(m.added).toBe(1);
    expect(m.pack.points[0]).toEqual({ id: 'k1', type: 'camera', lat: 35.2, lng: 33.3, limit: 50, dir: null });
    expect(m.pack.version).toBe(2);
  });

  it('paket dosyası geçerli', () => {
    const p = JSON.parse(fs.readFileSync(new URL('../public/packs/kktc.json', import.meta.url)));
    expect(p.pack).toBe('kktc');
    expect(Array.isArray(p.points)).toBe(true);
    expect(new Set(p.points.map((x) => x.id)).size).toBe(p.points.length);
  });
});

describe('ipuçları', () => {
  it('her ipucunun kaynağı ve geçerli durumu var', () => {
    for (const h of HINTS) {
      expect(h.source).toMatch(/^https?:\/\//);
      expect(HINT_STATUS[h.status]).toBeTruthy();
      if (h.area) {
        // KKTC sınırları içinde
        expect(h.area[0]).toBeGreaterThan(34.9);
        expect(h.area[0]).toBeLessThan(35.75);
        expect(h.area[1]).toBeGreaterThan(32.6);
        expect(h.area[1]).toBeLessThan(34.65);
      } else {
        expect(h.note).toBeTruthy();
      }
    }
  });
});
