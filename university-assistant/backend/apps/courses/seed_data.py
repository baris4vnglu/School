"""Sample university data: Software Engineering courses, exams and the
2026-2027 Fall academic calendar.

Run with:  python manage.py seed_data

Safe to run more than once: rows are matched by course code / exam type /
announcement title and updated instead of duplicated.
"""

from datetime import date, time

from django.db import transaction

from .models import Announcement, Course, Exam

COURSES = [
    # code, name, instructor, day, start, end, classroom, credits
    ("SWE488", "Yazılım Projesi Yönetimi", "Doç. Dr. Ayşe Demir", "Wednesday", time(9, 0), time(11, 50), "C-201", 3),
    ("SWE402", "Yazılım Mimarisi ve Tasarımı", "Dr. Mehmet Kaya", "Monday", time(13, 0), time(15, 50), "C-104", 3),
    ("ECC201", "Sayısal Mantık Tasarımı", "Dr. Elif Yıldız", "Tuesday", time(10, 0), time(11, 50), "B-305", 4),
    ("MAT101", "Matematik I (Calculus)", "Prof. Dr. Hasan Öztürk", "Thursday", time(9, 0), time(10, 50), "A-110", 4),
    ("SWE314", "Yazılım Test ve Kalite Güvencesi", "Dr. Zeynep Arslan", "Wednesday", time(14, 0), time(16, 50), "C-203", 3),
    ("ENG102", "Akademik İngilizce II", "Öğr. Gör. Sarah Collins", "Friday", time(11, 0), time(12, 50), "D-012", 2),
]

EXAMS = [
    # course code, exam type, date, start, duration, classroom
    # Midterm week: 7-14 November 2026
    ("SWE488", "Midterm", date(2026, 11, 11), time(9, 30), 90, "C-201"),
    ("SWE402", "Midterm", date(2026, 11, 9), time(13, 30), 90, "C-104"),
    ("ECC201", "Midterm", date(2026, 11, 10), time(10, 0), 90, "B-305"),
    ("MAT101", "Midterm", date(2026, 11, 12), time(9, 0), 120, "Amfi-1"),
    ("SWE314", "Midterm", date(2026, 11, 11), time(14, 0), 90, "C-203"),
    ("ENG102", "Midterm", date(2026, 11, 13), time(11, 0), 60, "D-012"),
    # Final week: 4-15 January 2027
    ("SWE488", "Final", date(2027, 1, 6), time(9, 30), 120, "C-201"),
    ("SWE402", "Final", date(2027, 1, 4), time(13, 30), 120, "C-104"),
    ("ECC201", "Final", date(2027, 1, 5), time(10, 0), 120, "B-305"),
    ("MAT101", "Final", date(2027, 1, 7), time(9, 0), 150, "Amfi-1"),
    ("SWE314", "Final", date(2027, 1, 6), time(14, 0), 120, "C-203"),
    ("ENG102", "Final", date(2027, 1, 8), time(11, 0), 90, "D-012"),
]

ANNOUNCEMENTS = [
    # title, content, category, date, important
    (
        "Güz Dönemi Ders Başlangıcı",
        "2026-2027 Güz döneminde dersler 21 Eylül 2026 Pazartesi günü başlıyor. "
        "Ders programınızı öğrenci asistanından kontrol edebilirsiniz.",
        "academic_calendar", date(2026, 9, 21), True,
    ),
    (
        "Vize Haftası (7-14 Kasım)",
        "Ara sınavlar 7-14 Kasım 2026 tarihleri arasında yapılacaktır. "
        "Sınav saat ve dersliklerinizi Sınav Takvimi sayfasından takip ediniz.",
        "exam", date(2026, 11, 7), True,
    ),
    (
        "Ders Bırakma Son Günü",
        "Ders bırakma (withdraw) işlemleri için son gün 18 Aralık 2026'dır. "
        "Bu tarihten sonra ders bırakma talebi kabul edilmez.",
        "academic_calendar", date(2026, 12, 18), True,
    ),
    (
        "Final Sınavları",
        "Dönem sonu sınavları 4-15 Ocak 2027 tarihleri arasında yapılacaktır.",
        "exam", date(2027, 1, 4), True,
    ),
    (
        "Kütüphane Çalışma Saatleri Uzatıldı",
        "Sınav dönemlerinde merkez kütüphane hafta içi 08:00-24:00 arası açık olacaktır.",
        "general", date(2026, 11, 2), False,
    ),
    (
        "Kariyer Günleri",
        "Yazılım Mühendisliği öğrencileri için kariyer günleri 25 Kasım 2026'da "
        "konferans salonunda yapılacaktır.",
        "general", date(2026, 11, 25), False,
    ),
]


@transaction.atomic
def run():
    """Create or update all sample rows. Returns a dict of counts."""
    courses = {}
    for code, name, instructor, day, start, end, classroom, credits in COURSES:
        course, _ = Course.objects.update_or_create(
            code=code,
            defaults={
                "name": name, "instructor": instructor, "day": day,
                "start_time": start, "end_time": end,
                "classroom": classroom, "credits": credits,
            },
        )
        courses[code] = course

    for code, exam_type, exam_date, start, duration, classroom in EXAMS:
        Exam.objects.update_or_create(
            course=courses[code],
            exam_type=exam_type,
            defaults={
                "date": exam_date, "start_time": start,
                "duration_minutes": duration, "classroom": classroom,
            },
        )

    for title, content, category, ann_date, important in ANNOUNCEMENTS:
        Announcement.objects.update_or_create(
            title=title,
            defaults={
                "content": content, "category": category,
                "date": ann_date, "important": important,
            },
        )

    return {
        "courses": len(COURSES),
        "exams": len(EXAMS),
        "announcements": len(ANNOUNCEMENTS),
    }
