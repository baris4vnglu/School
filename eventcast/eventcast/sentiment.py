"""Headline sentiment with FinBERT, a BERT model trained on financial text."""

import re
from dataclasses import dataclass

FINBERT = "ProsusAI/finbert"  # English only; about 440 MB, downloaded once


@dataclass(frozen=True)
class Sentiment:
    positive: float
    negative: float
    neutral: float

    @property
    def polarity(self) -> float:
        """From -1 (bad news) to +1 (good news)."""
        return self.positive - self.negative

    @property
    def label(self) -> str:
        return max(("positive", "negative", "neutral"), key=lambda k: getattr(self, k))


class FinBert:
    name = "FinBERT"

    def __init__(self):
        from transformers import pipeline

        self.model = pipeline("text-classification", model=FINBERT, tokenizer=FINBERT, top_k=None)

    def score(self, headlines: list[str]) -> list[Sentiment]:
        if not headlines:
            return []
        rows = self.model(headlines, truncation=True, batch_size=16)
        return [Sentiment(**{r["label"].lower(): float(r["score"]) for r in row}) for row in rows]


class WordList:
    """Stand-in for when FinBERT cannot be loaded. Much weaker: it only counts words."""

    name = "word list"
    GOOD = re.compile(r"\b(?:ris|gain|jump|climb|surg|rall|soar|record|strong|boost|rebound|recover|high)\w*", re.I)
    BAD = re.compile(r"\b(?:fall|fell|drop|slip|slid|slump|plung|tumbl|sink|weak|loss|lose|crash|fear|declin|low|retreat)\w*", re.I)

    def score(self, headlines: list[str]) -> list[Sentiment]:
        out = []
        for h in headlines:
            good, bad = len(self.GOOD.findall(h)), len(self.BAD.findall(h))
            total = good + bad + 1
            out.append(Sentiment(good / total, bad / total, 1 / total))
        return out


def load() -> tuple[FinBert | WordList, str]:
    """FinBERT, or the word list together with the reason FinBERT is missing."""
    try:
        return FinBert(), ""
    except ImportError:
        return WordList(), "transformers / torch"
    except Exception as e:  # no internet on the first run, broken download, out of memory
        return WordList(), type(e).__name__
