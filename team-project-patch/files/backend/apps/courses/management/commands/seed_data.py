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
from apps.courses.models import Announcement, Building, Course, Exam
from apps.courses.timetable import main_meetings, read_csv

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

# Campus map. `code` is the classroom prefix ("FE" for "FE-101", "AMFI" for "Amfi-2").
# The points are approximate positions on the Near East University campus in
# Nicosia; correct them in the Django admin (Buildings) with values from a map.
TIMETABLE_COURSE_FIELDS = ["name", "instructor", "day", "start_time", "end_time", "classroom", "credits"]

APPROXIMATE = "Approximate location."
BUILDINGS = [
    ("FE", "Faculty of Engineering", "Faculty of Engineering", 35.227200, 33.325200),
    ("AI", "Artificial Intelligence Lab", "Faculty of Engineering", 35.227600, 33.325800),
    ("EE", "Electrical & Electronics Labs", "Faculty of Engineering", 35.226800, 33.324600),
    ("AMFI", "Amphitheatres (Amfi 1-3)", "Shared lecture halls", 35.226000, 33.326200),
    ("LIB", "Grand Library", "Library", 35.226200, 33.327200),
    ("REC", "Rectorate", "Administration", 35.225500, 33.328000),
    ("ECON", "Faculty of Economics & Administrative Sciences", "Faculty of Economics", 35.228500, 33.326300),
    ("LAW", "Faculty of Law", "Faculty of Law", 35.228000, 33.327500),
    ("ARCH", "Faculty of Architecture", "Faculty of Architecture", 35.229000, 33.324800),
    ("MED", "Faculty of Medicine", "Faculty of Medicine", 35.224500, 33.329800),
    ("HOSP", "Near East University Hospital", "Hospital", 35.223800, 33.331000),
    # Buildings used by Software Engineering classes in the 2026-2027 timetable.
    ("EZ", "Faculty of Pharmacy (Eczacılık)", "Faculty of Pharmacy", 35.225000, 33.324000),
    ("VT", "Faculty of Veterinary Medicine (Veterinerlik)", "Faculty of Veterinary Medicine", 35.229800, 33.323500),
    ("INO", "Innovation and Information Technologies Centre", "Shared computer labs", 35.227900, 33.323800),
]


def classroom_building_code(classroom):
    """"FE-101" -> "FE", "Amfi-2" -> "AMFI"."""
    return classroom.split("-", 1)[0].strip().upper()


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

        # Software Engineering courses from data/timetable (one weekly slot per course).
        # Codes that already exist above, such as SWE488, keep their seeded values.
        timetable_added = 0
        for meeting in main_meetings(read_csv()):
            data = {key: meeting[key] for key in TIMETABLE_COURSE_FIELDS}
            _, created = Course.objects.get_or_create(code=meeting["code"], defaults=data)
            timetable_added += created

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

        for code, name, faculty, latitude, longitude in BUILDINGS:
            Building.objects.get_or_create(
                code=code,
                defaults={
                    "name": name,
                    "faculty": faculty,
                    "description": APPROXIMATE,
                    "latitude": latitude,
                    "longitude": longitude,
                },
            )

        self.stdout.write(
            self.style.SUCCESS(
                f"Successfully seeded {len(TEAM_MEMBERS)} team members (password: password123), "
                f"{len(COURSES)} courses (+{timetable_added} from the timetable), {len(EXAMS)} exams, {len(ANNOUNCEMENTS)} announcements "
                f"and {len(BUILDINGS)} campus buildings!"
            )
        )

    @staticmethod
    def seed_exam(course, exam_type, defaults):
        exams = Exam.objects.filter(course=course, exam_type=exam_type)
        if not exams.exists():
            exams.create(course=course, exam_type=exam_type, **defaults)
