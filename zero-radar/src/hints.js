// "Burada kamera olabilir" ipuçları: haberlerde adı geçen yerler.
// DİKKAT: Haberlerde koordinat yok; buradaki konumlar sadece YAKLAŞIK BÖLGE (birkaç km).
// Uyarı vermezler. Kullanıcı bölgeye gidince kamerayı görür ve Ziro ile tam yerini işaretler.
// Kaynaklar ve tarihler her kayıtta. Yeni bilgi çıktıkça güncellenmeli.

export const HINTS_UPDATED = '2026-12-11';

const HK_2021 = 'https://haberkibris.com/6-hiz-tespit-kamerasi-pazartesi-devreye-aliniyor-1936-2021-08-15.html';
const HK_2026_SOKUM = 'https://haberkibris.com/yapay-zeka-destekli-hiz-tespit-kameralari-bir-bir-sokuluyor-1650-2026-06-09.html';
const T_TIPI_2021 = 'http://www.ermeydanitv.com/lefkosa-haydar-aliyev-caddesi-ve-girne-cevre-yoluna-t-tipi-hiz-tespit-kameralari-monte-edildi/';
const DEMIRHAN = 'https://www.kibristurk.com/demirhan-kavsaginda-iki-adet-sabit-goruntulu-hiz-tespit-kamerasi-devreye-girecek';
const GONYELI = 'https://giynikgazetesi.com/gonyeli-alaykoy-yoluna-yapay-zeka-destekli-hiz-tespit-kamerasi/';

// status: 'yeni' (yeni sistemde geçiyor), 'sokuldu' (bakım için söküldü haberi var), 'eski' (2021 haberi, bugün belirsiz)
export const HINTS = [
  { id: 'h-ciklos', title: 'Girne–Lefkoşa yolu, Ciklos mevkii', limit: 50, status: 'eski', date: '2021-08', source: HK_2021, area: [35.315, 33.335], zoom: 14 },
  { id: 'h-dikmen', title: 'Dikmen–Boğazköy yolu, 1. km', limit: null, status: 'eski', date: '2021-08', source: HK_2021, area: [35.283, 33.335], zoom: 14 },
  { id: 'h-lapta', title: 'Girne–Lapta yolu, 15. km', limit: 65, status: 'eski', date: '2021-08', source: HK_2021, area: [35.345, 33.185], zoom: 13 },
  { id: 'h-beylerbeyi', title: 'Girne–Beylerbeyi yolu, 2. km', limit: null, status: 'eski', date: '2021-08', source: HK_2021, area: [35.322, 33.343], zoom: 14 },
  { id: 'h-gazikoy', title: 'Gaziköy batı girişi', limit: null, status: 'eski', date: '2021-08', source: HK_2021, area: null, zoom: null, note: 'Bölge haritada işaretlenemedi; haberde sadece "Gaziköy\'ün batı girişi" yazıyor.' },
  { id: 'h-haydaraliyev', title: 'Lefkoşa, Haydar Aliyev Caddesi', limit: null, status: 'eski', date: '2021-04', source: T_TIPI_2021, area: [35.205, 33.345], zoom: 13 },
  { id: 'h-girnecevre', title: 'Girne Çevre Yolu', limit: 75, status: 'eski', date: '2021-04', source: T_TIPI_2021, area: [35.330, 33.300], zoom: 13 },
  { id: 'h-demirhan', title: 'Lefkoşa–Gazimağusa yolu, Demirhan kavşağı', limit: 50, status: 'sokuldu', date: '2026-06', source: HK_2026_SOKUM, area: [35.215, 33.470], zoom: 14, extra: DEMIRHAN },
  { id: 'h-lefkosacevre', title: 'Lefkoşa Çevre Yolu', limit: 50, status: 'sokuldu', date: '2026-06', source: HK_2026_SOKUM, area: [35.200, 33.335], zoom: 13 },
  { id: 'h-balikesir', title: 'Balıkesir–Meriç istikameti', limit: 65, status: 'sokuldu', date: '2026-06', source: HK_2026_SOKUM, area: [35.190, 33.460], zoom: 13 },
  { id: 'h-guzelyurt', title: 'Güzelyurt', limit: null, status: 'sokuldu', date: '2026-06', source: HK_2026_SOKUM, area: [35.200, 32.990], zoom: 13 },
  { id: 'h-turkeli', title: 'Lefkoşa–Türkeli yolu', limit: null, status: 'sokuldu', date: '2026-06', source: HK_2026_SOKUM, area: null, zoom: null, note: 'Yolun tam yeri haritada işaretlenemedi.' },
  { id: 'h-alaykoy', title: 'Alayköy Çemberi', limit: null, status: 'sokuldu', date: '2026-06', source: HK_2026_SOKUM, area: [35.190, 33.260], zoom: 14 },
  { id: 'h-gonyeli', title: 'Gönyeli–Alayköy yolu', limit: null, status: 'yeni', date: '2025', source: GONYELI, area: [35.200, 33.285], zoom: 14 },
];

export const HINT_STATUS = {
  yeni: { label: 'Yeni sistem', cls: 'st-new' },
  sokuldu: { label: 'Söküldü (bakım) – geri takılmış olabilir', cls: 'st-removed' },
  eski: { label: 'Eski haber (2021) – güncel değil olabilir', cls: 'st-old' },
};
