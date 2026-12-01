import json
import math
import os
import threading
import urllib.error
import urllib.parse
import urllib.request
from dataclasses import dataclass
import requests


TMAP_POI_URL = "https://apis.openapi.sk.com/tmap/pois"
TMAP_REVERSE_GEOCODING_URL = "https://apis.openapi.sk.com/tmap/geo/reversegeocoding"
TMAP_PEDESTRIAN_ROUTE_URL = "https://apis.openapi.sk.com/tmap/routes/pedestrian"
TIMEOUT_SECONDS = 10
PEDESTRIAN_ROUTE_TIMEOUT_SECONDS = 10
PEDESTRIAN_ROUTE_MAX_WAYPOINTS = 5
MAX_RESULTS = 5
_route_request_slots = threading.BoundedSemaphore(4)


class PlaceSearchError(Exception):
    pass


class PedestrianRouteError(Exception):
    """Raised when TMAP cannot return a usable pedestrian route."""


@dataclass(frozen=True)
class PedestrianRoute:
    coordinates: list[tuple[float, float]]
    distance_m: int
    stair_segments: int = 0


def _haversine_m(a: tuple[float, float], b: tuple[float, float]) -> float:
    lon1, lat1 = map(math.radians, a)
    lon2, lat2 = map(math.radians, b)
    dlon, dlat = lon2 - lon1, lat2 - lat1
    value = math.sin(dlat / 2) ** 2 + math.cos(lat1) * math.cos(lat2) * math.sin(dlon / 2) ** 2
    return 6_371_000 * 2 * math.asin(math.sqrt(value))


def _parse_pedestrian_route(data: dict) -> PedestrianRoute:
    if not isinstance(data, dict) or not isinstance(data.get("features"), list):
        raise PedestrianRouteError("TMAP pedestrian route response is missing features")

    coordinates = []
    stair_segments = 0
    total_distance = None
    for feature in data["features"]:
        if not isinstance(feature, dict):
            continue
        geometry = feature.get("geometry") or {}
        properties = feature.get("properties") or {}
        if properties.get("pointType") == "SP" and properties.get("totalDistance") is not None:
            try:
                total_distance = int(round(float(properties["totalDistance"])))
            except (TypeError, ValueError):
                pass
        if geometry.get("type") != "LineString":
            continue
        line = geometry.get("coordinates")
        if not isinstance(line, list):
            continue
        parsed_line = []
        for point in line:
            if not isinstance(point, (list, tuple)) or len(point) < 2:
                continue
            try:
                lon, lat = float(point[0]), float(point[1])
            except (TypeError, ValueError):
                continue
            if not math.isfinite(lon) or not math.isfinite(lat) or not -180 <= lon <= 180 or not -90 <= lat <= 90:
                continue
            parsed_line.append((lon, lat))
        if len(parsed_line) < 2:
            continue
        if coordinates and _haversine_m(coordinates[-1], parsed_line[0]) < 2:
            coordinates.extend(parsed_line[1:])
        else:
            coordinates.extend(parsed_line)
        facility_type = str(properties.get("facilityType", ""))
        facility_name = str(properties.get("facilityName", "")).casefold()
        # The published sample labels facilityType=17 as both stairs and a
        # general pedestrian road, so only count it as stairs when the name
        # confirms that interpretation.
        if facility_type == "17" and ("계단" in facility_name or "stairs" in facility_name):
            stair_segments += 1

    if len(coordinates) < 2:
        raise PedestrianRouteError("TMAP pedestrian route response contains no walkable LineString")

    if total_distance is None or total_distance <= 0:
        total_distance = round(sum(_haversine_m(a, b) for a, b in zip(coordinates, coordinates[1:])))
    if total_distance <= 0:
        raise PedestrianRouteError("TMAP pedestrian route response has zero distance")
    return PedestrianRoute(coordinates, total_distance, stair_segments)


def pedestrian_route(
    start: tuple[float, float],
    end: tuple[float, float],
    waypoints: list[tuple[float, float]] | None = None,
    *,
    api_key: str | None = None,
    requester=requests.post,
    search_option: str = "0",
) -> PedestrianRoute:
    """Request one TMAP walking route through ordered WGS84 waypoints.

    Coordinates are (longitude, latitude). TMAP permits at most five passList
    points for pedestrian routing.
    """
    key = api_key or os.getenv("TMAP_APP_KEY")
    if not key:
        raise PedestrianRouteError("TMAP_APP_KEY is not configured")
    waypoints = waypoints or []
    if len(waypoints) > PEDESTRIAN_ROUTE_MAX_WAYPOINTS:
        raise PedestrianRouteError("TMAP pedestrian routing accepts at most five waypoints")

    payload = {
        "startX": start[0],
        "startY": start[1],
        "endX": end[0],
        "endY": end[1],
        "reqCoordType": "WGS84GEO",
        "resCoordType": "WGS84GEO",
        "searchOption": str(search_option),
        "sort": "index",
        "startName": "Start",
        "endName": "Finish",
    }
    if waypoints:
        payload["passList"] = "_".join(f"{lon:.7f},{lat:.7f}" for lon, lat in waypoints)

    try:
        with _route_request_slots:
            response = requester(
                TMAP_PEDESTRIAN_ROUTE_URL,
                params={"version": "1"},
                headers={"appKey": key, "Accept": "application/json", "Content-Type": "application/json"},
                json=payload,
                timeout=PEDESTRIAN_ROUTE_TIMEOUT_SECONDS,
            )
        response.raise_for_status()
        return _parse_pedestrian_route(response.json())
    except PedestrianRouteError:
        raise
    except (requests.RequestException, ValueError, TypeError) as error:
        raise PedestrianRouteError(f"TMAP pedestrian route request failed: {error}") from error


@dataclass(frozen=True)
class Place:
    name: str
    address: str
    longitude: float
    latitude: float

    def to_dict(self) -> dict:
        return {
            "name": self.name,
            "address": self.address,
            "point": {"type": "Point", "coordinates": [self.longitude, self.latitude]},
        }


def _join(*parts) -> str:
    return " ".join(part for part in parts if part and part != "0")


def _address(poi: dict) -> str:
    parts = [poi.get("upperAddrName"), poi.get("middleAddrName")]
    if poi.get("roadName"):
        parts += [poi.get("roadName"), poi.get("firstBuildNo")]
    else:
        parts += [poi.get("lowerAddrName"), poi.get("firstNo")]
    return _join(*parts)


def _parse_place(poi: dict) -> Place | None:
    try:
        longitude = float(poi["frontLon"])
        latitude = float(poi["frontLat"])
    except (KeyError, TypeError, ValueError):
        return None
    return Place(name=poi.get("name") or "", address=_address(poi), longitude=longitude, latitude=latitude)


def _request(url: str, params: dict, api_key: str | None, opener) -> bytes:
    api_key = api_key or os.getenv("TMAP_APP_KEY")
    if not api_key:
        raise PlaceSearchError("TMAP_APP_KEY is not set")

    request = urllib.request.Request(f"{url}?{urllib.parse.urlencode(params)}", headers={"appKey": api_key})

    try:
        with opener(request, timeout=TIMEOUT_SECONDS) as response:
            return response.read()
    except (urllib.error.URLError, TimeoutError) as error:
        raise PlaceSearchError(f"Place search failed: {error}") from error


def search_places(
    keyword: str,
    *,
    count: int = MAX_RESULTS,
    api_key: str | None = None,
    opener=urllib.request.urlopen,
) -> list[Place]:
    raw = _request(TMAP_POI_URL, {"version": "1", "searchKeyword": keyword, "count": count}, api_key, opener)

    if not raw.strip():
        return []

    try:
        pois = json.loads(raw)["searchPoiInfo"]["pois"]["poi"]
    except (ValueError, KeyError, TypeError) as error:
        raise PlaceSearchError("Place search returned an invalid response") from error

    return [place for place in map(_parse_place, pois) if place is not None]


def reverse_geocode(
    latitude: float,
    longitude: float,
    *,
    api_key: str | None = None,
    opener=urllib.request.urlopen,
) -> Place | None:
    params = {
        "version": "1",
        "lat": latitude,
        "lon": longitude,
        "coordType": "WGS84GEO",
        "addressType": "A10",
    }
    raw = _request(TMAP_REVERSE_GEOCODING_URL, params, api_key, opener)

    try:
        info = json.loads(raw)["addressInfo"]
    except (ValueError, KeyError, TypeError) as error:
        raise PlaceSearchError("Reverse geocoding returned an invalid response") from error

    region = (info.get("city_do"), info.get("gu_gun"), info.get("eup_myun"))
    road = _join(info.get("roadName"), info.get("buildingIndex"))
    lot = _join(info.get("legalDong"), info.get("ri"), info.get("bunji"))
    name = info.get("buildingName") or road or lot or info.get("adminDong")
    if not name:
        return None
    return Place(
        name=name,
        address=_join(*region, road or lot),
        longitude=longitude,
        latitude=latitude,
    )
