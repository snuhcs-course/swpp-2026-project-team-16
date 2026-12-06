from datetime import timedelta

from django.db import IntegrityError, transaction
from django.db.models import Count, OuterRef, Q, Subquery
from django.core.files.base import ContentFile
from django.http import FileResponse, HttpResponse, HttpResponseRedirect
from rest_framework import status
from rest_framework.decorators import api_view
from rest_framework.response import Response

from api.models import (
    REPORT_REASONS,
    REPORTS_TO_HIDE,
    AnonymousBlock,
    Comment,
    CommentReport,
    Post,
    PostLike,
    PostPhoto,
    PostReport,
    PostScrap,
)
from api.services.blocks import has_anonymous_blocked, has_blocked, hidden_authors, hidden_content_q, is_hidden_from
from api.services.notifications import notify
from api.activity import log_activity
from api.storage import photo_file_name, photos_in_files, uses_bucket
from api.views.profile import _image_type


MAX_TITLE_LENGTH = 100
MAX_BODY_LENGTH = 2000
MAX_COMMENT_LENGTH = 500
MAX_QUERY_LENGTH = 50
FILTERS = ("all", "scraps", "mine", "following")
EDITED_AFTER = timedelta(seconds=1)
MAX_PHOTOS_PER_POST = 10
MAX_PHOTO_BYTES = 2 * 1024 * 1024
PHOTO_REDIRECT_CACHE_SECONDS = 240
TRUE_VALUES = ("true", "1", "on")
FALSE_VALUES = ("false", "0", "off")


def _error(message, code):
    return Response({"status": "error", "message": message}, status=code)


def _auth_required():
    return _error("Authentication required.", status.HTTP_401_UNAUTHORIZED)


def _post_not_found():
    return _error("Post not found.", status.HTTP_404_NOT_FOUND)


def _hidden_comment_ids():
    return Comment.objects.annotate(report_count=Count("reports")).filter(report_count__gte=REPORTS_TO_HIDE).values("id")


def _visible_posts(user=None):
    authors = hidden_authors(user)
    comment_filter = ~Q(comments__id__in=_hidden_comment_ids())
    hidden_comments = hidden_content_q(authors, "comments__")
    if hidden_comments is not None:
        comment_filter &= ~hidden_comments
    posts = (
        Post.objects.select_related("author")
        .annotate(
            report_count=Count("reports", distinct=True),
            like_count=Count("likes", distinct=True),
            scrap_count=Count("scraps", distinct=True),
            comment_count=Count("comments", filter=comment_filter, distinct=True),
            photo_count=Count("photos", distinct=True),
            preview_photo_id=Subquery(PostPhoto.objects.filter(post=OuterRef("pk")).order_by("position", "id").values("id")[:1]),
        )
        .filter(report_count__lt=REPORTS_TO_HIDE)
    )
    hidden_posts = hidden_content_q(authors)
    return posts.exclude(hidden_posts) if hidden_posts is not None else posts


def _get_post(post_id, user=None):
    return _visible_posts(user).filter(id=post_id).first()


def _photo_url(photo_id):
    return f"api/v1/board/photos/{photo_id}/"


def _photos_data(post):
    return [
        {"id": photo_id, "url": _photo_url(photo_id)}
        for photo_id in post.photos.order_by("position", "id").values_list("id", flat=True)
    ]


def _post_data(post, user, include_photos=False):
    is_mine = user.is_authenticated and post.author_id == user.id
    data = {
        "id": post.id,
        "title": post.title,
        "body": post.body,
        "author": None if post.anonymous else post.author.username,
        "anonymous": post.anonymous,
        "is_mine": is_mine,
        "created_at": post.created_at,
        "edited": post.updated_at - post.created_at > EDITED_AFTER,
        "like_count": post.like_count,
        "scrap_count": post.scrap_count,
        "comment_count": post.comment_count,
        "photo_count": post.photo_count,
        "preview_photo_url": _photo_url(post.preview_photo_id) if post.preview_photo_id else None,
        "liked": False,
        "scrapped": False,
        "reported": False,
    }
    if user.is_authenticated:
        data["liked"] = post.likes.filter(user=user).exists()
        data["scrapped"] = post.scraps.filter(user=user).exists()
        data["reported"] = post.reports.filter(user=user).exists()
    if include_photos:
        data["photos"] = _photos_data(post)
    return data


def _comments_data(post, user):
    comments = list(
        post.comments.select_related("author").annotate(report_count=Count("reports"))
    )
    numbers = {}
    for comment in comments:
        if comment.anonymous and comment.author_id != post.author_id and comment.author_id not in numbers:
            numbers[comment.author_id] = len(numbers) + 1
    authors = hidden_authors(user)
    reported = set()
    if user.is_authenticated:
        reported = set(CommentReport.objects.filter(user=user, comment__post=post).values_list("comment_id", flat=True))
    return [
        {
            "id": comment.id,
            "body": comment.body,
            "author": None if comment.anonymous else comment.author.username,
            "anonymous": comment.anonymous,
            "anonymous_number": numbers.get(comment.author_id) if comment.anonymous else None,
            "is_post_author": comment.author_id == post.author_id,
            "is_mine": user.is_authenticated and comment.author_id == user.id,
            "reported": comment.id in reported,
            "created_at": comment.created_at,
        }
        for comment in comments
        if comment.report_count < REPORTS_TO_HIDE and not is_hidden_from(comment, authors)
    ]


def _parse_post(data, partial=False):
    fields = {}
    for name, limit in (("title", MAX_TITLE_LENGTH), ("body", MAX_BODY_LENGTH)):
        if partial and name not in data:
            continue
        value = data.get(name)
        if not isinstance(value, str) or not value.strip() or len(value.strip()) > limit:
            return None, f"{name.capitalize()} must be 1 to {limit} characters."
        fields[name] = value.strip()
    if not partial:
        anonymous = _parse_bool(data.get("anonymous", True))
        if not isinstance(anonymous, bool):
            return None, "anonymous must be true or false."
        fields["anonymous"] = anonymous
    return fields, None


def _parse_bool(value):
    if isinstance(value, str):
        lowered = value.strip().lower()
        if lowered in TRUE_VALUES:
            return True
        if lowered in FALSE_VALUES:
            return False
    return value


def _read_photos(request, kept_count=0):
    uploads = request.FILES.getlist("photos")
    if kept_count + len(uploads) > MAX_PHOTOS_PER_POST:
        return None, f"A post can have up to {MAX_PHOTOS_PER_POST} photos."
    photos = []
    for upload in uploads:
        if upload.size > MAX_PHOTO_BYTES:
            return None, "Each photo must be 2 MB or smaller."
        content = upload.read()
        content_type = _image_type(content)
        if content_type is None:
            return None, "Photos must be JPEG or PNG."
        photos.append((content, content_type))
    return photos, None


def _kept_photo_ids(data, post):
    if "kept_photos" not in data:
        return None, None
    raw = data.get("kept_photos")
    values = raw if isinstance(raw, list) else str(raw or "").split(",")
    try:
        ids = [int(value) for value in values if str(value).strip()]
    except (TypeError, ValueError):
        return None, "kept_photos must list photo ids."
    existing = set(post.photos.values_list("id", flat=True))
    if not set(ids) <= existing or len(set(ids)) != len(ids):
        return None, "kept_photos must list photo ids."
    return ids, None


def _save_photos(post, photos, start=0):
    if not photos_in_files():
        PostPhoto.objects.bulk_create(
            PostPhoto(post=post, position=start + index, content=content, content_type=content_type)
            for index, (content, content_type) in enumerate(photos)
        )
        return
    for index, (content, content_type) in enumerate(photos):
        photo = PostPhoto(post=post, position=start + index, content_type=content_type)
        photo.file.save(photo_file_name(content_type), ContentFile(content), save=False)
        photo.save()


def _parse_reason(data):
    reason = data.get("reason")
    if reason not in REPORT_REASONS:
        return None, _error(f"reason must be one of: {', '.join(REPORT_REASONS)}", status.HTTP_400_BAD_REQUEST)
    return reason, None


@api_view(["GET", "POST"])
def posts_list(request):
    if request.method == "GET":
        post_filter = request.query_params.get("filter") or "all"
        if post_filter not in FILTERS:
            return _error(f"filter must be one of: {', '.join(FILTERS)}", status.HTTP_400_BAD_REQUEST)
        query = (request.query_params.get("q") or "").strip()[:MAX_QUERY_LENGTH]

        posts = _visible_posts(request.user)
        if post_filter != "all" and not request.user.is_authenticated:
            return _auth_required()
        if post_filter == "scraps":
            posts = posts.filter(scraps__user=request.user).order_by("-scraps__created_at", "-id")
        else:
            if post_filter == "mine":
                posts = posts.filter(author=request.user)
            elif post_filter == "following":
                posts = posts.filter(author__followers__follower=request.user, anonymous=False)
            posts = posts.order_by("-created_at", "-id")
        if query:
            posts = posts.filter(Q(title__icontains=query) | Q(body__icontains=query))

        data = [_post_data(post, request.user) for post in posts]
        return Response({"status": "success", "data": data}, status=status.HTTP_200_OK)

    if not request.user.is_authenticated:
        return _auth_required()
    fields, error = _parse_post(request.data)
    if error:
        return _error(error, status.HTTP_400_BAD_REQUEST)
    photos, error = _read_photos(request)
    if error:
        return _error(error, status.HTTP_400_BAD_REQUEST)
    with transaction.atomic():
        post = Post.objects.create(author=request.user, **fields)
        _save_photos(post, photos)
    log_activity(request.user, "post_created", post_id=post.id, title=post.title, body=post.body)
    return Response(
        {"status": "success", "data": _post_data(_get_post(post.id, request.user), request.user, include_photos=True)},
        status=status.HTTP_201_CREATED,
    )


@api_view(["GET", "PATCH", "DELETE"])
def posts_detail(request, post_id):
    post = _get_post(post_id, request.user)
    if post is None:
        return _post_not_found()

    if request.method == "GET":
        data = _post_data(post, request.user, include_photos=True)
        data["comments"] = _comments_data(post, request.user)
        return Response({"status": "success", "data": data}, status=status.HTTP_200_OK)

    if not request.user.is_authenticated:
        return _auth_required()
    if post.author_id != request.user.id:
        return _error("You can only change your own post.", status.HTTP_403_FORBIDDEN)

    if request.method == "DELETE":
        post.delete()
        return Response({"status": "success"}, status=status.HTTP_200_OK)

    fields, error = _parse_post(request.data, partial=True)
    if error:
        return _error(error, status.HTTP_400_BAD_REQUEST)
    kept_ids, error = _kept_photo_ids(request.data, post)
    if error:
        return _error(error, status.HTTP_400_BAD_REQUEST)
    kept_count = post.photos.count() if kept_ids is None else len(kept_ids)
    photos, error = _read_photos(request, kept_count)
    if error:
        return _error(error, status.HTTP_400_BAD_REQUEST)
    with transaction.atomic():
        if kept_ids is not None:
            post.photos.exclude(id__in=kept_ids).delete()
            for position, photo_id in enumerate(kept_ids):
                PostPhoto.objects.filter(id=photo_id).update(position=position)
        _save_photos(post, photos, start=kept_count)
        changed = [*fields]
        for name, value in fields.items():
            setattr(post, name, value)
        if changed or photos or kept_ids is not None:
            post.save(update_fields=[*changed, "updated_at"])
    return Response(
        {"status": "success", "data": _post_data(_get_post(post.id, request.user), request.user, include_photos=True)},
        status=status.HTTP_200_OK,
    )


def _toggle(request, post_id, model, own_error=None):
    if not request.user.is_authenticated:
        return _auth_required()
    post = _get_post(post_id, request.user)
    if post is None:
        return _post_not_found()
    if own_error and post.author_id == request.user.id:
        return _error(own_error, status.HTTP_400_BAD_REQUEST)

    if request.method == "POST":
        try:
            with transaction.atomic():
                model.objects.create(post=post, user=request.user)
            if model is PostLike:
                notify(post.author, "post_like", actor=request.user, post=post)
        except IntegrityError:
            pass
        code = status.HTTP_201_CREATED
    else:
        model.objects.filter(post=post, user=request.user).delete()
        code = status.HTTP_200_OK
    return Response({"status": "success", "data": _post_data(_get_post(post.id, request.user), request.user)}, status=code)


@api_view(["POST", "DELETE"])
def post_like(request, post_id):
    return _toggle(request, post_id, PostLike, own_error="You can't like your own post.")


@api_view(["POST", "DELETE"])
def post_scrap(request, post_id):
    return _toggle(request, post_id, PostScrap)


@api_view(["POST"])
def post_report(request, post_id):
    if not request.user.is_authenticated:
        return _auth_required()
    post = _get_post(post_id, request.user)
    if post is None:
        return _post_not_found()
    if post.author_id == request.user.id:
        return _error("You can't report your own post.", status.HTTP_400_BAD_REQUEST)
    reason, error = _parse_reason(request.data)
    if error:
        return error
    try:
        with transaction.atomic():
            PostReport.objects.create(post=post, user=request.user, reason=reason)
    except IntegrityError:
        return _error("You already reported this post.", status.HTTP_400_BAD_REQUEST)
    hidden = post.reports.count() >= REPORTS_TO_HIDE
    return Response({"status": "success", "data": {"hidden": hidden}}, status=status.HTTP_201_CREATED)


@api_view(["GET", "POST"])
def post_comments(request, post_id):
    post = _get_post(post_id, request.user)
    if post is None:
        return _post_not_found()

    if request.method == "POST":
        if not request.user.is_authenticated:
            return _auth_required()
        body = request.data.get("body")
        anonymous = request.data.get("anonymous", True)
        if not isinstance(body, str) or not body.strip() or len(body.strip()) > MAX_COMMENT_LENGTH:
            return _error(f"Comment must be 1 to {MAX_COMMENT_LENGTH} characters.", status.HTTP_400_BAD_REQUEST)
        if not isinstance(anonymous, bool):
            return _error("anonymous must be true or false.", status.HTTP_400_BAD_REQUEST)
        comment = Comment.objects.create(post=post, author=request.user, body=body.strip(), anonymous=anonymous)
        log_activity(request.user, "comment_created", post_id=post.id, comment_id=comment.id, body=comment.body, anonymous=anonymous)
        muted = has_anonymous_blocked if anonymous else has_blocked
        if post.author_id != request.user.id and not muted(post.author, request.user):
            notify(post.author, "post_comment", actor=None if anonymous else request.user, post=post, text=body.strip())
        code = status.HTTP_201_CREATED
    else:
        code = status.HTTP_200_OK

    return Response({"status": "success", "data": _comments_data(post, request.user)}, status=code)


def _get_comment(comment_id, user=None):
    comment = (
        Comment.objects.select_related("post")
        .annotate(report_count=Count("reports"))
        .filter(id=comment_id, report_count__lt=REPORTS_TO_HIDE)
        .first()
    )
    if comment is None or is_hidden_from(comment, hidden_authors(user)) or _get_post(comment.post_id, user) is None:
        return None
    return comment


@api_view(["DELETE"])
def comment_detail(request, comment_id):
    if not request.user.is_authenticated:
        return _auth_required()
    comment = _get_comment(comment_id, request.user)
    if comment is None:
        return _error("Comment not found.", status.HTTP_404_NOT_FOUND)
    if comment.author_id != request.user.id:
        return _error("You can only delete your own comment.", status.HTTP_403_FORBIDDEN)
    post = comment.post
    comment.delete()
    return Response({"status": "success", "data": _comments_data(post, request.user)}, status=status.HTTP_200_OK)


@api_view(["POST"])
def comment_report(request, comment_id):
    if not request.user.is_authenticated:
        return _auth_required()
    comment = _get_comment(comment_id, request.user)
    if comment is None:
        return _error("Comment not found.", status.HTTP_404_NOT_FOUND)
    if comment.author_id == request.user.id:
        return _error("You can't report your own comment.", status.HTTP_400_BAD_REQUEST)
    reason, error = _parse_reason(request.data)
    if error:
        return error
    try:
        with transaction.atomic():
            CommentReport.objects.create(comment=comment, user=request.user, reason=reason)
    except IntegrityError:
        return _error("You already reported this comment.", status.HTTP_400_BAD_REQUEST)
    hidden = comment.reports.count() >= REPORTS_TO_HIDE
    return Response({"status": "success", "data": {"hidden": hidden}}, status=status.HTTP_201_CREATED)


@api_view(["GET"])
def post_photo(request, photo_id):
    photo = PostPhoto.objects.defer("content").filter(id=photo_id).first()
    if photo is None or _get_post(photo.post_id, request.user) is None:
        return _error("Photo not found.", status.HTTP_404_NOT_FOUND)
    if photo.file:
        if uses_bucket(photo.file.storage):
            response = HttpResponseRedirect(photo.file.url)
            response["Cache-Control"] = f"private, max-age={PHOTO_REDIRECT_CACHE_SECONDS}"
            return response
        response = FileResponse(photo.file.open("rb"), content_type=photo.content_type)
    else:
        content = PostPhoto.objects.filter(id=photo_id).values_list("content", flat=True).first()
        if content is None:
            return _error("Photo not found.", status.HTTP_404_NOT_FOUND)
        response = HttpResponse(bytes(content), content_type=photo.content_type)
    response["Cache-Control"] = "private, max-age=86400"
    return response
def _block_anonymous_author(request, author_id, anonymous, title):
    if not anonymous:
        return _error("Only anonymous authors can be blocked here.", status.HTTP_400_BAD_REQUEST)
    if author_id == request.user.id:
        return _error("You can't block yourself.", status.HTTP_400_BAD_REQUEST)
    try:
        with transaction.atomic():
            AnonymousBlock.objects.get_or_create(
                blocker=request.user, blocked_id=author_id, defaults={"source_title": title[:100]}
            )
    except IntegrityError:
        pass
    log_activity(request.user, "anonymous_blocked", title=title)
    return Response({"status": "success"}, status=status.HTTP_200_OK)


@api_view(["POST"])
def post_block_author(request, post_id):
    if not request.user.is_authenticated:
        return _auth_required()
    post = _get_post(post_id, request.user)
    if post is None:
        return _post_not_found()
    return _block_anonymous_author(request, post.author_id, post.anonymous, post.title)


@api_view(["POST"])
def comment_block_author(request, comment_id):
    if not request.user.is_authenticated:
        return _auth_required()
    comment = _get_comment(comment_id, request.user)
    if comment is None:
        return _error("Comment not found.", status.HTTP_404_NOT_FOUND)
    return _block_anonymous_author(request, comment.author_id, comment.anonymous, comment.post.title)
