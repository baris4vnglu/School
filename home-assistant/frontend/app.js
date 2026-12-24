const $ = (id) => document.getElementById(id);
const T = {
  tr: {
    title: "Ne yapmak istiyorsun?", which: "Alet", auto: "Fotoğraftan bul", photo: "Kontrol panelinin fotoğrafı",
    drop: "Fotoğraf çek veya seç", removePhoto: "Fotoğrafı kaldır", samples: "Örnek:", need: "İhtiyacın",
    needHint: "ör. beyaz pamuklu gömlekte kahve lekesi var", automatic: "Otomatik", go: "Ayarları öner", busy: "Hazırlanıyor…",
    emptyTitle: "Bir örnekle dene:", myHome: "Evim", homeHint: "Öneriler buna göre değişir. Bu bilgiler yalnız bu tarayıcıda saklanır.",
    watts: "Mikrodalga gücü (watt)", water: "Su sertliği", soft: "Yumuşak", medium: "Orta", hard: "Sert (kireçli)",
    sensitive: "Hassas cilt veya bebek var", eco: "Elektrik tasarrufu öncelikli", key: "Gemini API anahtarı (isteğe bağlı)",
    keyHint: "Anahtar girersen fotoğraf ve yazdıkların Google'a gönderilir. Boş bırakırsan bilgisayarındaki Ollama kullanılır.",
    save: "Kaydet", steps: "Adımlar", tips: "İpuçları", warnings: "Dikkat", panel: "Panelindeki tuşlar", understood: "Buna göre hazırlandı:",
    fix: "Yanlışsa formdaki seçimleri değiştirip tekrar bas.", aiGemini: "Yapay zeka: Gemini", aiOllama: "Yapay zeka: Ollama (yerel)", aiOff: "Yapay zeka kapalı, kurallarla çalışıyor",
    chatTitle: "Takıldığın yeri sor", chatHint: "ör. Kısa program olur mu?", send: "Sor", offline: "Sunucuya ulaşılamadı. Uygulama hâlâ çalışıyor mu?",
    badPhoto: "Bu fotoğraf açılamadı. JPG veya PNG dene.", nothing: "Bir alet seç, fotoğraf ekle veya ihtiyacını yaz.",
    examples: ["Beyaz pamuklu gömlekte kahve lekesi var, nasıl yıkayayım?", "1 kg donmuş kıymayı mikrodalgada çözdüreceğim", "Yazın buzdolabı çok dolu, yeterince soğutmuyor"],
  },
  en: {
    title: "What do you want to do?", which: "Appliance", auto: "Find from photo", photo: "Photo of the control panel",
    drop: "Take or choose a photo", removePhoto: "Remove photo", samples: "Sample:", need: "What you need",
    needHint: "e.g. coffee stain on a white cotton shirt", automatic: "Automatic", go: "Suggest settings", busy: "Working…",
    emptyTitle: "Try an example:", myHome: "My home", homeHint: "Suggestions adapt to this. It is stored only in this browser.",
    watts: "Microwave power (watts)", water: "Water hardness", soft: "Soft", medium: "Medium", hard: "Hard (limescale)",
    sensitive: "Sensitive skin or a baby at home", eco: "Saving energy comes first", key: "Gemini API key (optional)",
    keyHint: "With a key, the photo and your text are sent to Google. Leave it empty to use Ollama on your own computer.",
    save: "Save", steps: "Steps", tips: "Tips", warnings: "Watch out", panel: "Buttons on your panel", understood: "Prepared for:",
    fix: "If that is wrong, change the choices in the form and try again.", aiGemini: "AI: Gemini", aiOllama: "AI: Ollama (local)", aiOff: "AI is off, using rules only",
    chatTitle: "Ask a follow-up", chatHint: "e.g. Can I use the quick programme?", send: "Ask", offline: "Cannot reach the server. Is the app still running?",
    badPhoto: "This photo could not be opened. Try a JPG or PNG.", nothing: "Pick an appliance, add a photo or write what you need.",
    examples: ["Coffee stain on a white cotton shirt, how do I wash it?", "Defrost 1 kg of frozen mince in the microwave", "It is summer, the fridge is very full and not cooling enough"],
  },
};
const ICONS = {
  auto: '<path d="M4 8V5a1 1 0 0 1 1-1h3M16 4h3a1 1 0 0 1 1 1v3M20 16v3a1 1 0 0 1-1 1h-3M8 20H5a1 1 0 0 1-1-1v-3"/><circle cx="12" cy="12" r="3.5"/>',
  washer: '<rect x="4" y="3" width="16" height="18" rx="2"/><path d="M4 7.5h16M7 5.3h2"/><circle cx="12" cy="14" r="4.3"/><path d="M8.2 14.6c1.3-1 2.5 1 3.8 0s2.5 1 3.8 0"/>',
  microwave: '<rect x="2.5" y="5" width="19" height="14" rx="2"/><rect x="5" y="8" width="10.5" height="8" rx="1"/><path d="M18.5 9v.01M18.5 12v.01M18.5 15v.01"/>',
  fridge: '<rect x="6" y="2.5" width="12" height="19" rx="2"/><path d="M6 9.5h12M9 5.5v1.8M9 12v3.5"/>',
  dishwasher: '<rect x="4" y="3" width="16" height="18" rx="2"/><path d="M4 7.5h16M7 5.3h.01M10 5.3h.01"/><path d="M8 11v4.5M12 11v4.5M16 11v4.5M7 17.5h10"/>',
  oven: '<rect x="3.5" y="3" width="17" height="18" rx="2"/><path d="M3.5 8h17M7 5.5h.01M12 5.5h.01M17 5.5h.01"/><rect x="6.5" y="11" width="11" height="6.5" rx="1"/>',
};

let lang = localStorage.lang || (navigator.language.startsWith("tr") ? "tr" : "en");
let catalog = {}, photo = null, chosen = {}, guide = null, fresh = false, chatLog = [];
const store = { profile: JSON.parse(localStorage.profile || "{}"), get key() { return localStorage.geminiKey || ""; } };
const headers = () => ({ "Content-Type": "application/json", ...(store.key && { "X-Gemini-Key": store.key }) });
const esc = (s) => String(s ?? "").replace(/[&<>"']/g, (c) => `&#${c.charCodeAt()};`);
const rich = (s) => esc(s).replace(/\*\*(.+?)\*\*/g, "<strong>$1</strong>");
const picked = () => document.querySelector("[name=appliance]:checked")?.value || "auto";

function showText() {
  document.documentElement.lang = lang;
  document.querySelectorAll("[data-t]").forEach((el) => (el.textContent = T[lang][el.dataset.t]));
  $("lang").textContent = lang === "tr" ? "English" : "Türkçe";
  $("text").placeholder = T[lang].needHint;
  $("question").placeholder = T[lang].chatHint;
  $("go").textContent = T[lang].go;
  for (const o of $("water").options) o.textContent = T[lang][o.value];
  const now = picked();
  $("appliances").innerHTML = ["auto", ...Object.keys(catalog)].map((a) => `<label>
    <input type="radio" name="appliance" value="${a}" ${a === now ? "checked" : ""}>
    <svg viewBox="0 0 24 24" aria-hidden="true">${ICONS[a]}</svg>${a === "auto" ? T[lang].auto : catalog[a].name[lang]}</label>`).join("");
  $("samples").innerHTML = esc(T[lang].samples) + ["washer", "microwave", "fridge"].map((a) =>
    ` <button type="button" class="link" data-sample="${a}">${esc(catalog[a].name[lang])}</button>`).join("");
  $("examples").innerHTML = T[lang].examples.map((e) => `<li><button type="button">${esc(e)}</button></li>`).join("");
  showFields();
  checkAI();
}

/* In "find from photo" mode the choices appear once we know which appliance it is. */
function showFields() {
  const known = fresh ? guide : null;
  const a = picked() === "auto" ? known?.appliance : picked();
  const now = known?.appliance === a ? known?.needs : {};
  const automatic = (key, f) => T[lang].automatic + (now?.[key] && !chosen[key] ? `: ${f.options?.[now[key]][lang] ?? now[key]}` : "");
  $("fields").innerHTML = !a ? "" : Object.entries(catalog[a].fields).map(([key, f]) => {
    const value = chosen[key] ?? "";
    const input = f.options
      ? `<select data-field="${key}"><option value="">${esc(automatic(key, f))}</option>${Object.entries(f.options).map(([v, l]) =>
          `<option value="${v}" ${v === value ? "selected" : ""}>${esc(l[lang])}</option>`).join("")}</select>`
      : `<input data-field="${key}" type="number" min="${f.min}" max="${f.max}" value="${esc(value)}" placeholder="${esc(automatic(key, f))}">`;
    return `<label><span class="label">${esc(f.label[lang])}</span>${input}</label>`;
  }).join("");
}

async function checkAI() {
  try {
    const { ai } = await (await fetch("/api/health", { headers: headers() })).json();
    $("ai").className = ai ? "ai on" : "ai";
    $("ai").textContent = T[lang][ai === "gemini" ? "aiGemini" : ai ? "aiOllama" : "aiOff"];
  } catch { $("ai").textContent = ""; }
}

/* A new photo or request makes the old choices meaningless. */
function forget() { if (picked() === "auto" && fresh) { chosen = {}; fresh = false; showFields(); } }

function fail(message) { $("error").textContent = message; $("error").hidden = !message; }

/* Shrink the photo in the browser: faster upload, and enough detail to read a panel. */
async function setPhoto(blob) {
  fail(""); forget();
  try {
    const img = await createImageBitmap(blob);
    const k = Math.min(1, 1400 / Math.max(img.width, img.height));
    const c = Object.assign(document.createElement("canvas"), { width: img.width * k, height: img.height * k });
    c.getContext("2d").drawImage(img, 0, 0, c.width, c.height);
    photo = c.toDataURL("image/jpeg", 0.85);
  } catch { return fail(T[lang].badPhoto); }
  $("preview").src = photo;
  $("preview").hidden = $("removePhoto").hidden = false;
  $("dropText").hidden = true;
}
function clearPhoto() {
  photo = null; $("file").value = "";
  $("preview").hidden = $("removePhoto").hidden = true;
  $("dropText").hidden = false;
}

async function ask(event) {
  event?.preventDefault();
  const text = $("text").value.trim(), appliance = picked();
  if (!text && !photo && appliance === "auto") return fail(T[lang].nothing);
  fail(""); $("go").disabled = true; $("go").textContent = T[lang].busy;
  try {
    const r = await fetch("/api/guide", { method: "POST", headers: headers(),
      body: JSON.stringify({ lang, appliance, text, image: photo, needs: chosen, profile: store.profile }) });
    const data = await r.json();
    if (!r.ok) return fail(typeof data.detail === "string" ? data.detail : T[lang].offline);
    guide = data; fresh = true; chatLog = [];
    showGuide();
    if (matchMedia("(max-width: 860px)").matches) $("result").scrollIntoView({ behavior: "smooth" });
  } catch { fail(T[lang].offline); }
  finally { $("go").disabled = false; $("go").textContent = T[lang].go; }
}

function showGuide() {
  const g = guide, a = catalog[g.appliance], t = T[lang];
  const needs = Object.entries(g.needs).map(([k, v]) => a.fields[k].options?.[v][lang] ?? `${v} g`).join(", ");
  $("guide").innerHTML = `
    <div><h2>${esc([g.brand, a.name[lang]].filter(Boolean).join(" · "))}</h2>
      <p class="understood">${t.understood} ${esc(needs)}. ${t.fix}</p></div>
    ${g.notices.map((n) => `<p class="notice">${esc(n)}</p>`).join("")}
    <dl class="screen">${g.settings.map((s) => `<div><dt>${esc(s.label)}</dt>
      <dd><span class="value ${s.value.length > 14 ? "long" : ""}">${esc(s.value)}</span>
      ${s.control || s.set_to ? `<span class="control">${esc([...new Set([s.control, s.set_to])].filter(Boolean).join(" → "))}</span>` : ""}
      <span class="why">${esc(s.why)}</span></dd></div>`).join("")}</dl>
    <div><h3>${t.steps}</h3><ol class="steps">${g.steps.map((s) =>
      `<li><label><input type="checkbox"><span>${rich(s)}</span></label></li>`).join("")}</ol></div>
    ${g.warnings.length ? `<div class="warnings"><h3>⚠ ${t.warnings}</h3><ul>${g.warnings.map((w) => `<li>${rich(w)}</li>`).join("")}</ul></div>` : ""}
    ${g.tips.length ? `<div><h3>${t.tips}</h3><ul class="tips">${g.tips.map((w) => `<li>${rich(w)}</li>`).join("")}</ul></div>` : ""}
    ${g.controls.length ? `<details><summary>${t.panel} (${g.controls.length})</summary><table>${g.controls.map((c) =>
      `<tr><td>${esc(c.name)}</td><td>${esc(c.meaning)}</td></tr>`).join("")}</table></details>` : ""}`;
  showFields();
  $("empty").hidden = true; $("guide").hidden = false;
  $("chat").hidden = !g.source; $("log").innerHTML = "";
}

async function sendChat(event) {
  event.preventDefault();
  const q = $("question").value.trim(), button = $("chat").querySelector("button");
  if (!q || button.disabled) return;
  $("question").value = ""; button.disabled = true;
  chatLog.push({ role: "user", content: q });
  $("log").insertAdjacentHTML("beforeend", `<p class="me">${esc(q)}</p><p>…</p>`);
  const out = $("log").lastElementChild;
  let answer = "";
  try {
    const r = await fetch("/api/chat", { method: "POST", headers: headers(), body: JSON.stringify({ lang, guide, messages: chatLog.slice(-20) }) });
    if (!r.ok) throw new Error();
    const reader = r.body.getReader(), decoder = new TextDecoder();
    for (let part; !(part = await reader.read()).done; ) out.innerHTML = rich((answer += decoder.decode(part.value, { stream: true })));
    chatLog.push({ role: "assistant", content: answer.slice(0, 4000) || "…" });
  } catch { out.textContent = T[lang].offline; chatLog.pop(); }
  button.disabled = false;
}

$("form").onsubmit = ask;
$("chat").onsubmit = sendChat;
$("file").onchange = (e) => e.target.files[0] && setPhoto(e.target.files[0]);
$("removePhoto").onclick = () => { forget(); clearPhoto(); };
$("text").oninput = forget;
$("drop").ondragover = (e) => { e.preventDefault(); $("drop").classList.add("over"); };
$("drop").ondragleave = () => $("drop").classList.remove("over");
$("drop").ondrop = (e) => { e.preventDefault(); $("drop").classList.remove("over"); e.dataTransfer.files[0] && setPhoto(e.dataTransfer.files[0]); };
$("appliances").onchange = () => { chosen = {}; showFields(); };
$("fields").onchange = (e) => { const k = e.target.dataset.field; e.target.value ? (chosen[k] = e.target.value) : delete chosen[k]; };
$("samples").onclick = async (e) => e.target.dataset.sample && setPhoto(await (await fetch(`/static/samples/${e.target.dataset.sample}.png`)).blob());
$("examples").onclick = (e) => { if (e.target.tagName === "BUTTON") { forget(); $("text").value = e.target.textContent; ask(); } };
$("lang").onclick = () => { lang = localStorage.lang = lang === "tr" ? "en" : "tr"; showText(); if (fresh) ask(); };
$("openHome").onclick = () => {
  $("watts").value = store.profile.watts ?? 800; $("water").value = store.profile.water ?? "medium";
  $("sensitive").checked = !!store.profile.sensitive; $("eco").checked = !!store.profile.eco; $("key").value = store.key;
  $("home").showModal();
};
$("home").querySelector("form").onsubmit = () => {
  store.profile = { watts: +$("watts").value || 800, water: $("water").value, sensitive: $("sensitive").checked, eco: $("eco").checked };
  localStorage.profile = JSON.stringify(store.profile);
  $("key").value.trim() ? (localStorage.geminiKey = $("key").value.trim()) : localStorage.removeItem("geminiKey");
  checkAI();
};

fetch("/api/appliances").then((r) => r.json()).then((c) => { catalog = c; showText(); });
