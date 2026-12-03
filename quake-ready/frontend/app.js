const $ = (s, el = document) => el.querySelector(s);
const esc = (s) => String(s).replace(/[&<>"']/g, (c) => ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;" }[c]));

async function api(path, body) {
  const r = await fetch(path, body ? { method: "POST", headers: { "Content-Type": "application/json" }, body: JSON.stringify(body) } : {});
  if (!r.ok) throw new Error(await r.text());
  return r.json();
}

function formData(form) {
  const out = {};
  for (const el of form.elements) {
    if (!el.name) continue;
    if (el.type === "checkbox") out[el.name] = el.checked;
    else if (el.type === "number") out[el.name] = Number(el.value || 0);
    else out[el.name] = el.value;
  }
  return out;
}

// ── tabs ──
document.querySelectorAll("nav button").forEach((b) =>
  b.addEventListener("click", () => {
    document.querySelectorAll("nav button").forEach((x) => x.classList.toggle("active", x === b));
    document.querySelectorAll(".tab").forEach((t) => t.classList.toggle("active", t.id === "tab-" + b.dataset.tab));
  })
);

// ── Building Check ──
const buildingForm = $("#building");

api("/api/cities").then((cities) => {
  const sel = $("#city");
  const all = Object.entries(cities).flatMap(([hz, list]) => list.map((c) => [c, hz])).sort((a, b) => a[0].localeCompare(b[0], "tr"));
  sel.innerHTML = `<option value="">Other / not sure</option>` + all.map(([c, hz]) => `<option value="${hz}" ${c === "İstanbul" ? "selected" : ""}>${esc(c)}</option>`).join("");
  sel.addEventListener("change", () => { if (sel.value) buildingForm.hazard.value = sel.value; });
});

buildingForm.addEventListener("submit", async (e) => {
  e.preventDefault();
  const res = await api("/api/assess", formData(buildingForm));
  renderResult(res);
});

function renderResult(r) {
  const pos = Math.max(0, Math.min(100, ((r.score - 20) / (140 - 20)) * 100)); // 20..140 mapped onto the bar
  const sign = (p) => (p > 0 ? "+" + p : p);
  $("#result").classList.remove("placeholder");
  $("#result").innerHTML = `
    <div class="gauge">
      <div class="score" style="color:${r.band.color}">${r.score}</div>
      <div class="band" style="background:${r.band.color}">${esc(r.band.label)}</div>
    </div>
    <div class="bar"><i style="left:${pos}%"></i></div>
    <div class="barlabels"><span>Very high</span><span>High</span><span>Moderate</span><span>Lower risk</span></div>
    <h3 style="margin-top:16px">Why this score?</h3>
    <ul class="factors">
      <li class="base"><span>${esc(r.base_label)}</span><b>${r.base}</b></li>
      ${r.factors.map((f) => `<li class="${f.points < 0 ? "neg" : "pos"}"><span>${esc(f.label)}</span><b>${sign(f.points)}</b></li>`).join("")}
    </ul>
    ${r.notes.map((n) => `<div class="note">${esc(n)}</div>`).join("")}
    <h3>What to do next</h3>
    <ol class="actions">${r.actions.map((a) => `<li>${esc(a)}</li>`).join("")}</ol>
    <p class="muted small">⚠️ Screening only, based on visible features. Only a licensed structural engineer with concrete tests can say whether a building is safe.</p>`;
  if (window.innerWidth < 860) $("#result").scrollIntoView({ behavior: "smooth" });
}

// ── Emergency Kit ──
const householdForm = $("#household");
const KIT_KEY = "quakeready-kit";
const saved = JSON.parse(localStorage.getItem(KIT_KEY) || '{"household":null,"done":{}}');
if (saved.household) for (const [k, v] of Object.entries(saved.household)) {
  const el = householdForm.elements[k];
  if (el) el.type === "checkbox" ? (el.checked = v) : (el.value = v);
}

async function loadKit() {
  saved.household = formData(householdForm);
  const groups = await api("/api/kit", saved.household);
  localStorage.setItem(KIT_KEY, JSON.stringify(saved));
  $("#kit").innerHTML = groups.map((g) => `
    <div class="box"><h3>${esc(g.title)}</h3>
      ${g.items.map((it) => {
        const id = it.split(":")[0].split("(")[0].trim(); // stable key even when quantities change
        return `<label class="check ${saved.done[id] ? "done" : ""}"><input type="checkbox" data-id="${esc(id)}" ${saved.done[id] ? "checked" : ""}> <span>${esc(it)}</span></label>`;
      }).join("")}
    </div>`).join("");
  updateProgress();
}

function updateProgress() {
  const boxes = [...document.querySelectorAll("#kit input")];
  const done = boxes.filter((b) => b.checked).length;
  const pct = boxes.length ? Math.round((done / boxes.length) * 100) : 0;
  $("#progress").innerHTML = `Your bag is ${pct}% ready (${done}/${boxes.length})<div class="pbar"><i style="width:${pct}%"></i></div>`;
}

$("#kit").addEventListener("change", (e) => {
  const id = e.target.dataset.id;
  if (!id) return;
  saved.done[id] = e.target.checked;
  e.target.closest("label").classList.toggle("done", e.target.checked);
  localStorage.setItem(KIT_KEY, JSON.stringify(saved));
  updateProgress();
});
householdForm.addEventListener("submit", (e) => { e.preventDefault(); loadKit(); });
loadKit();

// ── Assistant ──
const SUGGEST = [
  "What should I do during an earthquake?",
  "What if I'm trapped under rubble?",
  "How do I apply for a risky building assessment?",
  "What is a soft story?",
  "Where is my assembly area?",
  "Should I stand in a doorway?",
];
$("#suggest").innerHTML = SUGGEST.map((s) => `<button type="button">${esc(s)}</button>`).join("");
$("#suggest").addEventListener("click", (e) => { if (e.target.tagName === "BUTTON") ask(e.target.textContent); });

function addMsg(cls, html) {
  const div = document.createElement("div");
  div.className = "msg " + cls;
  div.innerHTML = html;
  $("#messages").appendChild(div);
  $("#messages").scrollTop = $("#messages").scrollHeight;
  return div;
}

async function ask(question) {
  if (!question.trim()) return;
  addMsg("user", esc(question));
  const pending = addMsg("bot", "…");
  try {
    const r = await api("/api/ask", { question, use_llm: $("#usellm").checked });
    const src = r.sources.length ? `Sources: ${r.sources.map((s) => `${esc(s.q)} (${s.score})`).join(" · ")}` : "";
    pending.innerHTML = `${esc(r.answer)}<div class="meta">Mode: ${esc(r.mode)}${src ? " — " + src : ""}</div>`;
  } catch (err) {
    pending.textContent = "Error: " + err.message;
  }
}

$("#askform").addEventListener("submit", (e) => {
  e.preventDefault();
  ask($("#q").value);
  $("#q").value = "";
});
addMsg("bot", "Hi! I'm QuakeReady. Ask me anything about staying safe in an earthquake — or pick a question below.");
