from datetime import timedelta
from unittest import mock

from django.contrib.auth import get_user_model
from django.utils import timezone
from rest_framework.authtoken.models import Token
from rest_framework.test import APITestCase

from api.models import Block, Follow, Notification, Route, RouteRun, RunKudos, SharedRoute
from api.services.notifications import render
from api.views.profile import get_profile


LINE = [{"type": "LineString", "coordinates": [[127.0, 37.0], [127.01, 37.01], [127.02, 37.0]]}]


class FeedTestBase(APITestCase):
    def setUp(self):
        User = get_user_model()
        self.me = User.objects.create_user(username="me", email="me@test.com", password="password123")
        self.friend = User.objects.create_user(username="friend", email="friend@test.com", password="password123")
        self.stranger = User.objects.create_user(username="stranger", email="stranger@test.com", password="password123")
        Follow.objects.create(follower=self.me, followee=self.friend)

    def log_in(self, user):
        self.client.credentials(HTTP_AUTHORIZATION=f"Token {Token.objects.get_or_create(user=user)[0].key}")

    def make_run(self, user, distance_m=5000, duration_s=1500, ago=timedelta(hours=1), route=None):
        route = route or Route.objects.create(created_by=user, distance=distance_m, briefing="b", route=LINE, start_name="한강공원")
        run = RouteRun.objects.create(user=user, route=route, distance_m=distance_m, duration_s=duration_s)
        RouteRun.objects.filter(id=run.id).update(finished_at=timezone.now() - ago)
        run.refresh_from_db()
        return run

    def feed(self, **params):
        return self.client.get("/api/v1/feed/", params)


@mock.patch("api.services.notifications.send_push_async")
class FriendsFeedTests(FeedTestBase):
    def test_requires_login(self, _):
        self.assertEqual(self.feed().status_code, 401)

    def test_shows_followed_runners_newest_first(self, _):
        older = self.make_run(self.friend, ago=timedelta(days=2))
        newer = self.make_run(self.friend, distance_m=4000, duration_s=1200, ago=timedelta(hours=2))
        self.make_run(self.stranger)
        self.make_run(self.me)
        profile = get_profile(self.friend)
        profile.display_name = "Runner"
        profile.save()
        self.log_in(self.me)

        data = self.feed().data["data"]

        self.assertEqual([item["id"] for item in data["items"]], [newer.id, older.id])
        item = data["items"][0]
        self.assertEqual(item["user"]["username"], "friend")
        self.assertEqual(item["user"]["display_name"], "Runner")
        self.assertEqual((item["distance_m"], item["duration_s"], item["average_pace_s_per_km"]), (4000, 1200, 300))
        self.assertEqual(item["start_name"], "한강공원")
        self.assertEqual(item["path"], [[127.0, 37.0], [127.01, 37.01], [127.02, 37.0]])
        self.assertEqual((item["kudos_count"], item["has_kudos"]), (0, False))
        self.assertIsNone(data["next_before"])

    def test_includes_shared_route_title(self, _):
        run = self.make_run(self.friend)
        SharedRoute.objects.create(route=run.route, shared_by=self.friend, title="Morning loop")
        self.log_in(self.me)

        self.assertEqual(self.feed().data["data"]["items"][0]["shared_title"], "Morning loop")

    def test_paginates_with_a_cursor(self, _):
        runs = [self.make_run(self.friend, ago=timedelta(hours=hours)) for hours in range(1, 6)]
        self.log_in(self.me)

        first = self.feed(limit=2).data["data"]
        second = self.feed(limit=2, before=first["next_before"]).data["data"]
        last = self.feed(limit=2, before=second["next_before"]).data["data"]

        self.assertEqual([item["id"] for item in first["items"]], [runs[0].id, runs[1].id])
        self.assertEqual([item["id"] for item in second["items"]], [runs[2].id, runs[3].id])
        self.assertEqual([item["id"] for item in last["items"]], [runs[4].id])
        self.assertIsNone(last["next_before"])
        self.assertEqual(self.feed(before="nope").status_code, 400)

    def test_long_paths_are_downsampled(self, _):
        coordinates = [[127.0 + index * 0.0001, 37.0] for index in range(500)]
        route = Route.objects.create(created_by=self.friend, distance=5000, briefing="b", route=[{"type": "LineString", "coordinates": coordinates}])
        self.make_run(self.friend, route=route)
        self.log_in(self.me)

        path = self.feed().data["data"]["items"][0]["path"]

        self.assertEqual(len(path), 120)
        self.assertEqual(path[0], coordinates[0])
        self.assertEqual(path[-1], coordinates[-1])

    def test_hides_runners_who_turned_sharing_off(self, _):
        self.make_run(self.friend)
        profile = get_profile(self.friend)
        profile.share_runs = False
        profile.save()
        self.log_in(self.me)

        self.assertEqual(self.feed().data["data"]["items"], [])

    def test_hides_blocked_runners_both_ways(self, _):
        other = get_user_model().objects.create_user(username="other", email="o@test.com", password="password123")
        Follow.objects.create(follower=self.me, followee=other)
        self.make_run(self.friend)
        self.make_run(other)
        Block.objects.create(blocker=self.me, blocked=self.friend)
        Block.objects.create(blocker=other, blocked=self.me)
        self.log_in(self.me)

        self.assertEqual(self.feed().data["data"]["items"], [])


@mock.patch("api.services.notifications.send_push_async")
class KudosTests(FeedTestBase):
    def kudos_url(self, run):
        return f"/api/v1/runs/{run.id}/kudos/"

    def test_toggle_kudos_and_notify_owner(self, _):
        run = self.make_run(self.friend, distance_m=5200)
        self.log_in(self.me)

        given = self.client.post(self.kudos_url(run))
        again = self.client.post(self.kudos_url(run))

        self.assertEqual(given.status_code, 200)
        self.assertEqual(again.data["data"], {"id": run.id, "kudos_count": 1, "has_kudos": True})
        notification = Notification.objects.get(recipient=self.friend)
        self.assertEqual(notification.kind, "run_kudos")
        self.assertEqual(notification.actor, self.me)
        self.assertEqual(render(notification, "ko")[1], "me님이 회원님의 5.2km 달리기를 응원했어요 👏")
        self.assertEqual(render(notification, "en")[1], "me gave kudos to your 5.2km run 👏")
        item = self.feed().data["data"]["items"][0]
        self.assertEqual((item["kudos_count"], item["has_kudos"]), (1, True))

        removed = self.client.delete(self.kudos_url(run))
        self.assertEqual(removed.data["data"], {"id": run.id, "kudos_count": 0, "has_kudos": False})

    def test_cannot_give_kudos_to_own_run(self, _):
        run = self.make_run(self.me)
        self.log_in(self.me)

        self.assertEqual(self.client.post(self.kudos_url(run)).status_code, 400)
        self.assertFalse(RunKudos.objects.exists())

    def test_refused_when_sharing_is_off_blocked_or_not_following(self, _):
        run = self.make_run(self.friend)
        stranger_run = self.make_run(self.stranger)
        self.log_in(self.me)
        self.assertEqual(self.client.post(self.kudos_url(stranger_run)).status_code, 403)

        profile = get_profile(self.friend)
        profile.share_runs = False
        profile.save()
        self.assertEqual(self.client.post(self.kudos_url(run)).status_code, 403)

        profile.share_runs = True
        profile.save()
        Block.objects.create(blocker=self.friend, blocked=self.me)
        self.assertEqual(self.client.post(self.kudos_url(run)).status_code, 403)
        self.assertFalse(RunKudos.objects.exists())
        self.assertFalse(Notification.objects.exists())

    def test_missing_run(self, _):
        self.log_in(self.me)
        self.assertEqual(self.client.post("/api/v1/runs/999/kudos/").status_code, 404)

    def test_kudos_list_shows_who_cheered(self, _):
        run = self.make_run(self.friend)
        Follow.objects.create(follower=self.stranger, followee=self.friend)
        RunKudos.objects.create(run=run, user=self.me)
        RunKudos.objects.create(run=run, user=self.stranger)

        self.log_in(self.friend)
        owner_view = self.client.get(self.kudos_url(run)).data["data"]
        self.assertEqual({user["username"] for user in owner_view}, {"me", "stranger"})

        self.log_in(self.me)
        Block.objects.create(blocker=self.me, blocked=self.stranger)
        follower_view = self.client.get(self.kudos_url(run)).data["data"]
        self.assertEqual([user["username"] for user in follower_view], ["me"])
        self.assertTrue(follower_view[0]["is_me"])

    def test_kudos_list_is_hidden_from_people_who_cannot_see_the_run(self, _):
        run = self.make_run(self.friend)
        self.log_in(self.stranger)
        self.assertEqual(self.client.get(self.kudos_url(run)).status_code, 404)

    def test_blocking_removes_kudos_between_users(self, _):
        run = self.make_run(self.friend)
        mine = self.make_run(self.me)
        RunKudos.objects.create(run=run, user=self.me)
        RunKudos.objects.create(run=mine, user=self.friend)
        self.log_in(self.friend)

        self.client.post("/api/v1/users/me/block/")

        self.assertFalse(RunKudos.objects.exists())

    def test_my_runs_include_kudos_count(self, _):
        run = self.make_run(self.friend)
        RunKudos.objects.create(run=run, user=self.me)
        self.log_in(self.friend)

        runs = self.client.get("/api/v1/runs/").data["data"]

        self.assertEqual(runs[0]["kudos_count"], 1)

    def test_kudos_notifications_can_be_turned_off(self, send):
        run = self.make_run(self.friend)
        self.log_in(self.friend)
        self.client.put("/api/v1/users/my_profile/notification_settings/", {"run_kudos": False}, format="json")
        self.log_in(self.me)

        self.client.post(self.kudos_url(run))

        self.assertEqual(run.kudos.count(), 1)
        self.assertFalse(Notification.objects.filter(kind="run_kudos").exists())
        send.assert_not_called()


@mock.patch("api.services.notifications.send_push_async")
class PrivacySettingsTests(FeedTestBase):
    def test_share_runs_defaults_on_and_can_be_toggled(self, _):
        self.assertEqual(self.client.get("/api/v1/users/my_profile/privacy/").status_code, 401)
        self.log_in(self.me)

        self.assertEqual(self.client.get("/api/v1/users/my_profile/privacy/").data["data"], {"share_runs": True})
        updated = self.client.put("/api/v1/users/my_profile/privacy/", {"share_runs": False}, format="json")

        self.assertEqual(updated.data["data"], {"share_runs": False})
        self.assertFalse(get_profile(self.me).share_runs)
        self.assertEqual(
            self.client.put("/api/v1/users/my_profile/privacy/", {"share_runs": "no"}, format="json").status_code,
            400,
        )
