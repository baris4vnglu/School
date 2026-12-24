"""From headlines to a news score, and from a score to a price path."""

import re

import numpy as np
import pandas as pd

from . import events

ABOUT_GOLD = re.compile(r"\b(?:gold|bullion|xau|precious metals?)\b", re.I)
FEW_NEWS = 3.0  # pulls the score towards 0 when there are only a few fresh headlines


def impact(headline: str, polarity: float) -> tuple[float, dict[str, float], bool]:
    """(push on gold from -1 to 1, events found, is the headline relevant)

    FinBERT says whether news is good or bad in general. That is not the same as good for
    gold: "war escalates" is bad news but lifts gold. So known events decide first, and
    FinBERT's polarity counts only when the headline is about gold itself.
    """
    found = events.find(headline)
    push = float(np.clip(sum(found.values()), -1, 1))
    about_gold = bool(ABOUT_GOLD.search(headline))
    if found and about_gold:
        return (push + polarity) / (1 + abs(polarity)), found, True  # neutral wording leaves the event as it is
    if found:
        return push, found, True
    return (polarity if about_gold else 0.0), found, about_gold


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
    """How much each event adds to the score, for the chart."""
    total = scored["weight"].sum() + FEW_NEWS
    out: dict[str, float] = {}
    for _, row in scored.iterrows():
        size = sum(abs(v) for v in row["events"].values())
        for key, push in row["events"].items():
            out[key] = out.get(key, 0.0) + row["impact"] * row["weight"] / total * abs(push) / size
        if not row["events"] and row["weight"]:
            out["gold_mood"] = out.get("gold_mood", 0.0) + row["impact"] * row["weight"] / total
    return pd.Series(out, dtype=float).sort_values()


def scenario_score(keys: list[str], intensity: float) -> float:
    return float(np.clip(sum(events.BY_KEY[k].push for k in keys) * intensity, -1, 1))


def path(base: pd.Series, sigma: float, score: float, strength: float, lasts: int) -> pd.Series:
    """Move the ARIMA price by the news.

    At score 1 and strength 1 the price moves by one standard deviation of the ARIMA error,
    which grows with the square root of time and stops growing after `lasts` steps.
    """
    steps = np.minimum(np.arange(1, len(base) + 1), lasts)
    return base * np.exp(score * strength * sigma * np.sqrt(steps))
