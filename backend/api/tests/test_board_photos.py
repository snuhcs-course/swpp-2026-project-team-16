from django.core.files.uploadedfile import SimpleUploadedFile

from api.models import Block, PostPhoto, PostReport
from api.tests.test_board import POSTS_URL, BoardTestBase


JPEG = b"\xff\xd8\xff\xe0" + b"0" * 64
PNG = b"\x89PNG\r\n\x1a\n" + b"0" * 64


def photo(name="photo.jpg", content=JPEG, content_type="image/jpeg"):
    return SimpleUploadedFile(name, content, content_type=content_type)


class BoardPhotoTests(BoardTestBase):
    def create(self, photos, **fields):
        body = {"title": "Sunset run", "body": "Look at this", "anonymous": "false", **fields, "photos": photos}
        return self.client.post(POSTS_URL, body, format="multipart")

    def test_photos_are_saved_in_order_with_the_first_as_preview(self):
        self.log_in(self.writer)

        response = self.create([photo(), photo("b.png", PNG, "image/png")])

        self.assertEqual(response.status_code, 201)
        data = response.data["data"]
        ids = list(PostPhoto.objects.order_by("position").values_list("id", flat=True))
        self.assertEqual(data["photos"], [{"id": i, "url": f"api/v1/board/photos/{i}/"} for i in ids])
        self.assertFalse(data["anonymous"])
        listed = self.client.get(POSTS_URL).data["data"][0]
        self.assertEqual((listed["photo_count"], listed["preview_photo_url"]), (2, f"api/v1/board/photos/{ids[0]}/"))
        self.assertNotIn("photos", listed)

        image = self.client.get(f"/api/v1/board/photos/{ids[1]}/")
        self.assertEqual((image.status_code, image["Content-Type"]), (200, "image/png"))
        self.assertEqual(image.content, PNG)

    def test_posts_without_photos_have_no_preview(self):
        self.post()

        listed = self.client.get(POSTS_URL).data["data"][0]

        self.assertEqual((listed["photo_count"], listed["preview_photo_url"]), (0, None))

    def test_at_most_ten_photos_and_only_images(self):
        self.log_in(self.writer)

        too_many = self.create([photo(f"{i}.jpg") for i in range(11)])
        not_image = self.create([photo("a.gif", b"GIF89a....", "image/gif")])
        too_big = self.create([photo(content=JPEG + b"0" * (2 * 1024 * 1024))])

        self.assertEqual((too_many.status_code, too_many.data["message"]), (400, "A post can have up to 10 photos."))
        self.assertEqual(not_image.status_code, 400)
        self.assertEqual(too_big.status_code, 400)
        self.assertEqual(self.create([photo(f"{i}.jpg") for i in range(10)]).status_code, 201)

    def test_editing_keeps_reorders_removes_and_adds_photos(self):
        self.log_in(self.writer)
        post_id = self.create([photo("a.jpg"), photo("b.jpg"), photo("c.jpg")]).data["data"]["id"]
        a, b, c = PostPhoto.objects.order_by("position").values_list("id", flat=True)

        response = self.client.patch(
            f"{POSTS_URL}{post_id}/",
            {"kept_photos": f"{c},{a}", "photos": [photo("d.png", PNG, "image/png")]},
            format="multipart",
        )

        self.assertEqual(response.status_code, 200)
        d = PostPhoto.objects.exclude(id__in=[a, b, c]).get().id
        self.assertEqual([p["id"] for p in response.data["data"]["photos"]], [c, a, d])
        self.assertFalse(PostPhoto.objects.filter(id=b).exists())

    def test_editing_text_only_keeps_photos_and_limits_still_apply(self):
        self.log_in(self.writer)
        post_id = self.create([photo(f"{i}.jpg") for i in range(10)]).data["data"]["id"]

        text_only = self.client.patch(f"{POSTS_URL}{post_id}/", {"title": "New title"}, format="json")
        one_more = self.client.patch(f"{POSTS_URL}{post_id}/", {"photos": [photo()]}, format="multipart")

        self.assertEqual(len(text_only.data["data"]["photos"]), 10)
        self.assertEqual(one_more.status_code, 400)

    def test_kept_photos_must_belong_to_the_post(self):
        self.log_in(self.writer)
        first = self.create([photo()]).data["data"]["id"]
        second = self.create([photo()]).data["data"]["id"]
        other_photo = PostPhoto.objects.get(post_id=second).id

        response = self.client.patch(f"{POSTS_URL}{first}/", {"kept_photos": str(other_photo)}, format="multipart")

        self.assertEqual(response.status_code, 400)

    def test_photos_of_hidden_or_blocked_posts_are_not_served(self):
        self.log_in(self.writer)
        post_id = self.create([photo()]).data["data"]["id"]
        photo_id = PostPhoto.objects.get().id
        url = f"/api/v1/board/photos/{photo_id}/"

        Block.objects.create(blocker=self.reader, blocked=self.writer)
        self.log_in(self.reader)
        self.assertEqual(self.client.get(url).status_code, 404)

        Block.objects.all().delete()
        for user in self.users:
            PostReport.objects.create(post_id=post_id, user=user, reason="spam")
        self.assertEqual(self.client.get(url).status_code, 404)
        self.assertEqual(self.client.get("/api/v1/board/photos/999999/").status_code, 404)

    def test_deleting_a_post_deletes_its_photos(self):
        self.log_in(self.writer)
        post_id = self.create([photo()]).data["data"]["id"]

        self.client.delete(f"{POSTS_URL}{post_id}/")

        self.assertFalse(PostPhoto.objects.exists())
