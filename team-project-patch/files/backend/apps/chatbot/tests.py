
"""
WBS 4.1 & 5.1 - Unit Tests for AI Chatbot & RAG Engine
TC-03: Course and exam database queries
TC-04: Regulation RAG and strict context prompting
Risk R1: Response time below 3000 ms
Risk R2: Hallucination prevention
Owner: Mustafa Özgür Güdükboy (20220404)
"""

from datetime import date
from unittest.mock import patch

from django.contrib.auth import get_user_model
from django.test import override_settings
from django.utils import timezone
from rest_framework import status
from rest_framework.test import APITestCase

from apps.chatbot.models import ChatQueryLog
from apps.chatbot.services import _cached_rag_answer
from apps.courses.models import Course, Exam


@override_settings(OPENAI_API_KEY="", LLM_API_KEY="")
class ChatbotRAGTests(APITestCase):

    def setUp(self):
        _cached_rag_answer.cache_clear()

        self.course = Course.objects.create(
            code="SWE488",
            name="Software Implementation",
            instructor="Dr. NEU",
            day="Wednesday",
            start_time="09:00",
            end_time="12:00",
            classroom="FE-101",
        )

        Exam.objects.create(
            course=self.course,
            exam_type="Midterm",
            exam_date=date(2026, 11, 10),
            exam_time="10:00",
            classroom="Amfi-2",
        )

        Exam.objects.create(
            course=self.course,
            exam_type="Final",
            exam_date=date(2026, 12, 20),
            exam_time="14:00",
            classroom="Amfi-3",
        )

    def test_tc03_english_midterm_query_under_3_seconds(self):
        """TC-03: English midterm query returns the correct database record."""

        response = self.client.post(
            "/api/chatbot/ask/",
            {"question": "When is the SWE488 midterm exam?"},
            format="json",
        )

        self.assertEqual(response.status_code, status.HTTP_200_OK)
        self.assertIn("2026-11-10", response.data["answer"])
        self.assertIn("Amfi-2", response.data["answer"])
        self.assertEqual(response.data["source_type"], "DATABASE")
        self.assertLess(response.data["response_time_ms"], 3000)

    def test_tc03_turkish_vize_query(self):
        """TC-03: Turkish vize query returns the Midterm record."""

        response = self.client.post(
            "/api/chatbot/ask/",
            {"question": "SWE488 vize sınavı ne zaman?"},
            format="json",
        )

        self.assertEqual(response.status_code, status.HTTP_200_OK)
        self.assertIn("2026-11-10", response.data["answer"])
        self.assertIn("Amfi-2", response.data["answer"])
        self.assertEqual(response.data["source_type"], "DATABASE")

    def test_tc03_turkish_final_query(self):
        """TC-03: Turkish final query returns the Final record."""

        response = self.client.post(
            "/api/chatbot/ask/",
            {"question": "SWE488 final sınavı ne zaman?"},
            format="json",
        )

        self.assertEqual(response.status_code, status.HTTP_200_OK)
        self.assertIn("2026-12-20", response.data["answer"])
        self.assertIn("Amfi-3", response.data["answer"])
        self.assertEqual(response.data["source_type"], "DATABASE")

    def test_tc03_course_classroom_query(self):
        """TC-03: Course classroom query returns the course schedule."""

        response = self.client.post(
            "/api/chatbot/ask/",
            {"question": "SWE488 dersliği nerede?"},
            format="json",
        )

        self.assertEqual(response.status_code, status.HTTP_200_OK)
        self.assertIn("FE-101", response.data["answer"])
        self.assertEqual(response.data["source_type"], "DATABASE")

    def test_tc04_regulation_rag_query_quotes_article(self):
        """TC-04: Add-drop question retrieves Article 14."""

        response = self.client.post(
            "/api/chatbot/ask/",
            {"question": "What are the course add-drop rules?"},
            format="json",
        )

        self.assertEqual(response.status_code, status.HTTP_200_OK)
        self.assertIn("Article 14", response.data["answer"])
        self.assertEqual(response.data["source_type"], "RAG")

    def test_turkish_regulation_question_returns_the_source_article(self):
        response = self.client.post(
            "/api/chatbot/ask/", {"question": "Devamsızlık kuralları nedir?"}, format="json"
        )
        self.assertEqual(response.status_code, status.HTTP_200_OK)
        self.assertIn("Article 18", response.data["answer"])
        self.assertEqual(response.data["citations"], ["Article 18 - Attendance Requirements"])

    def test_risk_r2_unknown_information_not_invented(self):
        """Risk R2: Unknown regulation information must not be invented."""

        from apps.chatbot.rag_engine import generate_rag_answer

        answer, citations = generate_rag_answer(
            "What is the university rule for dragon riding licenses?"
        )

        self.assertIn(
            "does not contain",
            answer.lower()
        )

        self.assertEqual(citations, [])

    def test_risk_r1_response_under_3_seconds(self):
        """Risk R1: Regulation response must be below 3000 ms."""

        response = self.client.post(
            "/api/chatbot/ask/",
            {"question": "What are the attendance requirements?"},
            format="json",
        )

        self.assertEqual(response.status_code, status.HTTP_200_OK)
        self.assertLess(response.data["response_time_ms"], 3000)

    @patch(
        "apps.chatbot.services.generate_rag_answer",
        return_value=("Test regulation answer", ["Article 14"])
    )
    def test_rag_cache_reuses_repeated_question(self, mock_rag):
        """Repeated regulation questions should use the in-memory cache."""

        question = "What are the course add-drop rules?"

        first_response = self.client.post(
            "/api/chatbot/ask/",
            {"question": question},
            format="json",
        )

        second_response = self.client.post(
            "/api/chatbot/ask/",
            {"question": question},
            format="json",
        )

        self.assertEqual(first_response.status_code, status.HTTP_200_OK)
        self.assertEqual(second_response.status_code, status.HTTP_200_OK)

        self.assertEqual(mock_rag.call_count, 1)

        self.assertEqual(
            second_response.data["answer"],
            "Test regulation answer"
        )


class ChatHistoryTests(APITestCase):
    url = "/api/chatbot/history/"

    @classmethod
    def setUpTestData(cls):
        users = get_user_model().objects
        cls.student = users.create_user(student_number="1001", full_name="First Student")
        other = users.create_user(student_number="1002", full_name="Second Student")
        for i, owner in enumerate([cls.student] * 21 + [other, None]):
            ChatQueryLog.objects.create(
                user=owner, question=str(i), answer="Answer", response_time_ms=1
            )
        # A tie in the timestamps must still produce a stable newest-first window.
        ChatQueryLog.objects.update(created_at=timezone.now())

    def test_only_twenty_most_recent_own_queries_are_visible(self):
        self.client.force_authenticate(self.student)
        response = self.client.get(self.url)
        self.assertEqual(response.status_code, status.HTTP_200_OK)
        self.assertEqual(
            [row["question"] for row in response.data],
            [str(i) for i in range(20, 0, -1)],
        )

    def test_clear_also_removes_older_entries_and_preserves_other_users(self):
        self.client.force_authenticate(self.student)
        self.assertEqual(self.client.delete(self.url).status_code, status.HTTP_204_NO_CONTENT)
        self.assertCountEqual(
            ChatQueryLog.objects.values_list("question", flat=True), ["21", "22"]
        )

    def test_anonymous_requests_cannot_read_or_clear_history(self):
        self.assertEqual(self.client.get(self.url).status_code, status.HTTP_401_UNAUTHORIZED)
        self.assertEqual(self.client.delete(self.url).status_code, status.HTTP_401_UNAUTHORIZED)
        self.assertEqual(ChatQueryLog.objects.count(), 23)


@override_settings(OPENAI_API_KEY="", LLM_API_KEY="")
class ChatHistoryIsolationAPITests(APITestCase):
    ask_url = "/api/chatbot/ask/"
    history_url = "/api/chatbot/history/"

    @classmethod
    def setUpTestData(cls):
        user_model = get_user_model()
        cls.student_one = user_model.objects.create_user(
            student_number="20229001",
            full_name="Student One",
        )
        cls.student_two = user_model.objects.create_user(
            student_number="20229002",
            full_name="Student Two",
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

    def test_two_students_midterm_history_is_isolated_and_clear_only_deletes_own_records(self):
        question_one = "When is the SWE488 Midterm exam?"
        question_two = "What time and classroom is the SWE488 Midterm exam?"

        self.client.force_authenticate(user=self.student_one)
        first_ask = self.client.post(
            self.ask_url,
            {"question": question_one},
            format="json",
        )
        self.assertEqual(first_ask.status_code, status.HTTP_200_OK)
        self.assertEqual(first_ask.data["source_type"], "DATABASE")
        self.assertIn("2026-11-10", first_ask.data["answer"])
        self.assertIn("10:00", first_ask.data["answer"])
        self.assertIn("Amfi-2", first_ask.data["answer"])

        self.client.force_authenticate(user=self.student_two)
        second_ask = self.client.post(
            self.ask_url,
            {"question": question_two},
            format="json",
        )
        self.assertEqual(second_ask.status_code, status.HTTP_200_OK)
        self.assertEqual(second_ask.data["source_type"], "DATABASE")
        self.assertIn("2026-11-10", second_ask.data["answer"])
        self.assertIn("10:00", second_ask.data["answer"])
        self.assertIn("Amfi-2", second_ask.data["answer"])

        student_one_log = ChatQueryLog.objects.get(user=self.student_one)
        student_two_log = ChatQueryLog.objects.get(user=self.student_two)
        self.assertNotEqual(student_one_log.id, student_two_log.id)
        self.assertEqual(student_one_log.question, question_one)
        self.assertEqual(student_two_log.question, question_two)
        self.assertEqual(student_one_log.source_type, "DATABASE")
        self.assertEqual(student_two_log.source_type, "DATABASE")

        self.client.force_authenticate(user=self.student_one)
        first_history = self.client.get(self.history_url)
        self.assertEqual(first_history.status_code, status.HTTP_200_OK)
        self.assertEqual([row["id"] for row in first_history.data], [student_one_log.id])
        self.assertEqual(first_history.data[0]["question"], question_one)
        self.assertEqual(first_history.data[0]["answer"], first_ask.data["answer"])
        self.assertEqual(first_history.data[0]["source_type"], "DATABASE")

        self.client.force_authenticate(user=self.student_two)
        second_history = self.client.get(self.history_url)
        self.assertEqual(second_history.status_code, status.HTTP_200_OK)
        self.assertEqual([row["id"] for row in second_history.data], [student_two_log.id])
        self.assertEqual(second_history.data[0]["question"], question_two)
        self.assertEqual(second_history.data[0]["answer"], second_ask.data["answer"])
        self.assertEqual(second_history.data[0]["source_type"], "DATABASE")

        self.client.force_authenticate(user=self.student_one)
        clear_response = self.client.delete(self.history_url)
        self.assertEqual(clear_response.status_code, status.HTTP_204_NO_CONTENT)

        first_history_after_clear = self.client.get(self.history_url)
        self.assertEqual(first_history_after_clear.status_code, status.HTTP_200_OK)
        self.assertEqual(first_history_after_clear.data, [])
        self.assertFalse(ChatQueryLog.objects.filter(id=student_one_log.id).exists())
        self.assertFalse(ChatQueryLog.objects.filter(user=self.student_one).exists())

        self.client.force_authenticate(user=self.student_two)
        second_history_after_clear = self.client.get(self.history_url)
        self.assertEqual(second_history_after_clear.status_code, status.HTTP_200_OK)
        self.assertEqual([row["id"] for row in second_history_after_clear.data], [student_two_log.id])
        self.assertEqual(second_history_after_clear.data[0]["question"], question_two)
        self.assertEqual(second_history_after_clear.data[0]["answer"], second_ask.data["answer"])
        self.assertEqual(second_history_after_clear.data[0]["source_type"], "DATABASE")

        self.assertEqual(list(ChatQueryLog.objects.values_list("id", flat=True)), [student_two_log.id])
        preserved_log = ChatQueryLog.objects.get(id=student_two_log.id)
        self.assertEqual(preserved_log.user_id, self.student_two.id)
        self.assertEqual(preserved_log.question, question_two)
        self.assertEqual(preserved_log.answer, second_ask.data["answer"])
        self.assertEqual(preserved_log.source_type, "DATABASE")
