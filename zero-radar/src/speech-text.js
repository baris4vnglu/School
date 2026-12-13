// Türkçe uyarı metinleri. "65'lik", "40'lık", "30'luk", "100'lük" gibi ekleri doğru üretir.
const LAST_WORD_SUFFIX = {
  1: 'lik', 2: 'lik', 3: 'lük', 4: 'lük', 5: 'lik', 6: 'lık', 7: 'lik', 8: 'lik', 9: 'luk',
};
const TENS_SUFFIX = {
  1: 'luk', 2: 'lik', 3: 'luk', 4: 'lık', 5: 'lik', 6: 'lık', 7: 'lik', 8: 'lik', 9: 'lık',
};

export function withLik(n) {
  n = Math.round(n);
  const units = n % 10;
  const tens = Math.floor(n / 10) % 10;
  let suf;
  if (units) suf = LAST_WORD_SUFFIX[units];
  else if (tens) suf = TENS_SUFFIX[tens];
  else if (n % 1000 === 0 && n > 0) suf = 'lik'; // bin
  else suf = 'lük'; // yüz
  return `${n}'${suf}`;
}

export function roundDistance(m) {
  if (m < 100) return null;
  return Math.round(m / 50) * 50;
}

function prefix(m) {
  const r = roundDistance(m);
  return r ? `${r} metre ileride` : 'Hemen ileride';
}

/** Yaklaşma uyarısının metni. */
export function approachText(point, meters, speedKmh, over) {
  const pre = prefix(meters);
  let main;
  switch (point.type) {
    case 'camera':
      main = point.limit ? `${pre} ${withLik(point.limit)} kamera var.` : `${pre} hız kamerası var.`;
      break;
    case 'school':
      main = `${pre} okul bölgesi${point.limit ? `, limit ${point.limit}` : ''}. Dikkatli olun.`;
      break;
    case 'bump':
      main = `${pre} kasis var.`;
      break;
    case 'police':
      main = `${pre} çevirme noktası olabilir.`;
      break;
    case 'danger':
      main = `${pre} ${point.name ? point.name : 'tehlikeli bir yer'} var. Dikkat.`;
      break;
    default:
      main = `${pre} ${point.name || 'işaretli bir yer'} var.`;
  }
  if (over && speedKmh != null) main += ` Hızınız ${Math.round(speedKmh)}, lütfen yavaşlayın.`;
  return main;
}

export function overspeedText(point, speedKmh) {
  return `Yavaşlayın! Hızınız ${Math.round(speedKmh)}, limit ${point.limit}.`;
}
