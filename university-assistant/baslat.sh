#!/usr/bin/env bash
# Kurulum + çalıştırma (Mac/Linux)
set -e
cd "$(dirname "$0")"
[ -d .venv ] || python3 -m venv .venv
. .venv/bin/activate
pip install -q -r requirements.txt
cd backend
python manage.py migrate
python manage.py seed_data --demo-users
python manage.py runserver
