"""
Seeds initial university users, courses, exams, and announcements for SWE488 testing (TC-01 to TC-05).
Usage: python manage.py seed_data

Running it again only adds missing rows: courses, exams and announcements
that already exist (including admin edits to them) are left unchanged.
"""
from datetime import date
from django.contrib.auth import get_user_model
from django.core.management.base import BaseCommand
from django.db import transaction
from apps.courses.models import Announcement, Course, Exam

User = get_user_model()

TEAM_MEMBERS = [
    ("20220236", "İsmail Karadayı", True),
    ("20220194", "Barış Avanoğlu", True),
    ("20220404", "Mustafa Özgür Güdükboy", False),
    ("20230147", "Rabia Basan", False),
    ("20211046", "Fatih Yazıcı", True),
]

# 2026-2027 Fall semester, Software Engineering curriculum.
COURSES = [
    {
        "code": "SWE488",
        "name": "Software Implementation",
        "instructor": "Assoc. Prof. Dr. NEU Instructor",
        "day": "Wednesday",
        "start_time": "09:00",
        "end_time": "12:00",
        "classroom": "FE-101",
        "credits": 4,
    },
    {
        "code": "SWE401",
        "name": "Software Architecture & Design",
        "instructor": "Prof. Dr. Engineering Faculty",
        "day": "Monday",
        "start_time": "13:00",
        "end_time": "16:00",
        "classroom": "FE-204",
        "credits": 3,
    },
    {
        "code": "AIC405",
        "name": "Artificial Intelligence & NLP",
        "instructor": "Asst. Prof. Dr. AI Lab",
        "day": "Thursday",
        "start_time": "10:00",
        "end_time": "13:00",
        "classroom": "AI-Lab-1",
        "credits": 4,
    },
    {
        "code": "SWE402",
        "name": "Software Testing & Quality Assurance",
        "instructor": "Asst. Prof. Dr. Software Engineering Dept.",
        "day": "Tuesday",
        "start_time": "09:00",
        "end_time": "11:00",
        "classroom": "FE-203",
        "credits": 3,
    },
    {
        "code": "ECC201",
        "name": "Digital Logic Design",
        "instructor": "Assoc. Prof. Dr. Computer Engineering Dept.",
        "day": "Wednesday",
        "start_time": "13:00",
        "end_time": "15:00",
        "classroom": "EE-Lab-2",
        "credits": 4,
    },
    {
        "code": "MAT101",
        "name": "Calculus I",
        "instructor": "Prof. Dr. Mathematics Dept.",
        "day": "Friday",
        "start_time": "10:00",
        "end_time": "12:00",
        "classroom": "Amfi-3",
        "credits": 4,
    },
]

# Midterm week: 07-14 November 2026. Final exams: 04-15 January 2027.
EXAMS = [
    ("SWE488", "Midterm", date(2026, 11, 10), "10:00", "Amfi-2",
     "Bring student ID card. Closed book examination."),
    ("SWE488", "Final", date(2027, 1, 5), "14:00", "Amfi-1",
     "Final project & comprehensive exam."),
    ("SWE401", "Midterm", date(2026, 11, 12), "11:30", "FE-204",
     "UML Diagrams & Architecture Patterns."),
    ("SWE402", "Midterm", date(2026, 11, 10), "13:30", "FE-203",
     "Unit testing, test design techniques and coverage."),
    ("SWE402", "Final", date(2027, 1, 5), "09:30", "FE-203",
     "Comprehensive exam including the test automation project."),
    ("ECC201", "Midterm", date(2026, 11, 11), "13:00", "EE-Lab-2",
     "Boolean algebra, Karnaugh maps and combinational circuits."),
    ("ECC201", "Final", date(2027, 1, 6), "10:00", "Amfi-2",
     "Comprehensive exam. Calculators are not allowed."),
    ("MAT101", "Midterm", date(2026, 11, 13), "10:00", "Amfi-3",
     "Limits, continuity and derivatives."),
    ("MAT101", "Final", date(2027, 1, 8), "10:00", "Amfi-1",
     "Comprehensive exam covering the whole semester."),
]

# 2026-2027 Fall academic calendar. Created oldest first, so the latest
# announcement (shown first by the API and the chatbot) is the withdrawal reminder.
ANNOUNCEMENTS = [
    (
        "2026-2027 Fall Semester Classes Begin",
        "Classes for the 2026-2027 Fall semester start on 21 September 2026. "
        "Check your weekly course schedule on the student dashboard.",
        True,
    ),
    (
        "2026-2027 Fall Midterm Examination Schedule",
        "Midterm examinations will take place between 07 November 2026 and 14 November 2026. "
        "Please check your course schedule and exam classrooms.",
        True,
    ),
    (
        "2026-2027 Fall Final Examination Period",
        "Final examinations will take place between 04 January 2027 and 15 January 2027. "
        "Exam dates and classrooms are listed in the exam timetable.",
        True,
    ),
    (
        "Course Withdrawal Deadline Reminder",
        "The last day for course withdrawal is 18 December 2026. "
        "Consult your academic advisor before submitting a withdrawal request.",
        False,
    ),
]


class Command(BaseCommand):
    help = "Seeds initial SWE488 students, courses, exams, and announcements into SQLite."

    @transaction.atomic
    def handle(self, *args, **options):
        for student_no, full_name, is_admin in TEAM_MEMBERS:
            user, created = User.objects.get_or_create(
                student_number=student_no,
                defaults={
                    "full_name": full_name,
                    "department": "Software Engineering",
                    "grade_year": 4,
                    "is_staff": is_admin,
                    "is_superuser": is_admin,
                },
            )
            if created:
                user.set_password("password123")
                user.save()

        courses = {}
        for data in COURSES:
            course, _ = Course.objects.get_or_create(code=data["code"], defaults=data)
            courses[data["code"]] = course

        for code, exam_type, exam_date, exam_time, classroom, notes in EXAMS:
            self.seed_exam(
                course=courses[code],
                exam_type=exam_type,
                defaults={
                    "exam_date": exam_date,
                    "exam_time": exam_time,
                    "classroom": classroom,
                    "notes": notes,
                },
            )

        for title, content, is_important in ANNOUNCEMENTS:
            Announcement.objects.get_or_create(
                title=title,
                defaults={"content": content, "is_important": is_important},
            )

        self.stdout.write(
            self.style.SUCCESS(
                f"Successfully seeded {len(TEAM_MEMBERS)} team members (password: password123), "
                f"{len(COURSES)} courses, {len(EXAMS)} exams and {len(ANNOUNCEMENTS)} announcements!"
            )
        )

    @staticmethod
    def seed_exam(course, exam_type, defaults):
        exams = Exam.objects.filter(course=course, exam_type=exam_type)
        if not exams.exists():
            exams.create(course=course, exam_type=exam_type, **defaults)
