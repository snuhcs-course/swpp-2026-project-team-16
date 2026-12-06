from datetime import timedelta
from unittest import mock

from django.contrib.auth import get_user_model
from django.test import TestCase
from django.utils import timezone
from rest_framework.authtoken.models import Token
from rest_framework.test import APITestCase

from api.models import DeviceToken, Follow, GroupMember, Notification, Post, Route, RouteRun, RunningGroup, SharedRoute
from api.services.notifications import KINDS, notify, push_payload, render
from api.views.profile import get_profile


LINE = [{"type": "LineString", "coordinates": [[127.0, 37.0], [127.01, 37.01]]}]


class NotificationTestBase(APITestCase):
    def setUp(self):
        User = get_user_model()
        self.alice = User.objects.create_user(username="alice", email="a@test.com", password="password123")
        self.bob = User.objects.create_user(username="bob", email="b@test.com", password="password123")

    def log_in(self, user):
        self.client.credentials(HTTP_AUTHORIZATION=f"Token {Token.objects.get_or_create(user=user)[0].key}")

    def kinds(self, user):
        return list(Notification.objects.filter(recipient=user).values_list("kind", flat=True))


class NotifyTests(TestCase):
    def setUp(self):
        User = get_user_model()
        self.alice = User.objects.create_user(username="alice", email="a@test.com", password="password123")
        self.bob = User.objects.create_user(username="bob", email="b@test.com", password="password123")

    def turn_off(self, user, *kinds):
        profile = get_profile(user)
        profile.notification_settings = {kind: False for kind in kinds}
        profile.save()

    def test_enabled_kinds_are_stored_and_pushed_but_never_to_yourself(self):
        sent = []
        first = notify(self.alice, "follow", actor=self.bob, sender=sent.append)
        mine = notify(self.alice, "follow", actor=self.alice, sender=sent.append)

        self.assertEqual(sent, [first])
        self.assertIsNone(mine)
        self.assertEqual(list(Notification.objects.all()), [first])

    def test_disabled_kind_is_neither_stored_nor_pushed(self):
        sent = []
        self.turn_off(self.alice, "follow")

        result = notify(self.alice, "follow", actor=self.bob, sender=sent.append)
        liked = notify(self.alice, "post_like", actor=self.bob, sender=sent.append)

        self.assertIsNone(result)
        self.assertEqual(sent, [liked])
        self.assertEqual(list(Notification.objects.values_list("kind", flat=True)), ["post_like"])

    def test_all_kinds_off_stores_and_pushes_nothing(self):
        sent = []
        self.turn_off(self.alice, *KINDS)

        results = [notify(self.alice, kind, actor=self.bob, text="hi", sender=sent.append) for kind in KINDS]

        self.assertEqual(results, [None] * len(KINDS))
        self.assertEqual(sent, [])
        self.assertFalse(Notification.objects.exists())

    def test_turning_a_kind_off_keeps_existing_notifications(self):
        old = notify(self.alice, "follow", actor=self.bob, sender=lambda n: None)
        self.turn_off(self.alice, "follow")

        notify(self.alice, "follow", actor=self.bob, sender=lambda n: None)

        self.assertEqual(list(Notification.objects.all()), [old])

    def test_renders_text_in_both_languages_and_hides_anonymous_actors(self):
        post = Post.objects.create(author=self.alice, title="Shoes?", body="b")
        named = notify(self.alice, "post_comment", actor=self.bob, post=post, text="Try these " * 20, sender=lambda n: None)
        anonymous = notify(self.alice, "post_comment", actor=None, post=post, text="hi", sender=lambda n: None)

        self.assertEqual(render(named, "en")[0], "New comment")
        self.assertTrue(render(named, "ko")[1].startswith("bob님이 'Shoes?' 글에 댓글을 남겼어요: Try these"))
        self.assertTrue(render(named, "ko")[1].endswith("…"))
        self.assertTrue(render(anonymous, "en")[1].startswith("Someone commented"))
        payload = push_payload(named, "en")
        self.assertEqual((payload["kind"], payload["post_id"], payload["actor"]), ("post_comment", str(post.id), "bob"))


class NotificationApiTests(NotificationTestBase):
    def test_list_and_mark_read(self):
        notify(self.alice, "follow", actor=self.bob, sender=lambda n: None)
        second = notify(self.alice, "follow", actor=self.bob, sender=lambda n: None)
        self.log_in(self.alice)

        listed = self.client.get("/api/v1/notifications/?language=en").data["data"]
        one = self.client.post("/api/v1/notifications/read/", {"id": second.id}, format="json").data["data"]
        all_read = self.client.post("/api/v1/notifications/read/", {}, format="json").data["data"]

        self.assertEqual(listed["unread_count"], 2)
        self.assertEqual(listed["items"][0]["body"], "bob started following you.")
        self.assertEqual(one["unread_count"], 1)
        self.assertEqual(all_read["unread_count"], 0)

    def test_disabled_kind_does_not_add_to_the_list_or_unread_count(self):
        notify(self.alice, "follow", actor=self.bob, sender=lambda n: None)
        self.log_in(self.alice)
        self.client.put("/api/v1/users/my_profile/notification_settings/", {"follow": False}, format="json")

        notify(self.alice, "follow", actor=self.bob, sender=lambda n: None)
        listed = self.client.get("/api/v1/notifications/").data["data"]
        profile = self.client.get("/api/v1/users/my_profile/").data["data"]

        self.assertEqual((listed["unread_count"], len(listed["items"])), (1, 1))
        self.assertEqual(profile["unread_notification_count"], 1)

    def test_settings_round_trip(self):
        self.log_in(self.alice)
        defaults = self.client.get("/api/v1/users/my_profile/notification_settings/").data["data"]
        updated = self.client.put("/api/v1/users/my_profile/notification_settings/", {"post_like": False}, format="json").data["data"]
        bad = self.client.put("/api/v1/users/my_profile/notification_settings/", {"spam": True}, format="json")

        self.assertTrue(all(defaults.values()))
        self.assertFalse(updated["post_like"])
        self.assertTrue(updated["follow"])
        self.assertEqual(bad.status_code, 400)

    def test_register_and_remove_a_device(self):
        self.log_in(self.alice)
        self.client.post("/api/v1/devices/?language=en", {"token": "abc"}, format="json")
        self.log_in(self.bob)
        self.client.post("/api/v1/devices/", {"token": "abc"}, format="json")

        device = DeviceToken.objects.get()
        self.assertEqual(device.user, self.bob)
        self.client.delete("/api/v1/devices/", {"token": "abc"}, format="json")
        self.assertFalse(DeviceToken.objects.exists())
        self.assertEqual(self.client.post("/api/v1/devices/", {}, format="json").status_code, 400)


@mock.patch("api.services.notifications.send_push_async")
class NotificationTriggerTests(NotificationTestBase):
    def test_follow(self, _):
        self.log_in(self.bob)
        self.client.post("/api/v1/users/alice/follow/")
        self.client.post("/api/v1/users/alice/follow/")
        self.assertEqual(self.kinds(self.alice), ["follow"])

    def test_like_and_comments(self, _):
        post = Post.objects.create(author=self.alice, title="Shoes?", body="b")
        self.log_in(self.bob)
        self.client.post(f"/api/v1/board/posts/{post.id}/like/")
        self.client.post(f"/api/v1/board/posts/{post.id}/comments/", {"body": "nice", "anonymous": True}, format="json")
        self.log_in(self.alice)
        self.client.post(f"/api/v1/board/posts/{post.id}/comments/", {"body": "thanks"}, format="json")

        self.assertEqual(sorted(self.kinds(self.alice)), ["post_comment", "post_like"])
        self.assertIsNone(Notification.objects.get(kind="post_comment").actor)

    def test_group_join_invite_and_messages(self, _):
        route = Route.objects.create(created_by=self.alice, distance=3000, briefing="b", route=LINE)
        now = timezone.now()
        group = RunningGroup.objects.create(
            host=self.alice, route=route, title="Crew", capacity=4,
            meet_at=now + timedelta(days=2), join_deadline=now + timedelta(days=1),
            start_latitude=37.0, start_longitude=127.0,
        )
        GroupMember.objects.create(group=group, user=self.alice)
        carol = get_user_model().objects.create_user(username="carol", email="c@test.com", password="password123")
        Follow.objects.create(follower=self.alice, followee=carol)
        Follow.objects.create(follower=carol, followee=self.alice)

        self.log_in(self.bob)
        self.client.post(f"/api/v1/groups/{group.id}/membership/", {}, format="json")
        self.client.post(f"/api/v1/groups/{group.id}/messages/", {"text": "see you"}, format="json")
        self.log_in(self.alice)
        self.client.post(f"/api/v1/groups/{group.id}/invites/", {"username": "carol"}, format="json")

        self.assertEqual(sorted(self.kinds(self.alice)), ["group_join", "group_message"])
        self.assertEqual(self.kinds(carol), ["group_invite"])
        self.assertEqual(self.kinds(self.bob), [])

    def make_group(self, meet_in):
        route = Route.objects.create(created_by=self.alice, distance=3000, briefing="b", route=LINE)
        now = timezone.now()
        group = RunningGroup.objects.create(
            host=self.alice, route=route, title="Crew", capacity=4,
            meet_at=now + meet_in, join_deadline=now + meet_in - timedelta(hours=1),
            start_latitude=37.0, start_longitude=127.0,
        )
        for user in (self.alice, self.bob):
            GroupMember.objects.create(group=group, user=user)
        return group

    def test_cancelling_a_group_notifies_members_but_not_the_host(self, _):
        group = self.make_group(timedelta(days=1))
        self.log_in(self.alice)

        response = self.client.delete(f"/api/v1/groups/{group.id}/")

        self.assertEqual(response.status_code, 200)
        self.assertFalse(RunningGroup.objects.exists())
        self.assertEqual(self.kinds(self.alice), [])
        notification = Notification.objects.get(recipient=self.bob)
        self.assertEqual((notification.kind, notification.group_id, notification.text), ("group_cancelled", None, "Crew"))
        self.assertEqual(render(notification, "ko"), ("그룹 취소", "alice님이 'Crew' 그룹을 취소했어요."))
        self.assertEqual(render(notification, "en")[1], "alice cancelled 'Crew'.")
        self.assertNotIn("group_id", push_payload(notification, "en"))
        self.log_in(self.bob)
        items = self.client.get("/api/v1/notifications/?language=en").data["data"]["items"]
        self.assertEqual((items[0]["kind"], items[0]["group_id"]), ("group_cancelled", None))

    def test_deleting_a_past_group_does_not_notify(self, _):
        group = self.make_group(timedelta(hours=-1))
        self.log_in(self.alice)

        self.client.delete(f"/api/v1/groups/{group.id}/")

        self.assertFalse(RunningGroup.objects.exists())
        self.assertFalse(Notification.objects.exists())

    def test_route_review(self, _):
        route = Route.objects.create(created_by=self.alice, distance=3000, briefing="b", route=LINE)
        shared = SharedRoute.objects.create(route=route, shared_by=self.alice, title="Loop")
        RouteRun.objects.create(user=self.bob, route=route, distance_m=3000, duration_s=900)
        self.log_in(self.bob)

        self.client.post(f"/api/v1/community/routes/{shared.id}/reviews/", {"rating": 5, "comment": "Great"}, format="json")

        self.assertEqual(self.kinds(self.alice), ["route_review"])

    def test_disabled_kinds_are_not_stored_from_any_trigger(self, send):
        post = Post.objects.create(author=self.alice, title="Shoes?", body="b")
        group = self.make_group(timedelta(days=1))
        GroupMember.objects.filter(group=group, user=self.bob).delete()
        route = Route.objects.create(created_by=self.alice, distance=3000, briefing="b", route=LINE)
        shared = SharedRoute.objects.create(route=route, shared_by=self.alice, title="Loop")
        RouteRun.objects.create(user=self.bob, route=route, distance_m=3000, duration_s=900)
        self.log_in(self.alice)
        off = {kind: False for kind in ("follow", "post_like", "post_comment", "group_join", "group_message", "route_review")}
        self.client.put("/api/v1/users/my_profile/notification_settings/", off, format="json")

        self.log_in(self.bob)
        self.client.post("/api/v1/users/alice/follow/")
        self.client.post(f"/api/v1/board/posts/{post.id}/like/")
        self.client.post(f"/api/v1/board/posts/{post.id}/comments/", {"body": "nice"}, format="json")
        self.client.post(f"/api/v1/groups/{group.id}/membership/", {}, format="json")
        self.client.post(f"/api/v1/groups/{group.id}/messages/", {"text": "see you"}, format="json")
        self.client.post(f"/api/v1/community/routes/{shared.id}/reviews/", {"rating": 5, "comment": "Great"}, format="json")

        self.assertTrue(GroupMember.objects.filter(group=group, user=self.bob).exists())
        self.assertEqual(self.kinds(self.alice), [])
        send.assert_not_called()

    def test_disabled_invites_and_cancellations_are_not_stored(self, send):
        group = self.make_group(timedelta(days=1))
        carol = get_user_model().objects.create_user(username="carol", email="c@test.com", password="password123")
        Follow.objects.create(follower=self.alice, followee=carol)
        Follow.objects.create(follower=carol, followee=self.alice)
        for user, kind in ((carol, "group_invite"), (self.bob, "group_cancelled")):
            profile = get_profile(user)
            profile.notification_settings = {kind: False}
            profile.save()
        self.log_in(self.alice)

        invited = self.client.post(f"/api/v1/groups/{group.id}/invites/", {"username": "carol"}, format="json")
        self.client.delete(f"/api/v1/groups/{group.id}/")

        self.assertLess(invited.status_code, 300)
        self.assertFalse(Notification.objects.exists())
        send.assert_not_called()


class AccountDeletionTests(NotificationTestBase):
    def test_needs_the_password_for_password_accounts(self):
        self.log_in(self.alice)

        wrong = self.client.delete("/api/v1/users/my_profile/", {"password": "nope"}, format="json")
        right = self.client.delete("/api/v1/users/my_profile/", {"password": "password123"}, format="json")

        self.assertEqual(wrong.status_code, 403)
        self.assertEqual(right.status_code, 200)
        self.assertFalse(get_user_model().objects.filter(username="alice").exists())

    def test_google_accounts_delete_without_a_password(self):
        self.bob.set_unusable_password()
        self.bob.save()
        self.log_in(self.bob)

        self.assertFalse(self.client.get("/api/v1/users/my_profile/").data["data"]["has_password"])
        self.assertEqual(self.client.delete("/api/v1/users/my_profile/", {}, format="json").status_code, 200)
        self.assertFalse(get_user_model().objects.filter(username="bob").exists())
