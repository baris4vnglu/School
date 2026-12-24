"""Gold prices: live daily, built-in monthly, or the user's own CSV. All in USD per troy ounce."""

from pathlib import Path

import pandas as pd

from .texts import DataError

MONTHLY_FILE = Path(__file__).resolve().parent.parent / "data" / "gold_monthly.csv"
DATE_NAMES = ("date", "tarih", "time", "datetime")
PRICE_NAMES = ("price", "close", "fiyat", "kapanış", "kapanis", "şimdi", "simdi", "last", "adj close")


def tidy(series: pd.Series) -> pd.Series:
    """Sort, drop bad rows and put the series on a regular daily (B) or monthly (MS) calendar."""
    s = pd.to_numeric(series, errors="coerce")
    s = s[s.index.notna()].dropna()
    s = s[s > 0].sort_index()
    s = s[~s.index.duplicated(keep="last")]
    if len(s) < 60:
        raise DataError("err_few", len(s))
    if s.index.to_series().diff().dt.days.median() > 20:
        s.index = s.index.to_period("M").to_timestamp()
        return s[~s.index.duplicated(keep="last")].asfreq("MS").ffill().rename("price")
    s.index = s.index.normalize()
    return s[~s.index.duplicated(keep="last")].asfreq("B").ffill().dropna().rename("price")


def is_monthly(prices: pd.Series) -> bool:
    return prices.index.freqstr == "MS"


def built_in() -> pd.Series:
    """Monthly averages, 1960 to November 2026 (World Bank)."""
    return tidy(pd.read_csv(MONTHLY_FILE, index_col="date", parse_dates=True)["price"])


def live(years: int = 5) -> pd.Series:
    """Daily gold futures (GC=F) from Yahoo Finance."""
    import yfinance

    try:
        data = yfinance.Ticker("GC=F").history(period=f"{years}y", interval="1d", timeout=15)
    except Exception as e:  # yfinance raises many different types when the network fails
        raise DataError("err_offline", "Yahoo Finance") from e
    if data is None or data.empty:
        raise DataError("err_empty", "Yahoo Finance")
    data.index = data.index.tz_localize(None)
    return tidy(data["Close"])


def to_number(column: pd.Series) -> pd.Series:
    """Read 1234.5, "1,234.50" and the Turkish "1.234,50"."""
    if pd.api.types.is_numeric_dtype(column):
        return column
    s = column.astype(str).str.replace(r"[^\d.,-]", "", regex=True)
    if s.str.contains(r",\d{1,2}$").mean() > 0.5 or s.str.contains(r"\.\d{3},").any():
        s = s.str.replace(".", "", regex=False).str.replace(",", ".", regex=False)
    return pd.to_numeric(s.str.replace(",", "", regex=False), errors="coerce")


def from_csv(file) -> pd.Series:
    """Any CSV with a date column and a price/close column."""
    try:
        data = pd.read_csv(file, sep=None, engine="python")
    except Exception as e:
        raise DataError("err_csv") from e
    names = {str(c).strip().lower(): c for c in data.columns}
    date = next((names[n] for n in DATE_NAMES if n in names), None)
    price = next((names[n] for n in PRICE_NAMES if n in names), None)
    if date is None or price is None:
        raise DataError("err_price_columns")
    text = data[date].astype(str)
    day_first = bool(text.str.match(r"\d{1,2}[./]").mean() > 0.5)
    index = pd.to_datetime(text, dayfirst=day_first, errors="coerce", format="mixed")
    return tidy(pd.Series(to_number(data[price]).to_numpy(), index=pd.DatetimeIndex(index)))
