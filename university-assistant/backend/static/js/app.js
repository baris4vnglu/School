"use strict";

const DAYS = [
  ["Monday", "Pazartesi"], ["Tuesday", "Salı"], ["Wednesday", "Çarşamba"],
  ["Thursday", "Perşembe"], ["Friday", "Cuma"],
];
const MONTHS = ["Ocak", "Şubat", "Mart", "Nisan", "Mayıs", "Haziran", "Temmuz",
  "Ağustos", "Eylül", "Ekim", "Kasım", "Aralık"];
const TITLES = {
  dashboard: "Ana Sayfa", courses: "Ders Programı", exams: "Sınav Takvimi",
  announcements: "Duyurular", assistant: "Asistan",
};

const $ = (id) => document.getElementById(id);

function esc(value) {
  const div = document.createElement("div");
  div.textContent = value == null ? "" : String(value);
  return div.innerHTML;
}

function fmtDate(iso) {
  const [y, m, d] = iso.split("-").map(Number);
  return `${d} ${MONTHS[m - 1]} ${y}`;
}

const hm = (t) => (t || "").slice(0, 5);

async function getJSON(url, params = {}) {
  const query = new URLSearchParams(
    Object.entries(params).filter(([, v]) => v !== "" && v != null)
  ).toString();
  const res = await fetch(query ? `${url}?${query}` : url);
  if (!res.ok) throw new Error(`${res.status} ${res.statusText}`);
  return res.json();
}

function showError(el, err) {
  el.innerHTML = `<div class="empty">Veri alınamadı: ${esc(err.message)}</div>`;
}

/* ---------------- Routing ---------------- */
function showPage() {
  const page = (location.hash || "#dashboard").slice(1);
  const name = TITLES[page] ? page : "dashboard";
  document.querySelectorAll(".page").forEach((p) => { p.hidden = p.id !== `page-${name}`; });
  document.querySelectorAll(".nav a").forEach((a) => {
    a.classList.toggle("active", a.dataset.page === name);
  });
  $("pageTitle").textContent = TITLES[name];
  $("sidebar").classList.remove("open");
  loaders[name]();
}

/* ---------------- Dashboard ---------------- */
async function loadDashboard() {
  try {
    const [courses, exams, important] = await Promise.all([
      getJSON("/api/courses/"),
      getJSON("/api/exams/"),
      getJSON("/api/announcements/", { important: "true" }),
    ]);
    const today = new Date().toISOString().slice(0, 10);
    const upcoming = exams.filter((e) => e.date >= today);

    $("statCourses").textContent = courses.length;
    $("statExams").textContent = upcoming.length;
    $("statAnn").textContent = important.length;

    $("dashExams").innerHTML = upcoming.slice(0, 5).map((e) => `
      <li><strong>${esc(e.course)}</strong> ${esc(e.exam_type_display)}
        <div class="meta">${fmtDate(e.date)} · ${hm(e.start_time)} · ${esc(e.classroom)}</div></li>`
    ).join("") || '<li class="empty">Yaklaşan sınav yok.</li>';

    $("dashAnn").innerHTML = important.slice(-5).reverse().map((a) => `
      <li><strong>${esc(a.title)}</strong>
        <div class="meta">${fmtDate(a.date)}</div></li>`
    ).join("") || '<li class="empty">Önemli duyuru yok.</li>';
  } catch (err) {
    showError($("dashExams"), err);
  }
}

/* ---------------- Courses ---------------- */
async function loadCourses() {
  const week = $("week");
  try {
    const courses = await getJSON("/api/courses/", {
      day: $("courseDay").value,
      code: $("courseCode").value.trim(),
    });
    const days = $("courseDay").value ? DAYS.filter(([en]) => en === $("courseDay").value) : DAYS;
    week.style.gridTemplateColumns = `repeat(${days.length}, 1fr)`;
    week.innerHTML = days.map(([en, tr]) => {
      const lessons = courses
        .filter((c) => c.day === en)
        .sort((a, b) => a.start_time.localeCompare(b.start_time))
        .map((c) => `
          <div class="lesson">
            <div class="code">${esc(c.code)}</div>
            <div>${esc(c.name)}</div>
            <div class="meta">${hm(c.start_time)}–${hm(c.end_time)} · ${esc(c.classroom)}</div>
            <div class="meta">${esc(c.instructor)}</div>
          </div>`).join("");
      return `<div class="day-col"><div class="day-name">${tr}</div>${lessons || '<div class="empty">Ders yok</div>'}</div>`;
    }).join("");
  } catch (err) {
    showError(week, err);
  }
}

/* ---------------- Exams ---------------- */
async function loadExams() {
  const rows = $("examRows");
  try {
    const exams = await getJSON("/api/exams/", {
      course_code: $("examCode").value.trim(),
      exam_type: $("examType").value,
    });
    rows.innerHTML = exams.map((e) => `
      <tr>
        <td><strong>${esc(e.course)}</strong><div class="meta">${esc(e.course_name)}</div></td>
        <td><span class="badge ${e.exam_type === "Final" ? "final" : ""}">${esc(e.exam_type_display)}</span></td>
        <td>${fmtDate(e.date)}</td>
        <td>${hm(e.start_time)}</td>
        <td>${e.duration_minutes} dk</td>
        <td>${esc(e.classroom)}</td>
      </tr>`).join("") || '<tr><td colspan="6" class="empty">Sınav bulunamadı.</td></tr>';
  } catch (err) {
    rows.innerHTML = `<tr><td colspan="6" class="empty">Veri alınamadı: ${esc(err.message)}</td></tr>`;
  }
}

/* ---------------- Announcements ---------------- */
async function loadAnnouncements() {
  const list = $("annList");
  try {
    const anns = await getJSON("/api/announcements/", {
      important: $("annImportant").checked ? "true" : "",
    });
    list.innerHTML = anns.map((a) => `
      <div class="ann ${a.important ? "important" : ""}">
        <div class="ann-title">${esc(a.title)}
          ${a.important ? '<span class="badge important">Önemli</span>' : ""}
          <span class="badge">${esc(a.category_display)}</span>
        </div>
        <div class="ann-date">${fmtDate(a.date)}</div>
        <div>${esc(a.content)}</div>
      </div>`).join("") || '<div class="empty">Duyuru yok.</div>';
  } catch (err) {
    showError(list, err);
  }
}

/* ---------------- Assistant ---------------- */
function addMessage(cls, html) {
  const div = document.createElement("div");
  div.className = `msg ${cls}`;
  div.innerHTML = html;
  $("chatLog").appendChild(div);
  $("chatLog").scrollTop = $("chatLog").scrollHeight;
}

async function ask(question) {
  if (!question.trim()) return;
  addMessage("user", esc(question));
  try {
    const res = await fetch("/api/assistant/ask/", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ question }),
    });
    if (!res.ok) throw new Error(`${res.status} ${res.statusText}`);
    const data = await res.json();
    const items = data.items.length
      ? `<ul>${data.items.map((i) => `<li>${esc(i)}</li>`).join("")}</ul>` : "";
    addMessage("bot", esc(data.answer) + items);
  } catch (err) {
    addMessage("bot", `Bir hata oluştu: ${esc(err.message)}`);
  }
}

const loaders = {
  dashboard: loadDashboard,
  courses: loadCourses,
  exams: loadExams,
  announcements: loadAnnouncements,
  assistant: () => $("chatInput").focus(),
};

/* ---------------- Events ---------------- */
window.addEventListener("hashchange", showPage);
$("menuBtn").addEventListener("click", () => $("sidebar").classList.toggle("open"));
$("courseFilterBtn").addEventListener("click", loadCourses);
$("courseDay").addEventListener("change", loadCourses);
$("courseCode").addEventListener("keydown", (e) => { if (e.key === "Enter") loadCourses(); });
$("examFilterBtn").addEventListener("click", loadExams);
$("examType").addEventListener("change", loadExams);
$("examCode").addEventListener("keydown", (e) => { if (e.key === "Enter") loadExams(); });
$("annImportant").addEventListener("change", loadAnnouncements);
$("chatForm").addEventListener("submit", (e) => {
  e.preventDefault();
  const input = $("chatInput");
  ask(input.value);
  input.value = "";
});
document.querySelectorAll(".chip").forEach((chip) => {
  chip.addEventListener("click", () => ask(chip.textContent));
});

showPage();
