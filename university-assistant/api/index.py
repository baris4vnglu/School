"""Vercel entry point: exposes the Django WSGI app as `app`.

Vercel has no persistent disk, so on each cold start the SQLite database is
created in /tmp and filled with the sample data. Changes made through the
admin panel last only until that instance is recycled.
"""

import os
import sys
from pathlib import Path

BACKEND_DIR = Path(__file__).resolve().parent.parent / "backend"
sys.path.insert(0, str(BACKEND_DIR))
os.environ.setdefault("DJANGO_SETTINGS_MODULE", "config.settings")

import django  # noqa: E402

django.setup()

from django.conf import settings  # noqa: E402
from django.core.management import call_command  # noqa: E402

if not Path(settings.DATABASES["default"]["NAME"]).exists():
    call_command("migrate", interactive=False, verbosity=0)
    call_command("seed_data", demo_users=True, verbosity=0)

from django.core.wsgi import get_wsgi_application  # noqa: E402

app = get_wsgi_application()
