"""
Rebuilds data/timetable/software_engineering_timetable.csv from timetable.xlsx.
Owner: Barış Avanoğlu (20220194)

Run it again whenever the university publishes a new timetable:
    python manage.py build_timetable_csv
"""
from django.core.management.base import BaseCommand, CommandError

from apps.courses import timetable


class Command(BaseCommand):
    help = "Extracts Software Engineering class meetings from the room timetable into a CSV."

    def add_arguments(self, parser):
        parser.add_argument("--xlsx", default=str(timetable.TIMETABLE_XLSX))
        parser.add_argument("--csv", default=str(timetable.TIMETABLE_CSV))

    def handle(self, *args, **options):
        try:
            meetings = timetable.read_xlsx(options["xlsx"])
        except ImportError as error:
            raise CommandError("openpyxl is required: pip install -r requirements.txt") from error
        except FileNotFoundError as error:
            raise CommandError(f"Timetable not found: {options['xlsx']}") from error

        timetable.write_csv(meetings, options["csv"])
        courses = len({meeting["code"] for meeting in meetings})
        self.stdout.write(
            self.style.SUCCESS(f"Wrote {len(meetings)} class meetings for {courses} courses to {options['csv']}")
        )
