"""Checks the AI answer against the limits set by the rules in knowledge.py.

The model may translate "40°C" to the nearest mark on the user's own dial. It may not go
past a limit: 90°C for wool is replaced by the rule's value and reported to the user.
"""

import re

NUMBER = r"([-−–]?\d+(?:[.,]\d+)?)"


def _numbers(pattern: str, text: str) -> list[float]:
    return [float(n.replace("−", "-").replace("–", "-").replace(",", ".")) for n in re.findall(pattern, text)]


def read_values(setting: dict, text: str) -> list[float]:
    """The numbers in `text`, in the setting's own unit (°C, rpm, % power or seconds)."""
    kind = setting.get("kind")
    if kind == "temp":  # washing machines and ovens print bare numbers: "60", "Cotton 60°"
        return [n for n in _numbers(NUMBER, text) if n >= 20]
    if kind == "celsius":  # a bare number on a fridge is a dial position, not degrees
        return _numbers(NUMBER + r"\s*(?:°|C\b)", text)
    if kind == "spin":
        return [n for n in _numbers(NUMBER, text) if n >= 100]
    if kind == "power":
        watts = _numbers(NUMBER + r"\s*W", text)
        if watts:
            return [100 * w / setting["watts"] for w in watts]
        return _numbers(r"%\s*(\d+)", text) + _numbers(r"(\d+)\s*%", text)
    if kind == "time":
        clock = re.findall(r"(\d+):(\d{2})", text)
        if clock:
            return [int(m) * 60 + int(s) for m, s in clock]
        minutes = _numbers(NUMBER + r"\s*(?:dk|dak|min)", text)
        seconds = _numbers(NUMBER + r"\s*(?:sn|san|sec)", text)
        if minutes:
            return [m * 60 + (seconds[0] if seconds else 0) for m in minutes]
        return seconds
    return []


def within(setting: dict, text: str) -> bool:
    low, high = setting.get("min"), setting.get("max")
    slack = 1.02  # 640 W on an 800 W microwave must not fail on rounding
    for n in read_values(setting, text):
        if high is not None and n > (high * slack if high > 0 else high):
            return False
        if low is not None and n < (low / slack if low > 0 else low):
            return False
    return True


def apply_mapping(settings: list[dict], mapping: list) -> tuple[list[dict], list[str]]:
    """Add "which control, set to what" to the settings. Returns the keys that were rejected."""
    by_key = {m["key"]: m for m in mapping if isinstance(m, dict) and isinstance(m.get("key"), str)}
    out, rejected = [], []
    for s in settings:
        s, m = dict(s), by_key.get(s["key"], {})
        control, set_to = (str(m.get(k) or "").strip()[:80] for k in ("control", "set_to"))
        if set_to and not within(s, set_to):
            rejected.append(s["key"])
        elif control or set_to:
            s["control"], s["set_to"] = control, set_to
        out.append(s)
    return out, rejected


def steps_are_safe(settings: list[dict], steps: list[str]) -> bool:
    """No step may name a temperature above the hottest limit of this job."""
    limits = [s["max"] for s in settings if s.get("kind") in ("temp", "celsius")]
    if not limits:
        return True
    return all(n <= max(limits) for step in steps for n in _numbers(NUMBER + r"\s*°", step))
