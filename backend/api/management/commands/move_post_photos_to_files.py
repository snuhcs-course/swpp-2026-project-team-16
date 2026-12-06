from django.core.files.base import ContentFile
from django.core.management.base import BaseCommand, CommandError

from api.models import PostPhoto
from api.storage import photo_file_name, photos_in_files


class Command(BaseCommand):
    help = "Move board photos stored in the database into the configured photo storage."

    def handle(self, *args, **options):
        if not photos_in_files():
            raise CommandError("Photo storage is not configured. Set PHOTO_BUCKET first.")
        moved = 0
        for photo_id in PostPhoto.objects.filter(file="", content__isnull=False).values_list("id", flat=True):
            photo = PostPhoto.objects.get(id=photo_id)
            photo.file.save(photo_file_name(photo.content_type), ContentFile(bytes(photo.content)), save=False)
            photo.content = None
            photo.save(update_fields=["file", "content"])
            moved += 1
        self.stdout.write(f"Moved {moved} photos.")
