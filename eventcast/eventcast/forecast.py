"""ARIMA forecast of the gold price, and an honest test of how good it is."""

import itertools
import warnings
from dataclasses import dataclass

import numpy as np
import pandas as pd
from statsmodels.tsa.arima.model import ARIMA
from statsmodels.tsa.stattools import adfuller

LEVELS = (80, 95)


@dataclass
class Fit:
    result: object  # statsmodels ARIMAResults on the log price
    order: tuple[int, int, int]
    drift: bool
    aic: float

    @property
    def name(self) -> str:
        return f"ARIMA{self.order}".replace(" ", "") + (" + drift" if self.drift else "")

    @property
    def sigma(self) -> float:
        """Typical size of one step's surprise, in log price (0.01 is about 1%)."""
        return float(np.sqrt(self.result.params["sigma2"]))


def fit(prices: pd.Series, max_p: int = 2, max_q: int = 2) -> Fit:
    """Try small ARIMA models on the log price and keep the one with the lowest AIC.

    d comes from the ADF test: 1 when the series is not stationary, which is normal for prices.
    """
    y = np.log(prices)
    best = None
    with warnings.catch_warnings():
        warnings.simplefilter("ignore")  # some candidates do not converge; they lose on AIC
        adf = adfuller(y, autolag="AIC")
        d = 0 if (adf.pvalue if hasattr(adf, "pvalue") else adf[1]) < 0.05 else 1
        for p, q, drift in itertools.product(range(max_p + 1), range(max_q + 1), (False, True)):
            trend = ("t" if d else "c") if drift else "n"
            try:
                result = ARIMA(y, order=(p, d, q), trend=trend).fit()
            except (ValueError, np.linalg.LinAlgError):
                continue
            if np.isfinite(result.aic) and (best is None or result.aic < best.aic):
                best = Fit(result, (p, d, q), drift, float(result.aic))
    if best is None:
        raise ValueError("No ARIMA model could be fitted to this data.")
    return best


def predict(model: Fit, steps: int) -> pd.DataFrame:
    """Median price and the 80% / 95% ranges for the next `steps` days or months."""
    ahead = model.result.get_forecast(steps)
    out = pd.DataFrame({"price": np.exp(ahead.predicted_mean)})
    for level in LEVELS:
        band = np.exp(ahead.conf_int(alpha=1 - level / 100))
        out[f"low{level}"], out[f"high{level}"] = band.iloc[:, 0], band.iloc[:, 1]
    return out


def backtest(prices: pd.Series, points: int) -> tuple[pd.DataFrame, dict]:
    """Replay the last `points` steps: at each one, forecast the next price without seeing it.

    The model is chosen and fitted only on the data before the test period. It is compared
    with the simplest rule there is: "the next price equals the last price".
    """
    points = min(points, len(prices) // 3)
    train, test = prices.iloc[:-points], prices.iloc[-points:]
    model = fit(train)
    with warnings.catch_warnings():
        warnings.simplefilter("ignore")
        extended = model.result.append(np.log(test), refit=False)
    ahead = extended.get_prediction(start=test.index[0], end=test.index[-1])  # one step ahead
    band = np.exp(ahead.conf_int(alpha=0.2))
    table = pd.DataFrame(
        {
            "actual": test,
            "arima": np.exp(ahead.predicted_mean),
            "naive": prices.shift(1).loc[test.index],
            "low80": band.iloc[:, 0],
            "high80": band.iloc[:, 1],
        }
    )
    moved = table["actual"] != table["naive"]
    right_way = np.sign(table["arima"] - table["naive"]) == np.sign(table["actual"] - table["naive"])
    scores = {
        "model": model.name,
        "points": points,
        "arima_error": float((table["arima"] / table["actual"] - 1).abs().mean() * 100),
        "naive_error": float((table["naive"] / table["actual"] - 1).abs().mean() * 100),
        "direction": float(right_way[moved].mean() * 100) if moved.any() else 0.0,
        "coverage": float(table["actual"].between(table["low80"], table["high80"]).mean() * 100),
    }
    return table, scores
