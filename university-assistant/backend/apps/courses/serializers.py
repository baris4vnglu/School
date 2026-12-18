from rest_framework import serializers

from .models import Announcement, Course, Exam


class CourseSerializer(serializers.ModelSerializer):
    day_display = serializers.CharField(source="get_day_display", read_only=True)

    class Meta:
        model = Course
        fields = [
            "id", "code", "name", "instructor", "day", "day_display",
            "start_time", "end_time", "classroom", "credits",
        ]

    def validate(self, attrs):
        start = attrs.get("start_time", getattr(self.instance, "start_time", None))
        end = attrs.get("end_time", getattr(self.instance, "end_time", None))
        if start and end and end <= start:
            raise serializers.ValidationError("Bitiş saati başlangıçtan sonra olmalı.")
        return attrs


class ExamSerializer(serializers.ModelSerializer):
    # Write the course by its code, e.g. "SWE488", instead of a database id.
    course = serializers.SlugRelatedField(slug_field="code", queryset=Course.objects.all())
    course_name = serializers.CharField(source="course.name", read_only=True)
    exam_type_display = serializers.CharField(source="get_exam_type_display", read_only=True)

    class Meta:
        model = Exam
        fields = [
            "id", "course", "course_name", "exam_type", "exam_type_display",
            "date", "start_time", "duration_minutes", "classroom",
        ]


class AnnouncementSerializer(serializers.ModelSerializer):
    category_display = serializers.CharField(source="get_category_display", read_only=True)

    class Meta:
        model = Announcement
        fields = [
            "id", "title", "content", "category", "category_display",
            "date", "important", "created_at",
        ]
        read_only_fields = ["created_at"]
