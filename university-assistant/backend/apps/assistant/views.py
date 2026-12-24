from rest_framework import serializers
from rest_framework.decorators import api_view, authentication_classes, permission_classes
from rest_framework.permissions import AllowAny
from rest_framework.response import Response

from .engine import answer


class QuestionSerializer(serializers.Serializer):
    question = serializers.CharField(max_length=500, allow_blank=True)


@api_view(["POST"])
# Read-only question answering: no login needed, so skip session auth (and its
# CSRF check, which would otherwise reject logged-in admins using the chat).
@authentication_classes([])
@permission_classes([AllowAny])
def ask(request):
    """POST /api/assistant/ask/  {"question": "..."}"""
    serializer = QuestionSerializer(data=request.data)
    serializer.is_valid(raise_exception=True)
    return Response(answer(serializer.validated_data["question"]))
