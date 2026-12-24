"""
WBS 2.3 - Course, Exam & Announcement REST APIs (TC-03 & TC-05)
Owner: Barış Avanoğlu (20220194)

List filters (all case-insensitive, can be combined):
  GET /api/courses/?day=Wednesday          courses on that day
  GET /api/courses/?code=SWE488            one course by code
  GET /api/exams/?course_code=SWE488       exams of a course (?code= also works)
  GET /api/exams/?exam_type=Midterm        Midterm, Final or Make-up
  GET /api/announcements/?important=true   only important (false: only normal)
  GET /api/buildings/?code=FE              campus building for classroom "FE-101"
"""
from rest_framework import permissions, viewsets
from .models import Announcement, Building, Course, Exam
from .serializers import AnnouncementSerializer, BuildingSerializer, CourseSerializer, ExamSerializer

TRUE_VALUES = {"true", "1", "yes"}
FALSE_VALUES = {"false", "0", "no"}


class IsAdminOrReadOnly(permissions.BasePermission):
    """
    Allows read-only access to students/everyone,
    and write/update/delete access only to admin/staff users (TC-05).
    """

    def has_permission(self, request, view):
        if request.method in permissions.SAFE_METHODS:
            return True
        return bool(request.user.is_authenticated and request.user.is_active and request.user.is_staff)


def query_param(request, name):
    return request.query_params.get(name, "").strip()


class CourseViewSet(viewsets.ModelViewSet):
    queryset = Course.objects.all()
    serializer_class = CourseSerializer
    permission_classes = [IsAdminOrReadOnly]

    def get_queryset(self):
        queryset = super().get_queryset()
        if self.action != "list":
            return queryset

        code = query_param(self.request, "code")
        if code:
            queryset = queryset.filter(code__iexact=code)

        day = query_param(self.request, "day")
        if day:
            queryset = queryset.filter(day__iexact=day)

        return queryset


class ExamViewSet(viewsets.ModelViewSet):
    # select_related keeps the list at a single SQL query (TC-03).
    queryset = Exam.objects.select_related("course").all()
    serializer_class = ExamSerializer
    permission_classes = [IsAdminOrReadOnly]

    def get_queryset(self):
        queryset = super().get_queryset()
        if self.action != "list":
            return queryset

        # ?course_code= is the documented name; ?code= is kept for the
        # dashboard, admin page and QA suite that already use it.
        course_code = query_param(self.request, "course_code") or query_param(self.request, "code")
        if course_code:
            queryset = queryset.filter(course__code__iexact=course_code)

        exam_type = query_param(self.request, "exam_type")
        if exam_type:
            queryset = queryset.filter(exam_type__iexact=exam_type)

        return queryset


class AnnouncementViewSet(viewsets.ModelViewSet):
    queryset = Announcement.objects.all()
    serializer_class = AnnouncementSerializer
    permission_classes = [IsAdminOrReadOnly]

    def get_queryset(self):
        queryset = super().get_queryset()
        if self.action != "list":
            return queryset

        important = query_param(self.request, "important").lower()
        if important in TRUE_VALUES:
            queryset = queryset.filter(is_important=True)
        elif important in FALSE_VALUES:
            queryset = queryset.filter(is_important=False)

        return queryset


class BuildingViewSet(viewsets.ModelViewSet):
    """Campus map buildings. Everyone can read; only admins can change them."""

    queryset = Building.objects.all()
    serializer_class = BuildingSerializer
    permission_classes = [IsAdminOrReadOnly]

    def get_queryset(self):
        queryset = super().get_queryset()
        if self.action != "list":
            return queryset

        code = query_param(self.request, "code")
        if code:
            queryset = queryset.filter(code__iexact=code)

        return queryset
