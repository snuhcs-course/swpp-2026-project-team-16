from django.db import models
from django.db.models.signals import post_delete
from django.dispatch import receiver

from api.storage import photo_storage
from django.contrib.auth import get_user_model

User = get_user_model()

class TemporaryRoute(models.Model):
    user = models.ForeignKey(User, on_delete=models.CASCADE, null=True, blank=True, related_name='temporary_routes')
    distance = models.PositiveIntegerField(null=False, blank=False)
    briefing = models.CharField(max_length=255, null=False, blank=False)
    route = models.JSONField(null=False, blank=False) 
    start_name = models.CharField(max_length=100, blank=True, default="")
    end_name = models.CharField(max_length=100, blank=True, default="")
    start_name_en = models.CharField(max_length=100, blank=True, default="")
    end_name_en = models.CharField(max_length=100, blank=True, default="")
    saved_route = models.ForeignKey("Route", on_delete=models.SET_NULL, null=True, blank=True, related_name="+")

    def _validate_route(self):
        if not isinstance(self.route, list):
            raise TypeError(
                "route must be a list of GeoJSONLineString"
            )

        for index, line in enumerate(self.route):
            if not isinstance(line, dict) or line.get("type") != "LineString":
                raise TypeError(
                    f"route[{index}] must be a GeoJSONLineString dictionary"
                )

    def save(self, *args, **kwargs):
        self._validate_route()
        super().save(*args, **kwargs)

    
    def create_route(self, created_by: User) -> "Route":
        if self.saved_route is not None:
            return self.saved_route
        route =  Route.objects.create(
            created_by=created_by,
            distance=self.distance,
            briefing=self.briefing,
            route=self.route,
            start_name=self.start_name,
            end_name=self.end_name,
            start_name_en=self.start_name_en,
            end_name_en=self.end_name_en,
        )
        return route

    

class Route(models.Model):
    created_by = models.ForeignKey(User, on_delete=models.SET_NULL, null=True, blank=True)
    distance = models.PositiveIntegerField(null=False, blank=False)
    briefing = models.CharField(max_length=255, null=False, blank=False)
    route = models.JSONField(null=False, blank=False) 
    start_name = models.CharField(max_length=100, blank=True, default="")
    end_name = models.CharField(max_length=100, blank=True, default="")
    start_name_en = models.CharField(max_length=100, blank=True, default="")
    end_name_en = models.CharField(max_length=100, blank=True, default="")
    source = models.CharField(max_length=10, default="generated")

    def localized_names(self, language):
        if language == "en":
            return self.start_name_en or self.start_name, self.end_name_en or self.end_name
        return self.start_name, self.end_name

    def _validate_route(self):
        if not isinstance(self.route, list):
            raise TypeError(
                "route must be a list of GeoJSONLineString"
            )

        for index, line in enumerate(self.route):
            if not isinstance(line, dict) or line.get("type") != "LineString":
                raise TypeError(
                    f"route[{index}] must be a GeoJSONLineString dictionary"
                )



class UserSavedRoute(models.Model):
    user = models.ForeignKey(User, on_delete=models.CASCADE)
    route = models.ForeignKey(Route, on_delete=models.CASCADE)
    name = models.CharField(max_length=255, blank=True, default="")
    saved_at = models.DateTimeField(auto_now_add=True)

    class Meta:
        constraints = [
            models.UniqueConstraint(fields=['user', 'route'], name='unique_user_route')
        ]


class ElevationCache(models.Model):
    """Elevation returned by Open-Meteo for a six-decimal coordinate."""

    coordinate_key = models.CharField(max_length=32, primary_key=True)
    elevation_m = models.FloatField()
    cached_at = models.DateTimeField(auto_now_add=True)


class RouteRun(models.Model):
    user = models.ForeignKey(User, on_delete=models.CASCADE, related_name="runs")
    route = models.ForeignKey(Route, on_delete=models.CASCADE, related_name="runs")
    distance_m = models.PositiveIntegerField()
    duration_s = models.PositiveIntegerField()
    group = models.ForeignKey("RunningGroup", on_delete=models.SET_NULL, null=True, blank=True, related_name="runs")
    finished_at = models.DateTimeField(auto_now_add=True)
    plan = models.JSONField(null=True, blank=True)
    splits = models.JSONField(default=list, blank=True)
    off_route_count = models.PositiveIntegerField(default=0)
    off_route_seconds = models.PositiveIntegerField(default=0)
    report = models.JSONField(null=True, blank=True)
    rating = models.PositiveSmallIntegerField(null=True, blank=True)
    client_id = models.CharField(max_length=64, null=True, blank=True)

    class Meta:
        constraints = [
            models.UniqueConstraint(
                fields=["user", "client_id"],
                condition=models.Q(client_id__isnull=False),
                name="unique_run_client_id",
            )
        ]


class RunKudos(models.Model):
    run = models.ForeignKey(RouteRun, on_delete=models.CASCADE, related_name="kudos")
    user = models.ForeignKey(User, on_delete=models.CASCADE, related_name="run_kudos")
    created_at = models.DateTimeField(auto_now_add=True)

    class Meta:
        constraints = [models.UniqueConstraint(fields=["run", "user"], name="unique_run_kudos")]
        ordering = ["-created_at", "-id"]


class RouteLink(models.Model):
    token = models.CharField(max_length=16, unique=True)
    route = models.OneToOneField(Route, on_delete=models.CASCADE, related_name="link")
    created_at = models.DateTimeField(auto_now_add=True)


class SharedRoute(models.Model):
    route = models.OneToOneField(Route, on_delete=models.CASCADE, related_name="shared")
    shared_by = models.ForeignKey(User, on_delete=models.CASCADE, related_name="shared_routes")
    title = models.CharField(max_length=60)
    description = models.CharField(max_length=300, blank=True, default="")
    shared_at = models.DateTimeField(auto_now_add=True)

    class Meta:
        ordering = ["-shared_at", "-id"]


class TelemetryEvent(models.Model):
    """A privacy-limited app event. No user, device, location, or free-text fields."""

    EVENT_NAMES = [
        ("route_generation", "Route generation"),
        ("place_search", "Place search"),
        ("authentication", "Authentication"),
        ("pace_plan", "Pace plan"),
        ("run_session", "Run session"),
        ("run_report", "Run report"),
        ("live_run_coaching", "Live run coaching"),
        ("app_session", "App session"),
        ("app_anr", "App ANR"),
        ("app_crash", "App crash"),
    ]
    OUTCOMES = [
        ("started", "Started"),
        ("succeeded", "Succeeded"),
        ("failed", "Failed"),
        ("completed", "Completed"),
        ("anr", "ANR detected"),
        ("crashed", "Crashed"),
    ]
    FAILURE_CATEGORIES = [
        ("network", "Network"),
        ("server", "Server"),
        ("validation", "Validation"),
        ("no_results", "No results"),
        ("permission", "Permission"),
        ("unknown", "Unknown"),
    ]

    event_name = models.CharField(max_length=32, choices=EVENT_NAMES, db_index=True)
    outcome = models.CharField(max_length=16, choices=OUTCOMES, db_index=True)
    duration_ms = models.PositiveIntegerField(null=True, blank=True)
    failure_category = models.CharField(max_length=16, choices=FAILURE_CATEGORIES, blank=True, default="")
    app_version = models.CharField(max_length=32)
    received_at = models.DateTimeField(auto_now_add=True, db_index=True)

    class Meta:
        ordering = ["-received_at"]
        indexes = [models.Index(fields=["event_name", "received_at"], name="telemetry_name_date_idx")]

    def __str__(self):
        return f"{self.event_name}: {self.outcome} ({self.received_at:%Y-%m-%d})"


class ActivityLog(models.Model):
    ACTIONS = [
        ("signed_up", "Signed up"),
        ("logged_in", "Logged in"),
        ("route_generated", "Generated a route"),
        ("route_saved", "Saved a route"),
        ("run_recorded", "Finished a run"),
        ("run_rated", "Rated a run"),
        ("route_shared", "Shared a route"),
        ("route_reviewed", "Reviewed a route"),
        ("post_created", "Wrote a post"),
        ("comment_created", "Wrote a comment"),
        ("group_created", "Created a group"),
        ("group_joined", "Joined a group"),
        ("group_left", "Left a group"),
        ("group_message", "Sent a group message"),
        ("followed", "Followed a user"),
        ("unfollowed", "Unfollowed a user"),
        ("blocked", "Blocked a user"),
        ("unblocked", "Unblocked a user"),
        ("anonymous_blocked", "Blocked an anonymous author"),
        ("anonymous_unblocked", "Unblocked an anonymous author"),
    ]

    user = models.ForeignKey(User, on_delete=models.CASCADE, null=True, blank=True, related_name="activity_logs")
    action = models.CharField(max_length=32, choices=ACTIONS, db_index=True)
    details = models.JSONField(default=dict, blank=True)
    created_at = models.DateTimeField(auto_now_add=True, db_index=True)

    class Meta:
        ordering = ["-created_at", "-id"]
        indexes = [models.Index(fields=["user", "created_at"], name="activity_user_date_idx")]

    def __str__(self):
        return f"{self.user_id or 'guest'}: {self.action} ({self.created_at:%Y-%m-%d %H:%M})"


class RouteReview(models.Model):
    shared_route = models.ForeignKey(SharedRoute, on_delete=models.CASCADE, related_name="reviews")
    user = models.ForeignKey(User, on_delete=models.CASCADE, related_name="route_reviews")
    rating = models.PositiveSmallIntegerField()
    comment = models.CharField(max_length=500, blank=True, default="")
    created_at = models.DateTimeField(auto_now_add=True)
    updated_at = models.DateTimeField(auto_now=True)

    class Meta:
        ordering = ["-created_at", "-id"]
        constraints = [
            models.UniqueConstraint(fields=["shared_route", "user"], name="unique_review_per_user"),
            models.CheckConstraint(condition=models.Q(rating__gte=1, rating__lte=5), name="rating_between_1_and_5"),
        ]


class RunningClub(models.Model):
    owner = models.ForeignKey(User, on_delete=models.CASCADE, related_name="owned_clubs")
    name = models.CharField(max_length=40)
    description = models.CharField(max_length=300, blank=True, default="")
    area = models.CharField(max_length=30, blank=True, default="")
    created_at = models.DateTimeField(auto_now_add=True)

    class Meta:
        ordering = ["-created_at", "-id"]


class ClubMember(models.Model):
    club = models.ForeignKey(RunningClub, on_delete=models.CASCADE, related_name="members")
    user = models.ForeignKey(User, on_delete=models.CASCADE, related_name="club_memberships")
    joined_at = models.DateTimeField(auto_now_add=True)

    class Meta:
        ordering = ["joined_at", "id"]
        constraints = [
            models.UniqueConstraint(fields=["club", "user"], name="unique_club_member"),
        ]


class RunningGroup(models.Model):
    host = models.ForeignKey(User, on_delete=models.CASCADE, related_name="hosted_groups")
    club = models.ForeignKey(RunningClub, on_delete=models.SET_NULL, null=True, blank=True, related_name="meetups")
    route = models.ForeignKey(Route, on_delete=models.CASCADE, related_name="groups")
    title = models.CharField(max_length=60)
    description = models.CharField(max_length=300, blank=True, default="")
    capacity = models.PositiveSmallIntegerField()
    meet_at = models.DateTimeField()
    join_deadline = models.DateTimeField()
    start_name = models.CharField(max_length=100, blank=True, default="")
    start_latitude = models.FloatField()
    start_longitude = models.FloatField()
    is_private = models.BooleanField(default=False)
    password = models.CharField(max_length=128, blank=True, default="")
    reminder_sent_at = models.DateTimeField(null=True, blank=True)
    rain_alert_sent_at = models.DateTimeField(null=True, blank=True)
    created_at = models.DateTimeField(auto_now_add=True)

    class Meta:
        ordering = ["meet_at", "id"]
        constraints = [
            models.CheckConstraint(condition=models.Q(capacity__gte=2, capacity__lte=20), name="group_capacity_between_2_and_20"),
            models.CheckConstraint(condition=models.Q(join_deadline__lte=models.F("meet_at")), name="group_deadline_before_meet"),
        ]


class GroupMember(models.Model):
    group = models.ForeignKey(RunningGroup, on_delete=models.CASCADE, related_name="members")
    user = models.ForeignKey(User, on_delete=models.CASCADE, related_name="group_memberships")
    joined_at = models.DateTimeField(auto_now_add=True)

    class Meta:
        ordering = ["joined_at", "id"]
        constraints = [
            models.UniqueConstraint(fields=["group", "user"], name="unique_group_member"),
        ]


class MeetupReview(models.Model):
    group = models.ForeignKey(RunningGroup, on_delete=models.CASCADE, related_name="reviews")
    user = models.ForeignKey(User, on_delete=models.CASCADE, related_name="meetup_reviews")
    rating = models.PositiveSmallIntegerField()
    comment = models.CharField(max_length=300, blank=True, default="")
    created_at = models.DateTimeField(auto_now_add=True)
    updated_at = models.DateTimeField(auto_now=True)

    class Meta:
        ordering = ["-created_at", "-id"]
        constraints = [
            models.UniqueConstraint(fields=["group", "user"], name="unique_meetup_review"),
            models.CheckConstraint(condition=models.Q(rating__gte=1, rating__lte=5), name="meetup_rating_between_1_and_5"),
        ]


class GroupMessage(models.Model):
    group = models.ForeignKey(RunningGroup, on_delete=models.CASCADE, related_name="messages")
    user = models.ForeignKey(User, on_delete=models.CASCADE, related_name="group_messages")
    text = models.CharField(max_length=500)
    created_at = models.DateTimeField(auto_now_add=True)

    class Meta:
        ordering = ["id"]


REPORT_REASONS = ["spam", "abuse", "inappropriate", "other"]
REPORTS_TO_HIDE = 5


class Post(models.Model):
    author = models.ForeignKey(User, on_delete=models.CASCADE, related_name="posts")
    title = models.CharField(max_length=100)
    body = models.CharField(max_length=2000)
    anonymous = models.BooleanField(default=True)
    created_at = models.DateTimeField(auto_now_add=True)
    updated_at = models.DateTimeField(auto_now=True)

    class Meta:
        ordering = ["-created_at", "-id"]


class PostPhoto(models.Model):
    post = models.ForeignKey(Post, on_delete=models.CASCADE, related_name="photos")
    position = models.PositiveSmallIntegerField(default=0)
    content = models.BinaryField(null=True, blank=True)
    file = models.FileField(storage=photo_storage, upload_to="photos/", blank=True)
    content_type = models.CharField(max_length=20)
    created_at = models.DateTimeField(auto_now_add=True)

    class Meta:
        ordering = ["position", "id"]


@receiver(post_delete, sender=PostPhoto)
def delete_photo_file(sender, instance, **kwargs):
    if instance.file:
        instance.file.delete(save=False)


class PostLike(models.Model):
    post = models.ForeignKey(Post, on_delete=models.CASCADE, related_name="likes")
    user = models.ForeignKey(User, on_delete=models.CASCADE, related_name="post_likes")

    class Meta:
        constraints = [models.UniqueConstraint(fields=["post", "user"], name="unique_post_like")]


class PostScrap(models.Model):
    post = models.ForeignKey(Post, on_delete=models.CASCADE, related_name="scraps")
    user = models.ForeignKey(User, on_delete=models.CASCADE, related_name="post_scraps")
    created_at = models.DateTimeField(auto_now_add=True)

    class Meta:
        constraints = [models.UniqueConstraint(fields=["post", "user"], name="unique_post_scrap")]


class PostReport(models.Model):
    post = models.ForeignKey(Post, on_delete=models.CASCADE, related_name="reports")
    user = models.ForeignKey(User, on_delete=models.CASCADE, related_name="post_reports")
    reason = models.CharField(max_length=20)
    created_at = models.DateTimeField(auto_now_add=True)

    class Meta:
        constraints = [models.UniqueConstraint(fields=["post", "user"], name="unique_post_report")]


class Comment(models.Model):
    post = models.ForeignKey(Post, on_delete=models.CASCADE, related_name="comments")
    author = models.ForeignKey(User, on_delete=models.CASCADE, related_name="comments")
    body = models.CharField(max_length=500)
    anonymous = models.BooleanField(default=True)
    created_at = models.DateTimeField(auto_now_add=True)

    class Meta:
        ordering = ["created_at", "id"]


class CommentReport(models.Model):
    comment = models.ForeignKey(Comment, on_delete=models.CASCADE, related_name="reports")
    user = models.ForeignKey(User, on_delete=models.CASCADE, related_name="comment_reports")
    reason = models.CharField(max_length=20)
    created_at = models.DateTimeField(auto_now_add=True)

    class Meta:
        constraints = [models.UniqueConstraint(fields=["comment", "user"], name="unique_comment_report")]


class Profile(models.Model):
    user = models.OneToOneField(User, on_delete=models.CASCADE, related_name="profile")
    display_name = models.CharField(max_length=30, blank=True, default="")
    status_message = models.CharField(max_length=100, blank=True, default="")
    avatar = models.BinaryField(null=True, blank=True)
    avatar_type = models.CharField(max_length=20, blank=True, default="")
    avatar_updated_at = models.DateTimeField(null=True, blank=True)
    running_style = models.JSONField(default=dict, blank=True)
    notification_settings = models.JSONField(default=dict, blank=True)
    weekly_goal_m = models.PositiveIntegerField(default=0)
    monthly_goal_m = models.PositiveIntegerField(default=0)
    show_activity_summary = models.BooleanField(default=True)
    share_runs = models.BooleanField(default=True)


class Follow(models.Model):
    follower = models.ForeignKey(User, on_delete=models.CASCADE, related_name="following")
    followee = models.ForeignKey(User, on_delete=models.CASCADE, related_name="followers")
    created_at = models.DateTimeField(auto_now_add=True)

    class Meta:
        constraints = [
            models.UniqueConstraint(fields=["follower", "followee"], name="unique_follow"),
            models.CheckConstraint(condition=~models.Q(follower=models.F("followee")), name="no_self_follow"),
        ]


class Block(models.Model):
    blocker = models.ForeignKey(User, on_delete=models.CASCADE, related_name="blocks")
    blocked = models.ForeignKey(User, on_delete=models.CASCADE, related_name="blocked_by")
    created_at = models.DateTimeField(auto_now_add=True)

    class Meta:
        constraints = [
            models.UniqueConstraint(fields=["blocker", "blocked"], name="unique_block"),
            models.CheckConstraint(condition=~models.Q(blocker=models.F("blocked")), name="no_self_block"),
        ]
        ordering = ["-created_at", "-id"]


class AnonymousBlock(models.Model):
    blocker = models.ForeignKey(User, on_delete=models.CASCADE, related_name="anonymous_blocks")
    blocked = models.ForeignKey(User, on_delete=models.CASCADE, related_name="anonymously_blocked_by")
    source_title = models.CharField(max_length=100, blank=True)
    created_at = models.DateTimeField(auto_now_add=True)

    class Meta:
        constraints = [
            models.UniqueConstraint(fields=["blocker", "blocked"], name="unique_anonymous_block"),
            models.CheckConstraint(condition=~models.Q(blocker=models.F("blocked")), name="no_self_anonymous_block"),
        ]
        ordering = ["-created_at", "-id"]


class GroupInvite(models.Model):
    group = models.ForeignKey(RunningGroup, on_delete=models.CASCADE, related_name="invites")
    inviter = models.ForeignKey(User, on_delete=models.CASCADE, related_name="sent_group_invites")
    invitee = models.ForeignKey(User, on_delete=models.CASCADE, related_name="group_invites")
    created_at = models.DateTimeField(auto_now_add=True)

    class Meta:
        constraints = [models.UniqueConstraint(fields=["group", "invitee"], name="unique_group_invite")]
        ordering = ["-created_at", "-id"]



class WeeklyReport(models.Model):
    user = models.ForeignKey(User, on_delete=models.CASCADE, related_name="weekly_reports")
    week_start = models.DateField()
    runs = models.PositiveIntegerField(default=0)
    distance_m = models.PositiveIntegerField(default=0)
    previous_runs = models.PositiveIntegerField(default=0)
    previous_distance_m = models.PositiveIntegerField(default=0)
    created_at = models.DateTimeField(auto_now_add=True)

    class Meta:
        constraints = [models.UniqueConstraint(fields=["user", "week_start"], name="unique_weekly_report")]
        ordering = ["-week_start", "-id"]


class Notification(models.Model):
    recipient = models.ForeignKey(User, on_delete=models.CASCADE, related_name="notifications")
    actor = models.ForeignKey(User, on_delete=models.SET_NULL, null=True, blank=True, related_name="+")
    kind = models.CharField(max_length=30)
    post = models.ForeignKey(Post, on_delete=models.CASCADE, null=True, blank=True, related_name="+")
    group = models.ForeignKey(RunningGroup, on_delete=models.CASCADE, null=True, blank=True, related_name="+")
    shared_route = models.ForeignKey(SharedRoute, on_delete=models.CASCADE, null=True, blank=True, related_name="+")
    weekly_report = models.ForeignKey(WeeklyReport, on_delete=models.CASCADE, null=True, blank=True, related_name="+")
    text = models.CharField(max_length=200, blank=True, default="")
    read = models.BooleanField(default=False)
    created_at = models.DateTimeField(auto_now_add=True)

    class Meta:
        ordering = ["-created_at", "-id"]


class DeviceToken(models.Model):
    user = models.ForeignKey(User, on_delete=models.CASCADE, related_name="device_tokens")
    token = models.CharField(max_length=512, unique=True)
    language = models.CharField(max_length=5, default="ko")
    updated_at = models.DateTimeField(auto_now=True)


class PasswordResetCode(models.Model):
    user = models.ForeignKey(User, on_delete=models.CASCADE, related_name="password_reset_codes")
    code_hash = models.CharField(max_length=128)
    attempts = models.PositiveSmallIntegerField(default=0)
    created_at = models.DateTimeField(auto_now_add=True)
    expires_at = models.DateTimeField()
    used_at = models.DateTimeField(null=True, blank=True)
