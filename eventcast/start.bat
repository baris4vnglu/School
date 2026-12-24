@echo off
cd /d "%~dp0"

where python >nul 2>nul || (echo Python not found. Install it from https://www.python.org/downloads/ ^(tick "Add to PATH"^). & pause & exit /b 1)

echo [1/2] Installing Python packages (the first time takes a few minutes: FinBERT needs PyTorch)
if not exist .venv python -m venv .venv
call .venv\Scripts\activate.bat
pip install -q -r requirements.txt || (pause & exit /b 1)

echo [2/2] Starting EventCast AI: http://localhost:8501
streamlit run app.py
pause
