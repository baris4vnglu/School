import { describe, it, expect } from 'vitest';
import { parseCommand, findNumber, parseYesNo } from '../src/zero.js';

describe('Zero komutları', () => {
  it.each([
    ["Hey Zero burada 75'lik kamera var", 75],
    ['zero yetmiş beşlik kamera', 75],
    ['Zero yetmişbeşlik kamera', 75],
    ['Zero 65 kamera', 65],
    ['zero altmış beş', 65],
    ['zero elli', 50],
    ['zero yüz yirmilik radar', 120],
    ['zero doksanlık kamera', 90],
  ])('"%s" -> %i limitli kamera', (cmd, limit) => {
    expect(parseCommand(cmd)).toMatchObject({ action: 'add', type: 'camera', limit });
  });

  it('Ziro adıyla çağrılır', () => {
    expect(parseCommand("Hey Ziro, 75'lik kamera")).toMatchObject({ action: 'add', type: 'camera', limit: 75 });
    expect(parseCommand('ziro kasis')).toMatchObject({ type: 'bump' });
    expect(parseCommand('Ziro geri al').action).toBe('undo');
    expect(parseCommand('Ziro').action).toBe('help');
  });

  it('limitsiz kamera', () => {
    expect(parseCommand('Zero kamera var')).toMatchObject({ action: 'add', type: 'camera', limit: null });
  });

  it('diğer türler', () => {
    expect(parseCommand('zero kasis')).toMatchObject({ type: 'bump' });
    expect(parseCommand('Zero okul bölgesi otuz')).toMatchObject({ type: 'school', limit: 30 });
    expect(parseCommand('zero burada tehlikeli viraj')).toMatchObject({ type: 'danger' });
    expect(parseCommand('zero polis çevirmesi')).toMatchObject({ type: 'police' });
    expect(parseCommand('zero burası evim')).toMatchObject({ type: 'home' });
  });

  it('iki yönlü kamera', () => {
    expect(parseCommand('zero 65 kamera iki yönlü')).toMatchObject({ bothWays: true });
  });

  it('geri al ve bilgi', () => {
    expect(parseCommand('Zero geri al').action).toBe('undo');
    expect(parseCommand('zero sil onu').action).toBe('undo');
    expect(parseCommand('zero hızım kaç').action).toBe('speed');
    expect(parseCommand('zero sıradaki ne').action).toBe('next');
    expect(parseCommand('zero').action).toBe('help');
    expect(parseCommand('zero hava nasıl').action).toBe('unknown');
  });

  it('saçma sayıları almaz', () => {
    expect(findNumber('bir şey')).toBe(null);
    expect(findNumber('5 tane')).toBe(null);
    expect(findNumber('ondan sonra birazdan')).toBe(null);
  });
});

describe('evet / hayır', () => {
  it.each([
    ['Evet', true], ['evet hâlâ orada', true], ['var', true], ['duruyor', true],
    ['Hayır', false], ['yok', false], ['kaldırılmış', false], ['artık yok', false],
    ['bilmiyorum', null],
  ])('"%s" -> %s', (t, v) => expect(parseYesNo(t)).toBe(v));
});
