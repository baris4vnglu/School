"""Plotly charts. Colours are a colour-blind-checked set, one step for light and one for dark."""

import pandas as pd
import plotly.graph_objects as go

PALETTE = {
    "light": {"actual": "#257de0", "arima": "#f47230", "news": "#00b894", "mine": "#6a4ce2", "up": "#257de0", "down": "#ec4647",
              "ink": "#191919", "soft": "#666666", "grid": "#e7e7e7", "surface": "#ffffff"},
    "dark": {"actual": "#338ced", "arima": "#e76624", "news": "#00a888", "mine": "#9887ef", "up": "#338ced", "down": "#eb6263",
             "ink": "#efefef", "soft": "#9c9c9c", "grid": "#303030", "surface": "#191919"},
}  # fmt: skip


def _wash(colour: str, opacity: float = 0.14) -> str:
    r, g, b = (int(colour[i : i + 2], 16) for i in (1, 3, 5))
    return f"rgba({r},{g},{b},{opacity})"


def _style(fig: go.Figure, c: dict, height: int) -> go.Figure:
    fig.update_layout(
        height=height, margin=dict(l=8, r=8, t=44, b=8), paper_bgcolor=c["surface"], plot_bgcolor=c["surface"],
        font=dict(family="system-ui, -apple-system, Segoe UI, Roboto, sans-serif", size=14, color=c["soft"]),
        legend=dict(orientation="h", traceorder="normal", x=0, y=1.02, yanchor="bottom", font=dict(color=c["ink"])),
        hoverlabel=dict(bgcolor=c["surface"], bordercolor=c["grid"], font=dict(color=c["ink"])),
    )  # fmt: skip
    fig.update_xaxes(showgrid=False, linecolor=c["grid"], tickfont=dict(color=c["soft"]), automargin=True)
    fig.update_yaxes(gridcolor=c["grid"], zeroline=False, tickfont=dict(color=c["soft"]), automargin=True)
    return fig


def _dates(fig: go.Figure, data) -> None:
    """Numeric dates read the same in Turkish and English."""
    fig.update_xaxes(tickformat="%m.%Y", hoverformat="%m.%Y" if data.index.freqstr == "MS" else "%d.%m.%Y")


def _end_labels(fig: go.Figure, ends: list[tuple], span: float, c: dict) -> None:
    """Name the price at each line's end, unless two ends are too close to read."""
    placed: list[float] = []
    for date, price in ends:
        if all(abs(price - other) > span * 0.06 for other in placed):
            placed.append(price)
            fig.add_annotation(x=date, y=price, text=f"${price:,.0f}", xanchor="left", xshift=8, showarrow=False, font=dict(color=c["ink"], size=14))


def price_chart(history: pd.Series, lines: list[tuple[str, str, pd.Series]], band: pd.DataFrame, band_name: str, actual_name: str, mode: str) -> go.Figure:
    """`lines` holds (name, colour role, series); the band belongs to the ARIMA line."""
    c = PALETTE[mode]
    start = history.iloc[[-1]]  # forecasts begin at the last real price
    low, high = (pd.concat([start, band[k]]) for k in ("low80", "high80"))
    fig = go.Figure()
    fig.add_scatter(x=high.index, y=high, mode="lines", line=dict(width=0), hoverinfo="skip", showlegend=False)
    fig.add_scatter(x=low.index, y=low, mode="lines", line=dict(width=0), fill="tonexty", fillcolor=_wash(c["arima"]), hoverinfo="skip", name=band_name)
    fig.add_scatter(x=history.index, y=history, mode="lines", line=dict(color=c["actual"], width=2), name=actual_name, hovertemplate="$%{y:,.0f}")
    for name, role, series in lines:
        s = pd.concat([start, series])
        fig.add_scatter(x=s.index, y=s, mode="lines", line=dict(color=c[role], width=2), name=name, hovertemplate="$%{y:,.0f}")
    everything = pd.concat([history, low, high])
    _end_labels(fig, [(s.index[-1], float(s.iloc[-1])) for _, _, s in reversed(lines)], float(everything.max() - everything.min()), c)
    fig.update_layout(hovermode="x unified")
    fig.update_yaxes(tickprefix="$", tickformat=",.0f")
    _dates(fig, history)
    fig.update_xaxes(range=[history.index[0], band.index[-1] + (band.index[-1] - history.index[0]) * 0.09])
    return _style(fig, c, 460)


def event_chart(parts: pd.Series, names: dict[str, str], mode: str) -> go.Figure:
    """Horizontal bars around zero: what lifts gold and what weighs on it."""
    c = PALETTE[mode]
    labels = [names[k] for k in parts.index]
    fig = go.Figure(
        go.Bar(
            x=parts, y=labels, orientation="h", width=0.6, marker=dict(color=[c["up"] if v > 0 else c["down"] for v in parts], cornerradius=4),
            text=[f"{v:+.2f}" for v in parts], textposition="outside", textfont=dict(color=c["ink"]), cliponaxis=False,
            hovertemplate="%{y}: %{x:+.3f}<extra></extra>",
        )
    )  # fmt: skip
    edge = float(parts.abs().max()) * 1.25 or 1
    _style(fig, c, 70 + 36 * len(parts))
    fig.update_layout(margin=dict(l=8, r=8, t=8, b=8))
    fig.update_xaxes(range=[-edge, edge], showticklabels=False, zeroline=True, zerolinecolor=c["soft"], zerolinewidth=1)
    fig.update_yaxes(showgrid=False, tickfont=dict(color=c["ink"]))
    return fig


def backtest_chart(table: pd.DataFrame, names: dict[str, str], mode: str) -> go.Figure:
    c = PALETTE[mode]
    fig = go.Figure()
    fig.add_scatter(x=table.index, y=table["high80"], mode="lines", line=dict(width=0), hoverinfo="skip", showlegend=False)
    fig.add_scatter(x=table.index, y=table["low80"], mode="lines", line=dict(width=0), fill="tonexty", fillcolor=_wash(c["arima"]), hoverinfo="skip", name=names["band"])
    for key in ("actual", "arima"):
        fig.add_scatter(x=table.index, y=table[key], mode="lines", line=dict(color=c[key], width=2), name=names[key], hovertemplate="$%{y:,.0f}")
    fig.update_layout(hovermode="x unified")
    fig.update_yaxes(tickprefix="$", tickformat=",.0f")
    _dates(fig, table)
    return _style(fig, c, 380)
