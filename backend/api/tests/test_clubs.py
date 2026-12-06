from datetime import timedelta

from django.contrib.auth import get_user_model
from django.utils import timezone
from rest_framework.authtoken.models import Token
from rest_framework.test import APITestCase

from api.models import Block, ClubMember, GroupMember, MeetupReview, Notification, Route, RunningClub, RunningGroup, UserSavedRoute
from api.services.notifications import KINDS, render


CLUBS_URL = "/api/v1/clubs/"
GROUPS_URL = "/api/v1/groups/"
LINE = [{"type": "LineString", "coordinates": [[126.952, 37.460], [126.962, 37.470]]}]


class ClubTestBase(APITestCase):
    def setUp(self):
        User = get_user_model()
        self.owner = User.objects.create_user(username="owner", email="owner@test.com", password="password123")
        self.runner = User.objects.create_user(username="runner", email="runner@test.com", password="password123")
        self.other = User.objects.create_user(username="other", email="other@test.com", password="password123")
        self.route = Route.objects.create(created_by=self.owner, distance=5000, briefing="b", route=LINE, start_name="여의도")
        self.now = timezone.now()

    def log_in(self, user):
        self.client.credentials(HTTP_AUTHORIZATION=f"Token {Token.objects.get_or_create(user=user)[0].key}")

    def log_out(self):
        self.client.credentials()

    def make_club(self, owner=None, name="Yeouido Runners", members=()):
        owner = owner or self.owner
        club = RunningClub.objects.create(owner=owner, name=name, area="여의도")
        ClubMember.objects.create(club=club, user=owner)
        for member in members:
            ClubMember.objects.create(club=club, user=member)
        return club

    def make_meetup(self, club=None, host=None, meet=timedelta(days=2), members=(), title="Club run", is_private=False):
        host = host or self.owner
        meet_at = self.now + meet
        group = RunningGroup.objects.create(
            host=host,
            club=club,
            route=self.route,
            title=title,
            capacity=10,
            meet_at=meet_at,
            join_deadline=meet_at - timedelta(hours=1),
            start_longitude=126.952,
            start_latitude=37.460,
            is_private=is_private,
        )
        GroupMember.objects.create(group=group, user=host)
        for member in members:
            GroupMember.objects.create(group=group, user=member)
        return group

    def club_url(self, club):
        return f"{CLUBS_URL}{club.id}/"

    def meetup_body(self, **extra):
        return {
            "route_id": self.route.id,
            "title": "Saturday long run",
            "capacity": 5,
            "meet_at": (self.now + timedelta(days=3)).isoformat(),
            "join_deadline": (self.now + timedelta(days=2)).isoformat(),
            **extra,
        }


class ClubCrudTests(ClubTestBase):
    def test_create_requires_login(self):
        self.assertEqual(self.client.post(CLUBS_URL, {"name": "Crew"}, format="json").status_code, 401)

    def test_owner_joins_new_club(self):
        self.log_in(self.owner)

        response = self.client.post(CLUBS_URL, {"name": " Crew ", "description": "Weekly runs", "area": "여의도"}, format="json")

        self.assertEqual(response.status_code, 201)
        data = response.data["data"]
        self.assertEqual((data["name"], data["area"], data["owner"]), ("Crew", "여의도", "owner"))
        self.assertEqual((data["member_count"], data["is_member"], data["is_owner"]), (1, True, True))
        self.assertEqual(data["members"], ["owner"])
        self.assertEqual((data["upcoming_meetups"], data["past_meetups"]), ([], []))

    def test_rejects_invalid_names(self):
        self.log_in(self.owner)
        for name in ["", "   ", "x" * 41, None, 3]:
            response = self.client.post(CLUBS_URL, {"name": name}, format="json")
            self.assertEqual(response.status_code, 400, name)
        response = self.client.post(CLUBS_URL, {"name": "Crew", "area": "x" * 31}, format="json")
        self.assertEqual(response.status_code, 400)
        self.assertEqual(RunningClub.objects.count(), 0)

    def test_list_shows_clubs_by_size_and_filters(self):
        small = self.make_club(name="Small")
        big = self.make_club(owner=self.runner, name="Big Han River", members=[self.other])
        self.log_in(self.other)

        everything = self.client.get(CLUBS_URL).data["data"]
        mine = self.client.get(CLUBS_URL, {"filter": "mine"}).data["data"]
        searched = self.client.get(CLUBS_URL, {"q": "han"}).data["data"]

        self.assertEqual([club["id"] for club in everything], [big.id, small.id])
        self.assertEqual([club["id"] for club in mine], [big.id])
        self.assertEqual([club["id"] for club in searched], [big.id])
        self.assertEqual(self.client.get(CLUBS_URL, {"filter": "bad"}).status_code, 400)

    def test_guests_can_browse_but_not_filter_mine(self):
        self.make_club()

        self.assertEqual(len(self.client.get(CLUBS_URL).data["data"]), 1)
        self.assertEqual(self.client.get(CLUBS_URL, {"filter": "mine"}).status_code, 401)

    def test_only_owner_can_delete(self):
        club = self.make_club(members=[self.runner])
        meetup = self.make_meetup(club=club)

        self.log_in(self.runner)
        self.assertEqual(self.client.delete(self.club_url(club)).status_code, 403)
        self.log_in(self.owner)
        self.assertEqual(self.client.delete(self.club_url(club)).status_code, 200)

        self.assertFalse(RunningClub.objects.exists())
        meetup.refresh_from_db()
        self.assertIsNone(meetup.club_id)

    def test_missing_club_returns_404(self):
        self.assertEqual(self.client.get(f"{CLUBS_URL}999/").status_code, 404)


class ClubMembershipTests(ClubTestBase):
    def test_join_and_leave(self):
        club = self.make_club()
        url = f"{self.club_url(club)}membership/"
        self.log_in(self.runner)

        joined = self.client.post(url)
        again = self.client.post(url)
        left = self.client.delete(url)

        self.assertEqual(joined.status_code, 201)
        self.assertEqual((joined.data["data"]["is_member"], joined.data["data"]["member_count"]), (True, 2))
        self.assertEqual(again.status_code, 400)
        self.assertEqual(left.status_code, 200)
        self.assertEqual((left.data["data"]["is_member"], left.data["data"]["member_count"]), (False, 1))
        self.assertEqual(self.client.delete(url).status_code, 400)

    def test_owner_cannot_leave(self):
        club = self.make_club()
        self.log_in(self.owner)

        response = self.client.delete(f"{self.club_url(club)}membership/")

        self.assertEqual(response.status_code, 400)
        self.assertTrue(club.members.filter(user=self.owner).exists())

    def test_requires_login(self):
        club = self.make_club()
        self.assertEqual(self.client.post(f"{self.club_url(club)}membership/").status_code, 401)


class ClubBlockTests(ClubTestBase):
    def test_hides_clubs_of_blocked_owners(self):
        self.make_club()
        mine = self.make_club(owner=self.runner, name="Mine")
        Block.objects.create(blocker=self.runner, blocked=self.owner)
        self.log_in(self.runner)

        ids = [club["id"] for club in self.client.get(CLUBS_URL).data["data"]]

        self.assertEqual(ids, [mine.id])

    def test_refuses_join_when_blocked_either_way(self):
        club = self.make_club()
        Block.objects.create(blocker=self.owner, blocked=self.runner)
        Block.objects.create(blocker=self.other, blocked=self.owner)

        for user in (self.runner, self.other):
            self.log_in(user)
            self.assertEqual(self.client.post(f"{self.club_url(club)}membership/").status_code, 403)
        self.assertEqual(club.members.count(), 1)

    def test_hides_reviews_by_blocked_users(self):
        club = self.make_club(members=[self.runner, self.other])
        meetup = self.make_meetup(club=club, meet=-timedelta(days=1), members=[self.runner, self.other])
        MeetupReview.objects.create(group=meetup, user=self.runner, rating=5, comment="Great")
        MeetupReview.objects.create(group=meetup, user=self.other, rating=2, comment="Meh")
        Block.objects.create(blocker=self.owner, blocked=self.other)
        self.log_in(self.owner)

        club_reviews = self.client.get(f"{self.club_url(club)}reviews/").data["data"]
        meetup_reviews = self.client.get(f"{GROUPS_URL}{meetup.id}/reviews/").data["data"]

        self.assertEqual([review["author"] for review in club_reviews], ["runner"])
        self.assertEqual([review["author"] for review in meetup_reviews], ["runner"])


class ClubMeetupTests(ClubTestBase):
    def test_member_creates_club_meetup_and_members_are_notified(self):
        club = self.make_club(members=[self.runner, self.other])
        Block.objects.create(blocker=self.other, blocked=self.owner)
        self.log_in(self.owner)

        response = self.client.post(GROUPS_URL, self.meetup_body(club_id=club.id), format="json")

        self.assertEqual(response.status_code, 201)
        self.assertEqual((response.data["data"]["club_id"], response.data["data"]["club_name"]), (club.id, "Yeouido Runners"))
        notifications = Notification.objects.filter(kind="club_meetup")
        self.assertEqual([n.recipient.username for n in notifications], ["runner"])
        notification = notifications.get()
        self.assertEqual(notification.group_id, response.data["data"]["id"])
        self.assertEqual(render(notification, "ko"), ("Yeouido Runners", "owner님이 새 클럽 모임을 열었어요: Saturday long run"))
        self.assertEqual(render(notification, "en"), ("Yeouido Runners", "owner scheduled a new club meetup: Saturday long run"))

    def test_non_members_cannot_create_club_meetups(self):
        club = self.make_club()
        UserSavedRoute.objects.create(user=self.runner, route=self.route)
        self.log_in(self.runner)

        response = self.client.post(GROUPS_URL, self.meetup_body(club_id=club.id), format="json")

        self.assertEqual(response.status_code, 403)
        self.assertFalse(RunningGroup.objects.exists())

    def test_unknown_club_is_rejected(self):
        self.log_in(self.owner)
        for club_id in (999, "1", True):
            self.assertEqual(self.client.post(GROUPS_URL, self.meetup_body(club_id=club_id), format="json").status_code, 404)

    def test_club_meetups_show_in_group_list_with_club_label(self):
        club = self.make_club()
        meetup = self.make_meetup(club=club)
        plain = self.make_meetup(meet=timedelta(days=3), title="Plain")

        groups = {group["id"]: group for group in self.client.get(GROUPS_URL).data["data"]}

        self.assertEqual(groups[meetup.id]["club_name"], "Yeouido Runners")
        self.assertIsNone(groups[plain.id]["club_name"])

    def test_club_detail_splits_upcoming_and_past_meetups(self):
        club = self.make_club()
        later = self.make_meetup(club=club, meet=timedelta(days=5), title="Later")
        soon = self.make_meetup(club=club, meet=timedelta(days=1), title="Soon")
        old = self.make_meetup(club=club, meet=-timedelta(days=3), title="Old")
        recent = self.make_meetup(club=club, meet=-timedelta(days=1), title="Recent")
        self.make_meetup(title="Elsewhere")

        data = self.client.get(self.club_url(club)).data["data"]

        self.assertEqual([group["id"] for group in data["upcoming_meetups"]], [soon.id, later.id])
        self.assertEqual([group["id"] for group in data["past_meetups"]], [recent.id, old.id])
        self.assertEqual(data["upcoming_meetup_count"], 2)

    def test_notification_kind_can_be_turned_off(self):
        self.assertIn("club_meetup", KINDS)
        self.log_in(self.runner)

        response = self.client.put("/api/v1/users/my_profile/notification_settings/", {"club_meetup": False}, format="json")

        self.assertEqual(response.status_code, 200)
        self.assertFalse(response.data["data"]["club_meetup"])

    def test_members_who_turned_meetups_off_get_nothing(self):
        club = self.make_club(members=[self.runner, self.other])
        self.log_in(self.runner)
        self.client.put("/api/v1/users/my_profile/notification_settings/", {"club_meetup": False}, format="json")
        self.log_in(self.owner)

        response = self.client.post(GROUPS_URL, self.meetup_body(club_id=club.id), format="json")

        self.assertEqual(response.status_code, 201)
        self.assertEqual([n.recipient.username for n in Notification.objects.filter(kind="club_meetup")], ["other"])


class MeetupReviewTests(ClubTestBase):
    def reviews_url(self, group):
        return f"{GROUPS_URL}{group.id}/reviews/"

    def test_member_reviews_after_meetup(self):
        meetup = self.make_meetup(meet=-timedelta(hours=2), members=[self.runner])
        self.log_in(self.runner)

        before = self.client.get(f"{GROUPS_URL}{meetup.id}/").data["data"]["can_review"]
        created = self.client.post(self.reviews_url(meetup), {"rating": 4, "comment": " Fun "}, format="json")
        after = self.client.get(f"{GROUPS_URL}{meetup.id}/").data["data"]["can_review"]
        duplicate = self.client.post(self.reviews_url(meetup), {"rating": 5}, format="json")

        self.assertTrue(before)
        self.assertEqual(created.status_code, 201)
        self.assertEqual((created.data["data"]["rating"], created.data["data"]["comment"], created.data["data"]["is_mine"]), (4, "Fun", True))
        self.assertFalse(after)
        self.assertEqual(duplicate.status_code, 409)

    def test_cannot_review_before_meetup_or_without_joining(self):
        upcoming = self.make_meetup(members=[self.runner])
        past = self.make_meetup(meet=-timedelta(hours=1))

        self.log_in(self.runner)
        self.assertEqual(self.client.post(self.reviews_url(upcoming), {"rating": 5}, format="json").status_code, 400)
        self.assertFalse(self.client.get(f"{GROUPS_URL}{upcoming.id}/").data["data"]["can_review"])
        self.assertEqual(self.client.post(self.reviews_url(past), {"rating": 5}, format="json").status_code, 403)
        self.log_out()
        self.assertEqual(self.client.post(self.reviews_url(past), {"rating": 5}, format="json").status_code, 401)
        self.assertFalse(MeetupReview.objects.exists())

    def test_validates_rating_and_length(self):
        meetup = self.make_meetup(meet=-timedelta(hours=1))
        self.log_in(self.owner)
        for body in ({"rating": 0}, {"rating": 6}, {"rating": "5"}, {"rating": True}, {"rating": 3, "comment": "x" * 301}):
            self.assertEqual(self.client.post(self.reviews_url(meetup), body, format="json").status_code, 400, body)

    def test_author_edits_and_deletes(self):
        meetup = self.make_meetup(meet=-timedelta(hours=1), members=[self.runner])
        review = MeetupReview.objects.create(group=meetup, user=self.runner, rating=3, comment="ok")
        url = f"/api/v1/group_reviews/{review.id}/"

        self.log_in(self.owner)
        self.assertEqual(self.client.patch(url, {"rating": 1}, format="json").status_code, 404)
        self.assertEqual(self.client.delete(url).status_code, 404)

        self.log_in(self.runner)
        edited = self.client.patch(url, {"rating": 5, "comment": "Loved it"}, format="json")
        self.assertEqual(edited.status_code, 200)
        self.assertEqual((edited.data["data"]["rating"], edited.data["data"]["comment"]), (5, "Loved it"))
        self.assertEqual(self.client.delete(url).status_code, 200)
        self.assertFalse(MeetupReview.objects.exists())

    def test_private_meetup_reviews_are_hidden_from_outsiders(self):
        club = self.make_club()
        meetup = self.make_meetup(club=club, meet=-timedelta(hours=1), members=[self.runner], is_private=True)
        MeetupReview.objects.create(group=meetup, user=self.runner, rating=5)

        self.log_in(self.other)
        self.assertEqual(self.client.get(self.reviews_url(meetup)).data["data"], [])
        self.assertEqual(self.client.get(f"{self.club_url(club)}reviews/").data["data"], [])
        self.log_in(self.runner)
        self.assertEqual(len(self.client.get(self.reviews_url(meetup)).data["data"]), 1)
        self.assertEqual(len(self.client.get(f"{self.club_url(club)}reviews/").data["data"]), 1)

    def test_club_reviews_are_newest_first_with_meetup_info(self):
        club = self.make_club(members=[self.runner])
        first = self.make_meetup(club=club, meet=-timedelta(days=3), members=[self.runner], title="First")
        second = self.make_meetup(club=club, meet=-timedelta(days=1), members=[self.runner], title="Second")
        outside = self.make_meetup(meet=-timedelta(days=1), members=[self.runner], title="Outside")
        MeetupReview.objects.create(group=second, user=self.runner, rating=4)
        MeetupReview.objects.create(group=first, user=self.runner, rating=5)
        MeetupReview.objects.create(group=outside, user=self.runner, rating=1)

        data = self.client.get(f"{self.club_url(club)}reviews/").data["data"]

        self.assertEqual([review["meetup_title"] for review in data], ["First", "Second"])
        self.assertEqual(data[0]["meetup_id"], first.id)
        self.assertEqual(data[0]["meetup_meet_at"], first.meet_at)
