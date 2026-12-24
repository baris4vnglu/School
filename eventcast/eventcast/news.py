"""Headlines: live from Google News, the built-in examples, or pasted / uploaded by the user."""

import re
from pathlib import Path

import pandas as pd

from .texts import DataError

SAMPLE_FILE = Path(__file__).resolve().parent.parent / "data" / "sample_news.csv"
FEED = "https://news.google.com/rss/search"
QUERY = '("gold price" OR "gold prices" OR bullion OR "federal reserve" OR "geopolitical") when:7d'
COLUMNS = ["date", "headline", "source"]


def table(rows) -> pd.DataFrame:
    df = pd.DataFrame(rows, columns=COLUMNS)
    df["headline"] = df["headline"].astype(str).str.strip().str.slice(0, 300)
    df["date"] = pd.to_datetime(df["date"], utc=True, errors="coerce", format="mixed").dt.tz_localize(None)
    df = df[df["headline"].str.len() > 5].drop_duplicates("headline")
    return df.sort_values("date", ascending=False).reset_index(drop=True)


def live(limit: int = 60) -> pd.DataFrame:
    import feedparser
    import requests

    try:
        r = requests.get(FEED, params={"q": QUERY, "hl": "en-US", "gl": "US", "ceid": "US:en"}, timeout=15)
        r.raise_for_status()
    except requests.RequestException as e:
        raise DataError("err_offline", "Google News") from e
    rows = []
    for item in feedparser.parse(r.content).entries[:limit]:
        source = (item.get("source") or {}).get("title", "")
        title = item.get("title", "")
        rows.append((item.get("published"), title.removesuffix(f" - {source}"), source))
    if not rows:
        raise DataError("err_empty", "Google News")
    return table(rows)


def sample(now: pd.Timestamp | None = None) -> pd.DataFrame:
    """Made-up headlines that show how the app works. They are not real news."""
    now = now or pd.Timestamp.now()
    df = pd.read_csv(SAMPLE_FILE)
    return table([(now - pd.Timedelta(days=d), h, "example") for d, h in zip(df["days_ago"], df["headline"])])


def pasted(text: str, now: pd.Timestamp | None = None) -> pd.DataFrame:
    """One headline per line."""
    now = now or pd.Timestamp.now()
    lines = [re.sub(r"^\s*(?:[-•*]|\d+[.)])\s+", "", line) for line in text.splitlines()]
    return table([(now, line, "") for line in lines if line.strip()])


def from_csv(file) -> pd.DataFrame:
    try:
        df = pd.read_csv(file, sep=None, engine="python")
    except Exception as e:
        raise DataError("err_csv") from e
    names = {str(c).strip().lower(): c for c in df.columns}
    headline = next((names[n] for n in ("headline", "title", "başlık", "baslik") if n in names), None)
    if headline is None:
        raise DataError("err_headline_column")
    date = next((names[n] for n in ("date", "tarih", "published") if n in names), None)
    source = names.get("source") or names.get("kaynak")
    today = pd.Timestamp.now()
    return table(
        list(zip(df[date] if date else [today] * len(df), df[headline], df[source] if source else [""] * len(df)))
    )
