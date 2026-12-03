# 🏠 QuakeReady — Earthquake Risk & Preparedness Assistant for Turkey

**AI452 project — "an idea that helps your country".**

Turkey is one of the most earthquake-prone countries in the world: the 1999 Marmara and 2023 Kahramanmaraş
earthquakes killed tens of thousands of people, mostly because buildings collapsed. Millions of people still live in
buildings built before modern codes, and **most people have no idea whether their building is risky or what to do
about it.** A full engineering check costs money and time, so people put it off.

QuakeReady gives anyone a **first answer in 2 minutes** and turns it into concrete next steps:

| Part | What it does | AI / technique |
|---|---|---|
| 🏢 **Building Check** | You answer what you can *see* (floors, year, open ground floor, overhangs, cracks, cut columns…). You get a risk score **with an explanation of every factor** and a personal action plan (e.g. apply for *riskli yapı tespiti* under Law 6306). | Explainable rule-based scoring model adapted from the rapid visual screening ("street survey") method used in Turkey to rank buildings for detailed checks (Sucuoğlu & Yazgan, 2003), plus extra factors for the Turkish building stock (code era, soil, removed columns, retrofit). |
| 🎒 **Emergency Kit** | A checklist sized for your household (adults, children, babies, elderly, pets, days). Water and food quantities are calculated; progress is saved in the browser. | Personalised rule engine. |
| 💬 **Assistant** | Answers questions like *"What if I'm trapped under rubble?"*, *"How do I apply for urban transformation?"*, *"Should I stand in a doorway?"* | **TF-IDF retrieval** (vector-space model, cosine similarity, written from scratch) over a curated knowledge base. If a local **Ollama** model is running, it does **RAG**: the model writes the answer *only* from the retrieved facts, and the sources are always shown. Works fully offline without Ollama. |

Everything runs **locally** — no data leaves the computer.

## Getting started (one click)

1. Install [Python 3.10+](https://www.python.org/downloads/) (on Windows, tick "Add to PATH").
2. In the `quake-ready` folder: **Windows:** double-click `start.bat` · **Mac/Linux:** run `./start.sh`
3. Your browser opens **http://localhost:8002**.

Manually:

```bash
cd quake-ready
python -m venv .venv && source .venv/bin/activate   # Windows: .venv\Scripts\activate
pip install -r requirements.txt
uvicorn backend.app:app --reload --port 8002
```

### Optional: local LLM for nicer answers (RAG)

```bash
ollama pull qwen2.5:3b       # ~2 GB
ollama serve                 # if not already running
```

Use another model with `QUAKE_MODEL=llama3.2 uvicorn backend.app:app --port 8002`. Without Ollama, the assistant
returns the best-matching knowledge-base answer (mode: `retrieval`).

## How the Building Check score works

```
score = base score (hazard level × number of floors)
      + Σ vulnerability penalties (soft story, overhangs, short columns, pounding, slope, quality) — bigger for taller buildings
      + code era (pre-1975 … TBDY-2018) + soil + cut columns / visible damage / retrofit
```

| Score | Result |
|---|---|
| < 50 | Very high risk |
| 50–79 | High risk |
| 80–99 | Moderate risk |
| ≥ 100 | Lower risk |

Example — a 6-floor building in Istanbul from 1992 with an open shop on the ground floor and overhangs:
`60 − 30 (soft story) − 15 (overhangs) − 15 (average quality) − 10 (pre-1998 code) − 3 (soil unknown) = −13 → Very high risk`
→ action: apply for an official risky-building assessment.

> ⚠️ This is a **screening tool**, not an engineering assessment. The weights are an approximate adaptation for
> education. Only a licensed structural engineer with concrete tests can say whether a building is safe.

## Project structure

```
quake-ready/
├── backend/
│   ├── app.py          # FastAPI: /api/assess, /api/kit, /api/ask, /api/cities + TF-IDF retriever + Ollama RAG
│   └── knowledge.py    # knowledge base (28 Q&A entries — add more to teach the assistant)
├── frontend/           # index.html, app.js, style.css (no framework)
├── start.sh / start.bat
└── requirements.txt
```

## Why this helps Turkey

- **Saves lives before the earthquake:** most deaths come from building collapse; the tool pushes risky-building owners
  towards the official Law 6306 assessment and urban transformation.
- **Free and instant:** no engineer visit needed to get a first idea; works offline.
- **Covers the whole cycle:** before (building check, furniture, kit, family plan), during (drop–cover–hold on),
  after (trapped, gas, aftershocks, *Ben İyiyim*, 112).

## Future work

- Use real labelled building data (e.g. post-2023 damage surveys) to **learn** the weights with logistic regression instead of fixed rules.
- Photo input: a vision model to detect soft stories / overhangs from a street photo.
- Turkish language UI and the AFAD hazard map API for the exact PGA of an address.
