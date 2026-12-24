# 🪙 EventCast AI

An AI gold price forecasting app that combines **past market prices** with **real financial news**.

- **ARIMA** forecasts the price from its own history.
- **FinBERT**, a language model trained on financial text, reads the mood of the headlines.
- A **Streamlit** dashboard shows the forecast, the news behind it, and lets you build "what if" scenarios.

Turkish / English. An educational project, **not investment advice**.

## Start (one click)

1. Install [Python 3.10+](https://www.python.org/downloads/) (on Windows, tick "Add to PATH").
2. In the `eventcast` folder, **Windows:** double-click `start.bat` · **Mac/Linux:** run `./start.sh`
3. The browser opens **http://localhost:8501**.

The first start is slow: it installs PyTorch, and FinBERT (about 440 MB) is downloaded once when news is first scored.
On Linux without an NVIDIA card, this smaller PyTorch saves several GB. Run it inside `.venv` before `start.sh`:
`pip install torch --index-url https://download.pytorch.org/whl/cpu`

## What is on the screen

| Tab | What you see |
|---|---|
| **Forecast** | ARIMA, ARIMA + news, and the range the price should stay in 80% of the time |
| **News** | Every headline with its FinBERT sentiment, the event found in it and its push on gold |
| **Build a scenario** | Pick events (rate cut, war, stronger dollar…) and watch the price path move |
| **How accurate is it?** | The model replayed on past prices, against the rule "the price stays the same" |

| | Sources |
|---|---|
| **Prices** | Live daily gold futures (Yahoo Finance) · built-in monthly prices 1960-2026 · your own CSV |
| **News** | Live headlines (Google News, last 7 days) · pasted headlines · CSV · made-up examples, marked as such |

If live prices are not available, the app says so and uses the built-in real prices. If live news is not available, it uses
no news; it never fills in the made-up examples by itself.

## How it works

```
Prices ──► log price ──► ADF test picks d ──► lowest-AIC ARIMA(p,d,q) ──► forecast + 80% / 95% range
                                                                              │
News ──► FinBERT sentiment ─┐                                                 ▼
     └─► event rules ───────┴─► push on gold per headline ──► news score ──► ARIMA + news
                                                               (-1 … +1)
```

**Why FinBERT is not enough on its own.** FinBERT calls "war escalates" *negative*, but war usually lifts gold. So
`events.py` first looks for 13 known events and their usual direction for gold. FinBERT's tone counts only when the
headline is about gold itself ("Gold prices slump"). "Rate cut hopes fade" is understood as the opposite of a rate cut.

**News score.** The weighted average of all pushes. A headline loses half its weight every 3 days, and a handful of
headlines cannot give a strong score.

**From score to price.** `ARIMA price × exp(score × strength × σ × √steps)`, where σ is the usual ARIMA error for one step. The
effect grows for 10 business days (2 months for monthly data), then stays.

## How good is it?

Built-in monthly data, last 36 months (Dec 2023 – Nov 2026), forecasting one month ahead, 20 years of history:

| | |
|---|---|
| ARIMA average error | 3.52% |
| "The price stays the same" average error | 3.91% |
| Inside the 80% range | 64% |

With live daily prices (3 years of history, last 120 business days, measured on 24.12.2026), ARIMA's error was 1.16%
against 1.15% for "the price stays the same", it got the direction right 53% of the time, and 78% of prices fell inside
the 80% range. **On daily data ARIMA does not beat the simplest rule**, and the app says so.

Read this carefully:

- Monthly values are **averages** over the month. Averaging makes neighbouring months look alike, which helps ARIMA in the
  monthly test. Daily data is the fair test.
- Only 64% of prices fell inside the "80%" range. Gold has been wilder than its history, so treat the range as too narrow.
- **The news effect is an assumption, not a measured result.** Its size is a slider. Testing it would need an archive of
  dated headlines.

## Files

| File | Job |
|---|---|
| `app.py` | The dashboard |
| `eventcast/prices.py`, `news.py` | Loading prices and headlines |
| `eventcast/forecast.py` | ARIMA and the back-test |
| `eventcast/sentiment.py` | FinBERT, with a simple word count if it cannot be loaded (the app warns you) |
| `eventcast/events.py`, `scenarios.py` | Events, news score, scenario price path |
| `eventcast/charts.py`, `texts.py` | Charts, Turkish and English texts |
| `data/gold_monthly.csv` | Real prices: [datasets/gold-prices](https://github.com/datasets/gold-prices) (World Bank data, public domain licence) |
| `data/sample_news.csv` | Made-up headlines for the demo |
| `tests/` | `pip install pytest`, then `python -m pytest` |

## Limits

- FinBERT and the event rules read **English** headlines only.
- The rules match words, so an unusual sentence can be misread. The News tab shows what was found in each headline.
- Google News gives headlines, not full articles.
