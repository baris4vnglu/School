from rest_framework.permissions import SAFE_METHODS, BasePermission


class IsAdminOrReadOnly(BasePermission):
    """Anyone may read (GET/HEAD/OPTIONS); only staff users may write.

    A logged-in student (is_staff=False) who tries PUT/PATCH/POST/DELETE
    gets HTTP 403 Forbidden (TC-05).
    """

    def has_permission(self, request, view):
        if request.method in SAFE_METHODS:
            return True
        return bool(request.user and request.user.is_staff)
