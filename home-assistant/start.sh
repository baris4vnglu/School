#!/usr/bin/env bash
set -e
cd "$(dirname "$0")"
command -v python3 >/dev/null || { echo "Python 3 not found: https://www.python.org/downloads/"; exit 1; }

echo "[1/2] Installing Python packages"
[ -d .venv ] || python3 -m venv .venv
source .venv/bin/activate
pip install -q -r requirements.txt

echo "[2/2] Starting AI Home Assistant: http://localhost:8002"
( sleep 2; (open http://localhost:8002 || xdg-open http://localhost:8002) >/dev/null 2>&1 ) &
uvicorn backend.app:app --port 8002
