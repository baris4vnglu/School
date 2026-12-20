"""
WBS 2.3 - Unit Tests for Course, Exam & Admin Panel Data Updates (TC-05)
Owner: Barış Avanoğlu (20220194)
"""
from datetime import date
from io import StringIO

from django.contrib.auth import get_user_model
from django.core.management import call_command
from rest_framework import status
from rest_framework.test import APITestCase
from .management.commands.seed_data import (
    ANNOUNCEMENTS,
    BUILDINGS,
    COURSES,
    EXAMS,
    classroom_building_code,
)
from .models import Announcement, Building, Course, Exam
from .timetable import read_csv

User = get_user_model()


class CourseExamAdminTests(APITestCase):
    def setUp(self):
        self.admin_user = User.objects.create_superuser(
            student_number="20220194",
            full_name="Barış Avanoğlu",
            password="password123",
        )
        self.course = Course.objects.create(
            code="SWE488",
            name="Software Implementation",
            instructor="Dr. NEU",
            day="Wednesday",
            start_time="09:00",
            end_time="12:00",
            classroom="FE-101",
        )
        self.exam = Exam.objects.create(
            course=self.course,
            exam_type="Midterm",
            exam_date=date(2026, 11, 10),
            exam_time="10:00",
            classroom="Amfi-2",
        )

    def test_tc05_admin_updates_announcement_and_exam(self):
        """TC-05: Admin user creates announcement and updates exam schedule in SQLite."""
        self.client.force_authenticate(user=self.admin_user)
        ann_res = self.client.post(
            "/api/announcements/",
            {
                "title": "Midterm Room Update",
                "content": "SWE488 Midterm will be held in Amfi-2.",
                "is_important": True,
            },
            format="json",
        )
        self.assertEqual(ann_res.status_code, status.HTTP_201_CREATED)
        self.assertTrue(Announcement.objects.get(pk=ann_res.data["id"]).is_important)

        exam_url = f"/api/exams/{self.exam.pk}/"
        exam_res = self.client.patch(
            exam_url, {"exam_date": "2026-11-12", "exam_time": "11:30"}, format="json"
        )
        self.assertEqual(exam_res.status_code, status.HTTP_200_OK)
        self.exam.refresh_from_db()
        self.assertEqual(self.exam.exam_date, date(2026, 11, 12))
        self.assertEqual(self.exam.exam_time, "11:30")

    def test_students_can_read_but_cannot_write(self):
        student = User.objects.create_user("20230147", full_name="Test student")
        self.client.force_authenticate(user=student)
        self.assertEqual(self.client.get("/api/courses/").status_code, status.HTTP_200_OK)
        self.assertEqual(self.client.get("/api/exams/").status_code, status.HTTP_200_OK)
        self.assertEqual(self.client.get("/api/announcements/").status_code, status.HTTP_200_OK)
        self.assertEqual(self.client.post("/api/announcements/", {}).status_code, status.HTTP_403_FORBIDDEN)
        self.assertEqual(
            self.client.patch(f"/api/exams/{self.exam.pk}/", {}).status_code,
            status.HTTP_403_FORBIDDEN,
        )

    def test_course_and_exam_lists_filter_by_course_code(self):
        call_command("seed_data", stdout=StringIO())
        response = self.client.get("/api/courses/", {"code": " swe488 "})
        self.assertEqual([item["code"] for item in response.data], ["SWE488"])
        response = self.client.get("/api/exams/", {"code": "swe488"})
        self.assertEqual({item["exam_type"] for item in response.data}, {"Midterm", "Final"})
        self.assertEqual({item["course_code"] for item in response.data}, {"SWE488"})

    def test_invalid_times_are_rejected(self):
        self.client.force_authenticate(user=self.admin_user)
        response = self.client.patch(f"/api/exams/{self.exam.pk}/", {"exam_time": "25:00"})
        self.assertEqual(response.status_code, status.HTTP_400_BAD_REQUEST)
        self.assertIn("exam_time", response.data)
        response = self.client.patch(f"/api/courses/{self.course.pk}/", {"end_time": "08:00"})
        self.assertEqual(response.status_code, status.HTTP_400_BAD_REQUEST)
        self.assertIn("end_time", response.data)

    def test_reseeding_preserves_schedule_edits(self):
        self.exam.exam_date = date(2026, 11, 12)
        self.exam.save(update_fields=["exam_date"])
        self.course.classroom = "FE-102"
        self.course.save(update_fields=["classroom"])
        call_command("seed_data", stdout=StringIO())
        call_command("seed_data", stdout=StringIO())
        self.exam.refresh_from_db()
        self.course.refresh_from_db()
        self.assertEqual(self.exam.exam_date, date(2026, 11, 12))
        self.assertEqual(self.course.classroom, "FE-102")
        self.assertEqual(Exam.objects.filter(course=self.course, exam_type="Midterm").count(), 1)
        self.assertEqual(Announcement.objects.count(), len(ANNOUNCEMENTS))


class ExamChatbotUpdateTests(APITestCase):
    @classmethod
    def setUpTestData(cls):
        cls.admin_user = User.objects.create_superuser(
            student_number="9001", full_name="Test Admin"
        )
        cls.student = User.objects.create_user(
            student_number="9002", full_name="Test Student"
        )
        course = Course.objects.create(
            code="SWE488",
            name="Software Implementation",
            instructor="Dr. NEU",
            day="Wednesday",
            start_time="09:00",
            end_time="12:00",
            classroom="FE-101",
        )
        cls.exam = Exam.objects.create(
            course=course,
            exam_type="Midterm",
            exam_date=date(2026, 11, 10),
            exam_time="10:00",
            classroom="Amfi-2",
        )

    def test_midterm_chat_reflects_admin_update_and_student_patch_is_forbidden(self):
        ask_url = "/api/chatbot/ask/"
        exam_url = f"/api/exams/{self.exam.pk}/"
        question = {"question": "When is the SWE488 Midterm exam?"}
        updated_schedule = {"exam_date": "2026-11-12", "exam_time": "11:30"}

        self.client.force_authenticate(user=self.student)
        before = self.client.post(ask_url, question, format="json")
        self.assertEqual(before.status_code, status.HTTP_200_OK)
        self.assertEqual(before.data["source_type"], "DATABASE")
        self.assertIn("2026-11-10", before.data["answer"])
        self.assertIn("10:00", before.data["answer"])

        self.client.force_authenticate(user=self.admin_user)
        updated = self.client.patch(exam_url, updated_schedule, format="json")
        self.assertEqual(updated.status_code, status.HTTP_200_OK)

        self.client.force_authenticate(user=self.student)
        after = self.client.post(ask_url, question, format="json")
        self.assertEqual(after.status_code, status.HTTP_200_OK)
        self.assertEqual(after.data["source_type"], "DATABASE")
        self.assertIn(updated_schedule["exam_date"], after.data["answer"])
        self.assertIn(updated_schedule["exam_time"], after.data["answer"])

        denied = self.client.patch(
            exam_url,
            {"exam_date": "2026-11-16", "exam_time": "13:45"},
            format="json",
        )
        self.assertEqual(denied.status_code, status.HTTP_403_FORBIDDEN)
        self.exam.refresh_from_db()
        self.assertEqual(self.exam.exam_date, date.fromisoformat(updated_schedule["exam_date"]))
        self.assertEqual(self.exam.exam_time, updated_schedule["exam_time"])


class ListFilterTests(APITestCase):
    """TC-03: course, exam and announcement lookups by query parameter."""

    @classmethod
    def setUpTestData(cls):
        call_command("seed_data", stdout=StringIO())

    def list(self, url, **params):
        response = self.client.get(url, params)
        self.assertEqual(response.status_code, status.HTTP_200_OK)
        return response.data

    def test_courses_filter_by_day(self):
        data = self.list("/api/courses/", day="Wednesday")
        wednesday = set(Course.objects.filter(day="Wednesday").values_list("code", flat=True))
        self.assertEqual({item["code"] for item in data}, wednesday)
        self.assertTrue({"SWE488", "ECC201"} <= wednesday)
        self.assertEqual(len(self.list("/api/courses/", day=" wednesday ")), len(wednesday))

    def test_courses_filter_by_day_and_code(self):
        self.assertEqual(self.list("/api/courses/", day="Monday", code="SWE488"), [])
        data = self.list("/api/courses/", day="Friday", code="mat101")
        self.assertEqual([item["code"] for item in data], ["MAT101"])

    def test_courses_unknown_day_returns_empty_list(self):
        self.assertEqual(self.list("/api/courses/", day="Sunday"), [])

    def test_exams_filter_by_course_code(self):
        data = self.list("/api/exams/", course_code="swe488")
        self.assertEqual({item["course_code"] for item in data}, {"SWE488"})
        self.assertEqual({item["exam_type"] for item in data}, {"Midterm", "Final"})

    def test_exams_code_parameter_still_works(self):
        self.assertEqual(
            self.list("/api/exams/", code="SWE488"),
            self.list("/api/exams/", course_code="SWE488"),
        )

    def test_exams_filter_by_exam_type(self):
        data = self.list("/api/exams/", exam_type="midterm")
        self.assertEqual(len(data), Exam.objects.filter(exam_type="Midterm").count())
        self.assertTrue(all(item["exam_type"] == "Midterm" for item in data))
        for item in data:
            self.assertTrue("2026-11-07" <= item["exam_date"] <= "2026-11-14", item)

    def test_exams_filter_by_course_code_and_exam_type(self):
        data = self.list("/api/exams/", course_code="SWE488", exam_type="Midterm")
        self.assertEqual(len(data), 1)
        self.assertEqual(data[0]["exam_date"], "2026-11-10")

    def test_exam_list_is_a_single_query(self):
        with self.assertNumQueries(1):
            self.client.get("/api/exams/", {"course_code": "SWE488", "exam_type": "Midterm"})

    def test_announcements_filter_by_importance(self):
        important = self.list("/api/announcements/", important="true")
        self.assertTrue(important)
        self.assertTrue(all(item["is_important"] for item in important))
        normal = self.list("/api/announcements/", important="false")
        self.assertTrue(normal)
        self.assertFalse(any(item["is_important"] for item in normal))
        self.assertEqual(len(important) + len(normal), len(self.list("/api/announcements/")))

    def test_unknown_important_value_returns_all_announcements(self):
        self.assertEqual(
            len(self.list("/api/announcements/", important="maybe")),
            Announcement.objects.count(),
        )


class SeedDataTests(APITestCase):
    def test_seed_creates_curriculum_exams_and_calendar(self):
        call_command("seed_data", stdout=StringIO())
        timetable_codes = {m["code"] for m in read_csv()} - {c["code"] for c in COURSES}
        self.assertEqual(Course.objects.count(), len(COURSES) + len(timetable_codes))
        self.assertEqual(Exam.objects.count(), len(EXAMS))
        for code in ["SWE402", "ECC201", "MAT101"]:
            course = Course.objects.get(code=code)
            self.assertEqual(
                set(course.exams.values_list("exam_type", flat=True)), {"Midterm", "Final"}
            )

        texts = " ".join(f"{a.title} {a.content}" for a in Announcement.objects.all())
        for key_date in ["21 September 2026", "07 November 2026", "14 November 2026", "18 December 2026"]:
            self.assertIn(key_date, texts)

    def test_seed_keeps_the_swe488_midterm_used_by_the_qa_suite(self):
        call_command("seed_data", stdout=StringIO())
        midterm = Exam.objects.get(course__code="SWE488", exam_type="Midterm")
        self.assertEqual((midterm.exam_date, midterm.exam_time), (date(2026, 11, 10), "10:00"))


class AdminPutExamTests(APITestCase):
    """TC-05: only staff can replace an exam with PUT /api/exams/<id>/."""

    @classmethod
    def setUpTestData(cls):
        cls.admin = User.objects.create_user(
            student_number="9101", full_name="Test Admin", password="password123", is_staff=True
        )
        cls.student = User.objects.create_user(
            student_number="9102", full_name="Test Student", password="password123"
        )
        cls.course = Course.objects.create(
            code="SWE488",
            name="Software Implementation",
            instructor="Dr. NEU",
            day="Wednesday",
            start_time="09:00",
            end_time="12:00",
            classroom="FE-101",
        )
        cls.exam = Exam.objects.create(
            course=cls.course,
            exam_type="Midterm",
            exam_date=date(2026, 11, 10),
            exam_time="10:00",
            classroom="Amfi-2",
        )

    def setUp(self):
        self.url = f"/api/exams/{self.exam.pk}/"
        self.payload = {
            "course": self.course.pk,
            "exam_type": "Midterm",
            "exam_date": "2026-11-13",
            "exam_time": "11:30",
            "classroom": "Amfi-1",
            "notes": "Moved by the exams office.",
        }

    def assert_exam_unchanged(self):
        self.exam.refresh_from_db()
        self.assertEqual(self.exam.exam_date, date(2026, 11, 10))
        self.assertEqual(self.exam.exam_time, "10:00")
        self.assertEqual(self.exam.classroom, "Amfi-2")

    def test_student_put_is_forbidden_and_database_is_unchanged(self):
        self.client.force_authenticate(user=self.student)
        response = self.client.put(self.url, self.payload, format="json")
        self.assertEqual(response.status_code, status.HTTP_403_FORBIDDEN)
        self.assert_exam_unchanged()

    def test_student_delete_is_forbidden(self):
        self.client.force_authenticate(user=self.student)
        self.assertEqual(self.client.delete(self.url).status_code, status.HTTP_403_FORBIDDEN)
        self.assertTrue(Exam.objects.filter(pk=self.exam.pk).exists())

    def test_anonymous_put_is_rejected(self):
        response = self.client.put(self.url, self.payload, format="json")
        self.assertIn(response.status_code, (status.HTTP_401_UNAUTHORIZED, status.HTTP_403_FORBIDDEN))
        self.assert_exam_unchanged()

    def test_admin_put_updates_exam_in_sqlite_immediately(self):
        self.client.force_authenticate(user=self.admin)
        response = self.client.put(self.url, self.payload, format="json")
        self.assertEqual(response.status_code, status.HTTP_200_OK)
        self.assertEqual(response.data["exam_date"], "2026-11-13")

        # Read the row back from SQLite, not from the response.
        self.exam.refresh_from_db()
        self.assertEqual(self.exam.exam_date, date(2026, 11, 13))
        self.assertEqual(self.exam.exam_time, "11:30")
        self.assertEqual(self.exam.classroom, "Amfi-1")

        # The next reader (a student) sees the new date through the API.
        self.client.force_authenticate(user=self.student)
        listed = self.client.get("/api/exams/", {"course_code": "SWE488", "exam_type": "Midterm"})
        self.assertEqual(listed.data[0]["exam_date"], "2026-11-13")

    def test_admin_put_with_invalid_data_changes_nothing(self):
        self.client.force_authenticate(user=self.admin)
        response = self.client.put(
            self.url, {**self.payload, "exam_date": "not-a-date"}, format="json"
        )
        self.assertEqual(response.status_code, status.HTTP_400_BAD_REQUEST)
        self.assert_exam_unchanged()


class CampusBuildingTests(APITestCase):
    """Campus map API: /api/buildings/."""

    def setUp(self):
        self.building = Building.objects.create(
            code="FE", name="Faculty of Engineering", latitude="35.227200", longitude="33.325200"
        )
        Building.objects.create(code="LIB", name="Grand Library", latitude="35.226200", longitude="33.327200")
        self.student = User.objects.create_user(student_number="20230147", full_name="Rabia Basan", password="password123")
        self.admin = User.objects.create_superuser(student_number="20220194", full_name="Admin", password="password123")

    def test_anyone_can_list_buildings_with_coordinates(self):
        response = self.client.get("/api/buildings/")
        self.assertEqual(response.status_code, status.HTTP_200_OK)
        self.assertEqual([item["code"] for item in response.data], ["FE", "LIB"])
        self.assertEqual(response.data[0]["latitude"], "35.227200")

    def test_filter_by_code_is_case_insensitive(self):
        response = self.client.get("/api/buildings/?code=fe")
        self.assertEqual([item["name"] for item in response.data], ["Faculty of Engineering"])

    def test_student_cannot_move_a_building(self):
        self.client.force_authenticate(user=self.student)
        response = self.client.patch(f"/api/buildings/{self.building.pk}/", {"latitude": "1"}, format="json")
        self.assertEqual(response.status_code, status.HTTP_403_FORBIDDEN)

    def test_admin_corrects_coordinates(self):
        self.client.force_authenticate(user=self.admin)
        response = self.client.patch(
            f"/api/buildings/{self.building.pk}/",
            {"latitude": "35.228100", "longitude": "33.324900"},
            format="json",
        )
        self.assertEqual(response.status_code, status.HTTP_200_OK)
        self.building.refresh_from_db()
        self.assertEqual(str(self.building.latitude), "35.228100")

    def test_admin_cannot_save_impossible_coordinates(self):
        self.client.force_authenticate(user=self.admin)
        response = self.client.patch(f"/api/buildings/{self.building.pk}/", {"latitude": "95"}, format="json")
        self.assertEqual(response.status_code, status.HTTP_400_BAD_REQUEST)

    def test_admin_code_is_stored_upper_case(self):
        self.client.force_authenticate(user=self.admin)
        response = self.client.post(
            "/api/buildings/",
            {"code": " law ", "name": "Faculty of Law", "latitude": "35.228", "longitude": "33.3275"},
            format="json",
        )
        self.assertEqual(response.status_code, status.HTTP_201_CREATED)
        self.assertEqual(response.data["code"], "LAW")


class SeedBuildingTests(APITestCase):
    def test_every_seeded_classroom_has_a_building_on_the_map(self):
        call_command("seed_data", stdout=StringIO())
        self.assertEqual(Building.objects.count(), len(BUILDINGS))
        codes = set(Building.objects.values_list("code", flat=True))
        classrooms = list(Course.objects.values_list("classroom", flat=True)) + [exam[4] for exam in EXAMS]
        missing = {room for room in classrooms if classroom_building_code(room) not in codes}
        self.assertEqual(missing, set())

    def test_reseed_keeps_admin_corrected_coordinates(self):
        call_command("seed_data", stdout=StringIO())
        Building.objects.filter(code="FE").update(latitude="35.230000")
        call_command("seed_data", stdout=StringIO())
        self.assertEqual(str(Building.objects.get(code="FE").latitude), "35.230000")
        self.assertEqual(Building.objects.count(), len(BUILDINGS))
