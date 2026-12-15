"""Rule-based question answering over the course, exam and announcement data.

It understands short Turkish or English questions such as
  "Çarşamba hangi derslerim var?"
  "SWE488 vizesi ne zaman?"
  "Önemli duyurular neler?"
and answers from the database. It is a placeholder for the team's AI model:
an LLM can later be put in front of the same data without changing the API.
"""

import re

from apps.courses.models import Announcement, Course, Exam

DAY_WORDS = {
    "Monday": ["pazartesi", "monday"],
    "Tuesday": ["salı", "sali", "tuesday"],
    "Wednesday": ["çarşamba", "carsamba", "wednesday"],
    "Thursday": ["perşembe", "persembe", "thursday"],
    "Friday": ["cuma", "friday"],
}
DAY_TR = {"Monday": "Pazartesi", "Tuesday": "Salı", "Wednesday": "Çarşamba",
          "Thursday": "Perşembe", "Friday": "Cuma"}
TR_MONTHS = ["Ocak", "Şubat", "Mart", "Nisan", "Mayıs", "Haziran", "Temmuz",
             "Ağustos", "Eylül", "Ekim", "Kasım", "Aralık"]

MIDTERM_WORDS = ["vize", "ara sınav", "arasınav", "midterm"]
FINAL_WORDS = ["final", "dönem sonu"]
EXAM_WORDS = ["sınav", "sinav", "exam"] + MIDTERM_WORDS + FINAL_WORDS
ANNOUNCEMENT_WORDS = ["duyuru", "announcement", "takvim", "calendar", "önemli",
                      "bırakma", "birakma", "withdraw", "başlangıç", "baslangic"]
COURSE_WORDS = ["ders", "program", "course", "class", "schedule"]

COURSE_CODE_RE = re.compile(r"\b([A-Za-z]{2,4})\s?(\d{3})\b")


def tr_lower(text):
    return text.replace("I", "ı").replace("İ", "i").lower()


def fmt_date(d):
    return f"{d.day} {TR_MONTHS[d.month - 1]} {d.year}"


def fmt_time(t):
    return t.strftime("%H:%M")


def _has(text, words):
    return any(w in text for w in words)


def _course_line(c):
    return (f"{c.code} {c.name} — {DAY_TR[c.day]} {fmt_time(c.start_time)}-"
            f"{fmt_time(c.end_time)}, {c.classroom}")


def _exam_line(e):
    return (f"{e.course.code} {e.get_exam_type_display()} — {fmt_date(e.date)} "
            f"{fmt_time(e.start_time)}, {e.classroom} ({e.duration_minutes} dk)")


def answer(question):
    """Return {"answer": str, "items": [str, ...]} for a free-text question."""
    # Both lowercasings, so "MIDTERM" and "ÇARŞAMBA" are recognised alike.
    question = (question or "").strip()
    text = f"{tr_lower(question)} {question.lower()}".strip()
    if not text:
        return {"answer": "Bir soru yazın, örneğin: \"SWE488 vizesi ne zaman?\"", "items": []}

    match = COURSE_CODE_RE.search(text)
    code = f"{match.group(1)}{match.group(2)}".upper() if match else None
    day = next((d for d, words in DAY_WORDS.items() if _has(text, words)), None)

    # 1) Exams
    if _has(text, EXAM_WORDS):
        exams = Exam.objects.select_related("course")
        if code:
            exams = exams.filter(course__code__iexact=code)
        if _has(text, MIDTERM_WORDS):
            exams = exams.filter(exam_type="Midterm")
        elif _has(text, FINAL_WORDS):
            exams = exams.filter(exam_type="Final")
        items = [_exam_line(e) for e in exams]
        if not items:
            return {"answer": "Bu soruya uyan bir sınav bulamadım.", "items": []}
        return {"answer": "Bulduğum sınavlar:", "items": items}

    # 2) Announcements
    if _has(text, ANNOUNCEMENT_WORDS):
        anns = Announcement.objects.all()
        if "önemli" in text or "onemli" in text:
            anns = anns.filter(important=True)
        items = [f"{fmt_date(a.date)} — {a.title}: {a.content}" for a in anns]
        if not items:
            return {"answer": "Şu an duyuru yok.", "items": []}
        return {"answer": "Duyurular:", "items": items}

    # 3) Courses
    if code or day or _has(text, COURSE_WORDS):
        courses = Course.objects.all()
        if code:
            courses = courses.filter(code__iexact=code)
        if day:
            courses = courses.filter(day=day)
        items = [_course_line(c) for c in courses]
        if not items:
            where = f"{DAY_TR[day]} günü" if day else "Bu soruya uyan"
            return {"answer": f"{where} ders bulamadım.", "items": []}
        return {"answer": "Bulduğum dersler:", "items": items}

    return {
        "answer": "Bunu anlayamadım. Ders programı, sınav tarihleri veya duyurular "
                  "hakkında sorabilirsiniz. Örnek: \"Çarşamba hangi derslerim var?\"",
        "items": [],
    }
