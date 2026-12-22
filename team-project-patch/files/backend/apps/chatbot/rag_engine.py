
"""
WBS 4.1 - RAG Mechanism & Regulations KB Integration (OpenAI and regulation retrieval)
Mitigates Risk R1 (<3s NFR via caching) and Risk R2 (Strict Context Prompting against Hallucination).
Owner: Mustafa Özgür Güdükboy (20220404)
"""

import logging
import re
import threading
import unicodedata
from math import sqrt
from pathlib import Path

from django.conf import settings
from pypdf import PdfReader


logger = logging.getLogger(__name__)

# Remembers, per thread, whether the last answer had to skip a configured LLM
# (rate limit, error or timeout). Such answers should not be cached.
_llm_state = threading.local()


def last_answer_skipped_llm() -> bool:
    return getattr(_llm_state, "skipped", False)

STOP_WORDS = set(
    "what which how when where is are the for a an of in on to and or it can i my "
    "university rule rules about course courses information student students do does "
    "ve ne nedir nasil bir icin kural kurallari ders dersin universite ogrenci".split()
)
TOPIC_ALIASES = {
    "add drop": ("add-drop", "add drop", "ders ekleme", "ders birakma"),
    "withdrawal": ("withdraw", "withdrawal", "dersten cekilme"),
    "attendance": ("attendance", "absent", "devam", "devamsizlik", "yoklama"),
    "grading": ("gpa", "cgpa", "grade", "grading", "not ortalamasi"),
    "exams": ("exam", "exams", "examination", "sinav", "vize", "final"),
}

STRICT_CONTEXT_SYSTEM_PROMPT = """You are the official AI-Powered University Student Assistant.

CRITICAL INSTRUCTION (Risk R2 Mitigation - Strict Context Prompting):
1. Answer the student's question ONLY using the provided University Regulation Articles or Database Facts below.
2. Always quote the relevant Article number (e.g., "According to Article 14...") when answering regulation questions.
3. If the answer is not present in the provided context, state clearly that the regulation document does not contain that information. Never hallucinate or invent rules.
4. The regulation context is in English, but reply in the language of the STUDENT QUESTION. If the question is in Turkish, write the whole answer in Turkish and start like "Article 18'e göre, ..." instead of "According to Article 18". Keep the answer short: 1 to 4 sentences.
5. Always write the article reference exactly in English form, for example "Article 18", even in a Turkish answer (never "Madde 18").
"""


def get_regulations_directory() -> Path:
    """Returns the university regulations directory."""
    return Path(
        getattr(
            settings,
            "REGULATIONS_DIR",
            Path(__file__).resolve().parent.parent.parent / "data" / "regulations"
        )
    )


def split_regulation_articles(content: str, source_name: str) -> list[dict]:
    """Splits regulation content into individual articles."""
    articles = []

    raw_blocks = re.split(
        r"\n(?=Article\s+\d+)",
        content.replace("\r", "\n")
    )

    for block in raw_blocks:
        block = block.strip()

        if not block:
            continue

        first_line = block.splitlines()[0].strip().rstrip(":")

        articles.append({
            "title": first_line,
            "content": block,
            "source": source_name
        })

    return articles


def load_pdf_regulations() -> list[dict]:
    """Reads PDF regulation documents using pypdf."""
    reg_dir = get_regulations_directory()
    articles = []

    if not reg_dir.exists():
        return articles

    for pdf_file in reg_dir.glob("*.pdf"):
        try:
            reader = PdfReader(str(pdf_file))

            content = "\n".join(
                page.extract_text() or ""
                for page in reader.pages
            )

            if content.strip():
                articles.extend(
                    split_regulation_articles(content, pdf_file.name)
                )

        except Exception as error:
            logger.warning("Could not read %s: %s", pdf_file.name, error)

    return articles


def load_regulation_articles() -> list[dict]:
    """Loads regulation articles from both TXT and PDF files."""
    reg_dir = get_regulations_directory()
    articles = []

    if not reg_dir.exists():
        return articles

    for txt_file in reg_dir.glob("*.txt"):
        try:
            content = txt_file.read_text(encoding="utf-8")

            articles.extend(
                split_regulation_articles(content, txt_file.name)
            )

        except (OSError, UnicodeError) as error:
            logger.warning("Could not read %s: %s", txt_file.name, error)

    articles.extend(load_pdf_regulations())

    return articles


def regulation_terms(text: str) -> set[str]:
    normalized = unicodedata.normalize("NFKD", text.casefold().replace("ı", "i"))
    normalized = "".join(char for char in normalized if not unicodedata.combining(char))
    terms = set(re.findall(r"[a-z0-9]+", normalized)) - STOP_WORDS
    for topic, aliases in TOPIC_ALIASES.items():
        if any(re.search(rf"\b{re.escape(alias)}\b", normalized) for alias in aliases):
            terms.add(f"topic:{topic}")
    return terms


def retrieve_relevant_regulations(query: str, top_k: int = 2) -> list[dict]:
    """Rank regulation articles by cosine similarity and title/topic matches."""
    query_terms = regulation_terms(query)
    if not query_terms:
        return []

    scored = []
    for article in load_regulation_articles():
        if not re.match(r"Article\s+\d+\b", article["title"], flags=re.IGNORECASE):
            continue
        title_terms = regulation_terms(article["title"])
        article_terms = regulation_terms(article["content"])
        matches = query_terms & article_terms
        if matches:
            similarity = len(matches) / sqrt(len(query_terms) * len(article_terms))
            title_matches = query_terms & title_terms
            topic_matches = {term for term in title_matches if term.startswith("topic:")}
            scored.append((similarity + len(title_matches) + len(topic_matches), article))

    scored.sort(key=lambda item: item[0], reverse=True)
    return [article for _, article in scored[:top_k]]


def generate_rag_answer(
    question: str
) -> tuple[str, list[str]]:
    """
    Executes Strict Context Prompting over retrieved regulation articles.

    Uses the configured LLM (Gemini or OpenAI) when an API key is set.
    Otherwise, uses a deterministic local fallback.
    """

    _llm_state.skipped = False

    matched_articles = retrieve_relevant_regulations(
        question,
        top_k=2
    )

    # Hallucination prevention: no answer without relevant context.
    if not matched_articles:
        return (
            "The university regulation knowledge base does not contain this information. "
            "Please contact the Student Affairs Office for clarification.",
            []
        )

    citations = [
        article["title"]
        for article in matched_articles
    ]

    context_text = "\n\n".join(
        article["content"]
        for article in matched_articles
    )

    api_key = settings.LLM_API_KEY.strip()

    if api_key and api_key != "your-openai-api-key-here":
        try:
            from openai import OpenAI

            client = OpenAI(
                api_key=api_key,
                base_url=settings.LLM_BASE_URL,
                timeout=settings.LLM_TIMEOUT_SECONDS,
                max_retries=0,
            )

            options = {}
            if settings.LLM_REASONING_EFFORT:
                options["reasoning_effort"] = settings.LLM_REASONING_EFFORT

            completion = client.chat.completions.create(
                model=settings.LLM_MODEL,
                temperature=0.0,
                max_completion_tokens=400,
                messages=[
                    {
                        "role": "system",
                        "content": STRICT_CONTEXT_SYSTEM_PROMPT
                    },
                    {
                        "role": "user",
                        "content": (
                            f"REGULATION CONTEXT:\n{context_text}\n\n"
                            f"STUDENT QUESTION:\n{question}"
                        )
                    }
                ],
                **options,
            )

            answer = completion.choices[0].message.content

            if answer:
                used_articles = set(re.findall(r"\barticle\s+(\d+)\b", answer, re.IGNORECASE))
                cited_articles = {title.split()[1]: title for title in citations}
                if used_articles and used_articles <= cited_articles.keys():
                    citations = [title for number, title in cited_articles.items() if number in used_articles]
                    return answer.strip(), citations

        except Exception as error:
            logger.warning("LLM RAG unavailable (%s). Returning the source extract.", type(error).__name__)

        _llm_state.skipped = True

    # Fast deterministic fallback for offline testing.
    primary = matched_articles[0]

    lines = [
        line.strip()
        for line in primary["content"].splitlines()
        if line.strip()
    ]

    header = lines[0].rstrip(":")
    body_summary = " ".join(lines[1:])

    answer = f"According to {header}: {body_summary}"

    return answer, [primary["title"]]
