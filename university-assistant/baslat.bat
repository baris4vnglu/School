@echo off
REM Kurulum + calistirma (Windows)
cd /d "%~dp0"
if not exist .venv python -m venv .venv
call .venv\Scripts\activate.bat
pip install -q -r requirements.txt
cd backend
python manage.py migrate
python manage.py seed_data --demo-users
python manage.py runserver
pause
