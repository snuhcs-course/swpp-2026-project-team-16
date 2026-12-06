import shutil
import tempfile
from pathlib import Path
from unittest import mock

from django.core.management import call_command
from django.core.management.base import CommandError
from django.test import override_settings

from api.models import PostPhoto
from api.storage import photo_storage
from api.tests.test_board import POSTS_URL, BoardTestBase
from api.tests.test_board_photos import JPEG, PNG, photo


class FileStorageTestBase(BoardTestBase):
    def setUp(self):
        super().setUp()
        self.media = tempfile.mkdtemp()
        self.addCleanup(shutil.rmtree, self.media, ignore_errors=True)
        settings_override = override_settings(PHOTO_STORAGE="files", MEDIA_ROOT=self.media)
        settings_override.enable()
        self.addCleanup(settings_override.disable)

    def create(self, photos):
        self.log_in(self.writer)
        body = {"title": "Sunset run", "body": "Look", "anonymous": "false", "photos": photos}
        return self.client.post(POSTS_URL, body, format="multipart").data["data"]["id"]

    def stored_files(self):
        return sorted(path.name for path in Path(self.media).rglob("*") if path.is_file())


class PhotoFileStorageTests(FileStorageTestBase):
    def test_photos_go_to_files_instead_of_the_database(self):
        self.create([photo(), photo("b.png", PNG, "image/png")])

        photos = list(PostPhoto.objects.order_by("position"))
        self.assertTrue(all(p.content is None and p.file for p in photos))
        self.assertEqual(len(self.stored_files()), 2)
        self.assertTrue(photos[1].file.name.endswith(".png"))

        response = self.client.get(f"/api/v1/board/photos/{photos[1].id}/")
        self.assertEqual((response.status_code, response["Content-Type"]), (200, "image/png"))
        self.assertEqual(b"".join(response.streaming_content), PNG)

    def test_removed_and_deleted_photos_lose_their_files(self):
        post_id = self.create([photo(), photo()])
        first, second = PostPhoto.objects.order_by("position").values_list("id", flat=True)

        self.client.patch(f"{POSTS_URL}{post_id}/", {"kept_photos": str(second)}, format="multipart")
        self.assertEqual(len(self.stored_files()), 1)

        self.client.delete(f"{POSTS_URL}{post_id}/")
        self.assertEqual(self.stored_files(), [])

    def test_bucket_photos_redirect_to_a_short_lived_link(self):
        self.create([photo()])
        photo_id = PostPhoto.objects.get().id

        with mock.patch("api.views.board.uses_bucket", return_value=True):
            response = self.client.get(f"/api/v1/board/photos/{photo_id}/")

        self.assertEqual(response.status_code, 302)
        self.assertIn("/photos/", response["Location"])
        self.assertEqual(response["Cache-Control"], "private, max-age=240")

    def test_hidden_posts_still_hide_their_files(self):
        self.create([photo()])
        photo_id = PostPhoto.objects.get().id
        from api.models import Block

        Block.objects.create(blocker=self.reader, blocked=self.writer)
        self.log_in(self.reader)

        self.assertEqual(self.client.get(f"/api/v1/board/photos/{photo_id}/").status_code, 404)


class MovePhotosCommandTests(FileStorageTestBase):
    def test_moves_database_photos_into_files(self):
        post = self.post()
        old = PostPhoto.objects.create(post=post, position=0, content=JPEG, content_type="image/jpeg")

        call_command("move_post_photos_to_files", stdout=mock.MagicMock())

        old.refresh_from_db()
        self.assertIsNone(old.content)
        self.assertEqual(old.file.read(), JPEG)
        self.assertEqual(self.client.get(f"/api/v1/board/photos/{old.id}/").status_code, 200)

    def test_refuses_to_run_without_photo_storage(self):
        with override_settings(PHOTO_STORAGE="database"), self.assertRaises(CommandError):
            call_command("move_post_photos_to_files", stdout=mock.MagicMock())


class PhotoStorageChoiceTests(BoardTestBase):
    @override_settings(
        PHOTO_BUCKET="runtime-photos",
        PHOTO_BUCKET_ENDPOINT="https://example.r2.cloudflarestorage.com",
        PHOTO_BUCKET_ACCESS_KEY="key",
        PHOTO_BUCKET_SECRET_KEY="secret",
        PHOTO_BUCKET_REGION="auto",
    )
    def test_a_bucket_setting_selects_private_s3_storage(self):
        storage = photo_storage()

        self.assertEqual(storage.bucket_name, "runtime-photos")
        self.assertEqual(storage.location, "board")
        self.assertIsNone(storage.default_acl)
        self.assertTrue(storage.querystring_auth)
        self.assertEqual(storage.querystring_expire, 300)

    def test_without_a_bucket_photos_stay_in_the_database_by_default(self):
        self.log_in(self.writer)

        self.client.post(POSTS_URL, {"title": "a", "body": "b", "photos": [photo()]}, format="multipart")

        stored = PostPhoto.objects.get()
        self.assertEqual(bytes(stored.content), JPEG)
        self.assertFalse(stored.file)
