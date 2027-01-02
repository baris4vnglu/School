// "Bugün" (sabah özeti, yapılacaklar) ve "Defter" (yolculuklar, park yeri) sekmeleri. Yalnızca Android uygulamasında.
import L from 'leaflet';
import * as D from './daily.js';
import { uid } from './store.js';

const $ = (id) => document.getElementById(id);

/** ctx: { Ziro, map, settings(), change(yeniAyarlar), sync(), toast, esc, closeMenu, pickCar, askBackground } */
export function startDaily(ctx) {
  const { Ziro, map, toast, esc } = ctx;
  let tasks = D.loadTasks();
  let trips = [];
  let park = null;
  let parkMarker = null;
  const month = new Date();
  month.setDate(1);

  // ---------- Yapılacaklar ----------
  let when = 'today';

  function changeTasks(next) {
    tasks = next;
    D.saveTasks(tasks);
    ctx.sync();
    renderTasks();
  }

  function renderTasks() {
    const today = D.dayKey();
    $('taskEmpty').hidden = tasks.length > 0;
    $('taskList').innerHTML = D.sortTasks(tasks, today)
      .map((t) => {
        const done = t.day == null && t.doneOn === today;
        return `<li class="task${done ? ' done' : ''}${t.day > today ? ' later' : ''}" data-id="${esc(t.id)}">
          <label class="check"><input type="checkbox" ${done ? 'checked' : ''} /><span class="li-main">${esc(t.text)}<small>${esc(D.taskLabel(t, today))}</small></span></label>
          <button class="flat" aria-label="${esc(t.text)}, sil">✕</button></li>`;
      })
      .join('');
  }
  $('taskList').onchange = (e) => changeTasks(D.toggleDone(tasks, e.target.closest('li').dataset.id));
  $('taskList').onclick = (e) => {
    if (e.target.closest('button')) changeTasks(tasks.filter((t) => t.id !== e.target.closest('li').dataset.id));
  };

  function setWhen(w) {
    when = w;
    for (const b of $('taskWhen').children) b.classList.toggle('on', b.dataset.when === w);
    $('taskDate').hidden = w !== 'date';
  }
  $('taskWhen').onclick = (e) => {
    const w = e.target.dataset.when;
    if (!w) return;
    setWhen(w);
    if (w === 'date') {
      $('taskDate').min = D.dayKey();
      $('taskDate').value ||= D.dayKey(new Date(), 2);
    }
  };
  $('taskForm').onsubmit = (e) => {
    e.preventDefault();
    const text = $('taskText').value.trim();
    if (!text) return $('taskText').focus();
    const day = { today: D.dayKey(), tomorrow: D.dayKey(new Date(), 1), daily: null, date: $('taskDate').value || D.dayKey() }[when];
    changeTasks([...tasks, { id: uid(), text, day, doneOn: null }]);
    $('taskText').value = '';
    setWhen('today');
  };

  // ---------- Özet ----------
  let digestId = 0;
  async function loadDigest() {
    const id = ++digestId;
    try {
      const { parts } = await Ziro.digest();
      if (id !== digestId) return;
      const w = parts.find((p) => p.kind === 'WEATHER');
      $('dgWeather').textContent = w.title;
      $('dgDetail').textContent = w.detail;
      $('newsList').innerHTML = parts
        .filter((p) => p.kind === 'NEWS')
        .map((p) => `<li><span class="li-main">${esc(p.title)}<small>${esc(p.detail.replace(/^Haber \d+\/\d+ · /, ''))}</small></span></li>`)
        .join('');
    } catch (e) {
      console.warn('digest', e);
    }
  }

  function showDigest({ active, title }) {
    $('dgPlay').textContent = active ? 'Durdur' : 'Özeti dinle';
    $('dgPlay').dataset.action = active ? 'stop' : 'play';
    $('dgNext').hidden = !active || !title;
    $('dgNow').hidden = !active;
    $('dgNow').textContent = title || 'Hazırlanıyor';
  }
  $('dgPlay').onclick = async () => showDigest(await Ziro.digestControl({ action: $('dgPlay').dataset.action || 'play' }));
  $('dgNext').onclick = () => Ziro.digestControl({ action: 'next' });
  Ziro.addListener('digest', showDigest);

  const s0 = ctx.settings();
  $('dgCity').innerHTML = D.CITIES.map((c, i) => `<option value="${i}">${c}</option>`).join('');
  $('dgCity').value = String(s0.city);
  $('dgCount').value = String(s0.newsCount);
  $('dgAuto').checked = s0.digest;
  $('dgCalendar').checked = s0.calendar;
  $('dgSources').innerHTML = D.SOURCES.map(
    (n) => `<label class="check"><input type="checkbox" value="${n}" ${s0.newsSources.includes(n) ? 'checked' : ''} /> ${n}</label>`,
  ).join('');
  const changeDigest = async (patch) => {
    await ctx.change(patch);
    loadDigest();
  };
  $('dgCity').onchange = () => changeDigest({ city: Number($('dgCity').value) });
  $('dgCount').onchange = () => changeDigest({ newsCount: Number($('dgCount').value) });
  $('dgSources').onchange = () => changeDigest({ newsSources: [...$('dgSources').querySelectorAll('input:checked')].map((i) => i.value) });
  $('dgAuto').onchange = () => ctx.change({ digest: $('dgAuto').checked });
  $('dgCalendar').onchange = async () => {
    let on = $('dgCalendar').checked;
    if (on) on = (await Ziro.requestCalendar()).granted;
    if ($('dgCalendar').checked && !on) toast('Takvim izni verilmedi.');
    $('dgCalendar').checked = on;
    ctx.change({ calendar: on });
  };

  // ---------- Ses ve yakıt ayarları ----------
  $('setBoost').value = String(s0.voiceBoost);
  $('setPause').checked = s0.pauseMusic;
  $('setBoost').onchange = () => ctx.change({ voiceBoost: Number($('setBoost').value) });
  $('setPause').onchange = () => ctx.change({ pauseMusic: $('setPause').checked });
  for (const [id, key] of [['fuelUse', 'consumption'], ['fuelPrice', 'fuelPrice']]) {
    const show = () => ($(id).value = String(ctx.settings()[key]).replace('.', ','));
    show();
    $(id).onchange = () => {
      const v = D.parseDecimal($(id).value);
      if (v == null) toast('Geçerli bir sayı yaz, örneğin 4,7.');
      else ctx.change({ [key]: v });
      show();
    };
  }

  // ---------- Defter ----------
  async function loadTrips() {
    const r = await Ziro.trips();
    trips = r.trips || [];
    park = r.park || null;
    renderTrips();
    renderFills();
    renderPark();
  }

  function renderTrips() {
    const list = D.monthTrips(trips, month.getFullYear(), month.getMonth());
    const sum = D.totals(list);
    const now = new Date();
    $('moName').textContent = month.toLocaleDateString('tr-TR', { month: 'long', year: 'numeric' });
    $('moNext').disabled = month.getFullYear() === now.getFullYear() && month.getMonth() === now.getMonth();
    $('moKm').textContent = D.km(sum.m);
    $('moCost').textContent = `${D.money(sum.cost)} TL`;
    $('moMore').textContent = `${D.liters(sum.liters)} litre, ${list.length} yolculuk`;
    $('tripEmpty').hidden = list.length > 0;
    const time = (t) => new Date(t).toLocaleTimeString('tr-TR', { hour: '2-digit', minute: '2-digit' });
    let day = '';
    $('tripList').innerHTML = list
      .map((t) => {
        const d = new Date(t.start).toLocaleDateString('tr-TR', { day: 'numeric', month: 'long', weekday: 'long' });
        const head = d === day ? '' : `<li class="day">${d}</li>`;
        day = d;
        const way = t.from || t.to ? `${esc(t.from || '?')} → ${esc(t.to || '?')}` : `${time(t.start)} yolculuğu`;
        const sc = t.stats?.score;
        const chip = sc == null ? '' : `<span class="score" style="background:${scoreColor(sc)}" aria-label="Puan ${sc}">${sc}</span>`;
        return `${head}<li data-id="${t.id}">${chip}<span class="li-main">${way}<small>${time(t.start)}–${time(t.end)}, ${D.duration(t.end - t.start)}</small></span>
          <span class="trip-sum"><b>${D.km(t.m)} km</b><small>${D.money(t.cost)} TL</small></span>
          <button class="flat" aria-label="Yolculuğu sil">✕</button></li>`;
      })
      .join('');
  }
  const shift = (n) => {
    month.setMonth(month.getMonth() + n);
    renderTrips();
  };
  $('moPrev').onclick = () => shift(-1);
  $('moNext').onclick = () => shift(1);
  $('tripList').onclick = async (e) => {
    const li = e.target.closest('li[data-id]');
    if (!li) return;
    const id = Number(li.dataset.id);
    if (!e.target.closest('button')) return openTrip(id);
    if (!confirm('Bu yolculuk defterden silinsin mi?')) return;
    await Ziro.deleteTrip({ id });
    if (shown === id) closeTrip();
    loadTrips();
  };

  // ---------- Yolculuk ayrıntısı ----------
  let shown = null;
  let speedLayer = null;
  let legend = null;
  const scoreColor = (s) => (s >= 85 ? '#2ad18b' : s >= 70 ? '#b5d334' : s >= 50 ? '#ffd23f' : '#ff7a45');
  const mins = (ms) => D.duration(Math.max(60_000, ms));
  const fact = (value, label) => `<div><b>${value}</b><small>${label}</small></div>`;

  function openTrip(id) {
    const t = trips.find((x) => x.id === id);
    if (!t) return;
    shown = id;
    const s = t.stats || {};
    const km = t.m / 1000;
    const moving = s.total ? s.total - (s.idle || 0) : t.moving;
    const time = (x) => new Date(x).toLocaleTimeString('tr-TR', { hour: '2-digit', minute: '2-digit' });
    $('tdTitle').textContent = t.from || t.to ? `${t.from || '?'} → ${t.to || '?'}` : 'Yolculuk';
    $('tdWhen').textContent = `${new Date(t.start).toLocaleDateString('tr-TR', { day: 'numeric', month: 'long', weekday: 'long' })}, ${time(t.start)}–${time(t.end)}`;
    const hasScore = s.score != null;
    $('tdScore').parentElement.hidden = !hasScore;
    if (hasScore) {
      $('tdScore').textContent = s.score;
      $('tdScore').style.background = scoreColor(s.score);
      $('tdScoreWord').textContent = D.scoreWord(s.score);
    }
    const avg = moving > 0 ? Math.round(t.m / (moving / 1000) * 3.6) : 0;
    const facts = [
      fact(`${D.km(t.m)} km`, `${D.duration(t.end - t.start)} toplam`),
      fact(`${avg} km/sa`, `ortalama, en çok ${t.max} km/sa`),
      fact(`${D.liters(t.liters)} L`, t.fuelReal ? `ölçülen, ${D.money(t.cost)} TL` : `tahmini, ${D.money(t.cost)} TL`),
    ];
    if (km > 1) facts.push(fact(`${D.liters((t.liters / km) * 100)}`, t.fuelReal ? 'L/100 km, arabadan' : 'L/100 km, tahmini'));
    if (s.ev != null) facts.push(fact(`%${s.ev}`, s.evReal ? 'motor kapalı (elektrikli) gidiş' : 'elektrikli gidiş, tahmini'));
    if (s.hardAcc != null) facts.push(fact(`${s.hardAcc} / ${s.hardBrake}`, 'sert kalkış / sert fren'));
    if (s.idle != null) facts.push(fact(mins(s.idle), `beklemede, ${s.stops || 0} duruş`));
    if (s.idleEngine != null) facts.push(fact(mins(s.idleEngine), 'dururken motor çalıştı'));
    if (s.coolantMax != null) facts.push(fact(`${s.coolantMax} °C`, 'en yüksek motor suyu'));
    if (s.voltMin != null) facts.push(fact(`${String(s.voltMin).replace('.', ',')} V`, 'en düşük akü'));
    if (s.socStart != null) facts.push(fact(`%${s.socStart} → %${s.socEnd}`, 'hibrit batarya'));
    $('tdFacts').innerHTML = facts.join('');
    const rows = D.bandRows(s);
    $('tdBands').innerHTML = rows.length
      ? rows
          .map((r) => `<div class="band"><span>${r.name}</span><span class="bar"><i style="width:${Math.max(2, r.share * 100)}%;background:${r.color}"></i></span><span>${mins(r.ms)}</span></div>`)
          .join('')
      : '<p class="muted">Bu yolculukta hız verisi yok (eski kayıt).</p>';
    const tips = s.tips || [];
    $('tdTips').innerHTML = tips.length ? tips.map((x) => `<li>${esc(x)}</li>`).join('') : '<li class="muted">Öneri yok.</li>';
    const r = D.sameRoute(trips, t);
    $('tdRoute').hidden = !r;
    if (r) {
      let text = `Bu yolu ${r.count} kez gittin: ortalama ${Math.round(r.minutes)} dk, ${D.liters(r.per100)} L/100 km. Bu sefer ${Math.round(r.thisMinutes)} dk.`;
      if (r.best && r.worst && r.worst.minutes - r.best.minutes >= 2) {
        text += ` En hızlı ${r.best.name.toLowerCase()} (ort. ${Math.round(r.best.minutes)} dk), en yavaş ${r.worst.name.toLowerCase()} (ort. ${Math.round(r.worst.minutes)} dk).`;
      }
      $('tdRoute').textContent = text;
    }
    $('tripDetail').hidden = false;
    $('tripDetail').scrollIntoView({ behavior: 'smooth', block: 'start' });
  }

  function closeTrip() {
    shown = null;
    $('tripDetail').hidden = true;
  }
  $('tdClose').onclick = closeTrip;

  function hideSpeeds() {
    speedLayer?.remove();
    legend?.remove();
    speedLayer = legend = null;
  }

  $('tdMap').onclick = async () => {
    const t = trips.find((x) => x.id === shown);
    if (!t) return;
    const { points } = await Ziro.track({ id: t.id });
    if (!points || points.length < 2) return toast('Bu yolculuğun hız izi yok (sadece son 60 yolculuk saklanır).', 4000);
    hideSpeeds();
    speedLayer = L.layerGroup();
    for (let i = 1; i < points.length; i++) {
      const [a, b] = [points[i - 1], points[i]];
      L.polyline([[a[0], a[1]], [b[0], b[1]]], { color: D.speedColor(b[2]), weight: 7, opacity: 0.95 })
        .bindTooltip(`${b[2]} km/sa`)
        .addTo(speedLayer);
    }
    speedLayer.addTo(map);
    legend = document.createElement('div');
    legend.className = 'speed-legend';
    legend.innerHTML = D.BAND_NAMES.map((n, i) => `<span><i style="background:${D.BAND_COLORS[i]}"></i>${n}</span>`).join('') + '<button>Kapat</button>';
    legend.querySelector('button').onclick = hideSpeeds;
    document.body.appendChild(legend);
    ctx.closeMenu();
    ctx.unfollow();
    map.fitBounds(L.latLngBounds(points.map((p) => [p[0], p[1]])), { padding: [40, 40] });
    toast('Çizgiye dokun: o yerdeki hızın', 3000);
  };

  // ---------- Yakıt alımları ----------
  let fills = D.loadFills();
  function renderFills() {
    const real = D.realConsumption(fills, trips);
    $('fillReal').hidden = !real;
    if (real) {
      $('fillReal').innerHTML = `Gerçek tüketim: <b>${D.liters(real.per100)} L/100 km</b> (${D.km(real.km * 1000)} km, ${real.fills} tam dolum). <button id="fillUse">Yakıt hesabında kullan</button>`;
      $('fillUse').onclick = () => {
        ctx.change({ consumption: Math.round(real.per100 * 10) / 10 });
        $('fuelUse').value = String(Math.round(real.per100 * 10) / 10).replace('.', ',');
        toast('Tamam, yeni yolculuklar bu tüketimle hesaplanacak.');
      };
    }
    $('fillList').innerHTML = [...fills]
      .sort((a, b) => b.time - a.time)
      .slice(0, 10)
      .map(
        (f) => `<li data-id="${esc(f.id)}"><span class="li-main">${D.liters(f.liters)} L${f.cost ? `, ${D.money(f.cost)} TL` : ''}<small>${new Date(f.time).toLocaleDateString('tr-TR', { day: 'numeric', month: 'long' })}${f.full ? ', depo tam' : ''}</small></span><button class="flat" aria-label="Dolumu sil">✕</button></li>`,
      )
      .join('');
  }
  $('fillAdd').onclick = () => {
    const liters = D.parseDecimal($('fillLiters').value);
    const cost = $('fillCost').value.trim() ? D.parseDecimal($('fillCost').value) : null;
    if (liters == null || liters > 200) return toast('Litreyi yaz, örneğin 32,5.');
    fills = [...fills, { id: uid(), time: Date.now(), liters, cost, full: $('fillFull').checked }];
    D.saveFills(fills);
    if (cost) {
      const price = Math.round((cost / liters) * 100) / 100;
      ctx.change({ fuelPrice: price });
      $('fuelPrice').value = String(price).replace('.', ',');
    }
    $('fillLiters').value = $('fillCost').value = '';
    toast('Dolum kaydedildi.');
    renderFills();
  };
  $('fillList').onclick = (e) => {
    if (!e.target.closest('button')) return;
    const id = e.target.closest('li').dataset.id;
    fills = fills.filter((f) => f.id !== id);
    D.saveFills(fills);
    renderFills();
  };

  // ---------- OBD ----------
  const OBD_STATES = { none: 'Adaptör seçilmedi.', off: 'Sürüş başlayınca bağlanacak.', connecting: 'Bağlanıyor…', connected: 'Bağlı ✓' };
  function showObd(st) {
    $('obdName').textContent = st.address ? st.name || st.address : '';
    $('btnPickObd').textContent = st.address ? 'Adaptörü değiştir' : 'Adaptörü seç';
    $('obdState').textContent = OBD_STATES[st.state] || st.message || '';
    const l = st.live;
    $('obdLive').hidden = !l;
    if (l) {
      $('obdLive').innerHTML = [
        l.kmh != null && fact(`${l.kmh} km/sa`, 'hız'),
        l.rpm != null && fact(l.rpm < 100 ? 'Kapalı' : `${l.rpm} d/dk`, 'benzin motoru'),
        l.lph != null && fact(`${String(l.lph).replace('.', ',')} L/sa`, 'anlık yakıt'),
        l.coolant != null && fact(`${l.coolant} °C`, 'motor suyu'),
        l.volt != null && fact(`${String(l.volt).replace('.', ',')} V`, '12 V akü'),
        l.soc != null && fact(`%${l.soc}`, 'hibrit batarya'),
      ]
        .filter(Boolean)
        .join('');
    }
    const codes = st.codes || [];
    $('obdCodes').hidden = !codes.length && !st.mil;
    $('obdCodes').innerHTML =
      (st.mil ? '<p class="note">⚠️ Motor arıza lambası yanıyor.</p>' : '') +
      codes.map((c) => `<div class="obd-code"><b>${esc(c.code)}</b>${esc(c.text)}</div>`).join('');
  }
  const loadObd = () => Ziro.obdStatus().then(showObd).catch(() => {});
  Ziro.addListener('obd', showObd);
  $('btnPickObd').onclick = async () => {
    let res;
    try {
      res = await Ziro.listDevices();
    } catch (e) {
      return toast(e.message || 'Bluetooth listesi alınamadı', 5000);
    }
    const list = $('obdList');
    list.innerHTML = res.devices.length
      ? res.devices
          .map((d) => `<label class="check"><input type="radio" name="obdDev" value="${esc(d.address)}" data-name="${esc(d.name)}" ${d.obd ? 'checked' : ''} /> ${esc(d.name)}</label>`)
          .join('') +
        '<label class="check"><input type="radio" name="obdDev" value="" /> OBD kullanma</label><button id="btnSaveObd" class="primary">Kaydet</button>'
      : '<p class="muted">Eşleşmiş Bluetooth cihazı yok. Önce adaptörü telefonun Bluetooth ayarlarından eşleştir (adı genelde OBDII ya da V-LINK).</p>';
    list.hidden = false;
    const save = $('btnSaveObd');
    if (save) {
      save.onclick = async () => {
        const pick = list.querySelector('input:checked');
        const st = await Ziro.setObd({ address: pick?.value || '', name: pick?.dataset.name || '' });
        list.hidden = true;
        showObd(st);
        toast(st.address ? 'Tamam. Sürüş başlayınca Ziro adaptöre bağlanacak.' : 'OBD kapatıldı.', 4000);
      };
    }
  };
  $('btnObdCodes').onclick = async () => {
    try {
      await Ziro.obdReadCodes();
      toast('Arıza kodları okunuyor…');
    } catch (e) {
      toast(e.message, 5000);
    }
  };

  // ---------- Araba nerede ----------
  function renderPark() {
    $('parkCard').hidden = $('btnCar').hidden = !park;
    parkMarker?.remove();
    parkMarker = null;
    if (!park) return;
    $('parkName').textContent = park.name || 'Haritadaki yerde';
    $('parkTime').textContent = new Date(park.time).toLocaleString('tr-TR', { day: 'numeric', month: 'long', hour: '2-digit', minute: '2-digit' });
    parkMarker = L.marker([park.lat, park.lng], {
      icon: L.divIcon({ className: 'pt', html: '<div class="park-pin">🚗</div>', iconSize: [44, 44], iconAnchor: [22, 22] }),
      title: 'Araba burada',
      zIndexOffset: 700,
    })
      .addTo(map)
      .on('click', showCar);
  }
  function showCar() {
    ctx.closeMenu();
    ctx.unfollow();
    map.setView([park.lat, park.lng], 17);
    toast(`Araba burada${park.name ? `: ${park.name}` : ''}`, 4000);
  }
  const act = (action) => Ziro.park({ action }).catch((e) => toast(e.message));
  $('btnCar').onclick = showCar;
  $('parkMap').onclick = showCar;
  $('parkWalk').onclick = () => act('walk');
  $('parkShare').onclick = () => act('share');
  $('parkClear').onclick = async () => {
    await act('clear');
    loadTrips();
  };
  Ziro.addListener('trips', loadTrips);

  // ---------- Kurulum eksikse söyle ----------
  async function refreshSetup() {
    const st = await Ziro.status();
    const noCar = !st.cars.length || !st.autoStart;
    $('setupCard').hidden = !noCar && st.backgroundLocation;
    $('setupText').textContent = noCar
      ? 'Arabanı seç: Bluetooth\'a bağlanınca Ziro kendiliğinden başlasın, özeti okusun, yolculuğu yazsın.'
      : 'Telefon cebindeyken başlayabilmesi için konum izni "Her zaman izin ver" olmalı.';
    $('setupBtn').textContent = noCar ? 'Arabamı seç' : 'İzni ayarla';
    $('setupBtn').onclick = noCar ? ctx.pickCar : ctx.askBackground;
  }

  function refresh() {
    renderTasks();
    loadDigest();
    loadTrips();
    loadObd();
    refreshSetup();
    Ziro.digestControl({ action: 'state' }).then(showDigest);
  }
  setWhen('today');
  refresh();
  return { refresh, refreshSetup, tasks: () => tasks };
}
