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
        return `${head}<li data-id="${t.id}"><span class="li-main">${way}<small>${time(t.start)}–${time(t.end)}, ${D.duration(t.end - t.start)}</small></span>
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
    if (!e.target.closest('button') || !confirm('Bu yolculuk defterden silinsin mi?')) return;
    await Ziro.deleteTrip({ id: Number(e.target.closest('li').dataset.id) });
    loadTrips();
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
    refreshSetup();
    Ziro.digestControl({ action: 'state' }).then(showDigest);
  }
  setWhen('today');
  refresh();
  return { refresh, refreshSetup, tasks: () => tasks };
}
