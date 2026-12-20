"""
Software Engineering courses from the university room timetable.
Owner: Barış Avanoğlu (20220194)

The room timetable (data/timetable/timetable.xlsx) has one row per room and
one column per one-hour slot. `build_timetable_csv` turns it into a small CSV
with one row per class meeting of a Software Engineering course. `seed_data`
reads that CSV, so the server never needs the Excel file or openpyxl.
"""
import csv
import re
from pathlib import Path

from django.conf import settings

TIMETABLE_DIR = Path(settings.BASE_DIR) / "data" / "timetable"
TIMETABLE_XLSX = TIMETABLE_DIR / "timetable.xlsx"
TIMETABLE_CSV = TIMETABLE_DIR / "software_engineering_timetable.csv"
CSV_FIELDS = ["code", "name", "credits", "day", "start_time", "end_time", "classroom", "instructor"]

# English names and local credits from the 2026-2027 Software Engineering
# student handbook (data/handbook). The SWE codes are the English-taught
# sections; their names are taken from the YZM course with the same number.
SOFTWARE_ENGINEERING_COURSES = {
    "YZB001": ("Logic Design", 4),
    "YZB003": ("Principles of Software Engineering", 3),
    "YZB004": ("Programming Languages I", 3),
    "YZB005": ("Internet Programming", 3),
    "YZB102": ("Programming and Problem Solving", 4),
    "YZB104": ("Discrete Structures", 3),
    "YZB108": ("Object Oriented Programming", 3),
    "YZB201": ("Data Structures and AI-Assisted Algorithms", 4),
    "YZB234": ("Human Computer Interaction", 3),
    "YZB302": ("Operating Systems", 3),
    "YZB406": ("System Programming", 3),
    "YZB408": ("Advanced Object Oriented Programming", 3),
    "YZB412": ("Database Applications", 3),
    "YZB413": ("Introduction to Artificial Intelligence", 3),
    "YZB426": ("Economics for Engineers", 3),
    "YZB439": ("Occupational Health and Safety I", 2),
    "YZB445": ("Introduction to Machine Learning", 3),
    "YZB452": ("Artificial Intelligence Applications", 3),
    "YZM301": ("Software Design and Architecture", 4),
    "YZM488": ("Software Implementation", 3),
    "YZM491": ("Graduation Project I", 3),
    "YZM492": ("Graduation Project II", 4),
    "SWE301": ("Software Design and Architecture", 4),
    "SWE488": ("Software Implementation", 3),
    "SWE491": ("Graduation Project I", 3),
    "SWE492": ("Graduation Project II", 4),
}

WEEKDAYS = ["Monday", "Tuesday", "Wednesday", "Thursday", "Friday"]

# Timetable building name -> campus map building code.
TIMETABLE_BUILDINGS = {"ECZACILIK": "EZ", "VETERINERLIK": "VT", "INOVASYON": "INO"}

CODE_PATTERN = re.compile(r"\b([A-Z]{2,4}\d{3})[A-Z]?\b")


def _day(header):
    """"PAZARTESİ     (MONDAY)" -> "Monday"."""
    match = re.search(r"\(([A-Z]+)\)", str(header or ""))
    return match.group(1).title() if match else None


def _hour(text):
    """"8:30" -> "08:30"."""
    hours, minutes = text.strip().split(":")
    return f"{int(hours):02d}:{minutes}"


def _ascii_upper(text):
    return text.upper().translate(str.maketrans("İIŞĞÜÖÇ", "IISGUOC"))


def classroom_name(room):
    """"Eczacılık EZ 0 D03" -> "EZ-0 D03", "Inovasyon 105" -> "INO-105"."""
    parts = room.split()
    if not parts:
        return ""
    building = _ascii_upper(parts[0])
    code = TIMETABLE_BUILDINGS.get(building, building[:4])
    rest = parts[1:]
    if rest and _ascii_upper(rest[0]) == code:
        rest = rest[1:]
    return f"{code}-{' '.join(rest)}" if rest else code


def parse_cell(value):
    """"YZB426+MOD426 EABIYEVA" -> (["YZB426", "MOD426"], "EABIYEVA")."""
    text = str(value or "").strip()
    if not text or text.upper() == "X":
        return [], ""
    codes = CODE_PATTERN.findall(text.split()[0])
    instructor = text.split()[-1] if len(text.split()) > 1 else ""
    return codes, instructor


def parse_rows(rows):
    """Turns timetable rows (header rows included) into class meetings."""
    rows = [list(row) for row in rows]
    header = next(i for i, row in enumerate(rows) if row and str(row[0] or "").strip().upper() == "SALON")
    days = [_day(value) for value in rows[header]]
    slots = [str(value or "") for value in rows[header + 1]]

    meetings = []
    for row in rows[header + 2:]:
        room = str(row[0] or "").strip()
        if not room:
            continue
        open_block = None
        for col in range(4, len(row)):
            day, slot = days[col] if col < len(days) else None, slots[col] if col < len(slots) else ""
            codes, instructor = parse_cell(row[col])
            known = [code for code in codes if code in SOFTWARE_ENGINEERING_COURSES]
            if day not in WEEKDAYS or "-" not in slot or not known:
                open_block = None
                continue
            start, end = (_hour(part) for part in slot.split("-"))
            key = (day, str(row[col]).strip())
            if open_block and open_block["key"] == key and open_block["end"] == start:
                for meeting in open_block["meetings"]:
                    meeting["end_time"] = end
                open_block["end"] = end
                continue
            open_block = {"key": key, "end": end, "meetings": []}
            for code in known:
                name, credits = SOFTWARE_ENGINEERING_COURSES[code]
                meeting = {
                    "code": code,
                    "name": name,
                    "credits": credits,
                    "day": day,
                    "start_time": start,
                    "end_time": end,
                    "classroom": classroom_name(room),
                    "instructor": instructor,
                }
                open_block["meetings"].append(meeting)
                meetings.append(meeting)

    order = {day: i for i, day in enumerate(WEEKDAYS)}
    meetings.sort(key=lambda m: (m["code"], order[m["day"]], m["start_time"]))
    return meetings


def read_xlsx(path=TIMETABLE_XLSX):
    from openpyxl import load_workbook  # only needed to rebuild the CSV

    sheet = load_workbook(path, read_only=True, data_only=True).active
    return parse_rows(sheet.iter_rows(values_only=True))


def write_csv(meetings, path=TIMETABLE_CSV):
    with open(path, "w", newline="", encoding="utf-8") as handle:
        writer = csv.DictWriter(handle, fieldnames=CSV_FIELDS, lineterminator="\n")
        writer.writeheader()
        writer.writerows(meetings)


def read_csv(path=TIMETABLE_CSV):
    if not Path(path).exists():
        return []
    with open(path, newline="", encoding="utf-8") as handle:
        return [dict(row, credits=int(row["credits"])) for row in csv.DictReader(handle)]


def _minutes(hhmm):
    hours, minutes = hhmm.split(":")
    return int(hours) * 60 + int(minutes)


def main_meetings(meetings):
    """One meeting per course: the longest one, and the earliest in the week on a tie.

    The Course model stores one weekly slot, so the other meetings stay in the CSV.
    """
    order = {day: i for i, day in enumerate(WEEKDAYS)}
    best = {}
    for meeting in meetings:
        rank = (
            -(_minutes(meeting["end_time"]) - _minutes(meeting["start_time"])),
            order[meeting["day"]],
            meeting["start_time"],
        )
        if meeting["code"] not in best or rank < best[meeting["code"]][0]:
            best[meeting["code"]] = (rank, meeting)
    return [meeting for _, meeting in sorted(best.values(), key=lambda item: item[1]["code"])]
