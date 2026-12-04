import re
import secrets

from django.contrib.auth import get_user_model
from django.conf import settings
from django.core.exceptions import ValidationError
from django.core.validators import validate_email
from django.db import IntegrityError, transaction

from rest_framework.decorators import api_view, throttle_classes
from rest_framework.response import Response
from rest_framework import status
from rest_framework.throttling import SimpleRateThrottle

from rest_framework.authtoken.models import Token

from api.models import Profile
from api.views.profile import MAX_DISPLAY_NAME_LENGTH, NICKNAME_TAKEN, get_profile, nickname_taken, profile_data, update_profile

from google.auth.exceptions import GoogleAuthError, TransportError
from google.auth.transport import requests as google_requests
from google.oauth2 import id_token
from api.activity import log_activity


User = get_user_model()

MIN_PASSWORD_LENGTH = 8
MAX_USERNAME_LENGTH = 150
DEFAULT_GOOGLE_USERNAME = "runner"
USERNAME_INVALID_CHARS = re.compile(r"[^\w.@+-]")
GOOGLE_SIGN_UP_ATTEMPTS = 3
GENERATED_USERNAME_DIGITS = 6


class ClientIpRateThrottle(SimpleRateThrottle):
    def get_cache_key(self, request, view):
        return self.cache_format % {"scope": self.scope, "ident": self.get_ident(request)}


class LoginThrottle(ClientIpRateThrottle):
    scope = "login"


class RegisterThrottle(ClientIpRateThrottle):
    scope = "register"


class NameCheckThrottle(ClientIpRateThrottle):
    scope = "name_check"


class PasswordChangeThrottle(ClientIpRateThrottle):
    scope = "password_change"


def _username_taken(name):
    return (
        User.objects.filter(username__iexact=name).exists()
        or Profile.objects.filter(display_name__iexact=name).exists()
    )


def _unique_name(base, max_length, taken):
    base = base[:max_length]
    candidate = base
    number = 2
    while taken(candidate):
        suffix = str(number)
        candidate = base[:max_length - len(suffix)] + suffix
        number += 1
    return candidate


def _create_google_user(email, name):
    local_part = USERNAME_INVALID_CHARS.sub("", email.split("@")[0])
    username = _unique_name(local_part or DEFAULT_GOOGLE_USERNAME, MAX_USERNAME_LENGTH, _username_taken)
    with transaction.atomic():
        user = User(username=username, email=email)
        user.set_unusable_password()
        user.save()
        display_name = name.strip()[:MAX_DISPLAY_NAME_LENGTH] if isinstance(name, str) else ""
        if display_name:
            profile = get_profile(user)
            profile.display_name = _unique_name(
                display_name,
                MAX_DISPLAY_NAME_LENGTH,
                lambda candidate: nickname_taken(candidate, user),
            )
            profile.save(update_fields=["display_name"])
    return user


def _generated_username():
    while True:
        name = f"{DEFAULT_GOOGLE_USERNAME}{secrets.randbelow(10 ** GENERATED_USERNAME_DIGITS):0{GENERATED_USERNAME_DIGITS}d}"
        if not _username_taken(name):
            return name


@api_view(["GET"])
@throttle_classes([NameCheckThrottle])
def name_availability(request):
    nickname = (request.query_params.get("nickname") or "").strip()
    if not nickname or len(nickname) > MAX_DISPLAY_NAME_LENGTH:
        return Response(
            {"status": "error", "message": f"Name must be 1 to {MAX_DISPLAY_NAME_LENGTH} characters."},
            status=status.HTTP_400_BAD_REQUEST,
        )
    taken = nickname_taken(nickname, request.user if request.user.is_authenticated else None)
    return Response({"status": "success", "data": {"available": not taken}}, status=status.HTTP_200_OK)


@api_view(["POST"])
@throttle_classes([RegisterThrottle])
def register_user(request):

    email = request.data.get("email")
    password = request.data.get("password")
    display_name = request.data.get("display_name") or ""


    if not all(isinstance(value, str) and value.strip() for value in (email, password)):
        return Response(
            {'status': 'error', "message": "All fields are required"},
            status=status.HTTP_400_BAD_REQUEST
        )


    email = email.strip()

    try:
        validate_email(email)
    except ValidationError:
        return Response(
            {'status': 'error', "message": "Enter a valid email address"},
            status=status.HTTP_400_BAD_REQUEST
        )

    if len(password) < MIN_PASSWORD_LENGTH:
        return Response(
            {'status': 'error', "message": f"Password must be at least {MIN_PASSWORD_LENGTH} characters"},
            status=status.HTTP_400_BAD_REQUEST
        )

    if not isinstance(display_name, str) or len(display_name.strip()) > MAX_DISPLAY_NAME_LENGTH:
        return Response(
            {'status': 'error', "message": f"Name must be {MAX_DISPLAY_NAME_LENGTH} characters or fewer."},
            status=status.HTTP_400_BAD_REQUEST
        )
    display_name = display_name.strip()

    if display_name and nickname_taken(display_name):
        return Response(
            {'status': 'error', "message": NICKNAME_TAKEN},
            status=status.HTTP_400_BAD_REQUEST
        )

    if User.objects.filter(email__iexact=email).exists():
        return Response(
            {'status': 'error', "message": "Email already exists"},
            status=status.HTTP_400_BAD_REQUEST
        )


    user = User.objects.create_user(
        username=_generated_username(),
        email=email,
        password=password
    )


    if display_name:
        profile = get_profile(user)
        profile.display_name = display_name
        profile.save(update_fields=["display_name"])

    token = Token.objects.create(
        user=user
    )
    log_activity(user, "signed_up", method="password", display_name=display_name or "")


    return Response(
        {'status': 'success',
        'data': {
                "username": user.username,
                "email": user.email,
                "token": token.key,
            },
        },
        status=status.HTTP_201_CREATED
    )




def _user_for_login(identifier, password):
    if "@" in identifier:
        candidates = User.objects.filter(email__iexact=identifier).order_by("id")
    else:
        candidates = User.objects.filter(username=identifier)
    return next((user for user in candidates if user.check_password(password)), None)


@api_view(["POST"])
@throttle_classes([LoginThrottle])
def login_user(request):
    identifier = request.data.get("email") or request.data.get("username")
    password = request.data.get("password")

    if not isinstance(identifier, str) or not identifier.strip() or not password:
        return Response(
            {'status': 'error', "message": "Email and password are required"},
            status=status.HTTP_400_BAD_REQUEST
        )

    user = _user_for_login(identifier.strip(), password)
    if user is None:
        return Response(
            {'status': 'error', 'message': 'Invalid email or password'},
            status=status.HTTP_401_UNAUTHORIZED
        )

    token, created = Token.objects.get_or_create(user=user)
    log_activity(user, "logged_in", method="password")


    return Response(
        {   'status': 'success',
            'data': { 
                "username": user.username,
                "email": user.email,
                "token": token.key,
            },
        },
        status=status.HTTP_200_OK
    )



@api_view(["POST"])
@throttle_classes([LoginThrottle])
def google_login(request):
    credential = request.data.get("credential")

    if not credential:
        return Response(
            {"status": "error", "message": "Google credential is required"},
            status=status.HTTP_400_BAD_REQUEST,
        )

    try:
        google_user = id_token.verify_oauth2_token(
            credential,
            google_requests.Request(),
            settings.GOOGLE_CLIENT_ID,
        )

    except TransportError:
        return Response(
            {
                "status": "error",
                "message": "Google authentication is temporarily unavailable.",
            },
            status=status.HTTP_503_SERVICE_UNAVAILABLE,
        )
    except (ValueError, GoogleAuthError):
        return Response(
            {"status": "error", "message": "Invalid Google credential."},
            status=status.HTTP_401_UNAUTHORIZED,
        )

    email = google_user.get("email")

    if not email or google_user.get("email_verified") is not True:
        return Response(
            {"status": "error", "message": "A verified Google email is required"},
            status=status.HTTP_401_UNAUTHORIZED,
        )

    matches = User.objects.filter(email__iexact=email)

    if matches.count() > 1:
        return Response(
            {"status": "error", "message": "Multiple accounts use this email"},
            status=status.HTTP_409_CONFLICT,
        )

    user = matches.first()
    created = False

    for _ in range(GOOGLE_SIGN_UP_ATTEMPTS):
        if user is not None:
            break
        try:
            user = _create_google_user(email, google_user.get("name"))
            created = True
        except IntegrityError:
            user = User.objects.filter(email__iexact=email).first()

    if user is None:
        return Response(
            {"status": "error", "message": "Could not create an account. Please try again."},
            status=status.HTTP_409_CONFLICT,
        )

    token, _ = Token.objects.get_or_create(user=user)
    log_activity(user, "signed_up" if created else "logged_in", method="google")

    return Response(
        {
            "status": "success",
            "data": {
                "username": user.username,
                "email": user.email,
                "token": token.key,
            },
        },
        status=status.HTTP_201_CREATED if created else status.HTTP_200_OK,
    )



@api_view(["POST"])
def logout_user(request):
    if not request.user.is_authenticated:
        return Response(
            {"status": "error", "message": "Authentication credentials were not provided."},
            status=status.HTTP_401_UNAUTHORIZED
        )

    Token.objects.filter(user=request.user).delete()

    return Response(
        {"status": "success", "message": "Logged out successfully."},
        status=status.HTTP_200_OK
    )




@api_view(["GET", "PATCH", "DELETE"])
def my_profile(request):
    user = request.user

    if not user.is_authenticated:
        return Response(
            {'status': 'error', 'message': 'Authentication credentials were not provided.'},
            status=status.HTTP_401_UNAUTHORIZED
        )

    if request.method == "DELETE":
        if user.has_usable_password():
            password = request.data.get("password")
            if not isinstance(password, str) or not user.check_password(password):
                return Response(
                    {'status': 'error', 'message': 'The password is incorrect.'},
                    status=status.HTTP_403_FORBIDDEN
                )
        user.delete()
        return Response({'status': 'success'}, status=status.HTTP_200_OK)

    if request.method == "PATCH":
        error = update_profile(user, request.data)
        if error:
            return Response({'status': 'error', 'message': error}, status=status.HTTP_400_BAD_REQUEST)

    return Response(
        {   'status': 'success',
            'data': profile_data(user),
        },
        status=status.HTTP_200_OK
    )

@api_view(["POST"])
@throttle_classes([PasswordChangeThrottle])
def change_password(request):
    user = request.user
    if not user.is_authenticated:
        return Response(
            {'status': 'error', 'message': 'Authentication credentials were not provided.'},
            status=status.HTTP_401_UNAUTHORIZED
        )
    new_password = request.data.get("new_password")
    if not isinstance(new_password, str) or len(new_password) < MIN_PASSWORD_LENGTH:
        return Response(
            {'status': 'error', "message": f"Password must be at least {MIN_PASSWORD_LENGTH} characters"},
            status=status.HTTP_400_BAD_REQUEST
        )
    if user.has_usable_password():
        current_password = request.data.get("current_password")
        if not isinstance(current_password, str) or not user.check_password(current_password):
            return Response(
                {'status': 'error', 'message': 'The password is incorrect.'},
                status=status.HTTP_403_FORBIDDEN
            )
    user.set_password(new_password)
    user.save(update_fields=["password"])
    return Response({'status': 'success', 'data': profile_data(user)}, status=status.HTTP_200_OK)
