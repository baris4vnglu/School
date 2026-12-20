"""
WBS 2.3 - Course, Exam & Announcement Serializers
Owner: Barış Avanoğlu (20220194)
"""
from rest_framework import serializers
from .models import Announcement, Building, Course, Exam


class CourseSerializer(serializers.ModelSerializer):
    def validate(self, attrs):
        if "start_time" in attrs or "end_time" in attrs:
            start = attrs.get("start_time", getattr(self.instance, "start_time", None))
            end = attrs.get("end_time", getattr(self.instance, "end_time", None))
            if start and end and start >= end:
                raise serializers.ValidationError({"end_time": "End time must be after start time."})
        return attrs

    class Meta:
        model = Course
        fields = [
            "id",
            "code",
            "name",
            "instructor",
            "day",
            "start_time",
            "end_time",
            "classroom",
            "credits",
        ]


class ExamSerializer(serializers.ModelSerializer):
    course_code = serializers.CharField(source="course.code", read_only=True)
    course_name = serializers.CharField(source="course.name", read_only=True)

    class Meta:
        model = Exam
        fields = [
            "id",
            "course",
            "course_code",
            "course_name",
            "exam_type",
            "exam_date",
            "exam_time",
            "classroom",
            "notes",
        ]


class AnnouncementSerializer(serializers.ModelSerializer):
    class Meta:
        model = Announcement
        fields = ["id", "title", "content", "is_important", "created_at", "updated_at"]


class BuildingSerializer(serializers.ModelSerializer):
    class Meta:
        model = Building
        fields = ["id", "code", "name", "faculty", "description", "latitude", "longitude"]

    def validate_code(self, value):
        return value.strip().upper()
