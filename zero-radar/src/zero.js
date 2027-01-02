// "Ziro" sesli komutlarını anlar. Örnekler:
//   "Hey Ziro, burada 75'lik kamera var"  -> 75 limitli kamera ekle
//   "Ziro yetmiş beşlik kamera"            -> aynı
//   "Ziro kasis" / "Ziro okul bölgesi"     -> kasis / okul ekle
//   "Ziro geri al" / "Ziro sil"            -> son eklenen noktayı sil
//   "Ziro hızım kaç" / "Ziro sıradaki"     -> bilgi ver
//   "Ziro burada ışık var"                 -> trafik lambası ekle
//   "Ziro eve git" / "Ziro işe ışıksız git" -> rota (ışıklardan kaçarak)
//   "Ziro rotayı bitir"                    -> rotayı kapat

const UNITS = { bir: 1, iki: 2, üç: 3, dört: 4, beş: 5, altı: 6, yedi: 7, sekiz: 8, dokuz: 9 };
const TENS = { on: 10, yirmi: 20, otuz: 30, kırk: 40, elli: 50, altmış: 60, yetmiş: 70, seksen: 80, doksan: 90 };
const ALL = { ...UNITS, ...TENS, yüz: 100 };
const WORD_KEYS = Object.keys(ALL).sort((a, b) => b.length - a.length);

export function normalize(text) {
  return text
    .toLocaleLowerCase('tr-TR')
    .replace(/[’`´]/g, "'")
    .replace(/[.,!?;:]/g, ' ')
    .replace(/\s+/g, ' ')
    .trim();
}

/** Bir kelimenin sayı kelimeleriyle başlayan kısmını çözer: "yetmişbeşlik" -> 75. */
function wordNumber(word) {
  let rest = word;
  let total = 0;
  let found = false;
  let lastScale = Infinity;
  while (rest.length) {
    const key = WORD_KEYS.find((k) => rest.startsWith(k));
    if (!key) break;
    const v = ALL[key];
    if (v === 100) {
      total = (total || 1) * 100;
      lastScale = 100;
    } else {
      if (v >= lastScale) break; // "on on" gibi saçma diziler
      total += v;
      lastScale = v < 10 ? 1 : v;
    }
    found = true;
    rest = rest.slice(key.length);
  }
  // Sayıdan sonra sadece "-lik" eki kalabilir: "ondan" ya da "birazdan" sayı değildir.
  if (!found || !/^(l[ıiuü]k)?$/.test(rest)) return null;
  return total;
}

/** Metindeki ilk hız limiti benzeri sayıyı bulur (10–150 arası). */
export function findNumber(text) {
  const digits = text.match(/\b(\d{2,3})\b|(\d{2,3})(?=')/);
  if (digits) {
    const n = Number(digits[1] || digits[2]);
    if (n >= 10 && n <= 150) return n;
  }
  const words = text.split(' ');
  for (let i = 0; i < words.length; i++) {
    // Kelime bazında bitişik ya da ayrı yazılmış sayıları birleştir: "yetmiş beşlik"
    let n = wordNumber(words[i].replace(/'.*$/, ''));
    if (n == null) continue;
    if (n % 10 === 0 && n < 100 && i + 1 < words.length) {
      const u = wordNumber(words[i + 1].replace(/'.*$/, ''));
      if (u != null && u < 10) n += u;
    } else if (n === 100 && i + 1 < words.length) {
      const u = wordNumber(words[i + 1].replace(/'.*$/, ''));
      if (u != null && u < 100) n += u;
    }
    if (n >= 10 && n <= 150) return n;
  }
  return null;
}

const TYPE_WORDS = [
  ['camera', /\b(kamera|radar|eds|hız kontrol)/],
  ['school', /\bokul/],
  ['bump', /\b(kasis|tümsek|hız kesici)/],
  ['police', /\b(polis|çevirme|kontrol noktası)/],
  ['light', /(^|\s)(ışık|lamba|sinyalizasyon)/],
  ['danger', /\b(tehlike|kaza|çukur|viraj|dikkat)/],
  ['home', /\b(evim|ev)\b/],
  ['work', /\b(işyeri|iş yeri|işim|ofis)/],
  ['friend', /\barkadaş/],
];

export function parseCommand(raw) {
  const text = normalize(raw).replace(/^(hey |hay |hi )?(ziro|zero|siro|sıfır)\b/, '').trim();
  if (!text) return { action: 'help' };
  if (/\b(rota|navigasyon|yol tarif)\S* ?(bitir|iptal|kapat|durdur|sonlandır)/.test(text)) return { action: 'routeStop' };
  const route = parseRoute(text);
  if (route) return route;
  if (/\b(geri al|iptal|sil|yanlış|vazgeç)/.test(text)) return { action: 'undo' };
  if (/\b(hızım|hız kaç|kaç gidiyorum)/.test(text)) return { action: 'speed' };
  if (/\b(sıradaki|sonraki|ileride ne var|ne var)/.test(text)) return { action: 'next' };
  if (/\b(yardım|ne yapabilirsin|neler)/.test(text)) return { action: 'help' };

  let type = null;
  for (const [t, re] of TYPE_WORDS) {
    if (re.test(text)) {
      type = t;
      break;
    }
  }
  const limit = findNumber(text);
  if (!type && limit) type = 'camera';
  if (!type) return { action: 'unknown', text };
  const bothWays = /\b(iki yön|her iki|çift yön|iki taraf)/.test(text);
  return { action: 'add', type, limit: ['camera', 'school'].includes(type) ? limit : null, bothWays };
}

const ROUTE_DEST = [
  ['home', /\b(eve|evime|ev)\b/],
  ['work', /\b(işe|işyerine|iş yerine|ofise|işime)\b/],
  ['friend', /\barkadaş/],
];

/** "eve git", "işe ışıksız götür", "arkadaşıma rota" gibi komutlar. */
function parseRoute(text) {
  if (!/\b(git|gidelim|gideceğim|götür|rota|yol tarifi)/.test(text)) return null;
  const dest = ROUTE_DEST.find(([, re]) => re.test(text));
  const avoidLights = /ışık(lar)?(dan|sız)|lamba(lar)?(dan|sız)/.test(text);
  return { action: 'route', to: dest ? dest[0] : null, avoidLights };
}

export const HELP_TEXT =
  "Bana şöyle diyebilirsin: yetmiş beşlik kamera, kasis, ışık, geri al, hızım kaç, sıradaki ne, ya da eve ışıksız git.";

/** "Kamera hâlâ orada mı?" sorusunun cevabı: true (evet), false (hayır) ya da null (anlaşılmadı). */
export function parseYesNo(raw) {
  const t = normalize(raw);
  if (/\b(hayır|hayir|yok|kaldırılmış|kalkmış|gitmiş|değil)/.test(t)) return false;
  if (/\b(evet|var|duruyor|orada|hala|hâlâ|aynen|tamam)/.test(t)) return true;
  return null;
}

/**
 * Konuşma sürerken: bu metin çalıştırılacak kadar tam mı?
 * Tamsa kaç ms daha beklenip işleneceğini, değilse null döner. Devamı gelebilecek sözlerde
 * ("yetmiş" → "yetmiş beşlik", "ev" → "eve git") daha uzun bekler.
 */
export function settleDelay(raw) {
  const text = normalize(raw);
  const cmd = parseCommand(raw);
  if (cmd.action === 'unknown') return null;
  if (cmd.action === 'help') return /yardım|yapabilirsin|neler/.test(text) ? 400 : null; // sadece "Ziro" dendi
  if (cmd.action === 'undo') return 700;
  if (cmd.action === 'route') return cmd.to ? 500 : 1000;
  if (cmd.action !== 'add') return 400;
  if (['home', 'work', 'friend'].includes(cmd.type)) return 1000;
  if (cmd.type === 'camera' || cmd.type === 'school') {
    const words = text.split(' ');
    if (!cmd.limit || findNumber(words[words.length - 1])) return 900;
  }
  return 450;
}

/** settleDelay'in evet/hayır sorusu için olanı: "orada değil" gibi devamı ters anlam verenlerde bekler. */
export function settleYesNo(raw) {
  if (parseYesNo(raw) === null) return null;
  return /(^|\s)(evet|hayır)$/.test(normalize(raw)) ? 250 : 800;
}
