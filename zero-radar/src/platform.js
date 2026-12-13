// Web ile Android uygulaması arasındaki farkları tek yerde toplar.
// Uygulamada (Capacitor) yerel eklentiler, tarayıcıda Web API'leri kullanılır.
import { Capacitor, registerPlugin } from '@capacitor/core';
import { TextToSpeech } from '@capacitor-community/text-to-speech';
import { SpeechRecognition } from '@capacitor-community/speech-recognition';
import { KeepAwake } from '@capacitor-community/keep-awake';

export const isNative = Capacitor.isNativePlatform();
// Yerel sürüş servisi (android/app/src/main/java/com/zerosoft/zeroradar/ZiroPlugin.java)
export const Ziro = registerPlugin('Ziro');

// ---------- Konum ----------
let webWatchId = null;
let nativeHandles = [];

/**
 * Uygulamada: yerel sürüş servisinin olaylarını dinler (servis kendi konuşur).
 * handlers: { onFix, onAlert, onState }
 */
export async function attachNative(handlers) {
  await detachNative();
  nativeHandles = await Promise.all([
    Ziro.addListener('fix', (f) => handlers.onFix?.({ ...f, accuracy: null })),
    Ziro.addListener('alert', (a) => handlers.onAlert?.(a)),
    Ziro.addListener('state', (s) => handlers.onState?.(s.running)),
  ]);
}

async function detachNative() {
  for (const h of nativeHandles) await h.remove();
  nativeHandles = [];
}

/** Konum takibini başlatır. Web: tarayıcı konumu. Uygulama: yerel sürüş servisi. */
export async function startLocation(cb, onError, handlers = {}) {
  if (isNative) {
    await attachNative({ ...handlers, onFix: cb });
    try {
      await Ziro.start();
    } catch (e) {
      onError?.({ code: e.code || e.message, message: e.message });
    }
    return;
  }
  if (!('geolocation' in navigator)) {
    onError?.({ message: 'Bu tarayıcı konum desteklemiyor.' });
    return;
  }
  webWatchId = navigator.geolocation.watchPosition(
    (pos) =>
      cb({
        lat: pos.coords.latitude,
        lng: pos.coords.longitude,
        speed: pos.coords.speed,
        heading: pos.coords.heading,
        accuracy: pos.coords.accuracy,
        time: pos.timestamp || Date.now(),
      }),
    (err) => onError?.(err),
    { enableHighAccuracy: true, maximumAge: 1000, timeout: 20000 },
  );
}

export async function stopLocation() {
  if (isNative) {
    // Dinleyiciler açık kalır: araba bağlanınca servis kendiliğinden başlarsa ekran da haber alır.
    try {
      await Ziro.stop();
    } catch {}
  }
  if (webWatchId != null) {
    navigator.geolocation.clearWatch(webWatchId);
    webWatchId = null;
  }
}

/** Noktaları ve ayarları yerel servise kopyalar (uygulama kapalıyken de bilsin). */
export async function syncNative(points, settings) {
  if (!isNative) return;
  try {
    await Ziro.syncData({ points: JSON.stringify(points), settings: JSON.stringify(settings) });
  } catch (e) {
    console.warn('syncData', e);
  }
}

/** Tek seferlik konum (haritayı ortalamak için). */
export function getCurrentLocation() {
  return new Promise((resolve, reject) => {
    if (!('geolocation' in navigator)) return reject(new Error('no geolocation'));
    navigator.geolocation.getCurrentPosition(
      (p) => resolve({ lat: p.coords.latitude, lng: p.coords.longitude }),
      reject,
      { enableHighAccuracy: true, timeout: 15000, maximumAge: 30000 },
    );
  });
}

// ---------- Konuşma (TTS) ----------
let trVoice = null;
function pickVoice() {
  if (!('speechSynthesis' in window)) return null;
  const voices = speechSynthesis.getVoices();
  trVoice = voices.find((v) => v.lang?.toLowerCase().startsWith('tr')) || null;
  return trVoice;
}
if (!isNative && 'speechSynthesis' in window) {
  pickVoice();
  speechSynthesis.onvoiceschanged = pickVoice;
}

export async function say(text, { interrupt = true } = {}) {
  if (isNative) {
    try {
      if (interrupt) await TextToSpeech.stop();
      await TextToSpeech.speak({ text, lang: 'tr-TR', rate: 1.0, volume: 1.0 });
    } catch (e) {
      console.warn('TTS hatası', e);
    }
    return;
  }
  if (!('speechSynthesis' in window)) return;
  if (interrupt) speechSynthesis.cancel();
  const u = new SpeechSynthesisUtterance(text);
  u.lang = 'tr-TR';
  if (trVoice || pickVoice()) u.voice = trVoice;
  u.rate = 1;
  // Konuşma bitince (ya da en geç 8 sn sonra) tamamlanır.
  await new Promise((resolve) => {
    const t = setTimeout(resolve, Math.min(8000, 1500 + text.length * 90));
    u.onend = u.onerror = () => {
      clearTimeout(t);
      resolve();
    };
    speechSynthesis.speak(u);
  });
}

// Kısa "bip" sesi (limitin altındayken sessiz mod için).
let audioCtx = null;
export function chime() {
  if (isNative) return say('Kamera.', { interrupt: false });
  try {
    audioCtx = audioCtx || new (window.AudioContext || window.webkitAudioContext)();
    const t = audioCtx.currentTime;
    for (const [i, f] of [880, 1320].entries()) {
      const o = audioCtx.createOscillator();
      const g = audioCtx.createGain();
      o.frequency.value = f;
      g.gain.setValueAtTime(0.0001, t + i * 0.18);
      g.gain.exponentialRampToValueAtTime(0.4, t + i * 0.18 + 0.02);
      g.gain.exponentialRampToValueAtTime(0.0001, t + i * 0.18 + 0.16);
      o.connect(g).connect(audioCtx.destination);
      o.start(t + i * 0.18);
      o.stop(t + i * 0.18 + 0.17);
    }
  } catch {}
}

/** Kameraya yaklaşırken "dıt dıt dıt" (web; uygulamada yerel servis çalar). */
export function beeps(n = 3) {
  try {
    audioCtx = audioCtx || new (window.AudioContext || window.webkitAudioContext)();
    const t = audioCtx.currentTime;
    for (let i = 0; i < n; i++) {
      const o = audioCtx.createOscillator();
      const g = audioCtx.createGain();
      o.type = 'square';
      o.frequency.value = 1400;
      const s = t + i * 0.22;
      g.gain.setValueAtTime(0.0001, s);
      g.gain.exponentialRampToValueAtTime(0.25, s + 0.01);
      g.gain.exponentialRampToValueAtTime(0.0001, s + 0.13);
      o.connect(g).connect(audioCtx.destination);
      o.start(s);
      o.stop(s + 0.14);
    }
  } catch {}
}

/** iOS/Chrome sesi ilk dokunuşta açar; sürüş başlarken çağrılır. */
export function unlockAudio() {
  if (isNative) return;
  try {
    audioCtx = audioCtx || new (window.AudioContext || window.webkitAudioContext)();
    audioCtx.resume();
  } catch {}
}

// ---------- Dinleme (Ziro) ----------
export function canListen() {
  if (isNative) return true;
  return !!(window.SpeechRecognition || window.webkitSpeechRecognition);
}

/** Tek bir cümle dinler, tanınan metin(ler)i döner. */
export async function listenOnce() {
  if (isNative) {
    const perm = await SpeechRecognition.checkPermissions();
    if (perm.speechRecognition !== 'granted') {
      const r = await SpeechRecognition.requestPermissions();
      if (r.speechRecognition !== 'granted') throw new Error('Mikrofon izni verilmedi');
    }
    const res = await SpeechRecognition.start({
      language: 'tr-TR',
      maxResults: 3,
      partialResults: false,
      popup: false,
    });
    return res.matches || [];
  }
  const SR = window.SpeechRecognition || window.webkitSpeechRecognition;
  if (!SR) throw new Error('Bu tarayıcı sesli komut desteklemiyor (Chrome kullanın).');
  return new Promise((resolve, reject) => {
    const rec = new SR();
    rec.lang = 'tr-TR';
    rec.maxAlternatives = 3;
    rec.interimResults = false;
    let done = false;
    rec.onresult = (e) => {
      done = true;
      resolve(Array.from(e.results[0]).map((a) => a.transcript));
    };
    rec.onerror = (e) => {
      done = true;
      reject(new Error(e.error === 'not-allowed' ? 'Mikrofon izni verilmedi' : 'Anlayamadım'));
    };
    rec.onend = () => {
      if (!done) resolve([]);
    };
    rec.start();
  });
}

// ---------- Ekranı açık tutma ----------
let wakeLock = null;
async function requestWakeLock() {
  try {
    wakeLock = await navigator.wakeLock?.request('screen');
  } catch {}
}
function onVisibility() {
  if (document.visibilityState === 'visible' && wakeLock !== null) requestWakeLock();
}

export async function keepScreenOn(on) {
  if (isNative) {
    try {
      on ? await KeepAwake.keepAwake() : await KeepAwake.allowSleep();
    } catch {}
    return;
  }
  if (on) {
    await requestWakeLock();
    document.addEventListener('visibilitychange', onVisibility);
  } else {
    document.removeEventListener('visibilitychange', onVisibility);
    try {
      await wakeLock?.release();
    } catch {}
    wakeLock = null;
  }
}
