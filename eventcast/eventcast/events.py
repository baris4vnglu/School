"""Events that move gold, and how to spot them in an English headline.

`push` is the usual direction and strength for gold, from -1 to +1. These are textbook
relationships written as assumptions, not values estimated from data.
"""

import re
from dataclasses import dataclass


@dataclass(frozen=True)
class Event:
    key: str
    push: float
    tr: str
    en: str
    pattern: str


_RATES = r"(?:interest[- ])?rates?"
_BANK = r"\b(?:fed|federal reserve|ecb|central bank|boe|boj) (?:may |could |will |to |set to |expected to )?"
EVENTS = [
    Event("rate_cut", 0.8, "Faiz indirimi", "Rate cut", rf"\b{_RATES}[- ]cuts?\b|{_BANK}cuts?\b|\bcut(?:s|ting)? {_RATES}|\blower(?:s|ing)? {_RATES}|\bdovish|\bmonetary easing"),
    Event("rate_hike", -0.8, "Faiz artışı", "Rate hike", rf"\b{_RATES}[- ](?:hikes?|increases?)\b|{_BANK}(?:hikes?|raises?)\b|\b(?:hik|rais)(?:e|es|ing) {_RATES}|\bhawkish|\bhigher for longer"),
    Event("inflation_up", 0.5, "Enflasyon yükseliyor", "Inflation rising", r"\binflation (?:\w+ )?(?:ris|jump|accelerat|surg|climb|heat|hotter)\w*|\b(?:hot|hotter|rising|higher|sticky) inflation"),
    Event("inflation_down", -0.3, "Enflasyon düşüyor", "Inflation cooling", r"\binflation (?:\w+ )?(?:cool|slow|eas|fall|drop)\w*|\b(?:cooler|cooling|lower|falling) inflation"),
    Event("conflict", 0.8, "Savaş / jeopolitik gerilim", "War / geopolitical tension", r"\bwars?\b|\bmissiles?\b|\binvasion|\binvades?\b|\bair ?strikes?\b|\bmilitary (?:strike|action|conflict)|\bgeopolitical tensions?\b|\bgeopolitical risks? (?:ris|grow|mount|escalat|jump|increas)\w*|\bconflict\b|\btensions (?:rise|flare|escalate|mount)"),
    Event("peace", -0.6, "Ateşkes / barış", "Ceasefire / peace", r"\bcease-?fire|\bpeace (?:deal|talks|agreement|plan)|\btruce|\bde-?escalat\w+|\btensions (?:ease|cool)"),
    Event("dollar_up", -0.6, "Dolar güçleniyor", "Dollar stronger", r"\bdollar (?:index )?(?:ris|gain|strengthen|climb|rall|firm|jump|surg)\w*|\b(?:stronger|firmer|strong) (?:us |u\.s\. )?dollar"),
    Event("dollar_down", 0.6, "Dolar zayıflıyor", "Dollar weaker", r"\bdollar (?:index )?(?:fall|slip|weaken|drop|slid|eas|declin|retreat)\w*|\b(?:weaker|softer|weak) (?:us |u\.s\. )?dollar"),
    Event("central_bank", 0.6, "Merkez bankaları altın alıyor", "Central banks buying gold", r"\bcentral banks?\b.{0,40}\b(?:buy|bought|add|purchas|stockpil)\w*|\bgold reserves? (?:ris|grow|increas|climb)\w*"),
    Event("crisis", 0.7, "Resesyon / finansal kriz", "Recession / financial crisis", r"\brecession|\b(?:banking|debt|financial) crisis|\bbank (?:failure|collapse)s?|\bmarket crash|\bstocks (?:plunge|tumble|crash|sink)"),
    Event("risk_on", -0.4, "Borsalar yükseliyor", "Stocks rallying", r"\bstocks (?:rall|surg|soar|hit record|climb)\w*|\brisk appetite"),
    Event("etf_in", 0.5, "Altın fonlarına giriş", "Money into gold ETFs", r"\betfs?\b.{0,30}\binflows?|\binflows?\b.{0,30}\betfs?"),
    Event("etf_out", -0.5, "Altın fonlarından çıkış", "Money out of gold ETFs", r"\betfs?\b.{0,30}\boutflows?|\boutflows?\b.{0,30}\betfs?"),
]  # fmt: skip
BY_KEY = {e.key: e for e in EVENTS}

# "Rate cut hopes fade" pushes gold the other way
REVERSED = re.compile(
    r"\bfad(?:e|es|ing|ed)\b|\bdash(?:es|ed)?\b|\bunlikely\b|\brul(?:e|es|ed) out\b|\boff the table\b|\bdelay(?:s|ed)?\b"
    r"|\bpar(?:e|es|ed) bets\b|\bcollaps(?:e|es|ed)\b.{0,20}\btalks\b|\btalks\b.{0,20}\b(?:collaps|fail|stall|break down)\w*",
    re.I,
)
REVERSIBLE = {"rate_cut", "rate_hike", "peace"}


def find(headline: str) -> dict[str, float]:
    """Events in the headline with their push on gold."""
    found = {e.key: e.push for e in EVENTS if re.search(e.pattern, headline, re.I)}
    if REVERSED.search(headline):
        found = {k: -v if k in REVERSIBLE else v for k, v in found.items()}
    if found.get("peace", 0) < 0:
        found.pop("conflict", None)  # "ceasefire in the war" is peace news
    return found
