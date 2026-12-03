"""QuakeReady - earthquake risk screening and preparedness assistant for Turkey.

Three parts:
  1. Building Check   - an explainable risk score from things anyone can see on their building,
                        adapted from the street-survey (rapid visual screening) approach used in Turkey
                        to rank buildings for detailed checks (Sucuoğlu & Yazgan, 2003).
  2. Emergency Kit    - a checklist sized to the household (people, baby, elderly, pets).
  3. Assistant        - answers questions by TF-IDF retrieval over a knowledge base (backend/knowledge.py).
                        If a local Ollama model is running, it rewrites the retrieved facts into one answer (RAG).

Runs fully locally. Run (inside the quake-ready folder):
    uvicorn backend.app:app --reload --port 8002
"""

from __future__ import annotations

import json
import math
import os
import re
import urllib.request
from collections import Counter
from pathlib import Path

from fastapi import FastAPI
from fastapi.responses import FileResponse
from fastapi.staticfiles import StaticFiles
from pydantic import BaseModel, Field

from .knowledge import KB

ROOT = Path(__file__).resolve().parent.parent
STATIC_DIR = ROOT / "frontend"
OLLAMA_URL = os.getenv("OLLAMA_URL", "http://localhost:11434")
OLLAMA_MODEL = os.getenv("QUAKE_MODEL", "qwen2.5:3b")

app = FastAPI(title="QuakeReady")

# ───────────────────────────── 1. Building Check ─────────────────────────────

# Approximate seismic hazard by province (simplified from the 1996 zone map / 2018 AFAD hazard map).
# "high" ≈ old zone 1, "medium" ≈ zone 2, "low" ≈ zone 3-4. The user can always override it.
CITIES = {
    "high": ["Adıyaman", "Aydın", "Balıkesir", "Bingöl", "Bolu", "Bursa", "Çanakkale", "Denizli", "Düzce",
             "Elazığ", "Erzincan", "Hatay", "İstanbul", "İzmir", "Kahramanmaraş", "Kocaeli", "Malatya",
             "Manisa", "Muğla", "Muş", "Osmaniye", "Sakarya", "Tekirdağ", "Van", "Yalova"],
    "medium": ["Adana", "Afyonkarahisar", "Antalya", "Bitlis", "Burdur", "Çorum", "Erzurum", "Eskişehir",
               "Gaziantep", "Isparta", "Kırşehir", "Kütahya", "Tokat", "Uşak", "Northern Cyprus (KKTC)"],
    "low": ["Ankara", "Diyarbakır", "Kayseri", "Konya", "Mersin", "Samsun", "Şanlıurfa", "Sivas", "Trabzon"],
}

FLOOR_BUCKETS = ["1-2", "3", "4", "5", "6-7"]

# Base score by hazard level and number of floors (higher = safer).
BASE_SCORE = {
    "high":   [100, 90, 75, 65, 60],
    "medium": [130, 120, 100, 85, 80],
    "low":    [150, 140, 120, 100, 90],
}

# Vulnerability penalties by floor bucket — the taller the building, the more a weakness matters.
VULN = {
    "soft_story":     ("Soft / weak ground floor (open shop, car park, tall lobby)", [0, -15, -20, -25, -30]),
    "heavy_overhang": ("Heavy overhangs (upper floors stick out over the street)", [-5, -10, -10, -15, -15]),
    "short_columns":  ("Short columns (ribbon windows between columns)", [-5, -5, -5, -5, -5]),
    "pounding":       ("No gap to the neighbouring building, floors at different heights", [0, -2, -3, -3, -3]),
    "hillside":       ("Built on a steep slope", [0, -2, -3, -3, -3]),
}
QUALITY = {"good": (0, "Looks well built and maintained"),
           "average": (1, "Average construction quality"),
           "poor": (2, "Poor visible quality (cracked plaster, rusty rebar, damp, bad workmanship)")}
QUALITY_PENALTY = [-5, -10, -10, -15, -15]  # multiplied by 0 / 1 / 2

# Extra factors specific to Turkish building stock (added by QuakeReady on top of the street-survey method).
ERA = [  # (built before year, points, label)
    (1975, -15, "Built before the 1975 earthquake code"),
    (2000, -10, "Built before the 1998 code and compulsory building inspection (2000)"),
    (2008, -4, "Built under the 1998 code"),
    (2019, 0, "Built under the 2007 code"),
    (9999, 5, "Built under the 2018 code (TBDY-2018)"),
]
SOIL = {"rock": (0, "Rock / stiff ground"),
        "unknown": (-3, "Ground type unknown"),
        "soft": (-10, "Soft soil, filled land, river delta or high water table")}
EXTRA = {
    "removed_columns": (-15, "Columns or walls cut / removed during renovation"),
    "visible_damage": (-15, "Diagonal cracks or damage in columns/beams from a previous quake"),
    "retrofitted": (10, "Strengthened (retrofitted) by an engineer"),
}

BANDS = [  # (score below, key, label, colour)
    (50, "very_high", "Very high risk", "#b3261e"),
    (80, "high", "High risk", "#e0662b"),
    (100, "moderate", "Moderate risk", "#d9a400"),
    (10_000, "lower", "Lower risk", "#2e8b57"),
]


class Building(BaseModel):
    hazard: str = Field("high", pattern="^(high|medium|low)$")
    floors: int = Field(5, ge=1, le=40)
    year: int = Field(1995, ge=1900, le=2100)
    soil: str = Field("unknown", pattern="^(rock|unknown|soft)$")
    quality: str = Field("average", pattern="^(good|average|poor)$")
    soft_story: bool = False
    heavy_overhang: bool = False
    short_columns: bool = False
    pounding: bool = False
    hillside: bool = False
    removed_columns: bool = False
    visible_damage: bool = False
    retrofitted: bool = False


def floor_index(floors: int) -> int:
    return 0 if floors <= 2 else min(floors - 2, 4)


def assess(b: Building) -> dict:
    i = floor_index(b.floors)
    base = BASE_SCORE[b.hazard][i]
    factors: list[dict] = []

    def add(points: int, label: str, group: str):
        if points:
            factors.append({"points": points, "label": label, "group": group})

    for key, (label, row) in VULN.items():
        if getattr(b, key):
            add(row[i], label, "structure")
    mult, qlabel = QUALITY[b.quality]
    add(mult * QUALITY_PENALTY[i], qlabel, "structure")

    era_points, era_label = next((p, l) for before, p, l in ERA if b.year < before)
    add(era_points, era_label, "age")
    soil_points, soil_label = SOIL[b.soil]
    add(soil_points, soil_label, "site")
    for key, (points, label) in EXTRA.items():
        if getattr(b, key):
            add(points, label, "structure")

    score = base + sum(f["points"] for f in factors)
    band = next(x for x in BANDS if score < x[0])
    factors.sort(key=lambda f: f["points"])

    notes = []
    if b.floors > 7:
        notes.append("The screening method was designed for buildings up to 7 floors; for taller buildings treat the "
                     "result as a rough guide only.")

    return {
        "score": score,
        "base": base,
        "base_label": f"Starting score for a {FLOOR_BUCKETS[i]}-floor building in a {b.hazard}-hazard area",
        "band": {"key": band[1], "label": band[2], "color": band[3]},
        "factors": factors,
        "actions": actions_for(b, band[1]),
        "notes": notes,
    }


def actions_for(b: Building, band: str) -> list[str]:
    acts = []
    if band in ("very_high", "high"):
        acts.append("Apply for an official risky-building assessment (riskli yapı tespiti) under Law 6306 — any single "
                    "owner can apply to a ministry-licensed lab. Ask the Assistant: 'How do I apply for a risky building assessment?'")
        acts.append("Talk to your neighbours and building manager now; urban transformation goes faster when owners act together.")
    elif band == "moderate":
        acts.append("Consider asking a structural engineer for a check, especially if you plan to live here long-term or buy.")
    if b.removed_columns:
        acts.append("Report the removed columns/walls to the municipality's building control office — this is illegal "
                    "without a permit and must be checked by an engineer.")
    if b.visible_damage:
        acts.append("Diagonal cracks in columns or beams are a structural warning: get an engineer's inspection before the next quake.")
    if b.soil in ("soft", "unknown"):
        acts.append("Look up your address on AFAD's hazard map (tdth.afad.gov.tr) and your municipality's microzonation map.")
    acts += [
        "Anchor wardrobes, bookcases and the fridge to the wall; move beds away from windows and heavy shelves.",
        "Prepare an emergency bag (see the Emergency Kit tab) and keep it next to the door.",
        "Find your official emergency assembly area on e-Devlet (AFAD Acil Toplanma Alanı Sorgulama) and agree on it with your family.",
        "Check that your compulsory earthquake insurance (DASK) is valid on dask.gov.tr.",
    ]
    return acts


@app.get("/api/cities")
def cities():
    return CITIES


@app.post("/api/assess")
def api_assess(b: Building):
    return assess(b)


# ───────────────────────────── 2. Emergency Kit ─────────────────────────────

class Household(BaseModel):
    adults: int = Field(2, ge=0, le=20)
    children: int = Field(0, ge=0, le=20)
    babies: int = Field(0, ge=0, le=10)
    elderly: int = Field(0, ge=0, le=10)
    pets: int = Field(0, ge=0, le=10)
    medicines: bool = False
    days: int = Field(3, ge=1, le=14)


def kit_for(h: Household) -> list[dict]:
    people = h.adults + h.children + h.babies + h.elderly
    d = h.days
    groups = [
        ("💧 Water & food", [
            f"Drinking water: {4 * people * d} litres ({people} people × 4 L × {d} days)",
            f"Long-life food for {people * d * 3} meals (canned food, crackers, nuts, dried fruit)",
            "Can opener, a few plastic cups, plates and spoons",
        ]),
        ("🔦 Tools & light", [
            "Torch / headlamp + spare batteries",
            "Battery or hand-crank radio",
            f"Whistle × {max(people, 1)} (one per person, to signal if trapped)",
            "Power bank (charged) + phone cables",
            "Work gloves, dust masks (FFP2), multi-tool or knife",
        ]),
        ("🩹 Health", [
            "First-aid kit (bandages, gauze, antiseptic, plasters, painkillers)",
            "Hand sanitiser, wet wipes, toilet paper, rubbish bags",
        ]),
        ("📄 Documents & money", [
            "Copies of ID cards, title deed, DASK policy, prescriptions — in a waterproof bag",
            "Some cash in small notes (card machines may not work)",
            "Written list of family phone numbers and the meeting points",
        ]),
        ("🧥 Clothing & shelter", [
            f"Warm clothes and a change of underwear for {people} people",
            f"Blankets or foil emergency blankets × {max(people, 1)}",
            "Sturdy shoes next to every bed",
        ]),
    ]
    if h.medicines or h.elderly:
        groups[2][1].append("Regular medicines for at least 7 days + a written list of doses and conditions")
    if h.elderly:
        groups.append(("🧓 Elderly", [
            "Spare glasses, hearing-aid batteries, walking aid next to the bed",
            "Incontinence supplies if needed",
        ]))
    if h.children:
        groups.append(("🧒 Children", [
            "Small toy or book, snacks they like",
            "Card in each school bag with parents' names, phone numbers and the meeting point",
        ]))
    if h.babies:
        groups.append(("👶 Baby", [
            f"Formula / baby food for {d} days, bottles",
            f"Nappies: about {8 * d * h.babies}",
            "Baby wipes, a sling or carrier, a warm baby blanket",
        ]))
    if h.pets:
        groups.append(("🐾 Pets", [
            f"Pet food and water for {d} days",
            "Leash or carrier, a recent photo of the pet, tag / microchip number",
        ]))
    return [{"title": t, "items": items} for t, items in groups]


@app.post("/api/kit")
def api_kit(h: Household):
    return kit_for(h)


# ───────────────────────────── 3. Assistant (TF-IDF retrieval + optional RAG) ─────────────────────────────

STOP = set("""a an the and or of to in on at for is are was be do does did i my me we our you your it this that
what how why when where which who should can will would if with by from as about am have has not no""".split())


def tokenize(text: str) -> list[str]:
    words = re.findall(r"[a-zçğıöşü0-9]+", text.lower())
    return [w[:-1] if len(w) > 4 and w.endswith("s") else w for w in words if w not in STOP]


class Retriever:
    """Tiny TF-IDF vector-space retriever (no external libraries)."""

    def __init__(self, docs: list[dict]):
        self.docs = docs
        tokenized = [tokenize(d["q"] + " " + d["q"] + " " + d["a"]) for d in docs]  # question counts double
        n = len(docs)
        df = Counter(w for toks in tokenized for w in set(toks))
        self.idf = {w: math.log((1 + n) / (1 + c)) + 1 for w, c in df.items()}
        self.vecs = [self._vec(toks) for toks in tokenized]

    def _vec(self, toks: list[str]) -> dict[str, float]:
        tf = Counter(toks)
        v = {w: (1 + math.log(c)) * self.idf.get(w, 0) for w, c in tf.items()}
        norm = math.sqrt(sum(x * x for x in v.values())) or 1
        return {w: x / norm for w, x in v.items()}

    def search(self, query: str, k: int = 3) -> list[tuple[float, dict]]:
        q = self._vec(tokenize(query))
        scored = [(sum(q.get(w, 0) * x for w, x in v.items()), d) for v, d in zip(self.vecs, self.docs)]
        scored.sort(key=lambda s: -s[0])
        return scored[:k]


retriever = Retriever(KB)


def ask_ollama(question: str, context: list[dict]) -> str | None:
    facts = "\n\n".join(f"Q: {d['q']}\nA: {d['a']}" for d in context)
    prompt = (
        "You are QuakeReady, an earthquake-safety assistant for people in Turkey. Answer the user's question in "
        "4-8 short sentences using ONLY the facts below. If the facts do not cover it, say so and suggest contacting "
        "AFAD or a structural engineer. Answer in the same language as the question.\n\n"
        f"FACTS:\n{facts}\n\nQUESTION: {question}\nANSWER:"
    )
    body = json.dumps({"model": OLLAMA_MODEL, "prompt": prompt, "stream": False}).encode()
    req = urllib.request.Request(f"{OLLAMA_URL}/api/generate", data=body, headers={"Content-Type": "application/json"})
    try:
        with urllib.request.urlopen(req, timeout=60) as r:
            return json.loads(r.read()).get("response", "").strip() or None
    except Exception:
        return None


class Question(BaseModel):
    question: str = Field(..., min_length=1, max_length=500)
    use_llm: bool = True


@app.post("/api/ask")
def api_ask(q: Question):
    hits = retriever.search(q.question, k=3)
    relevant = [(s, d) for s, d in hits if s >= 0.12]
    if not relevant:
        return {
            "answer": "I don't have information on that yet. Try asking about what to do during or after an earthquake, "
                      "the emergency kit, your building's risk, Law 6306, DASK or assembly areas. For emergencies call 112.",
            "mode": "none", "sources": [],
        }
    sources = [{"q": d["q"].split("?")[0] + "?", "score": round(s, 2)} for s, d in relevant]
    if q.use_llm:
        llm = ask_ollama(q.question, [d for _, d in relevant])
        if llm:
            return {"answer": llm, "mode": f"rag ({OLLAMA_MODEL})", "sources": sources}
    return {"answer": relevant[0][1]["a"], "mode": "retrieval", "sources": sources}


# ───────────────────────────── static frontend ─────────────────────────────

app.mount("/static", StaticFiles(directory=STATIC_DIR), name="static")


@app.get("/")
def index():
    return FileResponse(STATIC_DIR / "index.html")
