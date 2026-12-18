from django.contrib.auth import get_user_model
from django.core.management.base import BaseCommand

from apps.courses import seed_data

DEMO_USERS = [
    # username, password, is_staff
    ("admin", "admin12345", True),
    ("ogrenci", "ogrenci12345", False),
]


class Command(BaseCommand):
    help = "Load sample courses, exams and academic calendar announcements."

    def add_arguments(self, parser):
        parser.add_argument(
            "--demo-users",
            action="store_true",
            help="Also create demo accounts admin/admin12345 and ogrenci/ogrenci12345 "
            "(local development only).",
        )

    def handle(self, *args, **options):
        counts = seed_data.run()
        self.stdout.write(self.style.SUCCESS(
            f"{counts['courses']} ders, {counts['exams']} sınav, "
            f"{counts['announcements']} duyuru yüklendi."
        ))

        if options["demo_users"]:
            User = get_user_model()
            for username, password, is_staff in DEMO_USERS:
                user, created = User.objects.get_or_create(username=username)
                if created:
                    user.set_password(password)
                    user.is_staff = is_staff
                    user.is_superuser = is_staff
                    user.save()
                    self.stdout.write(f"  Kullanıcı oluşturuldu: {username} / {password}")
                else:
                    self.stdout.write(f"  Kullanıcı zaten var, dokunulmadı: {username}")
