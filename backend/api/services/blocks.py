from django.db.models import Q

from api.models import AnonymousBlock, Block


def blocked_ids(user):
    if user is None or not user.is_authenticated:
        return set()
    return set(Block.objects.filter(blocker=user).values_list("blocked_id", flat=True))


def has_blocked(blocker, blocked):
    if blocker is None or blocked is None:
        return False
    return Block.objects.filter(blocker_id=blocker.id, blocked_id=blocked.id).exists()


def blocked_between(user, other):
    return Block.objects.filter(
        Q(blocker_id=user.id, blocked_id=other.id) | Q(blocker_id=other.id, blocked_id=user.id)
    ).exists()


def blocked_either_way_ids(user):
    if user is None or not user.is_authenticated:
        return set()
    pairs = Block.objects.filter(Q(blocker_id=user.id) | Q(blocked_id=user.id)).values_list("blocker_id", "blocked_id")
    return {other for pair in pairs for other in pair if other != user.id}


def anonymous_blocked_ids(user):
    if user is None or not user.is_authenticated:
        return set()
    return set(AnonymousBlock.objects.filter(blocker=user).values_list("blocked_id", flat=True))


def has_anonymous_blocked(blocker, blocked):
    if blocker is None or blocked is None:
        return False
    return AnonymousBlock.objects.filter(blocker_id=blocker.id, blocked_id=blocked.id).exists()


def hidden_authors(user):
    return blocked_ids(user), anonymous_blocked_ids(user)


def is_hidden_from(item, authors):
    named, anonymous = authors
    return item.author_id in (anonymous if item.anonymous else named)


def hidden_content_q(authors, prefix=""):
    named, anonymous = authors
    parts = []
    if named:
        parts.append(Q(**{f"{prefix}author_id__in": named, f"{prefix}anonymous": False}))
    if anonymous:
        parts.append(Q(**{f"{prefix}author_id__in": anonymous, f"{prefix}anonymous": True}))
    query = None
    for part in parts:
        query = part if query is None else query | part
    return query
