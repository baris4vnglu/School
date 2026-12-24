
"""
WBS 4.1 & 5.1 - Hybrid Query Router
Course/Exam SQLite Lookup + Regulation RAG
Owner: Mustafa Özgür Güdükboy (20220404)
"""

import re
import time
from functools import lru_cache

from apps.courses.models import Announcement, Course, Exam
from .rag_engine import generate_rag_answer, last_answer_skipped_llm


class _UncachedAnswer(Exception):
    """Carries an answer past lru_cache, which never caches exceptions."""

    def __init__(self, result):
        super().__init__()
        self.result = result


@lru_cache(maxsize=256)
def _cached_rag_answer_or_raise(question: str) -> tuple[str, tuple[str, ...]]:
    answer, citations = generate_rag_answer(question)
    result = (answer, tuple(citations))
    if last_answer_skipped_llm():
        # The LLM was configured but busy or slow: try it again next time.
        raise _UncachedAnswer(result)
    return result


def _cached_rag_answer(question: str) -> tuple[str, tuple[str, ...]]:
    """
    Caches frequently asked regulation questions.
    Maximum cache size: 256 different questions.
    Fallback answers given while the LLM was unavailable are not cached.
    """
    try:
        return _cached_rag_answer_or_raise(question)
    except _UncachedAnswer as uncached:
        return uncached.result


_cached_rag_answer.cache_clear = _cached_rag_answer_or_raise.cache_clear


def _response(answer, source_type, citations, start_time):
    """Builds a consistent API response."""
    elapsed_ms = max(
        1,
        int((time.perf_counter() - start_time) * 1000)
    )

    return {
        "answer": answer,
        "source_type": source_type,
        "citations": citations,
        "response_time_ms": elapsed_ms,
    }


def answer_student_question(question: str) -> dict:
    """
    Hybrid query router:

    1. Course and exam questions -> SQLite database.
    2. Regulation questions -> RAG engine with caching.
    3. Supports Turkish and English queries.
    """

    start_time = time.perf_counter()

    clean_q = " ".join(question.strip().split())
    q_lower = clean_q.casefold()

    # Normalize Turkish characters for reliable keyword detection
    normalized_q = (
        q_lower
        .replace("ı", "i")
        .replace("İ", "i")
        .replace("ş", "s")
        .replace("ğ", "g")
        .replace("ü", "u")
        .replace("ö", "o")
        .replace("ç", "c")
    )

    # Detect course codes: SWE488, SWE401, AIC405
    course_code_match = re.search(
        r"\b([A-Za-z]{3}\s*\d{3})\b",
        clean_q
    )

    if course_code_match:
        normalized_code = (
            course_code_match.group(1)
            .replace(" ", "")
            .upper()
        )

        course = Course.objects.filter(
            code__iexact=normalized_code
        ).first()

        if course:
            exams = Exam.objects.filter(course=course)

            # Turkish and English exam keywords
            exam_keywords = (
                "midterm",
                "vize",
                "exam",
                "sinav",
                "final",
                "when",
                "ne zaman",
                "tarih",
                "date",
                "time",
                "saat",
            )

            is_exam_query = any(
                keyword in normalized_q
                for keyword in exam_keywords
            )

            if is_exam_query:

                if "final" in normalized_q:
                    target_type = "Final"

                elif (
                    "midterm" in normalized_q
                    or "vize" in normalized_q
                ):
                    target_type = "Midterm"

                else:
                    target_type = None

                if target_type:
                    exam = exams.filter(
                        exam_type__iexact=target_type
                    ).first()
                else:
                    exam = exams.first()

                if exam:
                    return _response(
                        (
                            f"The {course.code} ({course.name}) "
                            f"{exam.exam_type} exam is scheduled for "
                            f"{exam.exam_date} at {exam.exam_time} "
                            f"in classroom {exam.classroom}."
                        ),
                        "DATABASE",
                        [
                            f"SQLite DB: {course.code} - "
                            f"{exam.exam_type} Exam ({exam.exam_date})"
                        ],
                        start_time,
                    )

                if target_type:
                    return _response(
                        (
                            f"No {target_type} exam schedule was found "
                            f"for {course.code} in the database."
                        ),
                        "DATABASE",
                        [f"SQLite DB: {course.code} Exam Records"],
                        start_time,
                    )

            # General course timetable information
            return _response(
                (
                    f"{course.code} ({course.name}) is taught by "
                    f"{course.instructor} every {course.day} "
                    f"from {course.start_time} to {course.end_time} "
                    f"in classroom {course.classroom}."
                ),
                "DATABASE",
                [f"SQLite DB: Course Schedule ({course.code})"],
                start_time,
            )

    # Turkish and English announcement detection
    announcement_keywords = (
        "announcement",
        "announcements",
        "duyuru",
        "duyurular",
    )

    if any(
        keyword in normalized_q
        for keyword in announcement_keywords
    ):
        latest = Announcement.objects.first()

        if latest:
            return _response(
                (
                    f"Latest Announcement - {latest.title}: "
                    f"{latest.content}"
                ),
                "DATABASE",
                [f"SQLite DB: Announcement ({latest.title})"],
                start_time,
            )

    # Regulation questions -> Cached RAG Engine
    rag_answer, rag_citations = _cached_rag_answer(clean_q)

    return _response(
        rag_answer,
        "RAG",
        list(rag_citations),
        start_time,
    )
