from django.db import transaction
from django.db.models import Count, Q
from django.utils import timezone
from rest_framework import status
from rest_framework.decorators import api_view
from rest_framework.response import Response

from api.models import ClubMember, MeetupReview, RunningClub
from api.route_algorithm.briefing import DEFAULT_LANGUAGE
from api.services.blocks import blocked_between, blocked_ids
from api.services.language import request_language
from api.views.groups import _group_data, _groups, review_data


MAX_NAME_LENGTH = 40
MAX_DESCRIPTION_LENGTH = 300
MAX_AREA_LENGTH = 30
MAX_QUERY_LENGTH = 50
PAST_MEETUP_LIMIT = 20
REVIEW_LIMIT = 100
FILTERS = ("all", "mine")


def _error(message, code):
    return Response({"status": "error", "message": message}, status=code)


def _auth_required():
    return _error("Authentication required.", status.HTTP_401_UNAUTHORIZED)


def _not_found():
    return _error("Club not found.", status.HTTP_404_NOT_FOUND)


def _clubs():
    now = timezone.now()
    return RunningClub.objects.select_related("owner").annotate(
        member_count=Count("members", distinct=True),
        upcoming_count=Count("meetups", filter=Q(meetups__meet_at__gt=now), distinct=True),
    )


def _club_data(club, user, detail=False, language=DEFAULT_LANGUAGE):
    is_member = user.is_authenticated and club.members.filter(user=user).exists()
    data = {
        "id": club.id,
        "name": club.name,
        "description": club.description,
        "area": club.area,
        "owner": club.owner.username,
        "member_count": club.member_count,
        "upcoming_meetup_count": club.upcoming_count,
        "is_member": is_member,
        "is_owner": user.is_authenticated and club.owner_id == user.id,
        "created_at": club.created_at,
    }
    if detail:
        now = timezone.now()
        blocked = blocked_ids(user)
        meetups = _groups().filter(club=club)
        members = club.members.select_related("user")
        if blocked:
            meetups = meetups.exclude(host_id__in=blocked)
            members = members.exclude(user_id__in=blocked)
        upcoming = meetups.filter(meet_at__gt=now).order_by("meet_at", "id")
        past = meetups.filter(meet_at__lte=now).order_by("-meet_at", "-id")[:PAST_MEETUP_LIMIT]
        data["members"] = [member.user.username for member in members]
        data["upcoming_meetups"] = [_group_data(group, user, now, language=language) for group in upcoming]
        data["past_meetups"] = [_group_data(group, user, now, language=language) for group in past]
    return data


def _parse_club(data):
    name = data.get("name")
    description = data.get("description") or ""
    area = data.get("area") or ""
    if not isinstance(name, str) or not name.strip() or len(name.strip()) > MAX_NAME_LENGTH:
        return None, f"The club name must be 1 to {MAX_NAME_LENGTH} characters."
    if not isinstance(description, str) or len(description.strip()) > MAX_DESCRIPTION_LENGTH:
        return None, f"Description must be {MAX_DESCRIPTION_LENGTH} characters or fewer."
    if not isinstance(area, str) or len(area.strip()) > MAX_AREA_LENGTH:
        return None, f"Area must be {MAX_AREA_LENGTH} characters or fewer."
    return {"name": name.strip(), "description": description.strip(), "area": area.strip()}, None


def _detail_response(club_id, request, code):
    data = _club_data(_clubs().get(id=club_id), request.user, detail=True, language=request_language(request))
    return Response({"status": "success", "data": data}, status=code)


@api_view(["GET", "POST"])
def clubs_list(request):
    if request.method == "GET":
        club_filter = request.query_params.get("filter") or "all"
        if club_filter not in FILTERS:
            return _error(f"filter must be one of: {', '.join(FILTERS)}", status.HTTP_400_BAD_REQUEST)
        clubs = _clubs()
        if club_filter == "mine":
            if not request.user.is_authenticated:
                return _auth_required()
            clubs = clubs.filter(members__user=request.user).order_by("name", "id")
        else:
            blocked = blocked_ids(request.user)
            if blocked:
                clubs = clubs.exclude(owner_id__in=blocked)
            clubs = clubs.order_by("-member_count", "-created_at", "-id")
        query = (request.query_params.get("q") or "").strip()[:MAX_QUERY_LENGTH]
        if query:
            clubs = clubs.filter(Q(name__icontains=query) | Q(area__icontains=query) | Q(description__icontains=query))
        data = [_club_data(club, request.user) for club in clubs]
        return Response({"status": "success", "data": data}, status=status.HTTP_200_OK)

    if not request.user.is_authenticated:
        return _auth_required()
    fields, error = _parse_club(request.data)
    if error:
        return _error(error, status.HTTP_400_BAD_REQUEST)
    with transaction.atomic():
        club = RunningClub.objects.create(owner=request.user, **fields)
        ClubMember.objects.create(club=club, user=request.user)
    return _detail_response(club.id, request, status.HTTP_201_CREATED)


@api_view(["GET", "DELETE"])
def clubs_detail(request, club_id):
    club = _clubs().filter(id=club_id).first()
    if club is None:
        return _not_found()

    if request.method == "GET":
        return _detail_response(club.id, request, status.HTTP_200_OK)

    if not request.user.is_authenticated:
        return _auth_required()
    if club.owner_id != request.user.id:
        return _error("Only the owner can delete this club.", status.HTTP_403_FORBIDDEN)
    club.delete()
    return Response({"status": "success"}, status=status.HTTP_200_OK)


@api_view(["POST", "DELETE"])
def club_membership(request, club_id):
    if not request.user.is_authenticated:
        return _auth_required()
    with transaction.atomic():
        club = RunningClub.objects.select_for_update().filter(id=club_id).first()
        if club is None:
            return _not_found()
        membership = club.members.filter(user=request.user).first()
        if request.method == "POST":
            if membership:
                return _error("You already joined this club.", status.HTTP_400_BAD_REQUEST)
            if blocked_between(request.user, club.owner):
                return _error("You can't join this club.", status.HTTP_403_FORBIDDEN)
            ClubMember.objects.create(club=club, user=request.user)
            code = status.HTTP_201_CREATED
        else:
            if membership is None:
                return _error("You are not in this club.", status.HTTP_400_BAD_REQUEST)
            if club.owner_id == request.user.id:
                return _error("The owner can't leave. Delete the club instead.", status.HTTP_400_BAD_REQUEST)
            membership.delete()
            code = status.HTTP_200_OK
    return _detail_response(club.id, request, code)


@api_view(["GET"])
def club_reviews(request, club_id):
    club = RunningClub.objects.filter(id=club_id).first()
    if club is None:
        return _not_found()
    reviews = MeetupReview.objects.select_related("user", "group").filter(group__club=club)
    blocked = blocked_ids(request.user)
    if blocked:
        reviews = reviews.exclude(user_id__in=blocked)
    visible = Q(group__is_private=False)
    if request.user.is_authenticated:
        visible |= Q(group__members__user=request.user)
    reviews = reviews.filter(visible).distinct().order_by("-created_at", "-id")[:REVIEW_LIMIT]
    data = [review_data(review, request.user, include_meetup=True) for review in reviews]
    return Response({"status": "success", "data": data}, status=status.HTTP_200_OK)
