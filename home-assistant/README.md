# 🏠 AI Home Assistant

An AI app that helps people use everyday home appliances. Take a photo of the control panel, say what you need
("coffee stain on a white shirt", "defrost 1 kg of mince"), and it tells you **which settings to choose and which
button to press**.

Works for **washing machines, microwaves, refrigerators, dishwashers and ovens**. Turkish / English.

## Start (one click)

1. Install [Python 3.10+](https://www.python.org/downloads/) (on Windows, tick "Add to PATH").
2. In the `home-assistant` folder, **Windows:** double-click `start.bat` · **Mac/Linux:** run `./start.sh`
3. The browser opens **http://localhost:8002**.

No appliance photo at hand? Use the sample panels under the photo box.

## Turn the AI on

The app also works without AI, using its built-in rules. Reading a photo and the follow-up chat need one of these:

| | How | Where the photo goes |
|---|---|---|
| **Gemini** (easiest) | Get a free key from [Google AI Studio](https://aistudio.google.com/apikey), then paste it under **My home** (or set `GEMINI_API_KEY`) | Google |
| **Ollama** (private) | Install [Ollama](https://ollama.com/download), then run `ollama pull qwen2.5vl:3b` | Stays on your computer |

If a Gemini key is present it is used first. The key is kept in your browser and sent only to this local app, which passes
it to Google. Never commit it to Git.

## How it works

```
Photo + request ──► 1. AI reads the panel (appliance, buttons) and the need (fabric, food, amount…)
                              │
                    2. Rules choose the settings  ← backend/knowledge.py, no AI here
                              │
                    3. AI explains them for THIS panel ("turn the knob to Yünlü 30°")
                              │
                    4. Guard checks the answer    ← backend/guard.py
                              │
                    Settings · steps · warnings · follow-up chat
```

**The AI does not decide the numbers.** Temperature, spin, power and time come from rules, so a wrong answer from the model
cannot ruin a jumper. If the model suggests 90°C for wool, the guard throws it away, keeps 30°C and says so.

**Personal:** under **My home** you enter the microwave's wattage, water hardness, sensitive skin / baby, and energy
saving. For example, the same food needs longer at 600 W than at 1000 W, and a baby at home raises cotton to 60°C.

## Files

| File | Job |
|---|---|
| `backend/knowledge.py` | Rules, stain tips, safety warnings, words → needs (TR/EN) |
| `backend/guard.py` | Rejects AI values outside the limits |
| `backend/ai.py` | Gemini / Ollama client |
| `backend/app.py` | `/api/guide`, `/api/chat`, `/api/health` and the prompts |
| `frontend/` | The page: plain HTML, CSS and JavaScript |
| `tests/` | `pip install pytest`, then `python -m pytest` |

| Variable | Default |
|---|---|
| `GEMINI_API_KEY`, `GEMINI_MODEL` | none, `gemini-3.5-flash-lite` |
| `OLLAMA_HOST`, `OLLAMA_MODEL` | `http://localhost:11434`, `qwen2.5vl:3b` |

## Limits

- The rules are general household advice. The clothing label and the appliance's manual always win.
- The sample panels are drawings made for this project. Blurry or shiny photos can be misread, so check the
  **Buttons on your panel** list.
- It guides you; it does not control the appliance.
