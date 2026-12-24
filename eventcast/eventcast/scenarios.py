"""From headlines to a news score, and from a score to a price path."""

import re

import numpy as np
import pandas as pd

from . import events

ABOUT_GOLD = re.compile(r"\b(?:gold|bullion|xau|precious metals?)\b", re.I)
FEW_NEWS = 3.0  # pulls the score towards 0 when there are only a few fresh headlines


def _parts(headline: str, polarity: float) -> tuple[dict[str, float], float, float, bool]:
    """(events found, weight of the events, weight of FinBERT's tone, is it about gold)

    FinBERT says whether news is good or bad in general. That is not the same as good for
    gold: "war escalates" is bad news but lifts gold. So known events decide first, and
    FinBERT's tone counts only when the headline is about gold itself.
    """
    found = events.find(headline)
    about_gold = bool(ABOUT_GOLD.search(headline))
    total = sum(found.values())
    scale = 1 / max(1.0, abs(total))  # keeps the push between -1 and 1
    if found and about_gold:
        both = 1 / (1 + abs(polarity))  # neutral wording leaves the event as it is
        return found, both * scale, both, True
    if found:
        return found, scale, 0.0, True
    return found, 0.0, float(about_gold), about_gold


def impact(headline: str, polarity: float) -> tuple[float, dict[str, float], bool]:
    """(push on gold from -1 to 1, events found, is the headline relevant)"""
    found, event_share, tone_share, relevant = _parts(headline, polarity)
    return event_share * sum(found.values()) + tone_share * polarity, found, relevant


def score_news(news: pd.DataFrame, sentiments: list, half_life: float = 3.0, now=None) -> tuple[pd.DataFrame, float]:
    """Add impact and weight to each headline; return the overall score from -1 to 1."""
    df = news.copy()
    now = now or pd.Timestamp.now()
    results = [impact(h, s.polarity) for h, s in zip(df["headline"], sentiments)]
    df["finbert"] = [s.label for s in sentiments]
    df["polarity"] = [s.polarity for s in sentiments]
    df["impact"] = [r[0] for r in results]
    df["events"] = [r[1] for r in results]
    age = ((now - df["date"]).dt.total_seconds() / 86400).clip(lower=0).fillna(half_life)
    df["weight"] = 0.5 ** (age / half_life) * [float(r[2]) for r in results]
    total = float(df["weight"].sum())
    return df, float((df["impact"] * df["weight"]).sum() / (total + FEW_NEWS)) if total else 0.0


def by_event(scored: pd.DataFrame) -> pd.Series:
    """How much each event adds to the score, each with its own direction. Sums to the score."""
    total = scored["weight"].sum() + FEW_NEWS
    out: dict[str, float] = {}
    for _, row in scored.iterrows():
        found, event_share, tone_share, _ = _parts(row["headline"], row["polarity"])
        share = row["weight"] / total
        for key, push in found.items():
            out[key] = out.get(key, 0.0) + share * event_share * push
        if tone_share and share:
            out["gold_mood"] = out.get("gold_mood", 0.0) + share * tone_share * row["polarity"]
    return pd.Series({k: v for k, v in out.items() if v}, dtype=float).sort_values()


def scenario_score(keys: list[str], intensity: float) -> float:
    return float(np.clip(sum(events.BY_KEY[k].push for k in keys) * intensity, -1, 1))


def path(base: pd.Series, sigma: float, score: float, strength: float, lasts: int) -> pd.Series:
    """Move the ARIMA price by the news.

    At score 1 and strength 1 the price moves by one standard deviation of the ARIMA error,
    which grows with the square root of time and stops growing after `lasts` steps.
    """
    steps = np.minimum(np.arange(1, len(base) + 1), lasts)
    return base * np.exp(score * strength * sigma * np.sqrt(steps))
