from django.contrib import admin

from .models import Announcement, Course, Exam


@admin.register(Course)
class CourseAdmin(admin.ModelAdmin):
    list_display = ("code", "name", "instructor", "day", "start_time", "end_time", "classroom")
    list_filter = ("day",)
    search_fields = ("code", "name", "instructor")


@admin.register(Exam)
class ExamAdmin(admin.ModelAdmin):
    list_display = ("course", "exam_type", "date", "start_time", "classroom")
    list_filter = ("exam_type", "date")
    search_fields = ("course__code", "course__name")


@admin.register(Announcement)
class AnnouncementAdmin(admin.ModelAdmin):
    list_display = ("title", "category", "date", "important")
    list_filter = ("important", "category")
    search_fields = ("title", "content")
