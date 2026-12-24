"""EventCast AI dashboard.  Run:  streamlit run app.py"""

import pandas as pd
import streamlit as st

from eventcast import charts, events, forecast, news, prices, scenarios, sentiment
from eventcast.texts import DataError, translator

st.set_page_config(page_title="EventCast AI", page_icon="🪙", layout="wide")


@st.cache_data(ttl=3600, show_spinner=False)
def live_prices() -> pd.Series:
    return prices.live()


@st.cache_data(ttl=900, show_spinner=False)
def live_news() -> pd.DataFrame:
    return news.live()


@st.cache_resource(show_spinner="FinBERT…")
def sentiment_model():
    return sentiment.load()


@st.cache_data(show_spinner=False)
def headline_scores(headlines: tuple[str, ...], model_name: str) -> list:
    return sentiment_model()[0].score(list(headlines))


@st.cache_data(show_spinner="ARIMA…")
def arima(series: pd.Series, steps: int) -> tuple[pd.DataFrame, str, float]:
    model = forecast.fit(series)
    return forecast.predict(model, steps), model.name, model.sigma


@st.cache_data(show_spinner="ARIMA…")
def replay(series: pd.Series, points: int) -> tuple[pd.DataFrame, dict]:
    return forecast.backtest(series, points)


def usd(value: float) -> str:
    return f"${value:,.0f}"


def change(value: float, base: float) -> str:
    return f"{(value / base - 1) * 100:+.1f}%"


def choose_prices(t) -> pd.Series:
    source = st.selectbox(t("prices"), ["live", "built_in", "csv"], format_func=t, key="price_source")
    if source == "csv":
        file = st.file_uploader(t("price_file"), type="csv", key="price_file")
        if not file:
            st.info(t("wait_file"))
            st.stop()
        try:
            return prices.from_csv(file)
        except DataError as e:
            st.error(e.text(t))
            st.stop()
    if source == "live":
        try:
            return live_prices()
        except DataError as e:
            st.warning(t("live_failed", e.text(t)))
    return prices.built_in()


def choose_news(t) -> pd.DataFrame:
    source = st.selectbox(t("news"), ["news_live", "news_sample", "news_paste", "news_csv", "news_off"], format_func=t, key="news_source")
    try:
        if source == "news_live":
            return live_news()
        if source == "news_sample":
            st.warning(t("sample_warning"))
            return news.sample()
        if source == "news_paste":
            return news.pasted(st.text_area(t("paste_label"), key="pasted", height=160))
        if source == "news_csv" and (file := st.file_uploader(t("news_file"), type="csv", key="news_file")):
            return news.from_csv(file)
    except DataError as e:
        st.warning(t("news_failed", e.text(t)))
    return news.table([])


# ------------------------------------------------------------------------------ inputs

with st.sidebar:
    lang = st.segmented_control("Dil / Language", ["tr", "en"], default="tr", format_func={"tr": "Türkçe", "en": "English"}.get, key="lang") or "tr"
    t = translator(lang)
    series = choose_prices(t)
    monthly = prices.is_monthly(series)
    longest = max(1, (series.index[-1] - series.index[0]).days // 365)
    years = st.slider(t("history"), 1, longest, min(20 if monthly else 3, longest), key="years") if longest > 1 else 1
    steps = st.slider(t("horizon_m" if monthly else "horizon_d"), 1, 24 if monthly else 90, 6 if monthly else 30, key="steps")
    headlines = choose_news(t)
    with st.expander(t("assumptions")):
        strength = st.slider(t("strength"), 0.0, 2.0, 1.0, 0.1, help=t("strength_help"), key="strength")
        half_life = st.slider(t("half_life"), 1, 14, 3, help=t("half_life_help"), key="half_life")

mode = "dark" if st.context.theme.type == "dark" else "light"
history = series[series.index >= series.index[-1] - pd.DateOffset(years=years)]
if len(history) < 60:  # a short window is not enough to fit ARIMA
    history = series.iloc[-60:]

# ------------------------------------------------------------------------------ models

table, model_name, sigma = arima(history, steps)
lasts = 2 if monthly else 10  # news keeps moving the price for about two weeks (two months)

model, missing = sentiment_model() if len(headlines) else (None, "")
sentiments = headline_scores(tuple(headlines["headline"]), model.name) if model else []
scored, score = scenarios.score_news(headlines, sentiments, half_life)
with_news = scenarios.path(table["price"], sigma, score, strength, lasts)

last, end = float(series.iloc[-1]), table.index[-1]
end_text = f"{end:%m.%Y}" if monthly else f"{end:%d.%m.%Y}"

# ------------------------------------------------------------------------------ page

st.title("EventCast AI")
st.write(t("intro"))

mood = t("bullish" if score > 0.1 else "bearish" if score < -0.1 else "balanced")
cards = st.columns(4)
cards[0].metric(f"{t('last')} ({series.index[-1]:{'%m.%Y' if monthly else '%d.%m.%Y'}})", usd(last))
cards[1].metric(f"{t('arima')} ({end_text})", usd(table["price"].iloc[-1]), change(table["price"].iloc[-1], last))
cards[2].metric(f"{t('with_news')} ({end_text})", usd(with_news.iloc[-1]), change(with_news.iloc[-1], last))
cards[3].metric(t("mood"), f"{score:+.2f}", mood, delta_color="off", delta_arrow="off")

shown = history.iloc[-max(steps * 4, 36 if monthly else 120) :]
tabs = st.tabs([t("tab_forecast"), t("tab_news"), t("tab_scenario"), t("tab_accuracy")])

with tabs[0]:
    lines = [(t("arima"), "arima", table["price"])]
    if len(headlines):
        lines.append((t("with_news"), "news", with_news))
    st.plotly_chart(charts.price_chart(shown, lines, table, t("band"), t("history_line"), mode), theme=None, key="forecast_chart")
    st.caption(f"{t('usd')}. {t('forecast_note', model=model_name)}")
    full = table.assign(with_news=with_news)[["price", "with_news", "low80", "high80", "low95", "high95"]]
    with st.expander(t("table")):
        st.dataframe(full.rename(columns={"price": "ARIMA", "with_news": t("with_news")}).round(0), column_config={"_index": st.column_config.DateColumn(t("date"))})
    st.download_button(t("download"), full.round(2).to_csv(index_label="date"), "eventcast.csv", "text/csv")

with tabs[1]:
    if not len(headlines):
        st.info(t("no_news"))
    else:
        if missing:
            st.warning(t("weak_model", missing))
        names = {e.key: getattr(e, lang) for e in events.EVENTS} | {"gold_mood": t("gold_mood")}
        parts = scenarios.by_event(scored)
        if len(parts):
            st.subheader(t("drivers"))
            st.caption(t("drivers_note"))
            st.plotly_chart(charts.event_chart(parts, names, mode), theme=None, key="event_chart")
        view = pd.DataFrame(
            {
                t("date"): scored["date"],
                t("headline"): scored["headline"],
                t("source"): scored["source"],
                t("finbert"): scored["finbert"].map(t),
                t("events"): [", ".join(names[k] for k in found) for found in scored["events"]],
                t("impact"): scored["impact"],
            }
        )
        st.dataframe(
            view,
            hide_index=True,
            column_config={
                t("date"): st.column_config.DatetimeColumn(format="DD.MM.YYYY"),
                t("headline"): st.column_config.TextColumn(width="large"),
                t("impact"): st.column_config.NumberColumn(format="%+.2f"),
            },
        )
        st.caption(f"{t('scored_by', model.name)} {t('bad_war')}")

with tabs[2]:
    left, right = st.columns([3, 1])
    picked = left.multiselect(t("pick_events"), [e.key for e in events.EVENTS], default=["rate_cut", "conflict"], format_func=lambda k: getattr(events.BY_KEY[k], lang), key="scenario_events")
    intensity = right.slider(t("intensity"), 0.1, 2.0, 1.0, 0.1, key="intensity")
    mine = scenarios.path(table["price"], sigma, scenarios.scenario_score(picked, intensity), strength, lasts)
    lines = [(t("arima"), "arima", table["price"])]
    if picked:
        lines.append((t("my_scenario"), "mine", mine))
    st.plotly_chart(charts.price_chart(shown, lines, table, t("band"), t("history_line"), mode), theme=None, key="scenario_chart")
    if picked:
        st.write(t("scenario_result", date=end_text, price=usd(mine.iloc[-1]), diff=change(mine.iloc[-1], table["price"].iloc[-1])).replace("$", r"\$"))
    else:
        st.info(t("scenario_empty"))
    st.caption(t("scenario_note"))

with tabs[3]:
    result, scores = replay(history, 36 if monthly else 120)
    st.write(t("test_intro", points=scores["points"]))
    cards = st.columns(4)
    cards[0].metric(t("arima_error"), f"{scores['arima_error']:.2f}%")
    cards[1].metric(t("naive_error"), f"{scores['naive_error']:.2f}%")
    cards[2].metric(t("direction"), f"{scores['direction']:.0f}%")
    cards[3].metric(t("coverage"), f"{scores['coverage']:.0f}%")
    st.write(t("arima_wins" if scores["arima_error"] < scores["naive_error"] else "arima_loses"))
    if monthly:
        st.warning(t("average_note"))
    if scores["coverage"] < 72:
        st.warning(t("narrow_note", scores["coverage"]))
    st.plotly_chart(charts.backtest_chart(result, {"actual": t("history_line"), "arima": t("arima"), "band": t("band")}, mode), theme=None, key="backtest_chart")
    st.caption(t("test_news_note"))

st.divider()
st.caption(t("advice"))
