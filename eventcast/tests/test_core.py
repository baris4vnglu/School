import io

import numpy as np
import pandas as pd
import pytest

from eventcast import events, forecast, news, prices, scenarios, sentiment
from eventcast.texts import TEXTS, DataError, translator

NOW = pd.Timestamp("2026-12-24 12:00")


def walk(n=400, drift=0.001, freq="B", seed=1):
    steps = np.random.default_rng(seed).normal(drift, 0.01, n)
    return pd.Series(2000 * np.exp(np.cumsum(steps)), index=pd.date_range("2024-01-01", periods=n, freq=freq), name="price")


# ---------------------------------------------------------------- prices


def test_built_in_prices_are_complete():
    s = prices.built_in()
    assert prices.is_monthly(s) and len(s) == 803 and s.notna().all()
    assert s["1960-01-01"] == 35.27 and s["2026-11-01"] == 3821


@pytest.mark.parametrize(
    "head, row",
    [
        ("Date,Close", "{0:%Y-%m-%d},{1:.2f}"),
        ("Tarih;Fiyat", "{0:%d.%m.%Y};{2}"),
        ("date,price", '{0:%Y-%m-%d},"{1:,.2f}"'),
    ],
)
def test_reads_different_csv_styles(head, row):
    s = walk(80)
    turkish = lambda v: f"{v:,.2f}".translate(str.maketrans(",.", ".,"))
    text = "\n".join([head, *(row.format(d, v, turkish(v)) for d, v in s.items())])
    np.testing.assert_allclose(prices.from_csv(io.StringIO(text)), s, atol=0.006)


@pytest.mark.parametrize("text, key", [("a,b\n1,2", "err_price_columns"), ("date,price\n2026-01-01,5", "err_few"), ("", "err_csv")])
def test_bad_csv_gives_a_clear_error(text, key):
    with pytest.raises(DataError) as e:
        prices.from_csv(io.StringIO(text))
    assert e.value.args[0] == key and e.value.text(translator("tr"))


def test_weekends_and_duplicates_are_handled():
    s = walk(100)
    messy = pd.concat([s, s.iloc[[5]], pd.Series([np.nan, -4], index=[pd.Timestamp("2030-01-01"), pd.Timestamp("2030-01-02")])]).sample(frac=1, random_state=0)
    pd.testing.assert_series_equal(prices.tidy(messy), s, check_freq=False)


# ---------------------------------------------------------------- ARIMA


def test_forecast_is_ordered_and_gets_wider():
    model = forecast.fit(walk())
    f = forecast.predict(model, 20)
    assert len(f) == 20 and f.index[0] > walk().index[-1]
    assert (f["low95"] < f["low80"]).all() and (f["low80"] < f["price"]).all() and (f["price"] < f["high80"]).all() and (f["high80"] < f["high95"]).all()
    assert (f["high80"] - f["low80"]).iloc[-1] > (f["high80"] - f["low80"]).iloc[0]
    assert model.order[1] == 1 and model.sigma == pytest.approx(0.01, rel=0.15)


def test_backtest_does_not_see_the_future():
    s = walk()
    table, scores = forecast.backtest(s, 40)
    changed = s.copy()
    changed.iloc[-1] *= 3  # the last price must not change any forecast, including its own
    again, _ = forecast.backtest(changed, 40)
    np.testing.assert_allclose(table["arima"], again["arima"], rtol=1e-6)
    np.testing.assert_allclose(table["naive"].iloc[1:], table["actual"].iloc[:-1])
    assert scores["points"] == 40 and 60 <= scores["coverage"] <= 95


# ---------------------------------------------------------------- events and news


@pytest.mark.parametrize(
    "headline, sign",
    [
        ("Fed cuts interest rates by 25 basis points", 1),
        ("Rate cut hopes fade after strong jobs data", -1),
        ("Fed raises rates again", -1),
        ("Ceasefire agreed, ending the war", -1),
        ("Peace talks collapse as missiles hit port", 1),
        ("Dollar index climbs to a two-year high", -1),
        ("Weaker dollar expected", 1),
        ("Central banks keep buying gold", 1),
        ("Outflows from gold ETFs continue", -1),
        ("Gold slips as rate-hike bets persist after strong data", -1),
        ("Fed may hike by 75 bps early next year", -1),
        ("ECB to cut rates in March", 1),
        ("Geopolitical tensions flare in the region", 1),
        ("Geopolitical risk rises after the election", 1),
        ("Five tools for geopolitical risk monitoring", 0),
        ("Rewards program for card users", 0),
        ("Warner Bros opens a new studio", 0),
    ],
)
def test_events_push_the_right_way(headline, sign):
    assert np.sign(sum(events.find(headline).values())) == sign


def test_bad_news_can_be_good_for_gold():
    assert scenarios.impact("War escalates in the region", -0.95)[0] > 0
    assert scenarios.impact("Gold prices slump", -0.95)[0] < 0
    assert scenarios.impact("Carmaker reports a loss", -0.95) == (0.0, {}, False)
    assert scenarios.impact("Central banks buy more gold", 0.0)[0] == pytest.approx(0.6)


def scored(rows, half_life=3.0):
    n = news.table(rows)
    return scenarios.score_news(n, [sentiment.Sentiment(0, 0, 1)] * len(n), half_life, NOW)


def test_news_score():
    fresh = (NOW, "Fed cuts interest rates", "")
    old = (NOW - pd.Timedelta(days=30), "Fed cuts interest rates now", "")
    noise = (NOW, "Local bakery wins a prize", "")
    assert scored([])[1] == 0 == scored([noise])[1]
    assert scored([fresh])[1] > scored([old])[1] > 0
    assert scored([fresh, noise])[1] == pytest.approx(scored([fresh])[1])
    many = [(NOW, f"Fed cuts interest rates, take {i}", "") for i in range(50)]
    assert scored([fresh])[1] < scored(many)[1] < 0.8
    table, score = scored([fresh, old, (NOW, "Stronger dollar hits metals", "")])
    assert scenarios.by_event(table).sum() == pytest.approx(score)
    mixed, _ = scored([(NOW, "Sticky inflation reinforces rate-hike bets", "")])
    parts = scenarios.by_event(mixed)
    assert parts["inflation_up"] > 0 > parts["rate_hike"]  # each event keeps its own direction


def test_scenario_path():
    base = forecast.predict(forecast.fit(walk()), 30)["price"]
    pd.testing.assert_series_equal(scenarios.path(base, 0.01, 0, 1, 10), base, check_names=False)
    up, down = (scenarios.path(base, 0.01, s, 1, 10) for s in (1, -1))
    assert (up > base).all() and (down < base).all()
    assert up.iloc[9] / base.iloc[9] == pytest.approx(np.exp(0.01 * np.sqrt(10)))
    assert up.iloc[29] / base.iloc[29] == pytest.approx(up.iloc[9] / base.iloc[9])  # the effect stops growing
    assert scenarios.scenario_score(["rate_cut", "conflict", "crisis"], 2) == 1


def test_pasted_news():
    assert list(news.pasted("- Gold rises today\n\n2. Dollar falls again\n", NOW)["headline"]) == ["Gold rises today", "Dollar falls again"]
    sample = news.sample(NOW)
    assert len(sample) == 11 and set(sample["source"]) == {"example"}


def test_every_text_has_both_languages():
    for key, pair in TEXTS.items():
        assert len(pair) == 2 and all(pair), key
        assert pair[0].count("{") == pair[1].count("{"), key
