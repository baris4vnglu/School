# QuakeReady — Earthquake Preparedness for Turkey (TR / EN)

**AI452 project — "an idea that helps your country".**

One page, no installation: **double-click `index.html`** (works offline and on phones).
Switch between Turkish and English with the **TR / EN** button at the top.

## Three simple steps

1. **Is my building risky?** — 8 one-tap questions (city, floors, year, open ground floor, overhangs, soil, cracks,
   cut columns). Result: 🟢 lower / 🟡 moderate / 🔴 high risk, **why** you got it, and **what to do next**
   (e.g. apply for an official risky-building assessment under Law 6306).
2. **My emergency bag** — choose how many people live with you (+ baby / elderly / medicine / pet).
   You get a checklist with water and food amounts calculated; ticks are saved on the device.
3. **Ask a question** — a bilingual Q&A assistant ("What if I'm trapped?", "Should I stand in a doorway?").

## How it works

- **Building check:** a points system inspired by the street-survey screening method used in Turkey to rank buildings
  for detailed checks. Each risky answer adds points; 0–2 green, 3–5 yellow, 6+ red. Cracks in the structure or cut
  columns make the result red straight away.
- **Assistant:** a TF-IDF search (natural-language processing, written from scratch in JavaScript) over a bilingual
  knowledge base of 15 topics. It turns the question into a word vector, compares it with each topic using cosine
  similarity, and returns the best answer. Turkish suffixes are handled with simple stemming (first 5 letters), so
  "enkazda kalırsam" still matches "enkaz". No internet or server needed.

> ⚠️ A screening and information tool — not an engineer's report and not a replacement for AFAD. Emergency: **112**.

See **`KONUSMA.md`** for the talk to give in class (Turkish + English) and likely questions with answers.
