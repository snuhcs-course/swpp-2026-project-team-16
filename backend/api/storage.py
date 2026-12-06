import uuid

from django.conf import settings
from django.core.files.storage import FileSystemStorage


def photos_in_files():
    return settings.PHOTO_STORAGE == "files"


def uses_bucket(storage):
    return hasattr(storage, "bucket_name")


def photo_storage():
    if settings.PHOTO_BUCKET:
        from storages.backends.s3 import S3Storage

        return S3Storage(
            bucket_name=settings.PHOTO_BUCKET,
            endpoint_url=settings.PHOTO_BUCKET_ENDPOINT or None,
            access_key=settings.PHOTO_BUCKET_ACCESS_KEY,
            secret_key=settings.PHOTO_BUCKET_SECRET_KEY,
            region_name=settings.PHOTO_BUCKET_REGION or None,
            location="board",
            default_acl=None,
            file_overwrite=False,
            querystring_auth=True,
            querystring_expire=settings.PHOTO_URL_SECONDS,
            signature_version="s3v4",
        )
    return FileSystemStorage()


EXTENSIONS = {"image/jpeg": "jpg", "image/png": "png"}


def photo_file_name(content_type):
    return f"{uuid.uuid4().hex}.{EXTENSIONS.get(content_type, 'bin')}"
