#!/usr/bin/env bash
set -e
cd "$(dirname "$0")"
command -v python3 >/dev/null || { echo "Python 3 not found: https://www.python.org/downloads/"; exit 1; }

echo "[1/2] Installing Python packages (the first time takes a few minutes: FinBERT needs PyTorch)"
[ -d .venv ] || python3 -m venv .venv
source .venv/bin/activate
pip install -q -r requirements.txt

echo "[2/2] Starting EventCast AI: http://localhost:8501"
streamlit run app.py
