"""
Tests for the Software Engineering timetable import (data/timetable).
Owner: Barış Avanoğlu (20220194)
"""
from io import StringIO
from pathlib import Path
from tempfile import TemporaryDirectory

from django.core.management import call_command
from django.test import SimpleTestCase, TestCase

from . import timetable
from .models import Course

M, T, S = "PAZARTESİ     (MONDAY)", "SALI     (TUESDAY)", "CUMARTESİ (SATURDAY)"
GRID = [
    ["Güncelleme tarih ve saati: 22/09/2026"],
    ["SALON", "KAPASİTE", "BEYAZ TAHTA", "PROJEKSİYON", M, M, M, T, S],
    [None, None, None, None, "8:30-09:30", "09:30-10:30", "10:30-11:30", "8:30-09:30", "8:30-09:30"],
    ["Eczacılık EZ 0 D03", 40, "VAR", "VAR", "YZB413 HALTIPARMAK", "YZB413 HALTIPARMAK", "X", None, "YZB413 HALTIPARMAK"],
    ["Inovasyon 105", 60, "VAR", "VAR", "MAT101 SOMEONE", None, "YZB426+MOD426 EABIYEVA", "YZB426+MOD426 EABIYEVA", None],
]


class TimetableParserTests(SimpleTestCase):
    def test_classroom_names_use_the_map_building_codes(self):
        self.assertEqual(timetable.classroom_name("Eczacılık EZ 0 D03"), "EZ-0 D03")
        self.assertEqual(timetable.classroom_name("Inovasyon 105"), "INO-105")

    def test_cell_gives_codes_and_instructor(self):
        self.assertEqual(timetable.parse_cell("YZB426+MOD426 EABIYEVA"), (["YZB426", "MOD426"], "EABIYEVA"))
        self.assertEqual(timetable.parse_cell("X"), ([], ""))

    def test_grid_keeps_software_engineering_weekday_blocks_only(self):
        meetings = timetable.parse_rows(GRID)
        simple = [(m["code"], m["day"], m["start_time"], m["end_time"], m["classroom"]) for m in meetings]
        self.assertEqual(
            simple,
            [
                ("YZB413", "Monday", "08:30", "10:30", "EZ-0 D03"),
                ("YZB426", "Monday", "10:30", "11:30", "INO-105"),
                ("YZB426", "Tuesday", "08:30", "09:30", "INO-105"),
            ],
        )
        self.assertEqual(meetings[0]["name"], "Introduction to Artificial Intelligence")

    def test_main_meeting_is_the_longest_block(self):
        meetings = timetable.parse_rows(GRID)
        main = {m["code"]: m for m in timetable.main_meetings(meetings)}
        self.assertEqual(main["YZB413"]["end_time"], "10:30")
        self.assertEqual(main["YZB426"]["day"], "Monday")

    def test_csv_round_trip(self):
        meetings = timetable.parse_rows(GRID)
        with TemporaryDirectory() as folder:
            path = Path(folder) / "out.csv"
            timetable.write_csv(meetings, path)
            self.assertEqual(timetable.read_csv(path), meetings)
            self.assertEqual(timetable.read_csv(Path(folder) / "missing.csv"), [])

    def test_committed_csv_matches_the_xlsx(self):
        self.assertEqual(timetable.read_csv(), timetable.read_xlsx())


class TimetableSeedTests(TestCase):
    def test_seed_adds_timetable_courses_and_keeps_swe488(self):
        call_command("seed_data", stdout=StringIO())
        self.assertEqual(Course.objects.get(code="SWE488").classroom, "FE-101")
        course = Course.objects.get(code="YZB102")
        self.assertEqual(
            (course.day, course.start_time, course.end_time, course.classroom, course.instructor),
            ("Monday", "15:30", "17:30", "INO-Central Computer Lab.202", "AILHAN"),
        )
