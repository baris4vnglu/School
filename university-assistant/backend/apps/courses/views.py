from rest_framework import viewsets

from .models import Announcement, Course, Exam
from .serializers import AnnouncementSerializer, CourseSerializer, ExamSerializer

TRUE_VALUES = {"true", "1", "yes", "evet"}
FALSE_VALUES = {"false", "0", "no", "hayir", "hayır"}


class CourseViewSet(viewsets.ModelViewSet):
    """/api/courses/

    Filters:
      ?day=Wednesday   only courses on that day (case-insensitive)
      ?code=SWE488     only the course with that code (case-insensitive)
    """

    serializer_class = CourseSerializer

    def get_queryset(self):
        queryset = Course.objects.all()
        params = self.request.query_params

        day = params.get("day")
        if day:
            queryset = queryset.filter(day__iexact=day.strip())

        code = params.get("code")
        if code:
            queryset = queryset.filter(code__iexact=code.strip())

        return queryset


class ExamViewSet(viewsets.ModelViewSet):
    """/api/exams/

    Filters:
      ?course_code=SWE488   exams of that course (case-insensitive)
      ?exam_type=Midterm    Midterm, Final, Quiz or Makeup (case-insensitive)
    """

    serializer_class = ExamSerializer

    def get_queryset(self):
        # select_related avoids one extra query per exam for the course (TC-03).
        queryset = Exam.objects.select_related("course")
        params = self.request.query_params

        course_code = params.get("course_code")
        if course_code:
            queryset = queryset.filter(course__code__iexact=course_code.strip())

        exam_type = params.get("exam_type")
        if exam_type:
            queryset = queryset.filter(exam_type__iexact=exam_type.strip())

        return queryset


class AnnouncementViewSet(viewsets.ModelViewSet):
    """/api/announcements/

    Filters:
      ?important=true    only important announcements
      ?important=false   only normal announcements
    """

    serializer_class = AnnouncementSerializer

    def get_queryset(self):
        queryset = Announcement.objects.all()

        important = self.request.query_params.get("important")
        if important is not None:
            value = important.strip().lower()
            if value in TRUE_VALUES:
                queryset = queryset.filter(important=True)
            elif value in FALSE_VALUES:
                queryset = queryset.filter(important=False)

        return queryset
