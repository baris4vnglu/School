from datetime import date, time
from io import StringIO

from django.contrib.auth import get_user_model
from django.core.management import call_command
from django.test import TestCase
from rest_framework import status
from rest_framework.test import APIClient

from . import seed_data
from .models import Announcement, Course, Exam

User = get_user_model()


class SeededTestCase(TestCase):
    """Every test starts with the sample data from seed_data.py."""

    @classmethod
    def setUpTestData(cls):
        seed_data.run()

    def setUp(self):
        self.client = APIClient()


# --------------------------------------------------------------------------
# Filtering (TC-03)
# --------------------------------------------------------------------------
class CourseFilterTests(SeededTestCase):
    def test_list_all_courses(self):
        response = self.client.get("/api/courses/")
        self.assertEqual(response.status_code, status.HTTP_200_OK)
        self.assertEqual(len(response.data), Course.objects.count())

    def test_filter_by_day(self):
        response = self.client.get("/api/courses/", {"day": "Wednesday"})
        codes = {c["code"] for c in response.data}
        self.assertEqual(codes, {"SWE488", "SWE314"})

    def test_filter_by_day_is_case_insensitive(self):
        response = self.client.get("/api/courses/", {"day": "wednesday"})
        self.assertEqual(len(response.data), 2)

    def test_filter_by_code(self):
        response = self.client.get("/api/courses/", {"code": "swe488"})
        self.assertEqual(len(response.data), 1)
        self.assertEqual(response.data[0]["code"], "SWE488")

    def test_filter_by_day_and_code(self):
        response = self.client.get("/api/courses/", {"day": "Monday", "code": "SWE488"})
        self.assertEqual(response.data, [])

    def test_unknown_day_returns_empty_list(self):
        response = self.client.get("/api/courses/", {"day": "Sunday"})
        self.assertEqual(response.status_code, status.HTTP_200_OK)
        self.assertEqual(response.data, [])


class ExamFilterTests(SeededTestCase):
    def test_filter_by_course_code(self):
        response = self.client.get("/api/exams/", {"course_code": "SWE488"})
        self.assertEqual(len(response.data), 2)
        self.assertTrue(all(e["course"] == "SWE488" for e in response.data))

    def test_filter_by_exam_type(self):
        response = self.client.get("/api/exams/", {"exam_type": "Midterm"})
        self.assertEqual(len(response.data), Exam.objects.filter(exam_type="Midterm").count())
        self.assertTrue(all(e["exam_type"] == "Midterm" for e in response.data))

    def test_filter_by_course_code_and_exam_type(self):
        response = self.client.get("/api/exams/", {"course_code": "swe488", "exam_type": "midterm"})
        self.assertEqual(len(response.data), 1)
        self.assertEqual(response.data[0]["date"], "2026-11-11")

    def test_midterms_are_in_midterm_week(self):
        response = self.client.get("/api/exams/", {"exam_type": "Midterm"})
        for exam in response.data:
            self.assertTrue("2026-11-07" <= exam["date"] <= "2026-11-14", exam)

    def test_exam_list_uses_constant_number_of_queries(self):
        # TC-03: the course is joined, not fetched once per exam.
        with self.assertNumQueries(1):
            self.client.get("/api/exams/")


class AnnouncementFilterTests(SeededTestCase):
    def test_important_true(self):
        response = self.client.get("/api/announcements/", {"important": "true"})
        self.assertEqual(len(response.data), Announcement.objects.filter(important=True).count())
        self.assertTrue(all(a["important"] for a in response.data))

    def test_important_false(self):
        response = self.client.get("/api/announcements/", {"important": "false"})
        self.assertTrue(response.data)
        self.assertFalse(any(a["important"] for a in response.data))

    def test_without_filter_returns_all(self):
        response = self.client.get("/api/announcements/")
        self.assertEqual(len(response.data), Announcement.objects.count())


# --------------------------------------------------------------------------
# Seed data
# --------------------------------------------------------------------------
class SeedDataTests(TestCase):
    def test_seed_creates_required_rows(self):
        call_command("seed_data", stdout=StringIO())
        for code in ["SWE402", "ECC201", "MAT101"]:
            course = Course.objects.get(code=code)
            self.assertTrue(course.exams.filter(exam_type="Midterm").exists())
            self.assertTrue(course.exams.filter(exam_type="Final").exists())

        dates = set(Announcement.objects.values_list("date", flat=True))
        self.assertIn(date(2026, 9, 21), dates)
        self.assertIn(date(2026, 11, 7), dates)
        self.assertIn(date(2026, 12, 18), dates)

    def test_seed_can_run_twice_without_duplicates(self):
        seed_data.run()
        counts = (Course.objects.count(), Exam.objects.count(), Announcement.objects.count())
        seed_data.run()
        self.assertEqual(
            counts,
            (Course.objects.count(), Exam.objects.count(), Announcement.objects.count()),
        )


# --------------------------------------------------------------------------
# TC-05: only admins can update data
# --------------------------------------------------------------------------
class AdminUpdateTests(SeededTestCase):
    def setUp(self):
        super().setUp()
        self.student = User.objects.create_user("student", password="pass12345", is_staff=False)
        self.admin = User.objects.create_user("staff", password="pass12345", is_staff=True)
        self.exam = Exam.objects.get(course__code="SWE488", exam_type="Midterm")
        self.url = f"/api/exams/{self.exam.id}/"
        self.payload = {
            "course": "SWE488",
            "exam_type": "Midterm",
            "date": "2026-11-13",
            "start_time": "10:00",
            "duration_minutes": 90,
            "classroom": "C-201",
        }

    def test_student_cannot_change_exam_date(self):
        self.client.force_authenticate(user=self.student)
        response = self.client.put(self.url, self.payload, format="json")

        self.assertEqual(response.status_code, status.HTTP_403_FORBIDDEN)
        self.exam.refresh_from_db()
        self.assertEqual(self.exam.date, date(2026, 11, 11))

    def test_student_cannot_patch_or_delete(self):
        self.client.force_authenticate(user=self.student)
        self.assertEqual(
            self.client.patch(self.url, {"date": "2026-11-13"}, format="json").status_code,
            status.HTTP_403_FORBIDDEN,
        )
        self.assertEqual(self.client.delete(self.url).status_code, status.HTTP_403_FORBIDDEN)
        self.assertTrue(Exam.objects.filter(pk=self.exam.pk).exists())

    def test_anonymous_user_cannot_change_exam(self):
        response = self.client.put(self.url, self.payload, format="json")
        self.assertIn(response.status_code, (status.HTTP_401_UNAUTHORIZED, status.HTTP_403_FORBIDDEN))
        self.exam.refresh_from_db()
        self.assertEqual(self.exam.date, date(2026, 11, 11))

    def test_admin_put_updates_exam_in_database(self):
        """TC-05: admin PUT /api/exams/<id>/ is saved to SQLite immediately."""
        self.client.force_authenticate(user=self.admin)
        response = self.client.put(self.url, self.payload, format="json")

        self.assertEqual(response.status_code, status.HTTP_200_OK)
        self.assertEqual(response.data["date"], "2026-11-13")

        # Read straight from the database, not from the response.
        self.exam.refresh_from_db()
        self.assertEqual(self.exam.date, date(2026, 11, 13))
        self.assertEqual(self.exam.start_time, time(10, 0))

        # The change is visible to the next reader through the API too.
        self.client.force_authenticate(user=None)
        listed = self.client.get("/api/exams/", {"course_code": "SWE488", "exam_type": "Midterm"})
        self.assertEqual(listed.data[0]["date"], "2026-11-13")

    def test_admin_put_with_invalid_date_is_rejected(self):
        self.client.force_authenticate(user=self.admin)
        response = self.client.put(self.url, {**self.payload, "date": "not-a-date"}, format="json")
        self.assertEqual(response.status_code, status.HTTP_400_BAD_REQUEST)
        self.exam.refresh_from_db()
        self.assertEqual(self.exam.date, date(2026, 11, 11))

    def test_admin_can_create_announcement(self):
        self.client.force_authenticate(user=self.admin)
        response = self.client.post(
            "/api/announcements/",
            {"title": "Test", "content": "İçerik", "date": "2026-12-01", "important": True},
            format="json",
        )
        self.assertEqual(response.status_code, status.HTTP_201_CREATED)
        self.assertTrue(Announcement.objects.filter(title="Test", important=True).exists())
