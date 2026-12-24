"""
Tests for the Gemini / OpenAI-compatible LLM mode of the RAG engine.
The real API is never called: the OpenAI client is replaced by a mock.
Owner: Barış Avanoğlu (20220194)
"""
from types import SimpleNamespace
from unittest.mock import patch

from django.test import SimpleTestCase, override_settings

from apps.chatbot.rag_engine import generate_rag_answer

GEMINI = dict(
    LLM_API_KEY="test-key",
    LLM_BASE_URL="https://generativelanguage.googleapis.com/v1beta/openai/",
    LLM_MODEL="gemini-3.5-flash-lite",
    LLM_TIMEOUT_SECONDS=2.5,
    LLM_REASONING_EFFORT="none",
)


def completion(text):
    return SimpleNamespace(choices=[SimpleNamespace(message=SimpleNamespace(content=text))])


@override_settings(**GEMINI)
class GeminiModeTests(SimpleTestCase):
    @patch("openai.OpenAI")
    def test_gemini_answer_is_used_with_its_cited_article(self, client_class):
        create = client_class.return_value.chat.completions.create
        create.return_value = completion("Article 18'e göre derslerin en az %70'ine katılmalısın.")

        answer, citations = generate_rag_answer("Devamsızlık kuralları nedir?")

        self.assertIn("%70", answer)
        self.assertEqual(citations, ["Article 18 - Attendance Requirements"])
        client_class.assert_called_once_with(
            api_key="test-key", base_url=GEMINI["LLM_BASE_URL"], timeout=2.5, max_retries=0
        )
        self.assertEqual(create.call_args.kwargs["model"], "gemini-3.5-flash-lite")
        self.assertEqual(create.call_args.kwargs["reasoning_effort"], "none")

    @patch("openai.OpenAI")
    def test_rate_limit_or_timeout_falls_back_to_the_regulation_text(self, client_class):
        client_class.return_value.chat.completions.create.side_effect = RuntimeError("429")

        answer, citations = generate_rag_answer("Devamsızlık kuralları nedir?")

        self.assertTrue(answer.startswith("According to Article 18"))
        self.assertEqual(citations, ["Article 18 - Attendance Requirements"])

    @patch("openai.OpenAI")
    def test_answer_without_a_retrieved_article_number_is_not_trusted(self, client_class):
        client_class.return_value.chat.completions.create.return_value = completion(
            "You can miss as many classes as you want."
        )

        answer, _ = generate_rag_answer("Devamsızlık kuralları nedir?")

        self.assertTrue(answer.startswith("According to Article 18"))


@override_settings(**GEMINI)
class GeminiCacheTests(SimpleTestCase):
    def setUp(self):
        from apps.chatbot.services import _cached_rag_answer

        self.cached = _cached_rag_answer
        self.cached.cache_clear()
        self.addCleanup(self.cached.cache_clear)

    @patch("openai.OpenAI")
    def test_fallback_after_a_timeout_is_not_cached(self, client_class):
        create = client_class.return_value.chat.completions.create
        create.side_effect = [
            RuntimeError("timeout"),
            completion("Article 18'e göre en az %70 devam gerekir."),
            AssertionError("the Gemini answer should come from the cache"),
        ]

        first, _ = self.cached("Devamsızlık kuralları nedir?")
        second, _ = self.cached("Devamsızlık kuralları nedir?")
        third, _ = self.cached("Devamsızlık kuralları nedir?")

        self.assertTrue(first.startswith("According to Article 18"))
        self.assertIn("%70", second)
        self.assertEqual(third, second)
        self.assertEqual(create.call_count, 2)
