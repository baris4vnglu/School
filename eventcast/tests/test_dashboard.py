"""Opens the real dashboard without a browser, a network or FinBERT."""

from pathlib import Path

import pytest
from streamlit.testing.v1 import AppTest

from eventcast import news, prices, sentiment
from eventcast.texts import DataError, translator

APP = str(Path(__file__).resolve().parent.parent / "app.py")


@pytest.fixture(autouse=True)
def offline(monkeypatch):
    def fail(*args):
        raise DataError("err_offline", "Test")

    monkeypatch.setattr(prices, "live", fail)
    monkeypatch.setattr(news, "live", fail)
    monkeypatch.setattr(sentiment, "load", lambda: (sentiment.WordList(), "test"))


def start():
    at = AppTest.from_file(APP, default_timeout=60).run()
    assert not at.exception
    return at


def number(at, i):
    return float(at.metric[i].value.strip("$").replace(",", ""))


def test_offline_start_uses_real_monthly_data_and_no_fake_news():
    at = start()
    assert at.metric[0].value == "$3,821"
    assert at.metric[1].value == at.metric[2].value and at.metric[3].value == "+0.00"
    assert len(at.sidebar.warning) == 2


def test_news_moves_the_forecast_and_english_works():
    at = start()
    at.segmented_control(key="lang").set_value("en")
    at.selectbox(key="price_source").set_value("built_in")
    at.selectbox(key="news_source").set_value("news_paste").run()
    at.text_area(key="pasted").set_value("Fed cuts interest rates\nWar escalates\nDollar falls").run()
    assert not at.exception
    assert number(at, 2) > number(at, 1) and at.metric[3].delta == translator("en")("bullish")
    at.text_area(key="pasted").set_value("Fed raises rates\nCeasefire agreed\nDollar climbs").run()
    assert number(at, 2) < number(at, 1) and at.metric[3].delta == translator("en")("bearish")


def test_scenario_and_sample_news():
    at = start()
    at.selectbox(key="news_source").set_value("news_sample").run()
    assert not at.exception and translator("tr")("sample_warning") in [w.value for w in at.sidebar.warning]
    at.multiselect(key="scenario_events").set_value([]).run()
    assert not at.exception
    at.slider(key="steps").set_value(1)
    at.slider(key="years").set_value(1).run()
    assert not at.exception
