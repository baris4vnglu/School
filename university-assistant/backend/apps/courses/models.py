from django.db import models


class Course(models.Model):
    """A course in the weekly timetable."""

    class Day(models.TextChoices):
        MONDAY = "Monday", "Pazartesi"
        TUESDAY = "Tuesday", "Salı"
        WEDNESDAY = "Wednesday", "Çarşamba"
        THURSDAY = "Thursday", "Perşembe"
        FRIDAY = "Friday", "Cuma"

    code = models.CharField("Ders kodu", max_length=10, unique=True)
    name = models.CharField("Ders adı", max_length=150)
    instructor = models.CharField("Öğretim elemanı", max_length=100, blank=True)
    day = models.CharField("Gün", max_length=10, choices=Day.choices, db_index=True)
    start_time = models.TimeField("Başlangıç")
    end_time = models.TimeField("Bitiş")
    classroom = models.CharField("Derslik", max_length=50, blank=True)
    credits = models.PositiveSmallIntegerField("Kredi", default=3)

    class Meta:
        ordering = ["day", "start_time", "code"]
        verbose_name = "Ders"
        verbose_name_plural = "Dersler"

    def __str__(self):
        return f"{self.code} - {self.name}"


class Exam(models.Model):
    """A midterm, final, quiz or make-up exam of a course."""

    class ExamType(models.TextChoices):
        MIDTERM = "Midterm", "Vize"
        FINAL = "Final", "Final"
        QUIZ = "Quiz", "Kısa sınav"
        MAKEUP = "Makeup", "Bütünleme"

    course = models.ForeignKey(
        Course, on_delete=models.CASCADE, related_name="exams", verbose_name="Ders"
    )
    exam_type = models.CharField(
        "Sınav türü", max_length=10, choices=ExamType.choices, db_index=True
    )
    date = models.DateField("Tarih", db_index=True)
    start_time = models.TimeField("Saat")
    duration_minutes = models.PositiveSmallIntegerField("Süre (dk)", default=90)
    classroom = models.CharField("Derslik", max_length=50, blank=True)

    class Meta:
        ordering = ["date", "start_time"]
        verbose_name = "Sınav"
        verbose_name_plural = "Sınavlar"
        # TC-03: speeds up ?course_code=...&exam_type=... lookups.
        indexes = [models.Index(fields=["course", "exam_type"])]
        constraints = [
            models.UniqueConstraint(
                fields=["course", "exam_type"], name="unique_exam_type_per_course"
            )
        ]

    def __str__(self):
        return f"{self.course.code} {self.get_exam_type_display()} ({self.date})"


class Announcement(models.Model):
    """An announcement such as an academic calendar date."""

    class Category(models.TextChoices):
        ACADEMIC_CALENDAR = "academic_calendar", "Akademik takvim"
        EXAM = "exam", "Sınav"
        GENERAL = "general", "Genel"

    title = models.CharField("Başlık", max_length=200)
    content = models.TextField("İçerik")
    category = models.CharField(
        "Kategori", max_length=20, choices=Category.choices, default=Category.GENERAL
    )
    date = models.DateField("İlgili tarih")
    important = models.BooleanField("Önemli", default=False, db_index=True)
    created_at = models.DateTimeField(auto_now_add=True)

    class Meta:
        ordering = ["date", "id"]
        verbose_name = "Duyuru"
        verbose_name_plural = "Duyurular"

    def __str__(self):
        return self.title
