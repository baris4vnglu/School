import { describe, it, expect } from 'vitest';
import {
  decodePolyline6, encodePolyline6, lightsOnRoute, clusterLights, planRoutes, rescore, pickBest,
  parseValhalla, valhallaRequest, googleMapsUrl, excludeSquare, formatDuration, formatDistance,
} from '../src/route.js';
import { Guide, spokenDistance } from '../src/guide.js';
import { offset, distance } from '../src/geo.js';
import { parseCommand } from '../src/zero.js';

const A = { lat: 35.19, lng: 33.36 };

// A'dan doğuya düz bir yol, sonra kuzeye dönüş
function lRoute() {
  const pts = [];
  for (let i = 0; i <= 10; i++) pts.push(offset(A, 90, i * 100)); // 0..1000 m doğu
  const corner = pts[10];
  for (let i = 1; i <= 5; i++) pts.push(offset(corner, 0, i * 100)); // 500 m kuzey
  return pts;
}

describe('polyline6', () => {
  it('kodla-çöz aynı noktaları verir', () => {
    const pts = lRoute();
    const back = decodePolyline6(encodePolyline6(pts));
    expect(back.length).toBe(pts.length);
    for (let i = 0; i < pts.length; i++) expect(distance(back[i], pts[i])).toBeLessThan(0.5);
  });
  it('bilinen örneği çözer', () => {
    // Google örneği (polyline5 = _p~iF~ps|U) 6 haneli olarak: 38.5,-120.2
    const enc = encodePolyline6([{ lat: 38.5, lng: -120.2 }]);
    expect(decodePolyline6(enc)[0]).toEqual({ lat: 38.5, lng: -120.2 });
  });
});

describe('rotadaki ışıklar', () => {
  const line = lRoute();
  it('yol üstündekini sayar, 100 m uzaktakini saymaz', () => {
    const on = offset(offset(A, 90, 450), 0, 5);
    const off = offset(offset(A, 90, 450), 0, 100);
    const r = lightsOnRoute(line, [on, off]);
    expect(r.lights).toEqual([on]);
    expect(r.count).toBe(1);
  });
  it('aynı kavşaktaki ışıklar tek sayılır', () => {
    const c = offset(A, 90, 500);
    const r = lightsOnRoute(line, [c, offset(c, 90, 15), offset(c, 270, 15)]);
    expect(r.lights.length).toBe(3);
    expect(r.count).toBe(1);
    expect(clusterLights([c, offset(c, 0, 200)]).length).toBe(2);
  });
});

describe('Valhalla isteği / cevabı', () => {
  it('kaçınılacak ışıkları kare olarak ekler', () => {
    const l = offset(A, 90, 300);
    const req = valhallaRequest(A, offset(A, 90, 1000), [l]);
    expect(req.costing).toBe('auto');
    expect(req.directions_options.language).toBe('tr-TR');
    expect(req.exclude_polygons.length).toBe(1);
    const sq = excludeSquare(l);
    expect(sq.length).toBe(5);
    expect(sq[0]).toEqual(sq[4]);
    // kare yaklaşık 20 m genişliğinde
    expect(distance({ lat: sq[0][1], lng: sq[0][0] }, { lat: sq[1][1], lng: sq[1][0] })).toBeCloseTo(20, 0);
  });
  it('cevabı ve alternatifleri çözer', () => {
    const shape = encodePolyline6(lRoute());
    const trip = (t) => ({
      summary: { time: t, length: 1.5 },
      legs: [{ shape, maneuvers: [{ type: 1, instruction: 'Doğuya gidin.', begin_shape_index: 0, end_shape_index: 10 }] }],
    });
    const r = parseValhalla({ trip: trip(120), alternates: [{ trip: trip(150) }] });
    expect(r.length).toBe(2);
    expect(r[0].length).toBe(1500);
    expect(r[1].time).toBe(150);
    expect(r[0].maneuvers[0].pre).toBe('Doğuya gidin.');
  });
});

describe('planRoutes', () => {
  const to = offset(A, 90, 2000);
  const light = offset(A, 90, 1000);
  const direct = { line: [A, light, to], time: 200, length: 2000, maneuvers: [] };
  const around = { line: [A, offset(light, 0, 300), to], time: 260, length: 2300, maneuvers: [] };
  const fetchRoute = async (from, dest, exclude) => (exclude.length ? [around] : [direct]);

  it('kaçınma kapalıyken en hızlıyı seçer', async () => {
    const r = await planRoutes({ from: A, to, lights: [light], avoid: false, fetchRoute });
    expect(r.best.time).toBe(200);
    expect(r.best.lightCount).toBe(1);
  });
  it('kaçınma açıkken ışıksız rotayı seçer', async () => {
    const calls = [];
    const r = await planRoutes({
      from: A, to, lights: [light], avoid: true,
      fetchRoute: async (f, d, ex) => { calls.push(ex.length); return fetchRoute(f, d, ex); },
    });
    expect(r.fastest.time).toBe(200);
    expect(r.best.time).toBe(260);
    expect(r.best.lightCount).toBe(0);
    expect(calls).toEqual([0, 1]);
  });
  it('ışıksız yol yoksa en iyisiyle devam eder', async () => {
    const r = await planRoutes({
      from: A, to, lights: [light], avoid: true,
      fetchRoute: async (f, d, ex) => {
        if (ex.length) { const e = new Error('no'); e.noRoute = true; throw e; }
        return [direct];
      },
    });
    expect(r.best.lightCount).toBe(1);
  });
  it('başlangıca çok yakın ışıktan kaçmaya çalışmaz', async () => {
    const calls = [];
    await planRoutes({
      from: A, to, lights: [offset(A, 90, 20)], avoid: true,
      fetchRoute: async (f, d, ex) => { calls.push(ex.length); return [{ ...direct, line: [A, to] }]; },
    });
    expect(calls).toEqual([0]);
  });
  it('ışık aramasında servis hata verirse eldeki rotayı döner', async () => {
    const r = await planRoutes({
      from: A, to, lights: [light], avoid: true,
      fetchRoute: async (f, d, ex) => { if (ex.length) throw new Error('timeout'); return [direct]; },
    });
    expect(r.best.time).toBe(200);
  });
  it('çok ışıkta servisin 100 köşe sınırını aşmaz, kavşağı tek kare sayar', async () => {
    const far = offset(A, 90, 9000);
    const many = [];
    for (let i = 1; i <= 40; i++) many.push(offset(A, 90, i * 200), offset(A, 90, i * 200 + 10));
    let sent = [];
    await planRoutes({
      from: A, to: far, lights: many, avoid: true, maxRounds: 1,
      fetchRoute: async (f, d, ex) => { if (ex.length) sent = ex; return [{ ...direct, line: [A, far] }]; },
    });
    expect(sent.length).toBe(20);
    expect(valhallaRequest(A, far, sent).exclude_polygons.flat().length).toBeLessThanOrEqual(100);
    expect(sent[0].members.length).toBe(2);
  });
  it('süre bütçesi dolunca yeni rota istemez', async () => {
    const calls = [];
    await planRoutes({
      from: A, to, lights: [light], avoid: true, budgetMs: 0,
      fetchRoute: async (f, d, ex) => { calls.push(ex.length); return [direct]; },
    });
    expect(calls).toEqual([0]);
  });
  it('ışıklar sonradan gelince sayılar güncellenir', async () => {
    const r = await planRoutes({ from: A, to, fetchRoute });
    expect(r.fastest.lightCount).toBe(0);
    rescore(r, [light]);
    expect(r.fastest.lightCount).toBe(1);
  });
  it('pickBest: önce ışık, sonra süre', () => {
    expect(pickBest([{ lightCount: 2, time: 1 }, { lightCount: 0, time: 9 }, { lightCount: 0, time: 5 }]).time).toBe(5);
  });
});

describe('Google Maps bağlantısı', () => {
  it('ara noktaları ekler', () => {
    const url = googleMapsUrl(A, offset(A, 0, 500), lRoute(), 3);
    expect(url).toContain('travelmode=driving');
    expect(url.split('waypoints=')[1].split('%7C').length).toBe(3);
  });
});

describe('Sesli yol tarifi', () => {
  const line = lRoute();
  const route = {
    line,
    maneuvers: [
      { type: 1, text: 'Doğuya gidin.', pre: 'Doğuya gidin.', alert: null, begin: 0 },
      { type: 15, text: 'Sola dönün.', pre: 'Sola dönün.', alert: 'Sola dönün.', begin: 10 },
      { type: 4, text: 'Hedefinize vardınız.', pre: 'Hedefinize vardınız.', alert: null, begin: 15 },
    ],
  };
  const fixAt = (p, speed = 14) => ({ ...p, speed });

  it('başlangıçta ilk talimatı, sonra uyarıyı ve dönüşü söyler, sonunda varır', () => {
    const g = new Guide(route);
    const said = [];
    for (let m = 0; m <= 1000; m += 50) said.push(...g.update(fixAt(offset(A, 90, m))).say);
    const corner = line[10];
    for (let m = 50; m <= 500; m += 50) said.push(...g.update(fixAt(offset(corner, 0, m))).say);
    expect(said[0]).toBe('Doğuya gidin.');
    expect(said.some((s) => /metre sonra sola dönün\./.test(s))).toBe(true);
    expect(said).toContain('Sola dönün.');
    expect(said[said.length - 1]).toBe('Hedefinize vardınız.');
    // aynı şeyi tekrar tekrar söylemez
    expect(said.filter((s) => s === 'Sola dönün.').length).toBe(1);
  });
  it('rotadan çıkınca haber verir', () => {
    const g = new Guide(route);
    g.update(fixAt(A));
    const away = offset(offset(A, 90, 300), 180, 200);
    const r = [g.update(fixAt(away)), g.update(fixAt(away)), g.update(fixAt(away))];
    expect(r[1].offRoute).toBe(false);
    expect(r[2].offRoute).toBe(true);
  });
  it('mesafeyi konuşmaya uygun söyler', () => {
    expect(spokenDistance(380)).toBe('400 metre');
    expect(spokenDistance(1240)).toBe('1,2 kilometre');
    expect(spokenDistance(120)).toBe('100 metre');
  });
});

describe('biçimler', () => {
  it('süre ve mesafe', () => {
    expect(formatDuration(30)).toBe('1 dk');
    expect(formatDuration(3900)).toBe('1 sa 5 dk');
    expect(formatDistance(9240)).toBe('9,2 km');
    expect(formatDistance(347)).toBe('350 m');
  });
});

describe('Ziro rota komutları', () => {
  it('eve git', () => expect(parseCommand('ziro eve git')).toEqual({ action: 'route', to: 'home', avoidLights: false }));
  it('işe ışıksız git', () => expect(parseCommand('hey ziro işe ışıksız git')).toEqual({ action: 'route', to: 'work', avoidLights: true }));
  it('ışıklardan kaçarak arkadaşıma götür', () =>
    expect(parseCommand('ziro ışıklardan kaçarak arkadaşıma götür')).toEqual({ action: 'route', to: 'friend', avoidLights: true }));
  it('rotayı bitir', () => expect(parseCommand('ziro rotayı bitir')).toEqual({ action: 'routeStop' }));
  it('burada ışık var', () => expect(parseCommand('ziro burada ışık var').type).toBe('light'));
  it('eski komutlar bozulmadı', () => {
    expect(parseCommand('ziro geri al')).toEqual({ action: 'undo' });
    expect(parseCommand('ziro yetmiş beşlik kamera').limit).toBe(75);
  });
});
