import L from 'leaflet';
import 'leaflet/dist/leaflet.css';
import '@fontsource/overpass/600.css';
import '@fontsource/overpass/800.css';
import './styles.css';
import { TYPES, typeOf } from './types.js';
import { AlertEngine } from './alerts.js';
import { distance, offset, dirName, dirTo } from './geo.js';
import { withLik, approachText } from './speech-text.js';
import { parseCommand, parseYesNo, settleDelay, settleYesNo, HELP_TEXT } from './zero.js';
import * as store from './store.js';
import { HINTS, HINT_STATUS, HINTS_UPDATED } from './hints.js';
import * as P from './platform.js';
import * as R from './route.js';
import { Guide } from './guide.js';
import * as T from './traffic.js';
import { startDaily } from './daily-ui.js';
import { loadTasks } from './daily.js';

const APP_VERSION = '0.4';
const APK_URL = 'https://github.com/baris4vnglu/School/releases/download/ziro-radar-latest/ziro-radar.apk';
const KKTC = [35.24, 33.55];

const $ = (id) => document.getElementById(id);
const state = {
  points: store.loadPoints(),
  settings: store.loadSettings(),
  driving: false,
  lastFix: null,
  lastAddedId: null,
  lastNext: null,
  sim: null,
  editing: null, // { id|null, lat, lng }
};
const engine = new AlertEngine(state.settings);

// ---------------- Harita ----------------
const map = L.map('map', { zoomControl: false, attributionControl: true }).setView(KKTC, 9);
L.tileLayer('https://tile.openstreetmap.org/{z}/{x}/{y}.png', {
  maxZoom: 19,
  keepBuffer: 6,
  updateWhenZooming: false,
  attribution: '© OpenStreetMap',
}).addTo(map);
const pointLayer = L.layerGroup().addTo(map);
let meMarker = null;
let accuracyCircle = null;

function pointIcon(p) {
  const t = typeOf(p);
  const badge = p.limit ? `<b>${p.limit}</b>` : `<span>${t.icon}</span>`;
  const arrow = Number.isFinite(p.dir)
    ? `<i class="dir" style="transform: rotate(${p.dir}deg)"></i>`
    : '';
  return L.divIcon({
    className: 'pt',
    html: `<div class="pt-in ${p.type}" style="--c:${t.color}">${arrow}${badge}</div>`,
    iconSize: [36, 36],
    iconAnchor: [18, 18],
  });
}

// Sadece değişen işaretler yeniden çizilir; nokta sayısı artınca harita takılmasın.
const markers = new Map(); // nokta id -> { marker, key }
function renderPoints() {
  const ids = new Set(state.points.map((p) => p.id));
  for (const [id, m] of markers) {
    if (ids.has(id)) continue;
    m.marker.remove();
    markers.delete(id);
  }
  for (const p of state.points) {
    const key = [p.type, p.limit, p.dir, p.lat, p.lng].join('|');
    const old = markers.get(p.id);
    if (old?.key === key) continue;
    old?.marker.remove();
    const marker = L.marker([p.lat, p.lng], { icon: pointIcon(p), title: typeOf(p).label })
      .on('click', () => {
        const q = state.points.find((x) => x.id === p.id);
        if (q) showPlace({ lat: q.lat, lng: q.lng, name: q.name || typeOf(q).label, pointId: q.id });
      })
      .addTo(pointLayer);
    markers.set(p.id, { marker, key });
  }
  if (!$('menu').hidden) renderList();
}

/** Ok 359°'den 1°'ye geçerken ters yöne tam tur atmasın. */
let shownTurn = 0;
function turnTo(deg) {
  shownTurn += ((((deg - shownTurn) % 360) + 540) % 360) - 180;
  return shownTurn;
}

function updateMe(fix, heading) {
  const ll = [fix.lat, fix.lng];
  const turn = turnTo(heading || 0);
  const html = `<div class="me ${heading != null ? 'moving' : ''}" style="transform: rotate(${turn}deg)"></div>`;
  if (!meMarker) {
    meMarker = L.marker(ll, {
      icon: L.divIcon({ className: 'me-wrap', html, iconSize: [30, 30], iconAnchor: [15, 15] }),
      interactive: false,
      zIndexOffset: 1000,
    }).addTo(map);
    accuracyCircle = L.circle(ll, { radius: fix.accuracy || 20, interactive: false, className: 'acc' }).addTo(map);
  } else {
    meMarker.setLatLng(ll);
    meMarker.getElement()?.querySelector('.me')?.setAttribute('style', `transform: rotate(${turn}deg)`);
    meMarker.getElement()?.querySelector('.me')?.classList.toggle('moving', heading != null);
    accuracyCircle.setLatLng(ll).setRadius(fix.accuracy || 20);
  }
}


// ---------------- Konum ve uyarılar ----------------
// speak=false: uygulamada yerel servis zaten konuşuyor, burada sadece ekran güncellenir.
function handleFix(fix, { speak = true } = {}) {
  state.lastFix = fix;
  const r = engine.update(fix, state.points);
  updateMe(fix, r.heading);
  if (state.driving) {
    followMap(fix, r.heading);
    updateHud(r);
    if (nav.guide) guideStep(fix);
    for (const a of r.alerts) {
      if (a.kind === 'passed') {
        askStillThere(a.point);
        continue;
      }
      if (a.kind === 'beep') {
        if (speak) {
          P.beeps(3);
          if (a.text) setTimeout(() => P.say(a.text), 750);
        }
        flashBanner(a.text || `${typeOf(a.point).icon} ${Math.round(a.distance / 50) * 50} m`, a.over ? 'bad' : 'warn');
        continue;
      }
      if (!speak) continue;
      if (a.kind === 'chime') P.chime();
      else P.say(a.text);
      flashBanner(a.text, a.kind === 'overspeed' ? 'bad' : 'warn');
    }
  }
}

// ---------------- "Kamera hâlâ orada mı?" ----------------
const ASK_TYPES = ['camera', 'police'];
const ASK_EVERY_MS = 7 * 24 * 3600 * 1000; // aynı kamerayı haftada en fazla bir kez sor
let asking = false;

async function askStillThere(point) {
  const p = state.points.find((x) => x.id === point.id);
  if (!p || p.id === 'demo' && !state.sim) return;
  if (!state.settings.askConfirm || !ASK_TYPES.includes(p.type)) return;
  if (asking || listening || document.visibilityState !== 'visible' || !P.canListen()) return;
  if (p.confirmedAt && Date.now() - p.confirmedAt < ASK_EVERY_MS) return;
  asking = true;
  try {
    await new Promise((r) => setTimeout(r, 400));
    const what = p.type === 'police' ? 'Çevirme' : 'Kamera';
    await P.say(`${what} hâlâ orada mı? Evet ya da hayır de.`);
    document.body.classList.add('listening');
    const alts = await P.listenOnce({ settle: settleYesNo }).catch(() => []);
    document.body.classList.remove('listening');
    const ans = alts.map(parseYesNo).find((v) => v !== null);
    if (ans === true) {
      updatePoint(p.id, { confirmedAt: Date.now(), misses: 0 });
      P.say('Teşekkürler, not aldım.');
    } else if (ans === false) {
      const misses = (p.misses || 0) + 1;
      if (misses >= 2 || p.id === 'demo') {
        removePoint(p.id);
        P.say('Tamam, haritadan kaldırdım.');
      } else {
        updatePoint(p.id, { misses, confirmedAt: Date.now() });
        P.say('Not aldım. Bir dahaki geçişte de yoksa kaldıracağım.');
      }
    }
  } finally {
    asking = false;
    document.body.classList.remove('listening');
  }
}

function updatePoint(id, data) {
  state.points = state.points.map((x) => (x.id === id ? { ...x, ...data } : x));
  persist();
}

function updateHud(r) {
  $('hudSpeed').textContent = r.speedKmh != null ? Math.round(r.speedKmh) : '–';
  const over = r.next?.point.limit && r.speedKmh > r.next.point.limit + state.settings.tolerance;
  $('hud').classList.toggle('over', !!over);
  state.lastNext = r.next;
  if (r.next && r.next.distance < 1500) {
    const t = typeOf(r.next.point);
    $('hudSign').textContent = r.next.point.limit || t.icon;
    $('hudSign').classList.toggle('limit', !!r.next.point.limit);
    $('hudNext').textContent = `${Math.round(r.next.distance / 10) * 10} m`;
    $('hudLabel').textContent = over ? 'Yavaşla' : t.label;
    $('hudBar').style.transform = `scaleX(${1 - r.next.distance / 1500})`;
  } else {
    $('hudNext').textContent = 'Yol açık';
    $('hudLabel').textContent = 'Yakında uyarı yok';
    $('hudBar').style.transform = 'scaleX(0)';
  }
  $('hudSign').hidden = !(r.next && r.next.distance < 1500);
}

async function startDrive() {
  P.unlockAudio();
  state.driving = true;
  engine.reset();
  follow.zoomIn = true;
  document.body.classList.add('driving');
  $('btnDrive').textContent = 'Sürüşü bitir';
  $('hud').hidden = false;
  P.keepScreenOn(true);
  if (!P.isNative || state.sim) P.say('Ziro hazır. İyi yolculuklar.'); // uygulamada servis kendisi söyler
  if (!P.isNative && !localStorage.getItem('zr.webNoteSeen')) {
    localStorage.setItem('zr.webNoteSeen', '1');
    toast('Web sürümünde bu sayfa açık kalmalı. Arka planda çalışması için Android uygulamasını indir (Menü → Hakkında).', 7000);
  }
  if (!state.sim) {
    try {
      await P.startLocation(
        (f) => handleFix(f, { speak: !P.isNative }),
        (e) => {
          // GPS bir an kaybolursa (tünel, kapalı alan) sürüş devam eder; uyarıyı sık gösterme
          if (e?.code === 2 || e?.code === 3) {
            if (Date.now() - (state.gpsWarnAt || 0) > 60_000) toast(locErr(e), 3000);
            state.gpsWarnAt = Date.now();
            return;
          }
          toast(locErr(e), 6000);
          if (P.isNative) stopDrive();
        },
        nativeHandlers,
      );
    } catch (e) {
      toast(locErr(e), 6000);
    }
  }
}

// Uygulamada yerel servisten gelen olaylar
const nativeHandlers = {
  onAlert: (a) => flashBanner(a.text || '📷 Kamera yakında', a.kind === 'overspeed' || (a.kind === 'beep' && a.text) ? 'bad' : 'warn'),
  onRouteClosed: () => {
    if (nav.guide) stopGuidance({ quiet: true });
  },
  onState: (running) => {
    if (!running && state.driving && !state.sim) stopDrive({ fromService: true });
    if (running && !state.driving) enterDrivingUi();
  },
};

function enterDrivingUi() {
  state.driving = true;
  engine.reset();
  follow.zoomIn = true;
  document.body.classList.add('driving');
  $('btnDrive').textContent = 'Sürüşü bitir';
  $('hud').hidden = false;
  P.keepScreenOn(true);
}

async function stopDrive({ fromService = false } = {}) {
  state.driving = false;
  if (nav.guide) stopGuidance({ quiet: true });
  stopSim();
  if (!fromService) await P.stopLocation();
  await P.keepScreenOn(false);
  document.body.classList.remove('driving');
  $('btnDrive').textContent = 'Sürüşü başlat';
  $('hud').hidden = true;
}

function locErr(e) {
  if (e?.code === 1 || e?.code === 'NOT_AUTHORIZED') return 'Konum izni gerekli. Tarayıcı/telefon ayarlarından izin ver.';
  if (e?.code === 2 || e?.code === 3) return 'GPS sinyali bekleniyor…';
  return 'Konum alınamadı: ' + (e?.message || 'bilinmeyen hata');
}

$('btnDrive').onclick = () => (state.driving ? stopDrive() : startDrive());

$('btnLocate').onclick = async () => {
  follow.on = true;
  $('btnRecenter').hidden = true;
  if (state.lastFix) return map.setView([state.lastFix.lat, state.lastFix.lng], 16);
  try {
    const p = await P.getCurrentLocation();
    handleFix({ ...p, speed: null, heading: null, accuracy: 30, time: Date.now() });
    map.setView([p.lat, p.lng], 16);
  } catch (e) {
    toast(locErr(e));
  }
};

// ---------------- Deneme sürüşü ----------------
function startSim() {
  const center = map.getCenter();
  const ref = state.lastFix || { lat: center.lat, lng: center.lng };
  let target = state.points
    .filter((p) => typeOf(p).alert)
    .sort((a, b) => distance(ref, a) - distance(ref, b))[0];
  let temp = null;
  if (!target) {
    temp = { id: 'demo', type: 'camera', limit: 65, lat: center.lat, lng: center.lng, dir: null, name: '' };
    target = temp;
    toast('Kayıtlı kamera yok; haritanın ortasına geçici bir 65\'lik kamera koydum.');
  }
  const brg = Number.isFinite(target.dir) ? target.dir : 90;
  const start = offset(target, (brg + 180) % 360, 1200);
  const kmh = 82;
  let s = 0;
  state.sim = { temp };
  if (temp) state.points.push(temp);
  closeMenu();
  if (!state.driving) startDrive();
  state.sim.timer = setInterval(() => {
    const p = offset(start, brg, (kmh / 3.6) * s);
    handleFix({ ...p, speed: kmh / 3.6, heading: brg, accuracy: 5, time: Date.now() });
    s++;
    if (s > 1500 / (kmh / 3.6)) {
      stopSim();
      P.say('Deneme sürüşü bitti.', { interrupt: false });
    }
  }, 1000);
}

function stopSim() {
  if (!state.sim) return;
  clearInterval(state.sim.timer);
  if (state.sim.temp) state.points = state.points.filter((p) => p !== state.sim.temp);
  state.sim = null;
  renderPoints();
}

$('btnSimulate').onclick = () => {
  if (state.driving && !state.sim) return toast('Önce gerçek sürüşü bitir.');
  startSim();
  renderPoints();
};

// ---------------- Nokta ekle / düzenle ----------------
const LIMITS = [30, 40, 50, 60, 65, 70, 75, 80, 90, 100];
let sheetType = 'camera';
let sheetLimit = null;

function buildChips() {
  $('typeChips').innerHTML = Object.entries(TYPES)
    .map(([k, t]) => `<button data-type="${k}">${t.icon} ${t.label}</button>`)
    .join('');
  $('limitChips').innerHTML = LIMITS.map((n) => `<button data-limit="${n}">${n}</button>`).join('');
  $('typeChips').onclick = (e) => {
    const b = e.target.closest('button');
    if (b) selectType(b.dataset.type);
  };
  $('limitChips').onclick = (e) => {
    const b = e.target.closest('button');
    if (!b) return;
    sheetLimit = Number(b.dataset.limit);
    $('limitInput').value = '';
    markChips();
  };
  $('limitInput').oninput = () => {
    sheetLimit = Number($('limitInput').value) || null;
    markChips();
  };
}

function selectType(t) {
  sheetType = t;
  const hasLimit = t === 'camera' || t === 'school';
  $('limitRow').hidden = !hasLimit;
  $('dirRow').hidden = !TYPES[t].alert;
  markChips();
}

function markChips() {
  for (const b of $('typeChips').children) b.classList.toggle('on', b.dataset.type === sheetType);
  for (const b of $('limitChips').children) b.classList.toggle('on', Number(b.dataset.limit) === sheetLimit);
}

function fillDirSelect(current) {
  const opts = [['', 'Her iki yön (tüm yönler)']];
  const h = engine.heading;
  if (h != null) opts.push([String(Math.round(h)), `Şu an gittiğim yön (${dirTo(h).toLocaleLowerCase('tr-TR')})`]);
  for (let d = 0; d < 360; d += 45) opts.push([String(d), `${dirTo(d)} giderken`]);
  if (Number.isFinite(current) && !opts.some(([v]) => Number(v) === Math.round(current) && v !== '')) {
    opts.push([String(Math.round(current)), `Kayıtlı yön (${dirTo(current).toLocaleLowerCase('tr-TR')})`]);
  }
  $('dirSelect').innerHTML = opts.map(([v, l]) => `<option value="${v}">${l}</option>`).join('');
  $('dirSelect').value = Number.isFinite(current) ? String(Math.round(current)) : '';
}

function openSheet(p, latlng) {
  const c = latlng || map.getCenter();
  state.editing = p ? { id: p.id, lat: p.lat, lng: p.lng } : { id: null, lat: c.lat, lng: c.lng };
  $('sheetTitle').textContent = p ? 'Noktayı düzenle' : 'Nokta ekle';
  $('sheetDelete').hidden = !p;
  sheetLimit = p ? p.limit : null;
  $('limitInput').value = sheetLimit && !LIMITS.includes(sheetLimit) ? sheetLimit : '';
  $('nameInput').value = p?.name || '';
  selectType(p ? p.type : 'camera');
  fillDirSelect(p ? p.dir : null);
  $('sheet').hidden = false;
}

function closeSheet() {
  $('sheet').hidden = true;
  state.editing = null;
}

// ＋ : bulunduğun yere nokta ekle (konum yoksa haritanın ortasına)
$('btnAdd').onclick = async () => {
  let at = state.lastFix && Date.now() - state.lastFix.time < 60_000 ? state.lastFix : null;
  if (!at) {
    try {
      const p = await P.getCurrentLocation();
      handleFix({ ...p, speed: null, heading: null, accuracy: 30, time: Date.now() }, { speak: false });
      at = p;
    } catch {
      at = map.getCenter();
      toast('Konum alınamadı; haritanın ortasına ekliyorum.');
    }
  }
  openSheet(null, { lat: at.lat, lng: at.lng });
};
$('sheetCancel').onclick = closeSheet;
$('sheet').onclick = (e) => {
  if (e.target === $('sheet')) closeSheet();
};
$('sheetSave').onclick = () => {
  const ed = state.editing;
  const dirVal = $('dirSelect').value;
  const hasLimit = sheetType === 'camera' || sheetType === 'school';
  const data = {
    type: sheetType,
    limit: hasLimit && sheetLimit >= 10 && sheetLimit <= 150 ? sheetLimit : null,
    dir: TYPES[sheetType].alert && dirVal !== '' ? Number(dirVal) : null,
    name: $('nameInput').value.trim().slice(0, 80),
  };
  if (ed.id) {
    state.points = state.points.map((p) => (p.id === ed.id ? { ...p, ...data, userEdited: !!p.packId || p.userEdited } : p));
  } else {
    const p = { id: store.uid(), lat: ed.lat, lng: ed.lng, createdAt: Date.now(), ...data };
    state.points.push(p);
    state.lastAddedId = p.id;
  }
  persist();
  closeSheet();
  if (place && !place.pointId) hidePlace();
  else if (place?.pointId === ed.id) {
    const p = state.points.find((x) => x.id === ed.id);
    if (p) showPlace({ lat: p.lat, lng: p.lng, name: p.name || typeOf(p).label, pointId: p.id });
  }
  toast('Kaydedildi');
};
$('sheetDelete').onclick = () => {
  const id = state.editing?.id;
  if (!id || !confirm('Bu nokta silinsin mi?')) return;
  removePoint(id);
  closeSheet();
  if (place?.pointId === id) hidePlace();
};

/** Noktayı siler. Paketten geldiyse bir daha eklenmemesi için not edilir. */
function removePoint(id) {
  const p = state.points.find((x) => x.id === id);
  if (p?.packId) {
    const d = packDismissed();
    d.add(p.packId);
    localStorage.setItem('zr.pack.dismissed', JSON.stringify([...d]));
  }
  state.points = state.points.filter((x) => x.id !== id);
  persist();
}

function syncNative() {
  return P.syncNative(state.points.filter((p) => p.id !== 'demo'), state.settings, loadTasks());
}

function persist() {
  const real = state.points.filter((p) => p.id !== 'demo');
  store.savePoints(real);
  syncNative();
  renderPoints();
}

// ---------------- Ziro (sesli komut) ----------------
let listening = false;
$('btnZero').onclick = async () => {
  if (listening) return;
  if (!P.canListen()) {
    return toast('Bu tarayıcı sesli komutu desteklemiyor. Android\'de Chrome ya da Ziro Radar uygulamasını kullan.', 6000);
  }
  listening = true;
  document.body.classList.add('listening');
  P.unlockAudio();
  try {
    const alts = await P.listenOnce({ settle: settleDelay, onPartial: (t) => toast(`“${t}”`, 4000) });
    const cmd = alts.map(parseCommand).find((c) => c.action !== 'unknown') || (alts.length ? parseCommand(alts[0]) : null);
    if (!cmd) {
      P.say('Seni duyamadım.');
      return;
    }
    runCommand(cmd, alts[0]);
  } catch (e) {
    toast(e.message || 'Dinleme hatası');
  } finally {
    listening = false;
    document.body.classList.remove('listening');
  }
};

function runCommand(cmd, heard) {
  switch (cmd.action) {
    case 'add': {
      const fresh = state.lastFix && Date.now() - state.lastFix.time < 30_000;
      const at = fresh ? state.lastFix : map.getCenter();
      const dir = TYPES[cmd.type].alert && !cmd.bothWays && engine.heading != null ? Math.round(engine.heading) : null;
      const p = {
        id: store.uid(),
        type: cmd.type,
        lat: at.lat,
        lng: at.lng,
        limit: cmd.limit,
        dir,
        name: '',
        createdAt: Date.now(),
      };
      state.points.push(p);
      state.lastAddedId = p.id;
      persist();
      const what = cmd.type === 'camera' && cmd.limit ? `${withLik(cmd.limit)} kamera` : TYPES[cmd.type].label.toLocaleLowerCase('tr-TR');
      P.say(`Tamam, ${what} eklendi.`);
      toast(`✓ ${TYPES[cmd.type].icon} ${what} eklendi${fresh ? '' : ' (haritanın ortasına)'}`);
      break;
    }
    case 'undo': {
      const id = state.lastAddedId || [...state.points].sort((a, b) => (b.createdAt || 0) - (a.createdAt || 0))[0]?.id;
      if (!id) return P.say('Silinecek bir nokta yok.');
      removePoint(id);
      state.lastAddedId = null;
      P.say('Son eklenen nokta silindi.');
      break;
    }
    case 'speed': {
      const v = engine.speed;
      P.say(v != null ? `Hızınız ${Math.round(v * 3.6)}.` : 'Henüz hız bilgim yok. Önce sürüşü başlat.');
      break;
    }
    case 'next': {
      const n = state.lastNext;
      P.say(n ? approachText(n.point, n.distance, null, false) : 'Önünde kayıtlı bir uyarı yok.');
      break;
    }
    case 'help':
      P.say(HELP_TEXT);
      break;
    case 'route':
      voiceRoute(cmd);
      break;
    case 'routeStop':
      if (nav.guide) {
        stopGuidance();
        P.say('Rota kapatıldı.');
      } else P.say('Açık bir rota yok.');
      break;
    default:
      P.say('Anlayamadım. Örneğin, yetmiş beşlik kamera diyebilirsin.');
      toast(`Duyduğum: "${heard}"`);
  }
}

// ---------------- Menü ----------------
let daily = null; // yalnızca uygulamada
function openMenu(tab = P.isNative ? 'today' : 'list') {
  $('menu').hidden = false;
  daily?.refresh();
  renderList();
  showTab(tab);
}
function closeMenu() {
  $('menu').hidden = true;
}
function showTab(tab) {
  for (const b of document.querySelectorAll('.tabs [data-tab]')) b.classList.toggle('active', b.dataset.tab === tab);
  for (const p of document.querySelectorAll('[data-panel]')) p.hidden = p.dataset.panel !== tab;
}
$('btnMenu').onclick = () => openMenu();
$('menuClose').onclick = closeMenu;
$('menu').onclick = (e) => {
  if (e.target === $('menu')) closeMenu();
};
document.querySelector('.tabs').addEventListener('click', (e) => {
  const t = e.target.closest('[data-tab]');
  if (t) showTab(t.dataset.tab);
});

function renderList() {
  const ref = state.lastFix || map.getCenter();
  const items = state.points
    .filter((p) => p.id !== 'demo')
    .map((p) => ({ p, d: distance(ref, p) }))
    .sort((a, b) => a.d - b.d);
  $('listEmpty').hidden = items.length > 0;
  $('pointList').innerHTML = items
    .map(({ p, d }) => {
      const t = typeOf(p);
      const lim = p.limit ? ` ${p.limit}` : '';
      const dir =
        (Number.isFinite(p.dir) ? ` · ${dirTo(p.dir).toLocaleLowerCase('tr-TR')} gidenler` : '') +
        (p.packId ? ' · KKTC paketi' : '');
      const km = d >= 1000 ? `${(d / 1000).toFixed(1)} km` : `${Math.round(d)} m`;
      return `<li data-id="${p.id}"><span class="li-icon" style="--c:${t.color}">${t.icon}</span>
        <span class="li-main"><b>${escapeHtml(p.name || t.label)}${lim}</b><small>${t.label}${dir}</small></span>
        <span class="li-dist">${km}</span></li>`;
    })
    .join('');
}
$('pointList').onclick = (e) => {
  const li = e.target.closest('li');
  const p = li && state.points.find((x) => x.id === li.dataset.id);
  if (!p) return;
  closeMenu();
  map.setView([p.lat, p.lng], 17);
};

function escapeHtml(s) {
  return s.replace(/[&<>"']/g, (c) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' })[c]);
}

// Ayarlar
function loadSettingsUI() {
  const s = state.settings;
  $('setWarn').value = String(s.warnDistance);
  $('setTol').value = String(s.tolerance);
  $('setQuiet').checked = !!s.quietWhenUnder;
  $('setRepeat').checked = !!s.overspeedRepeat;
  $('setAsk').checked = s.askConfirm !== false;
  $('setBeep').checked = s.beep !== false;
  $('setOffset').value = String(s.speedOffset ?? 0);
  $('setTraffic').value = trafficKey();
}
function saveSettingsUI() {
  state.settings = {
    ...state.settings,
    warnDistance: Number($('setWarn').value),
    tolerance: Number($('setTol').value),
    quietWhenUnder: $('setQuiet').checked,
    overspeedRepeat: $('setRepeat').checked,
    askConfirm: $('setAsk').checked,
    beep: $('setBeep').checked,
    speedOffset: Number($('setOffset').value),
  };
  store.saveSettings(state.settings);
  engine.setSettings(state.settings);
  syncNative();
}
for (const id of ['setWarn', 'setTol', 'setQuiet', 'setRepeat', 'setAsk', 'setBeep', 'setOffset']) $(id).onchange = saveSettingsUI;
// Anahtar yalnızca bu telefonda durur; yedeğe ve pakete girmez.
$('setTraffic').onchange = () => {
  localStorage.setItem('zr.tomtom', $('setTraffic').value.trim());
  keyWarned = false;
};
$('btnTrafficTest').onclick = async () => {
  const key = trafficKey();
  if (!key) return toast('Önce TomTom anahtarını yapıştır.');
  try {
    await T.fetchTraffic([{ lat: 35.2085, lng: 33.3105 }, { lat: 35.2145, lng: 33.3075 }], key);
    toast('Trafik bağlantısı çalışıyor.');
  } catch (e) {
    toast(e.badKey ? 'TomTom bu anahtarı kabul etmedi.' : 'TomTom\'a ulaşılamadı. İnterneti kontrol edip yeniden dene.', 5000);
  }
};
$('btnVoiceTest').onclick = () => {
  P.unlockAudio();
  if (!P.isNative) P.beeps(3);
  P.say("300 metre ileride 65'lik kamera var. Hızınız 82, lütfen yavaşlayın.");
};

// Yedek
$('btnExport').onclick = async () => {
  const json = store.exportJSON(state.points.filter((p) => p.id !== 'demo'));
  $('backupText').value = json;
  if (!P.isNative) {
    const a = document.createElement('a');
    a.href = URL.createObjectURL(new Blob([json], { type: 'application/json' }));
    a.download = `zero-radar-yedek-${new Date().toISOString().slice(0, 10)}.json`;
    a.click();
    setTimeout(() => URL.revokeObjectURL(a.href), 2000);
  }
  try {
    await navigator.clipboard.writeText(json);
    toast('Yedek kopyalandı' + (P.isNative ? '' : ' ve indirildi'));
  } catch {
    toast('Yedek aşağıdaki kutuda; kopyalayıp saklayabilirsin.');
  }
};
function importText(text) {
  try {
    const r = store.mergeImport(state.points, text);
    state.points = r.points;
    persist();
    toast(`${r.added} yeni nokta eklendi`);
  } catch {
    toast('Dosya okunamadı. Ziro Radar yedeği olduğundan emin ol.');
  }
}
$('fileImport').onchange = async (e) => {
  const f = e.target.files[0];
  if (f) importText(await f.text());
  e.target.value = '';
};
$('btnImportText').onclick = () => $('backupText').value.trim() && importText($('backupText').value);

// ---------------- Küçük yardımcılar ----------------
let toastTimer;
function toast(msg, ms = 3000) {
  const t = $('toast');
  t.textContent = msg;
  t.classList.add('show');
  clearTimeout(toastTimer);
  toastTimer = setTimeout(() => t.classList.remove('show'), ms);
}
let bannerTimer;
function flashBanner(text, cls) {
  const b = $('banner');
  b.textContent = text;
  b.className = cls;
  b.hidden = false;
  clearTimeout(bannerTimer);
  bannerTimer = setTimeout(() => (b.hidden = true), 6000);
}

// ---------------- İpuçları: "burada kamera olabilir" ----------------
let hintCircle = null;
function renderHints() {
  $('hintsUpdated').textContent = HINTS_UPDATED;
  $('hintList').innerHTML = HINTS.map((h) => {
    const st = HINT_STATUS[h.status];
    const lim = h.limit ? ` <span class="badge">${h.limit}</span>` : '';
    return `<li data-hint="${h.id}"><span class="li-icon" style="--c:#8a98b8">💡</span>
      <span class="li-main"><b>${escapeHtml(h.title)}${lim}</b>
      <small><span class="${st.cls}">${st.label}</span> · ${h.date} · <a href="${h.source}" target="_blank" rel="noopener">kaynak</a></small></span>
      <span class="li-dist">${h.area ? 'Göster ›' : ''}</span></li>`;
  }).join('');
}
$('hintList').onclick = (e) => {
  if (e.target.closest('a')) return; // kaynak linki
  const li = e.target.closest('li');
  const h = li && HINTS.find((x) => x.id === li.dataset.hint);
  if (!h) return;
  if (!h.area) return toast(h.note || 'Bu ipucunun yeri haritada işaretlenemedi.', 5000);
  closeMenu();
  map.setView(h.area, h.zoom || 13);
  hintCircle?.remove();
  hintCircle = L.circle(h.area, { radius: 1200, className: 'hint-area', interactive: false }).addTo(map);
  setTimeout(() => hintCircle?.remove(), 30000);
  toast(`Bu bölgede kamera olabilir (yaklaşık). Görünce "Ziro, ${h.limit ? h.limit + "'lik " : ''}kamera" de.`, 7000);
};

// ---------------- KKTC paketi ----------------
const PACK_REMOTE = 'https://ziro-radar.vercel.app/packs/kktc.json';
function packDismissed() {
  try {
    return new Set(JSON.parse(localStorage.getItem('zr.pack.dismissed') || '[]'));
  } catch {
    return new Set();
  }
}
const packEnabled = () => localStorage.getItem('zr.pack.enabled') !== '0';

async function fetchPack() {
  // Uygulamada önce internetteki güncel paketi dene, olmazsa uygulamanın içindekini kullan.
  const urls = P.isNative ? [PACK_REMOTE, '/packs/kktc.json'] : ['/packs/kktc.json'];
  for (const u of urls) {
    try {
      const r = await fetch(u, { cache: 'no-cache' });
      if (r.ok) return await r.json();
    } catch {}
  }
  return null;
}

async function syncPack({ force = false, quiet = false } = {}) {
  const pack = await fetchPack();
  state.pack = pack;
  renderPackInfo();
  if (!pack || (!packEnabled() && !force)) return;
  const have = Number(localStorage.getItem('zr.pack.version') || 0);
  if (!force && pack.version <= have) return;
  const r = store.applyPack(state.points, pack, packDismissed());
  state.points = r.points;
  localStorage.setItem('zr.pack.version', String(pack.version));
  persist();
  renderPackInfo();
  if (!quiet && (r.added || r.removed || r.updated)) {
    toast(`KKTC paketi: ${r.added} yeni${r.updated ? `, ${r.updated} güncellenen` : ''}${r.removed ? `, ${r.removed} kaldırılan` : ''} nokta`, 5000);
  } else if (force) {
    toast(pack.points.length ? 'Paket güncel.' : 'KKTC paketi henüz boş. İşaretlediğin kameraları paylaşarak doldurabilirsin.', 5000);
  }
}

function renderPackInfo() {
  const pk = state.pack;
  const mine = state.points.filter((p) => p.packId).length;
  $('packInfo').textContent = pk
    ? `Paket sürümü ${pk.version} (${pk.updated}) · pakette ${pk.points.length} nokta · haritanda ${mine} tanesi var`
    : 'Paket şu an alınamadı (internet yok olabilir).';
  $('setPack').checked = packEnabled();
}
$('setPack').onchange = () => {
  localStorage.setItem('zr.pack.enabled', $('setPack').checked ? '1' : '0');
  if ($('setPack').checked) syncPack({ force: true });
};
$('btnPackSync').onclick = () => syncPack({ force: true });

// Katkı: sadece uyarı noktaları, isim/not olmadan
$('btnContribute').onclick = async () => {
  const pts = state.points
    .filter((p) => store.PACK_ALERT_TYPES.includes(p.type) && !p.packId && p.id !== 'demo')
    .map(({ type, lat, lng, limit, dir }) => ({ type, lat, lng, limit, dir }));
  if (!pts.length) return toast('Paylaşılacak kendi kameran yok. Önce yolda kamera işaretle.', 5000);
  const text = JSON.stringify({ app: 'ziro-radar', kind: 'kktc-katki', points: pts });
  try {
    if (navigator.share) await navigator.share({ title: 'Ziro Radar kameralarım', text });
    else {
      await navigator.clipboard.writeText(text);
      toast(`${pts.length} kamera kopyalandı. WhatsApp ile gönderebilirsin.`, 5000);
    }
  } catch {
    $('backupText').value = text;
    toast('Metin aşağıdaki kutuda, kopyalayıp gönderebilirsin.', 5000);
  }
};

// ---------------- Arabaya bağlanınca otomatik başlat (sadece uygulama) ----------------
async function refreshCarUi() {
  if (!P.isNative) return;
  daily?.refreshSetup();
  try {
    const st = await P.Ziro.status();
    $('setAuto').checked = st.autoStart;
    $('carCount').textContent = st.cars.length
      ? `${st.cars.length} cihaz seçili`
      : 'Henüz araba seçilmedi';
    $('bgWarn').hidden = st.backgroundLocation;
  } catch {}
}

$('setAuto').onchange = async () => {
  const st = await P.Ziro.status();
  await P.Ziro.setCars({ addresses: st.cars, autoStart: $('setAuto').checked });
  refreshCarUi();
};

$('btnPickCar').onclick = async () => {
  let res;
  try {
    res = await P.Ziro.listDevices();
  } catch (e) {
    return toast(e.message || 'Bluetooth listesi alınamadı', 5000);
  }
  const list = $('carList');
  if (!res.devices.length) {
    list.innerHTML = '<p class="muted">Eşleşmiş Bluetooth cihazı yok. Önce telefonu arabayla eşleştir.</p>';
  } else {
    list.innerHTML = res.devices
      .map(
        (d) =>
          `<label class="check"><input type="checkbox" value="${escapeHtml(d.address)}" ${d.selected ? 'checked' : ''} /> ${escapeHtml(d.name)}</label>`,
      )
      .join('') + '<button id="btnSaveCars" class="primary">Kaydet</button>';
    $('btnSaveCars').onclick = async () => {
      const addresses = [...list.querySelectorAll('input:checked')].map((i) => i.value);
      await P.Ziro.setCars({ addresses, autoStart: true });
      list.innerHTML = '';
      await refreshCarUi();
      toast(addresses.length ? 'Tamam! Bu cihaza bağlanınca Ziro kendiliğinden başlayacak.' : 'Araba seçimi kaldırıldı.', 5000);
      if (addresses.length) maybeAskBackground();
    };
  }
  list.hidden = false;
};

async function maybeAskBackground() {
  const st = await P.Ziro.status();
  if (st.backgroundLocation) return;
  if (confirm('Telefon cebindeyken / ekran kapalıyken otomatik başlaması için konum iznini "Her zaman izin ver" yapman gerekiyor. Şimdi açayım mı?')) {
    try {
      await P.Ziro.requestBackgroundLocation();
    } catch {}
    refreshCarUi();
  }
}
$('btnBg').onclick = maybeAskBackground;


// ---------------- İşaretçi, yer kartı, arama (Google Maps gibi) ----------------
const routeLayer = L.layerGroup().addTo(map);
const nav = {
  dest: null, // { lat, lng, name, pointId? }
  result: null,
  chosen: null,
  guide: null,
  from: null,
  avoid: localStorage.getItem('zr.route.avoid') === '1',
  osm: localStorage.getItem('zr.route.osm') !== '0',
  lastReroute: 0,
  busy: false,
  reqId: 0,
};
const OSM_KEY = 'zr.osmLights.v1';
const OSM_TTL = 7 * 24 * 3600 * 1000;
let pinMarker = null;
let place = null; // kartta gösterilen yer

function setPanel(id) {
  for (const x of ['placeCard', 'routePanel']) $(x).hidden = x !== id;
  document.body.classList.toggle('panel-open', !!id);
}

/** Haritada bir yeri işaretler ve kartını açar. */
function showPlace(pl, { fly = false } = {}) {
  if (nav.guide) return;
  place = pl;
  closeSearch();
  routeLayer.clearLayers();
  nav.result = null;
  if (pl.pointId) {
    pinMarker?.remove();
    pinMarker = null;
  } else {
    const icon = L.divIcon({ className: 'pin-wrap', html: '<div class="pin"></div>', iconSize: [30, 42], iconAnchor: [15, 40] });
    if (!pinMarker) {
      pinMarker = L.marker([pl.lat, pl.lng], { icon, draggable: true, zIndexOffset: 900 }).addTo(map);
      pinMarker.on('dragend', () => {
        const ll = pinMarker.getLatLng();
        showPlace({ lat: ll.lat, lng: ll.lng, name: 'İşaretli yer' });
      });
    } else pinMarker.setLatLng([pl.lat, pl.lng]).setIcon(icon);
  }
  $('pcTitle').textContent = pl.name || 'İşaretli yer';
  $('pcSub').textContent = placeSub(pl, pl.address);
  $('pcAdd').hidden = !!pl.pointId;
  $('pcEdit').hidden = !pl.pointId;
  setPanel('placeCard');
  if (fly) map.flyTo([pl.lat, pl.lng], Math.max(map.getZoom(), 15), { duration: 0.6 });
  if (!pl.pointId && !pl.address) reverseName(pl);
}

function placeSub(pl, address) {
  const ref = state.lastFix && Date.now() - state.lastFix.time < 120_000 ? state.lastFix : null;
  const parts = [];
  if (address) parts.push(address);
  if (ref) parts.push(`${R.formatDistance(distance(ref, pl))} uzakta`);
  if (pl.pointId) {
    const p = state.points.find((x) => x.id === pl.pointId);
    if (p) parts.unshift(typeOf(p).label + (p.limit ? ` · ${p.limit} km/sa` : ''));
  }
  return parts.join(' · ') || `${pl.lat.toFixed(5)}, ${pl.lng.toFixed(5)}`;
}

async function reverseName(pl) {
  try {
    const r = await R.reversePlace(pl);
    if (place !== pl || !r) return;
    pl.address = r.address;
    if (!pl.custom) pl.name = r.name;
    $('pcTitle').textContent = pl.name;
    $('pcSub').textContent = placeSub(pl, pl.address);
  } catch {}
}

function hidePlace() {
  place = null;
  pinMarker?.remove();
  pinMarker = null;
  routeLayer.clearLayers();
  nav.result = null;
  nav.reqId++;
  setPanel(null);
}

map.on('click', (e) => {
  if (nav.guide) return closeSearch();
  if (!$('searchDrop').hidden) return closeSearch();
  showPlace({ lat: e.latlng.lat, lng: e.latlng.lng, name: 'İşaretli yer' });
});
map.on('contextmenu', (e) => {
  if (nav.guide) return;
  showPlace({ lat: e.latlng.lat, lng: e.latlng.lng, name: 'İşaretli yer' });
});

$('pcClose').onclick = hidePlace;
$('pcAdd').onclick = () => place && openSheet(null, { lat: place.lat, lng: place.lng });
$('pcEdit').onclick = () => {
  const p = place && state.points.find((x) => x.id === place.pointId);
  if (p) openSheet(p);
};
$('pcRoute').onclick = () => place && openRoutePanel(place);
$('pcStart').onclick = async () => {
  if (!place) return;
  await openRoutePanel(place);
  if (nav.chosen) startGuidance();
};

// Arama çubuğu
let searchTimer;
let searchItems = [];
function savedPlaces() {
  return state.points.filter((p) => !typeOf(p).alert && p.type !== 'light' && p.id !== 'demo');
}
function renderSearch(results = null, msg = '') {
  const q = $('searchInput').value.trim().toLocaleLowerCase('tr-TR');
  const saved = savedPlaces()
    .filter((p) => !q || (p.name || typeOf(p).label).toLocaleLowerCase('tr-TR').includes(q) || typeOf(p).label.toLocaleLowerCase('tr-TR').includes(q))
    .map((p) => ({ lat: p.lat, lng: p.lng, name: p.name || typeOf(p).label, sub: typeOf(p).label, icon: typeOf(p).icon, pointId: p.id }));
  searchItems = [...saved, ...(results || []).map((r) => ({ ...r, icon: '📍' }))];
  const rows = searchItems.map(
    (it, i) => `<li data-i="${i}"><span class="li-icon">${it.icon}</span><span class="li-main"><b>${escapeHtml(it.name)}</b><small>${escapeHtml(it.sub || '')}</small></span></li>`,
  );
  if (msg) rows.push(`<li class="muted">${escapeHtml(msg)}</li>`);
  if (!rows.length) rows.push('<li class="muted">Kayıtlı yerin yok. Yer ara ya da haritada bir yere dokun.</li>');
  $('searchList').innerHTML = rows.join('');
  $('searchDrop').hidden = false;
}
function closeSearch() {
  clearTimeout(searchTimer);
  $('searchDrop').hidden = true;
  $('searchInput').blur();
  $('searchClear').hidden = !$('searchInput').value;
}
const searchFocused = () => document.activeElement === $('searchInput');
async function runSearch() {
  const q = $('searchInput').value.trim();
  if (!searchFocused()) return;
  if (q.length < 3) return renderSearch();
  renderSearch(null, 'Aranıyor…');
  try {
    const res = await R.searchPlaces(q);
    if ($('searchInput').value.trim() !== q || !searchFocused()) return;
    renderSearch(
      res.map((r) => ({ lat: r.lat, lng: r.lng, name: r.name.split(',')[0], sub: r.name.split(',').slice(1, 3).join(',').trim() })),
      res.length ? '' : 'Bulunamadı. Haritada yere dokunabilirsin.',
    );
  } catch {
    renderSearch(null, 'Arama yapılamadı. İnternet bağlantını kontrol et.');
  }
}
$('searchInput').onfocus = () => renderSearch();
$('searchInput').oninput = () => {
  $('searchClear').hidden = !$('searchInput').value;
  renderSearch();
  clearTimeout(searchTimer);
  searchTimer = setTimeout(runSearch, 400);
};
$('searchInput').onkeydown = (e) => {
  if (e.key === 'Enter') {
    clearTimeout(searchTimer);
    runSearch();
  } else if (e.key === 'Escape') closeSearch();
};
$('searchClear').onclick = () => {
  $('searchInput').value = '';
  $('searchClear').hidden = true;
  renderSearch();
  $('searchInput').focus();
};
$('searchList').onclick = (e) => {
  const li = e.target.closest('li[data-i]');
  const it = li && searchItems[Number(li.dataset.i)];
  if (!it) return;
  showPlace({ lat: it.lat, lng: it.lng, name: it.name, address: it.sub, pointId: it.pointId, custom: true }, { fly: true });
};

// ---------------- Rota ----------------
async function getOrigin() {
  const f = state.lastFix;
  if (f && Date.now() - f.time < 30_000) return { lat: f.lat, lng: f.lng, heading: engine.heading };
  const p = await P.getCurrentLocation();
  handleFix({ ...p, speed: null, heading: null, accuracy: 30, time: Date.now() }, { speak: false });
  return { lat: p.lat, lng: p.lng };
}

/**
 * OpenStreetMap ışıkları: bölge bölge 7 gün saklanır. Eski liste varsa hemen o kullanılır, yenisi arkada iner.
 * Alınamazsa null döner.
 */
const lightFetches = new Map();
async function osmLights(from, to) {
  if (!nav.osm) return [];
  const snap = (v, up) => (up ? Math.ceil(v * 20) : Math.floor(v * 20)) / 20; // 0,05° ızgara
  const b = R.bboxAround(from, to);
  const box = [snap(b[0]), snap(b[1]), snap(b[2], true), snap(b[3], true)];
  const key = box.join(',');
  let cache = {};
  try {
    cache = JSON.parse(localStorage.getItem(OSM_KEY) || '{}');
  } catch {}
  const hit = cache[key];
  if (hit && Date.now() - hit.at < OSM_TTL) return hit.lights;
  if (!lightFetches.has(key)) {
    lightFetches.set(key, downloadLights(box, key).finally(() => lightFetches.delete(key)));
  }
  return hit ? hit.lights : lightFetches.get(key);
}

async function downloadLights(box, key) {
  try {
    const lights = await R.fetchOsmLights(box);
    let cache = {};
    try {
      cache = JSON.parse(localStorage.getItem(OSM_KEY) || '{}');
    } catch {}
    cache[key] = { at: Date.now(), lights };
    const keys = Object.keys(cache).sort((a, c) => cache[c].at - cache[a].at);
    for (const k of keys.slice(12)) delete cache[k];
    try {
      localStorage.setItem(OSM_KEY, JSON.stringify(cache));
    } catch {}
    return lights;
  } catch {
    return null;
  }
}

const LIGHTS_WAIT_MS = 4000;

function withOwnLights(osm) {
  const mine = state.points.filter((p) => p.type === 'light').map((p) => ({ id: p.id, lat: p.lat, lng: p.lng }));
  const failed = !osm;
  osm = osm || [];
  return { failed, lights: [...mine, ...osm.filter((o) => !mine.some((m) => distance(m, o) < 10))], mine: mine.length, osm: osm.length };
}

const trafficKey = () => (localStorage.getItem('zr.tomtom') || '').trim();
let keyWarned = false;

const TRAFFIC_WAIT_MS = 2000;

/**
 * Rotaların süresini şu anki trafiğe göre düzeltir ve en hızlıyı yeniden seçer.
 * Cevap geç kalırsa rota trafiksiz gösterilir, trafik gelince ekran güncellenir.
 */
async function liveTraffic(res) {
  const key = trafficKey();
  if (!key) return res;
  // En fazla dört rota sorulur (seçili olanlar önce) ki ücretsiz kota çabuk bitmesin.
  const routes = [...new Set([res.best, res.fastest, ...res.routes])].slice(0, 4);
  const live = T.addTraffic(routes, key).then(({ all, error }) => {
    trafficProblem(error);
    if (!all) return;
    const fastest = routes.reduce((a, b) => (b.time < a.time ? b : a));
    Object.assign(res, { routes, fastest, best: nav.avoid ? R.pickBest(routes) : fastest });
  });
  const waiting = Symbol('bekliyor');
  const got = await Promise.race([live, new Promise((r) => setTimeout(r, TRAFFIC_WAIT_MS, waiting))]);
  if (got === waiting) live.then(() => lateTraffic(res));
  return res;
}

function lateTraffic(res) {
  const cur = nav.result;
  if (!cur || !res.routes.includes(nav.chosen)) return;
  const wasDefault = nav.chosen === (nav.avoid ? cur.best : cur.fastest);
  Object.assign(cur, { routes: res.routes, fastest: res.fastest, best: res.best });
  if (nav.guide) {
    P.sendRoute(T.carRoute(nav.chosen, nav.dest.name)); // yoldayken rota değişmez, süresi güncellenir
  } else {
    if (wasDefault) nav.chosen = nav.avoid ? cur.best : cur.fastest;
    renderRouteList();
  }
  drawRoutes();
}

function trafficProblem(error) {
  if (!error?.badKey || keyWarned) return;
  keyWarned = true;
  toast('TomTom anahtarı kabul edilmedi. Süreler trafiksiz gösteriliyor.', 6000);
}

/** Yoldayken kalan parçanın trafiğini tazeler. */
async function updateTraffic(remaining) {
  const key = trafficKey();
  const route = nav.chosen;
  if (!key || nav.busy || Date.now() - nav.trafficAt < T.REFRESH_MS) return;
  nav.trafficAt = Date.now();
  try {
    const t = await T.refreshTraffic(route, nav.guide.total - remaining, key);
    if (!t || !nav.guide || nav.chosen !== route) return;
    route.traffic = t;
    drawRoutes();
    P.sendRoute(T.carRoute(route, nav.dest.name));
  } catch (e) {
    trafficProblem(e); // bağlantı koptuysa eski bilgiyle devam
  }
}

async function computeRoute(from, to) {
  // Rota ve ışık listesi aynı anda istenir. Işıklardan kaçınma kapalıysa liste hiç beklenmez.
  const first = R.fetchValhalla(from, to);
  first.catch(() => {});
  const osm = osmLights(from, to);
  const waiting = Symbol('bekliyor');
  const got = await Promise.race([osm, new Promise((r) => setTimeout(r, nav.avoid ? LIGHTS_WAIT_MS : 0, waiting))]);
  const L2 = withOwnLights(got === waiting ? null : got);
  const res = await R.planRoutes({
    from, to, lights: L2.lights, avoid: nav.avoid,
    fetchRoute: (f, t, ex) => (ex.length ? R.fetchValhalla(f, t, ex) : first),
  });
  await liveTraffic(res);
  const out = { ...res, ...L2, pending: got === waiting };
  if (out.pending) {
    osm.then((late) => {
      out.pending = false;
      Object.assign(out, withOwnLights(late));
      R.rescore(out, out.lights);
      if (nav.result !== out) return;
      // Kaçınma açıkken liste geç geldiyse rotayı bu kez ışıkları bilerek ara (liste artık telefonda)
      if (nav.avoid && late?.length && !nav.guide) return findRoute();
      renderRouteList();
      drawRoutes();
    });
  }
  return out;
}

function routeOptions() {
  const r = nav.result;
  if (!r) return [];
  const opts = [{ key: 'fastest', route: r.fastest, tag: 'En hızlı' }];
  if (nav.avoid && r.best !== r.fastest) opts.push({ key: 'best', route: r.best, tag: r.best.lightCount === 0 ? 'Işıksız' : 'En az ışık' });
  // Valhalla'nın önerdiği diğer yollar (ışık sayısıyla), en fazla 3 seçenek
  for (const x of r.routes) {
    if (opts.length >= 3) break;
    if (opts.some((o) => o.route === x || Math.abs(o.route.time - x.time) < 30 && Math.abs(o.route.length - x.length) < 200)) continue;
    opts.push({ key: `alt${opts.length}`, route: x, tag: 'Alternatif' });
  }
  return opts;
}

function toggleBtn(id, on) {
  $(id).classList.toggle('on', on);
}

async function openRoutePanel(dest) {
  nav.dest = { lat: dest.lat, lng: dest.lng, name: dest.name || 'İşaretli yer' };
  $('rpTitle').textContent = nav.dest.name;
  toggleBtn('rpAvoid', nav.avoid);
  toggleBtn('rpOsm', nav.osm);
  $('rpOsm').hidden = !nav.avoid;
  setPanel('routePanel');
  await findRoute();
}

async function findRoute() {
  const id = ++nav.reqId;
  nav.busy = true;
  $('rpList').innerHTML = '<div class="skeleton"></div><div class="skeleton"></div>';
  $('rpMsg').textContent = 'Rota hesaplanıyor…';
  $('rpStart').disabled = true;
  $('rpGmaps').disabled = true;
  try {
    const from = await getOrigin();
    const res = await computeRoute(from, nav.dest);
    if (id !== nav.reqId) return;
    nav.from = from;
    nav.result = res;
    nav.chosen = nav.avoid ? res.best : res.fastest;
    renderRouteList();
    drawRoutes();
    const all = res.routes.flatMap((r) => r.line).map((p) => [p.lat, p.lng]);
    const panelH = $('routePanel').offsetHeight || 300;
    map.flyToBounds(L.latLngBounds(all), { paddingTopLeft: [30, 80], paddingBottomRight: [30, panelH + 20], duration: 0.6 });
  } catch (e) {
    if (id !== nav.reqId) return;
    nav.result = null;
    $('rpList').innerHTML = '';
    $('rpMsg').textContent = e.code === 1 || e.code === 'NOT_AUTHORIZED' ? locErr(e) : e.name === 'TimeoutError' ? 'Rota servisi yanıt vermedi. Tekrar dene.' : `Rota bulunamadı: ${e.message || e}`;
  } finally {
    if (id === nav.reqId) {
      nav.busy = false;
      $('rpStart').disabled = !nav.result;
      $('rpGmaps').disabled = !nav.result;
    }
  }
}

function trafficTxt(t) {
  if (!t) return '';
  return t.delay < 60 ? ' · trafik açık' : ` · trafikten +${R.formatDuration(t.delay)}`;
}

function renderRouteList() {
  const r = nav.result;
  const lightTxt = (n) => {
    if (r.pending) return 'ışıklar sayılıyor';
    if (n) return `${n} ışık`;
    return r.failed ? 'ışık bilgisi yok' : 'ışık yok';
  };
  $('rpList').innerHTML = routeOptions()
    .map(
      (o) => `<button class="rp-row ${o.route === nav.chosen ? 'on' : ''}" data-key="${o.key}">
        <span class="rp-main"><b>${R.formatDuration(o.route.time)}</b><small>${R.formatDistance(o.route.length)}${trafficTxt(o.route.traffic)} · 🚦 ${lightTxt(o.route.lightCount)}</small></span>
        <span class="tag">${o.tag}</span></button>`,
    )
    .join('');
  let msg = '';
  if (nav.avoid) {
    msg = `Işıklar: senin eklediğin ${r.mine}${nav.osm ? ` + haritadan ${r.osm}` : ''}.`;
    if (r.best.lightCount > 0) msg += ' Daha az ışıklı bir yol bulunamadı.';
    if (r.failed) msg = `Haritadaki ışıklar ${r.pending ? 'henüz gelmedi' : 'şu an alınamadı'}; bu rota sadece senin eklediğin ${r.mine} ışığa göre.`;
    else if (!r.mine && !r.osm) msg = 'Bu bölgede bilinen ışık yok. Işık eklemek için o yere dokun → "＋ Nokta ekle" → 🚦.';
  }
  $('rpMsg').textContent = msg;
}

$('rpList').onclick = (e) => {
  const b = e.target.closest('[data-key]');
  const o = b && routeOptions().find((x) => x.key === b.dataset.key);
  if (!o) return;
  nav.chosen = o.route;
  renderRouteList();
  drawRoutes();
};
$('rpAvoid').onclick = () => {
  nav.avoid = !nav.avoid;
  localStorage.setItem('zr.route.avoid', nav.avoid ? '1' : '0');
  toggleBtn('rpAvoid', nav.avoid);
  $('rpOsm').hidden = !nav.avoid;
  findRoute();
};
$('rpOsm').onclick = () => {
  nav.osm = !nav.osm;
  localStorage.setItem('zr.route.osm', nav.osm ? '1' : '0');
  toggleBtn('rpOsm', nav.osm);
  findRoute();
};
$('rpClose').onclick = () => {
  nav.reqId++;
  routeLayer.clearLayers();
  nav.result = null;
  if (place) setPanel('placeCard');
  else setPanel(null);
};

const JAM_COLORS = { 1: '#f5a623', 2: '#e8432e', 3: '#9c1520' };

function drawRoutes() {
  routeLayer.clearLayers();
  const r = nav.result;
  if (!r || !nav.chosen) return;
  const ll = (line) => line.map((p) => [p.lat, p.lng]);
  if (!nav.guide) {
    for (const o of routeOptions()) {
      if (o.route === nav.chosen) continue;
      L.polyline(ll(o.route.line), { color: '#7d868a', weight: 7, opacity: 0.85 })
        .on('click', (e) => {
          L.DomEvent.stop(e);
          nav.chosen = o.route;
          renderRouteList();
          drawRoutes();
        })
        .addTo(routeLayer);
    }
  }
  L.polyline(ll(nav.chosen.line), { color: '#0f4bb0', weight: 11, opacity: 1, interactive: false }).addTo(routeLayer);
  L.polyline(ll(nav.chosen.line), { color: '#1f6feb', weight: 7, opacity: 1, interactive: false }).addTo(routeLayer);
  for (const j of nav.chosen.traffic?.jams || []) {
    L.polyline(ll(T.slice(nav.chosen.line, j.from, j.to)), { color: JAM_COLORS[j.level], weight: 7, opacity: 1, interactive: false }).addTo(routeLayer);
  }
  for (const l of nav.chosen.lights) {
    L.marker([l.lat, l.lng], {
      icon: L.divIcon({ className: 'light-dot hit', html: '🚦', iconSize: [22, 22], iconAnchor: [11, 11] }),
      interactive: false,
    }).addTo(routeLayer);
  }
  if (!pinMarker || nav.guide) {
    L.marker([nav.dest.lat, nav.dest.lng], {
      icon: L.divIcon({ className: 'pin-wrap', html: '<div class="pin"></div>', iconSize: [30, 42], iconAnchor: [15, 40] }),
      interactive: false,
      zIndexOffset: 800,
    }).addTo(routeLayer);
  }
}

$('rpGmaps').onclick = () => {
  if (!nav.chosen || !nav.from) return;
  const url = R.googleMapsUrl(nav.from, nav.dest, nav.chosen.line, nav.chosen === nav.result.fastest ? 0 : 8);
  if (nav.chosen !== nav.result.fastest) toast('Google Maps aynı yoldan gitsin diye rotaya ara duraklar ekledim.', 5000);
  if (P.isNative) location.href = url;
  else window.open(url, '_blank', 'noopener');
};
$('rpStart').onclick = () => startGuidance();

async function startGuidance() {
  if (!nav.chosen) return;
  P.unlockAudio();
  nav.guide = new Guide(nav.chosen);
  nav.lastReroute = Date.now();
  nav.startedAt = Date.now();
  pinMarker?.remove();
  pinMarker = null;
  setPanel(null);
  closeSearch();
  $('navBar').hidden = false;
  $('navInfo').hidden = false;
  document.body.classList.add('navigating');
  $('navText').textContent = 'Yola çık';
  $('navSub').textContent = nav.dest.name;
  updateEta(nav.chosen.length, nav.chosen.time);
  nav.trafficAt = Date.now();
  drawRoutes();
  follow.on = true;
  $('btnRecenter').hidden = true;
  if (!state.driving) await startDrive();
  if (nav.guide) P.sendRoute(T.carRoute(nav.chosen, nav.dest.name));
  const f = state.lastFix;
  if (f && Date.now() - f.time < 30_000) {
    map.setView([f.lat, f.lng], 17, { animate: true });
    guideStep(f);
  }
}

/** 0 açık, 1 biraz yoğun, 2 yoğun (RouteTrack.java ile aynı sınırlar). */
const loadOf = (delay) => (delay < 120 ? 0 : delay < 600 ? 1 : 2);

function updateEta(remainingM, remainingS) {
  const arrive = new Date(Date.now() + remainingS * 1000);
  $('niEta').className = nav.chosen?.traffic ? `load${loadOf(nav.chosen.traffic.delay)}` : '';
  $('niEta').textContent = `${R.formatDuration(remainingS)} · ${arrive.toLocaleTimeString('tr-TR', { hour: '2-digit', minute: '2-digit' })}`;
  $('niRest').textContent = `${R.formatDistance(remainingM)} · ${nav.dest?.name || ''}`;
}

function stopGuidance({ quiet = false } = {}) {
  P.sendRoute(null);
  nav.guide = null;
  nav.result = null;
  place = null;
  $('navBar').hidden = true;
  $('navInfo').hidden = true;
  document.body.classList.remove('navigating');
  routeLayer.clearLayers();
  if (!quiet) toast('Rota kapatıldı');
}
$('niStop').onclick = () => stopGuidance();

async function guideStep(fix) {
  const g = nav.guide;
  if (!g) return;
  const r = g.update({ ...fix, speed: Number.isFinite(fix.speed) ? fix.speed : engine.speed });
  for (const t of r.say) P.say(t, { interrupt: false });
  if (r.arrived) {
    $('navText').textContent = 'Hedefe vardın 🎉';
    $('navSub').textContent = nav.dest.name;
    $('niEta').textContent = 'Vardın';
    setTimeout(() => nav.guide === g && stopGuidance({ quiet: true }), 8000);
    return;
  }
  if (r.next) {
    $('navText').textContent = `${R.formatDistance(r.distToNext)} · ${r.next.text}`;
    $('navSub').textContent = r.next.street || nav.dest.name;
    updateEta(r.remaining, T.secondsLeft(nav.chosen, r.remaining));
    updateTraffic(r.remaining);
  }
  if (r.offRoute && Date.now() - nav.lastReroute > 20_000 && !nav.busy) {
    nav.lastReroute = Date.now();
    nav.busy = true;
    $('navText').textContent = 'Rota yeniden hesaplanıyor…';
    P.say('Rotadan çıktınız. Yeniden hesaplıyorum.', { interrupt: false });
    try {
      const from = { lat: fix.lat, lng: fix.lng, heading: engine.heading };
      nav.from = from;
      nav.result = await computeRoute(from, nav.dest);
      nav.chosen = nav.avoid ? nav.result.best : nav.result.fastest;
      if (nav.guide === g) {
        nav.guide = new Guide(nav.chosen);
        nav.guide.started = true; // ilk talimatı tekrar okuma
        nav.trafficAt = Date.now();
        P.sendRoute(T.carRoute(nav.chosen, nav.dest.name));
        drawRoutes();
      }
    } catch {
      $('navText').textContent = 'Rota hesaplanamadı, tekrar denenecek';
    } finally {
      nav.busy = false;
    }
  }
}

/** "Ziro eve git", "Ziro işe ışıksız git" */
async function voiceRoute(cmd) {
  if (cmd.avoidLights) {
    nav.avoid = true;
    localStorage.setItem('zr.route.avoid', '1');
  }
  if (!cmd.to) {
    $('searchInput').focus();
    return P.say('Nereye gitmek istiyorsun? Haritada yere dokun ya da yukarıdan ara.');
  }
  const ref = state.lastFix || map.getCenter();
  const p = state.points.filter((x) => x.type === cmd.to).sort((a, b) => distance(ref, a) - distance(ref, b))[0];
  if (!p) {
    const what = { home: 'evin', work: 'işyerin', friend: 'arkadaşının yeri' }[cmd.to];
    return P.say(`Kayıtlı ${what} yok. Önce haritada işaretle.`);
  }
  P.say('Rota hesaplanıyor.');
  place = { lat: p.lat, lng: p.lng, name: p.name || typeOf(p).label, pointId: p.id };
  await openRoutePanel(place);
  if (!nav.chosen) return P.say('Rota bulunamadı.');
  const n = nav.chosen.lightCount;
  const known = !nav.result.pending && !nav.result.failed;
  P.say(`Rota hazır. ${R.formatDuration(nav.chosen.time).replace('dk', 'dakika').replace('sa', 'saat')}${known ? `, ${n === 0 ? 'ışık yok' : `${n} ışık`}` : ''}.`);
  startGuidance();
}

// ---------------- Haritayı akıcı takip ----------------
const follow = { on: true, zoomIn: false };
map.on('dragstart', () => {
  if (!state.driving) return;
  follow.on = false;
  $('btnRecenter').hidden = false;
});
$('btnRecenter').onclick = () => {
  follow.on = true;
  $('btnRecenter').hidden = true;
  const f = state.lastFix;
  if (f) map.setView([f.lat, f.lng], nav.guide ? 17 : Math.max(map.getZoom(), 16), { animate: true });
};
// Yakınlaştırma sırasında konum işaretçisi kaymasın
map.on('zoomstart', () => map.getContainer().classList.add('no-glide'));
map.on('zoomend', () => setTimeout(() => map.getContainer().classList.remove('no-glide'), 60));

/** Sürüşte haritayı yumuşakça kaydırır; yol tarifinde konumu biraz aşağıda tutar (önünü görürsün). */
function followMap(fix, heading) {
  if (!follow.on) return;
  // Sürüş uzak bakışta başladıysa yola yaklaş (sonrasında kullanıcının yakınlaştırmasına dokunma)
  if (follow.zoomIn) {
    follow.zoomIn = false;
    if (map.getZoom() < 15) return map.setView([fix.lat, fix.lng], 16, { animate: false });
  }
  const z = map.getZoom();
  let target = L.latLng(fix.lat, fix.lng);
  if (nav.guide && heading != null) {
    const size = map.getSize();
    const ahead = Math.min(size.x, size.y) * 0.22;
    const px = map.project(target, z).add([Math.sin((heading * Math.PI) / 180) * ahead, -Math.cos((heading * Math.PI) / 180) * ahead]);
    target = map.unproject(px, z);
  }
  map.panTo(target, { animate: true, duration: 1, easeLinearity: 1, noMoveStart: true });
}

// Android Auto ekranından "+ Kamera" ile eklenenleri al
async function takeCarPoints() {
  try {
    const r = await P.Ziro.takePendingPoints();
    const pts = JSON.parse(r.points || '[]').filter(store.validPoint);
    if (!pts.length) return;
    for (const p of pts) if (!state.points.some((x) => x.id === p.id)) state.points.push(p);
    persist();
    toast(`Android Auto'dan ${pts.length} kamera eklendi`, 4000);
  } catch {}
}

// ---------------- Başlangıç ----------------
buildChips();
loadSettingsUI();
renderPoints();
renderHints();
syncPack();
if (P.isNative) {
  document.body.classList.add('native');
  $('carSection').hidden = $('voiceCard').hidden = $('obdSection').hidden = false;
  daily = startDaily({
    Ziro: P.Ziro,
    map,
    settings: () => state.settings,
    change(patch) {
      state.settings = { ...state.settings, ...patch };
      store.saveSettings(state.settings);
      return syncNative();
    },
    sync: syncNative,
    toast,
    esc: escapeHtml,
    closeMenu,
    unfollow() {
      follow.on = false;
    },
    pickCar() {
      showTab('settings');
      $('carSection').scrollIntoView();
      $('btnPickCar').click();
    },
    askBackground: maybeAskBackground,
  });
  syncNative();
  refreshCarUi();
  // Ziro arabaya bağlanınca kendiliğinden başladıysa ekranı ona göre aç.
  P.Ziro.status().then(async (st) => {
    if (st.running) {
      await P.attachNative({ ...nativeHandlers, onFix: (f) => handleFix(f, { speak: false }) });
      enterDrivingUi();
    } else {
      await P.attachNative({ ...nativeHandlers, onFix: (f) => handleFix(f, { speak: false }) });
    }
  });
  takeCarPoints();
  document.addEventListener('visibilitychange', () => {
    if (document.visibilityState !== 'visible') return;
    refreshCarUi();
    daily.refresh();
    takeCarPoints();
  });
}
$('appVersion').textContent = `Sürüm ${APP_VERSION}${P.isNative ? ' (Android)' : ' (Web)'}`;
if (P.isNative) {
  $('webNote').textContent = 'Uygulama sürümü: sürüş başlayınca Google Maps açıkken ve ekran kapalıyken de arka planda uyarır.';
} else {
  $('webNote').innerHTML =
    'Web sürümünde sürüş sırasında bu sayfa açık kalmalı (ekranı açık tutarım). Android Auto kullanıyorsan Maps araç ekranında, bu sayfa telefonda açık kalabilir. ' +
    `Arka planda çalışması için <a href="${APK_URL}">Android uygulamasını indir</a>.`;
}
if (state.points.length) {
  map.fitBounds(L.latLngBounds(state.points.map((p) => [p.lat, p.lng])).pad(0.3), { maxZoom: 14 });
}
if (!P.isNative && 'serviceWorker' in navigator && import.meta.env.PROD) {
  navigator.serviceWorker.register('/sw.js').catch(() => {});
}
