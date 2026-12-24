from rest_framework.routers import DefaultRouter

from .views import AnnouncementViewSet, CourseViewSet, ExamViewSet

router = DefaultRouter()
router.register("courses", CourseViewSet, basename="course")
router.register("exams", ExamViewSet, basename="exam")
router.register("announcements", AnnouncementViewSet, basename="announcement")

urlpatterns = router.urls
