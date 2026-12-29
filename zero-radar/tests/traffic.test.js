import { describe, expect, it } from 'vitest';
import { addTraffic, carRoute, fetchTraffic, parseTraffic, refreshTraffic, secondsLeft, slice, thin } from '../src/traffic.js';
import { cumulative } from '../src/route.js';
import { offset } from '../src/geo.js';

const start = { lat: 35.2, lng: 33.35 };
const line = Array.from({ length: 11 }, (_, i) => offset(start, 90, i * 100)); // 1 km doğuya
const answer = (over = {}) => ({
  routes: [{
    summary: { lengthInMeters: 1000, travelTimeInSeconds: 200, trafficDelayInSeconds: 90 },
    legs: [{ points: line.map((p) => ({ latitude: p.lat, longitude: p.lng })) }],
    sections: [
      { sectionType: 'TRAFFIC', startPointIndex: 3, endPointIndex: 6, simpleCategory: 'JAM', magnitudeOfDelay: 2 },
      { sectionType: 'TRAFFIC', startPointIndex: 8, endPointIndex: 9, simpleCategory: 'ROAD_CLOSURE', magnitudeOfDelay: 4 },
      { sectionType: 'MOTORWAY', startPointIndex: 0, endPointIndex: 9 },
    ],
    ...over,
  }],
});
const ok = (json) => async () => ({ ok: true, json: async () => json });
const route = (time = 60) => ({ line, time, length: 1000, maneuvers: [{ type: 1, begin: 0, text: 'Git', street: '' }] });

describe('trafik', () => {
  it('sıkışık parçaları rotanın metresine çevirir', () => {
    const t = parseTraffic(answer(), line);
    expect(t).toMatchObject({ time: 200, delay: 90 });
    expect(t.jams.map((j) => [Math.round(j.from), Math.round(j.to), j.level])).toEqual([[300, 600, 2], [800, 900, 3]]);
  });

  it('başka yoldan giden parçayı göstermez, bozuk cevapta hata verir', () => {
    const far = answer({ legs: [{ points: line.map((p) => ({ latitude: p.lat + 0.01, longitude: p.lng })) }] });
    expect(parseTraffic(far, line).jams).toEqual([]);
    expect(() => parseTraffic({}, line)).toThrow();
  });

  it('kendi çizgimizi gönderir', async () => {
    let sent;
    await fetchTraffic(line, 'k', async (url, o) => {
      sent = { url, body: JSON.parse(o.body) };
      return { ok: true, json: async () => answer() };
    });
    expect(sent.url).toContain('/35.200000,33.350000:');
    expect(sent.url).toContain('reconstructionMode=track');
    expect(sent.body.supportingPoints).toHaveLength(11);
  });

  it('yanlış anahtarı ayırt eder', async () => {
    await expect(fetchTraffic(line, 'x', async () => ({ ok: false, status: 403 }))).rejects.toMatchObject({ badKey: true });
    await expect(fetchTraffic(line, 'x', async () => ({ ok: false, status: 500 }))).rejects.toMatchObject({ badKey: false });
  });

  it('süreleri ancak bütün rotaların trafiği gelince değiştirir', async () => {
    const both = [route(), route(70)];
    expect((await addTraffic(both, 'k', ok(answer()))).all).toBe(true);
    expect(both.map((r) => r.time)).toEqual([200, 200]);
    let n = 0;
    const half = [route(), route(70)];
    const res = await addTraffic(half, 'k', async () => (n++ ? { ok: false, status: 500 } : { ok: true, json: async () => answer() }));
    expect(res.all).toBe(false);
    expect(res.error).toBeTruthy();
    expect(half.map((r) => r.time)).toEqual([60, 70]);
  });

  it('yoldayken kalan parçayı sorar ve metreleri baştan sayar', async () => {
    const rest = line.slice(5);
    const json = answer({
      summary: { travelTimeInSeconds: 100, trafficDelayInSeconds: 40 },
      legs: [{ points: rest.map((p) => ({ latitude: p.lat, longitude: p.lng })) }],
      sections: [{ sectionType: 'TRAFFIC', startPointIndex: 1, endPointIndex: 2, simpleCategory: 'JAM', magnitudeOfDelay: 1 }],
    });
    const t = await refreshTraffic(route(), 550, 'k', ok(json));
    expect(t.jams.map((j) => [Math.round(j.from), Math.round(j.to)])).toEqual([[600, 700]]);
    expect(secondsLeft({ ...route(), traffic: t }, 250)).toBeCloseTo(50, 0);
    expect(secondsLeft(route(), 500)).toBe(30);
  });

  it('uzun çizgiyi inceltir, parçayı keser, araba biçimini kurar', () => {
    const long = Array.from({ length: 4000 }, (_, i) => ({ lat: i, lng: 0 }));
    expect(thin(long)).toHaveLength(1500);
    expect(thin(long).at(-1)).toBe(long.at(-1));
    const cut = slice(line, 250, 420);
    expect(cumulative(cut).at(-1)).toBeCloseTo(170, 0);
    expect(carRoute(route(), 'Ev')).toMatchObject({ name: 'Ev', secPerM: 0.06, traffic: false, jams: [] });
    expect(carRoute(route(), 'Ev').line).toHaveLength(22);
  });
});
