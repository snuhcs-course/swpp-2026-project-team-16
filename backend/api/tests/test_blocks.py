from api.models import (
    ActivityLog,
    AnonymousBlock,
    Block,
    Comment,
    Follow,
    GroupInvite,
    GroupMember,
    GroupMessage,
    Notification,
    Post,
    RouteReview,
)
from api.services.notifications import notify
from api.tests.test_social import SocialTestBase
from api.views.activity import summarize


class BlockEndpointTests(SocialTestBase):
    def test_block_and_unblock(self):
        self.log_in(self.me)

        blocked = self.client.post("/api/v1/users/star/block/")
        again = self.client.post("/api/v1/users/star/block/")

        self.assertEqual(blocked.status_code, 200)
        self.assertTrue(again.data["data"]["is_blocked"])
        self.assertEqual(Block.objects.count(), 1)

        unblocked = self.client.delete("/api/v1/users/star/block/")
        self.assertFalse(unblocked.data["data"]["is_blocked"])
        self.assertEqual(Block.objects.count(), 0)

    def test_cannot_block_yourself_missing_users_or_anonymously(self):
        self.assertEqual(self.client.post("/api/v1/users/star/block/").status_code, 401)
        self.log_in(self.me)
        self.assertEqual(self.client.post("/api/v1/users/me/block/").status_code, 400)
        self.assertEqual(self.client.post("/api/v1/users/ghost/block/").status_code, 404)

    def test_blocking_removes_follows_both_ways_and_invites_between_them(self):
        Follow.objects.create(follower=self.me, followee=self.star)
        Follow.objects.create(follower=self.star, followee=self.me)
        Follow.objects.create(follower=self.other, followee=self.star)
        mine = self.group(self.me, "Mine")
        theirs = self.group(self.star, "Theirs")
        GroupInvite.objects.create(group=mine, inviter=self.me, invitee=self.star)
        GroupInvite.objects.create(group=theirs, inviter=self.star, invitee=self.me)
        GroupInvite.objects.create(group=theirs, inviter=self.star, invitee=self.other)
        self.log_in(self.me)

        data = self.client.post("/api/v1/users/star/block/").data["data"]

        self.assertEqual(data["follower_count"], 1)
        self.assertFalse(data["is_following"])
        self.assertEqual(Follow.objects.count(), 1)
        self.assertEqual(list(GroupInvite.objects.values_list("invitee__username", flat=True)), ["other"])

    def test_my_blocks_lists_blocked_users(self):
        Block.objects.create(blocker=self.me, blocked=self.star)
        Block.objects.create(blocker=self.me, blocked=self.other)
        Block.objects.create(blocker=self.star, blocked=self.other)
        self.assertEqual(self.client.get("/api/v1/users/my_profile/blocks/").status_code, 401)
        self.log_in(self.me)

        data = self.client.get("/api/v1/users/my_profile/blocks/").data["data"]

        self.assertEqual([user["username"] for user in data], ["other", "star"])
        self.assertIn("blocked_at", data[0])

    def test_block_and_unblock_are_logged(self):
        self.log_in(self.me)
        self.client.post("/api/v1/users/star/block/")
        self.client.post("/api/v1/users/star/block/")
        self.client.delete("/api/v1/users/star/block/")
        self.client.delete("/api/v1/users/star/block/")

        logs = list(ActivityLog.objects.filter(user=self.me).order_by("id"))

        self.assertEqual([log.action for log in logs], ["blocked", "unblocked"])
        self.assertEqual(summarize(logs[0]), "star")


class BlockProfileTests(SocialTestBase):
    def test_profile_shows_blocked_state_without_content(self):
        self.share(self.star, "Star route")
        self.group(self.star, "Star crew")
        Post.objects.create(author=self.star, title="Named", body="b", anonymous=False)
        Block.objects.create(blocker=self.me, blocked=self.star)
        self.log_in(self.me)

        data = self.client.get("/api/v1/users/star/profile/").data["data"]

        self.assertTrue(data["is_blocked"])
        self.assertEqual((data["shared_routes"], data["groups"], data["posts"]), ([], [], []))

    def test_profile_is_not_blocked_by_default(self):
        self.log_in(self.me)
        self.assertFalse(self.client.get("/api/v1/users/star/profile/").data["data"]["is_blocked"])
        self.assertFalse(self.client.get("/api/v1/users/star/profile/").data["data"]["is_me"])


class BlockInteractionTests(SocialTestBase):
    def setUp(self):
        super().setUp()
        Block.objects.create(blocker=self.me, blocked=self.star)

    def test_neither_side_can_follow(self):
        self.log_in(self.star)
        self.assertEqual(self.client.post("/api/v1/users/me/follow/").status_code, 403)
        self.log_in(self.me)
        self.assertEqual(self.client.post("/api/v1/users/star/follow/").status_code, 403)
        self.assertEqual(Follow.objects.count(), 0)

    def test_blocked_user_cannot_invite_the_blocker(self):
        group = self.group(self.star, "Crew")
        Follow.objects.create(follower=self.star, followee=self.me)
        Follow.objects.create(follower=self.me, followee=self.star)
        self.log_in(self.star)

        response = self.client.post(f"/api/v1/groups/{group.id}/invites/", {"username": "me"}, format="json")

        self.assertEqual(response.status_code, 403)
        self.assertFalse(GroupInvite.objects.exists())

    def test_notify_skips_recipients_who_blocked_the_actor(self):
        self.assertIsNone(notify(self.me, "follow", actor=self.star, sender=lambda n: None))
        self.assertIsNotNone(notify(self.star, "follow", actor=self.me, sender=lambda n: None))
        self.assertIsNotNone(notify(self.me, "follow", actor=self.other, sender=lambda n: None))
        self.assertEqual(Notification.objects.filter(recipient=self.me).count(), 1)

    def test_named_comments_from_blocked_users_do_not_notify_but_anonymous_ones_do(self):
        post = Post.objects.create(author=self.me, title="Mine", body="b")
        self.log_in(self.star)

        named = self.client.post(f"/api/v1/board/posts/{post.id}/comments/", {"body": "hi", "anonymous": False}, format="json")
        self.assertEqual(named.status_code, 201)
        self.assertFalse(Notification.objects.filter(recipient=self.me).exists())

        self.client.post(f"/api/v1/board/posts/{post.id}/comments/", {"body": "hi"}, format="json")
        self.assertEqual(Notification.objects.filter(recipient=self.me).count(), 1)


class BlockedContentTests(SocialTestBase):
    def setUp(self):
        super().setUp()
        Block.objects.create(blocker=self.me, blocked=self.star)

    def test_board_hides_only_named_posts_and_comments_from_blocked_users(self):
        hidden = Post.objects.create(author=self.star, title="Hidden", body="b", anonymous=False)
        Post.objects.create(author=self.star, title="Anonymous", body="b", anonymous=True)
        post = Post.objects.create(author=self.other, title="Visible", body="b")
        Comment.objects.create(post=post, author=self.star, body="blocked comment", anonymous=False)
        Comment.objects.create(post=post, author=self.star, body="anonymous comment", anonymous=True)
        Comment.objects.create(post=post, author=self.other, body="ok comment")
        self.log_in(self.me)

        posts = self.client.get("/api/v1/board/posts/").data["data"]
        detail = self.client.get(f"/api/v1/board/posts/{post.id}/").data["data"]
        comments = self.client.get(f"/api/v1/board/posts/{post.id}/comments/").data["data"]

        self.assertEqual([(p["title"], p["comment_count"]) for p in posts], [("Visible", 2), ("Anonymous", 0)])
        self.assertEqual(detail["comment_count"], 2)
        self.assertEqual([c["body"] for c in detail["comments"]], ["anonymous comment", "ok comment"])
        self.assertEqual([c["body"] for c in comments], ["anonymous comment", "ok comment"])
        self.assertEqual(self.client.get(f"/api/v1/board/posts/{hidden.id}/").status_code, 404)

    def test_blocked_user_still_sees_the_blockers_posts(self):
        Post.objects.create(author=self.me, title="Mine", body="b")
        self.log_in(self.star)

        posts = self.client.get("/api/v1/board/posts/").data["data"]

        self.assertEqual([p["title"] for p in posts], ["Mine"])

    def test_group_chat_hides_messages_from_blocked_users(self):
        group = self.group(self.other, "Crew")
        GroupMember.objects.create(group=group, user=self.me)
        GroupMember.objects.create(group=group, user=self.star)
        GroupMessage.objects.create(group=group, user=self.star, text="from star")
        GroupMessage.objects.create(group=group, user=self.other, text="from other")
        self.log_in(self.me)

        messages = self.client.get(f"/api/v1/groups/{group.id}/messages/").data["data"]
        after = self.client.get(f"/api/v1/groups/{group.id}/messages/?after=0").data["data"]

        self.assertEqual([m["text"] for m in messages], ["from other"])
        self.assertEqual([m["text"] for m in after], ["from other"])
        self.assertEqual(GroupMember.objects.filter(group=group).count(), 3)

    def test_shared_routes_and_reviews_hide_blocked_users(self):
        self.share(self.star, "Star route")
        shared = self.share(self.other, "Other route")
        RouteReview.objects.create(shared_route=shared, user=self.star, rating=1, comment="bad")
        RouteReview.objects.create(shared_route=shared, user=self.other, rating=5, comment="good")
        self.log_in(self.me)

        routes = self.client.get("/api/v1/community/routes/").data["data"]
        reviews = self.client.get(f"/api/v1/community/routes/{shared.id}/reviews/").data["data"]

        self.assertEqual([r["title"] for r in routes], ["Other route"])
        self.assertEqual([r["comment"] for r in reviews], ["good"])


class AnonymousBlockTests(SocialTestBase):
    def setUp(self):
        super().setUp()
        self.anonymous_post = Post.objects.create(author=self.star, title="Anon rant", body="b", anonymous=True)
        self.named_post = Post.objects.create(author=self.star, title="Named post", body="b", anonymous=False)
        self.thread = Post.objects.create(author=self.other, title="Thread", body="b")
        self.anonymous_comment = Comment.objects.create(post=self.thread, author=self.star, body="anon reply", anonymous=True)
        Comment.objects.create(post=self.thread, author=self.star, body="named reply", anonymous=False)

    def block_post_author(self, post):
        return self.client.post(f"/api/v1/board/posts/{post.id}/block_author/")

    def test_blocking_an_anonymous_author_hides_only_their_anonymous_writing(self):
        self.log_in(self.me)

        response = self.block_post_author(self.anonymous_post)

        self.assertEqual(response.status_code, 200)
        self.assertEqual(response.data, {"status": "success"})
        posts = self.client.get("/api/v1/board/posts/").data["data"]
        comments = self.client.get(f"/api/v1/board/posts/{self.thread.id}/comments/").data["data"]
        self.assertEqual([(p["title"], p["comment_count"]) for p in posts], [("Thread", 1), ("Named post", 0)])
        self.assertEqual([c["body"] for c in comments], ["named reply"])
        self.assertEqual(self.client.get(f"/api/v1/board/posts/{self.anonymous_post.id}/").status_code, 404)
        self.assertFalse(Block.objects.exists())

    def test_anonymous_block_does_not_touch_named_activity(self):
        self.share(self.star, "Star route")
        self.log_in(self.me)
        self.block_post_author(self.anonymous_post)

        profile = self.client.get("/api/v1/users/star/profile/").data["data"]
        routes = self.client.get("/api/v1/community/routes/").data["data"]

        self.assertFalse(profile["is_blocked"])
        self.assertEqual([p["title"] for p in profile["posts"]], ["Named post"])
        self.assertEqual([r["title"] for r in routes], ["Star route"])
        self.assertEqual(self.client.post("/api/v1/users/star/follow/").status_code, 200)

    def test_an_anonymous_comment_author_can_be_blocked(self):
        self.log_in(self.me)

        response = self.client.post(f"/api/v1/board/comments/{self.anonymous_comment.id}/block_author/")

        self.assertEqual(response.status_code, 200)
        block = AnonymousBlock.objects.get()
        self.assertEqual((block.blocker, block.blocked, block.source_title), (self.me, self.star, "Thread"))

    def test_named_writing_and_your_own_cannot_be_blocked_here(self):
        self.assertEqual(self.block_post_author(self.anonymous_post).status_code, 401)
        self.log_in(self.me)
        self.assertEqual(self.block_post_author(self.named_post).status_code, 400)
        self.log_in(self.star)
        self.assertEqual(self.block_post_author(self.anonymous_post).status_code, 400)
        self.assertFalse(AnonymousBlock.objects.exists())

    def test_list_never_reveals_who_was_blocked_and_unblocking_restores_posts(self):
        self.log_in(self.me)
        self.block_post_author(self.anonymous_post)

        listed = self.client.get("/api/v1/users/my_profile/anonymous_blocks/").data["data"]

        self.assertEqual(len(listed), 1)
        self.assertEqual(set(listed[0]), {"id", "source_title", "blocked_at"})
        self.assertEqual(listed[0]["source_title"], "Anon rant")
        self.log_in(self.other)
        self.assertEqual(self.client.delete(f"/api/v1/users/my_profile/anonymous_blocks/{listed[0]['id']}/").status_code, 404)
        self.log_in(self.me)
        remaining = self.client.delete(f"/api/v1/users/my_profile/anonymous_blocks/{listed[0]['id']}/").data["data"]
        self.assertEqual(remaining, [])
        self.assertEqual(self.client.get(f"/api/v1/board/posts/{self.anonymous_post.id}/").status_code, 200)

    def test_anonymous_comments_from_anonymously_blocked_users_do_not_notify(self):
        AnonymousBlock.objects.create(blocker=self.me, blocked=self.star)
        post = Post.objects.create(author=self.me, title="Mine", body="b")
        self.log_in(self.star)

        self.client.post(f"/api/v1/board/posts/{post.id}/comments/", {"body": "hi"}, format="json")
        self.assertFalse(Notification.objects.filter(recipient=self.me).exists())

        self.client.post(f"/api/v1/board/posts/{post.id}/comments/", {"body": "hi", "anonymous": False}, format="json")
        self.assertEqual(Notification.objects.filter(recipient=self.me).count(), 1)


class BlockedGroupTests(SocialTestBase):
    def setUp(self):
        super().setUp()
        Block.objects.create(blocker=self.me, blocked=self.star)
        self.star_group = self.group(self.star, "Star crew")
        self.other_group = self.group(self.other, "Other crew")

    def titles(self, **params):
        return [g["title"] for g in self.client.get("/api/v1/groups/", params).data["data"]]

    def test_groups_hosted_by_blocked_users_are_hidden_from_browsing(self):
        self.log_in(self.me)

        self.assertEqual(self.titles(), ["Other crew"])
        self.assertEqual(self.titles(q="crew"), ["Other crew"])

    def test_the_blocked_user_still_sees_everything(self):
        self.log_in(self.star)

        self.assertEqual(sorted(self.titles()), ["Other crew", "Star crew"])

    def test_groups_you_already_joined_stay_in_my_groups(self):
        GroupMember.objects.create(group=self.star_group, user=self.me)
        self.log_in(self.me)

        self.assertIn("Star crew", self.titles(filter="mine"))

    def test_neither_side_can_join_the_others_group(self):
        mine = self.group(self.me, "My crew")
        self.log_in(self.me)
        blocked_join = self.client.post(f"/api/v1/groups/{self.star_group.id}/membership/")
        self.log_in(self.star)
        reverse_join = self.client.post(f"/api/v1/groups/{mine.id}/membership/")

        self.assertEqual((blocked_join.status_code, blocked_join.data["message"]), (403, "You can't join this group."))
        self.assertEqual(reverse_join.status_code, 403)
        self.assertFalse(GroupMember.objects.filter(group=self.star_group, user=self.me).exists())

    def test_unblocking_shows_the_group_again(self):
        self.log_in(self.me)
        self.client.delete("/api/v1/users/star/block/")

        self.assertEqual(sorted(self.titles()), ["Other crew", "Star crew"])
        self.assertEqual(self.client.post(f"/api/v1/groups/{self.other_group.id}/membership/").status_code, 201)
