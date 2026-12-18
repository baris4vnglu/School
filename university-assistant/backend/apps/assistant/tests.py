from django.test import TestCase
from rest_framework.test import APIClient

from apps.courses import seed_data


class AssistantTests(TestCase):
    @classmethod
    def setUpTestData(cls):
        seed_data.run()

    def ask(self, question):
        response = APIClient().post("/api/assistant/ask/", {"question": question}, format="json")
        self.assertEqual(response.status_code, 200)
        return response.data

    def test_courses_by_day(self):
        data = self.ask("Çarşamba hangi derslerim var?")
        joined = " ".join(data["items"])
        self.assertIn("SWE488", joined)
        self.assertIn("SWE314", joined)
        self.assertNotIn("MAT101", joined)

    def test_midterm_of_course(self):
        data = self.ask("SWE488 vizesi ne zaman?")
        self.assertEqual(len(data["items"]), 1)
        self.assertIn("11 Kasım 2026", data["items"][0])

    def test_uppercase_english_question(self):
        data = self.ask("WHEN IS THE MAT101 MIDTERM EXAM?")
        self.assertEqual(len(data["items"]), 1)
        self.assertIn("MAT101", data["items"][0])

    def test_important_announcements(self):
        data = self.ask("Önemli duyurular neler?")
        joined = " ".join(data["items"])
        self.assertIn("18 Aralık 2026", joined)
        self.assertNotIn("Kütüphane", joined)

    def test_unknown_question(self):
        data = self.ask("Hava nasıl?")
        self.assertEqual(data["items"], [])
        self.assertIn("anlayamadım", data["answer"])

    def test_logged_in_user_can_ask_without_csrf_token(self):
        from django.contrib.auth import get_user_model
        from django.test import Client

        get_user_model().objects.create_user("staff", password="pass12345", is_staff=True)
        client = Client(enforce_csrf_checks=True)
        client.login(username="staff", password="pass12345")
        response = client.post(
            "/api/assistant/ask/", {"question": "SWE488 vizesi"}, content_type="application/json"
        )
        self.assertEqual(response.status_code, 200)
