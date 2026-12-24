"""
Retrieval tests for the 2026-2027 Software Engineering handbook articles (101-115).
Owner: Barış Avanoğlu (20220194)
"""
from django.test import SimpleTestCase

from apps.chatbot.rag_engine import (
    load_regulation_articles,
    retrieve_relevant_regulations,
)


def first_article(question):
    articles = retrieve_relevant_regulations(question)
    return articles[0]["title"].split()[1] if articles else None


class HandbookRetrievalTests(SimpleTestCase):
    def test_handbook_articles_are_loaded(self):
        numbers = {article["title"].split()[1] for article in load_regulation_articles()}
        self.assertTrue({str(n) for n in range(101, 116)} <= numbers)

    def test_handbook_questions_find_the_right_article(self):
        cases = {
            "Mezuniyet şartları nelerdir?": "101",
            "Which courses are in semester 7?": "105",
            "What are the technical elective courses?": "106",
            "What letter grade is 87?": "107",
            "Harf notları nedir?": "107",
            "What should I do with a medical report?": "110",
            "When are the spring 2027 final exams?": "112",
            "Bahar ara sınavları ne zaman?": "112",
            "When is the summer term?": "113",
            "Ders kaydı nasıl yapılır?": "114",
            "Where is the student affairs office?": "115",
            "Öğrenci işleri nerede?": "115",
        }
        for question, number in cases.items():
            with self.subTest(question=question):
                self.assertEqual(first_article(question), number)

    def test_existing_regulation_answers_still_rank_first(self):
        self.assertEqual(first_article("What are the course add-drop rules?"), "14")
        self.assertEqual(first_article("When is the Fall 2026 midterm exam week?"), "22")
        self.assertEqual(first_article("What courses and minimum CGPA do I need to graduate?"), "25")
        self.assertEqual(first_article("Devamsızlık kuralları nedir?"), "18")
