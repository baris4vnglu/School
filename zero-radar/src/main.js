import L from 'leaflet';
import 'leaflet/dist/leaflet.css';
import './styles.css';
import { TYPES, typeOf } from './types.js';
import { AlertEngine } from './alerts.js';
import { distance, offset, dirName, dirTo } from './geo.js';
import { withLik, approachText } from './speech-text.js';
import { parseCommand, parseYesNo, HELP_TEXT } from './zero.js';
import * as store from './store.js';
import { HINTS, HINT_STATUS, HINTS_UPDATED } from './hints.js';
import * as P from './platform.js';

const APP_VERSION = '0.1.0';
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

function renderPoints() {
  pointLayer.clearLayers();
  for (const p of state.points) {
    L.marker([p.lat, p.lng], { icon: pointIcon(p), title: typeOf(p).label })
      .on('click', () => openSheet(p))
      .addTo(pointLayer);
  }
  renderList();
}

function updateMe(fix, heading) {
  const ll = [fix.lat, fix.lng];
  const html = `<div class="me ${heading != null ? 'moving' : ''}" style="transform: rotate(${heading || 0}deg)"></div>`;
  if (!meMarker) {
    meMarker = L.marker(ll, {
      icon: L.divIcon({ className: 'me-wrap', html, iconSize: [30, 30], iconAnchor: [15, 15] }),
      interactive: false,
      zIndexOffset: 1000,
    }).addTo(map);
    accuracyCircle = L.circle(ll, { radius: fix.accuracy || 20, interactive: false, className: 'acc' }).addTo(map);
  } else {
    meMarker.setLatLng(ll);
    meMarker.getElement()?.querySelector('.me')?.setAttribute('style', `transform: rotate(${heading || 0}deg)`);
    meMarker.getElement()?.querySelector('.me')?.classList.toggle('moving', heading != null);
    accuracyCircle.setLatLng(ll).setRadius(fix.accuracy || 20);
  }
}

map.on('contextmenu', (e) => openSheet(null, e.latlng)); // uzun basma

// ---------------- Konum ve uyarılar ----------------
// speak=false: uygulamada yerel servis zaten konuşuyor, burada sadece ekran güncellenir.
function handleFix(fix, { speak = true } = {}) {
  state.lastFix = fix;
  const r = engine.update(fix, state.points);
  updateMe(fix, r.heading);
  if (state.driving) {
    map.setView([fix.lat, fix.lng], Math.max(map.getZoom(), 15), { animate: true });
    updateHud(r);
    for (const a of r.alerts) {
      if (a.kind === 'passed') {
        askStillThere(a.point);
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
    await new Promise((r) => setTimeout(r, 1500));
    const what = p.type === 'police' ? 'Çevirme' : 'Kamera';
    await P.say(`${what} hâlâ orada mı? Evet ya da hayır de.`);
    document.body.classList.add('listening');
    const alts = await P.listenOnce().catch(() => []);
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
    const lim = r.next.point.limit ? ` ${r.next.point.limit}` : '';
    $('hudNext').textContent = `${t.icon}${lim} · ${Math.round(r.next.distance / 10) * 10} m`;
  } else {
    $('hudNext').textContent = 'Yol açık';
  }
}

async function startDrive() {
  P.unlockAudio();
  state.driving = true;
  engine.reset();
  document.body.classList.add('driving');
  $('btnDrive').textContent = '■ Sürüşü bitir';
  $('hud').hidden = false;
  await P.keepScreenOn(true);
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
  onAlert: (a) => flashBanner(a.text || 'Kamera', a.kind === 'overspeed' ? 'bad' : 'warn'),
  onState: (running) => {
    if (!running && state.driving && !state.sim) stopDrive({ fromService: true });
    if (running && !state.driving) enterDrivingUi();
  },
};

function enterDrivingUi() {
  state.driving = true;
  engine.reset();
  document.body.classList.add('driving');
  $('btnDrive').textContent = '■ Sürüşü bitir';
  $('hud').hidden = false;
  P.keepScreenOn(true);
}

async function stopDrive({ fromService = false } = {}) {
  state.driving = false;
  stopSim();
  if (!fromService) await P.stopLocation();
  await P.keepScreenOn(false);
  document.body.classList.remove('driving');
  $('btnDrive').textContent = '▶ Sürüşü başlat';
  $('hud').hidden = true;
}

function locErr(e) {
  if (e?.code === 1 || e?.code === 'NOT_AUTHORIZED') return 'Konum izni gerekli. Tarayıcı/telefon ayarlarından izin ver.';
  return 'Konum alınamadı: ' + (e?.message || 'bilinmeyen hata');
}

$('btnDrive').onclick = () => (state.driving ? stopDrive() : startDrive());

$('btnLocate').onclick = async () => {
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

$('btnAdd').onclick = () => openSheet(null);
$('sheetCancel').onclick = closeSheet;
$('sheet').onclick = (e) => e.target === $('sheet') && closeSheet();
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
  toast('Kaydedildi');
};
$('sheetDelete').onclick = () => {
  const id = state.editing?.id;
  if (!id || !confirm('Bu nokta silinsin mi?')) return;
  removePoint(id);
  closeSheet();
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

function persist() {
  const real = state.points.filter((p) => p.id !== 'demo');
  store.savePoints(real);
  P.syncNative(real, state.settings);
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
    const alts = await P.listenOnce();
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
    default:
      P.say('Anlayamadım. Örneğin, yetmiş beşlik kamera diyebilirsin.');
      toast(`Duyduğum: "${heard}"`);
  }
}

// ---------------- Menü ----------------
function openMenu(tab = 'list') {
  $('menu').hidden = false;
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
$('menu').onclick = (e) => e.target === $('menu') && closeMenu();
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
}
function saveSettingsUI() {
  state.settings = {
    ...state.settings,
    warnDistance: Number($('setWarn').value),
    tolerance: Number($('setTol').value),
    quietWhenUnder: $('setQuiet').checked,
    overspeedRepeat: $('setRepeat').checked,
    askConfirm: $('setAsk').checked,
  };
  store.saveSettings(state.settings);
  engine.setSettings(state.settings);
  P.syncNative(state.points.filter((p) => p.id !== 'demo'), state.settings);
}
for (const id of ['setWarn', 'setTol', 'setQuiet', 'setRepeat', 'setAsk']) $(id).onchange = saveSettingsUI;
$('btnVoiceTest').onclick = () => {
  P.unlockAudio();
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
  $('carSection').hidden = false;
  P.syncNative(state.points, state.settings);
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
