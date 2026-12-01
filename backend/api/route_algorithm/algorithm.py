"""Generate running routes using TMAP's pedestrian-route geometry."""

import math
import time
from concurrent.futures import ThreadPoolExecutor
from dataclasses import dataclass

from api.route_algorithm.briefing import (
    DEFAULT_LANGUAGE,
    RouteFeatures,
    generate_briefing,
)
from api.route_algorithm.classes import (
    GeoJSONPoint,
    GeoJSONLineString,
    RunningRoute,
)
from api.route_algorithm.crosswalk_counter import count_signalized_crossings
from api.route_algorithm.elevation import climb_profiles
from api.route_algorithm.preferences import resolve_multipliers, to_weights
from api.route_algorithm.scoring import climb_amounts, score_route
from api.services.tmap import PedestrianRouteError, pedestrian_route

M_PER_DEG = 111_000
INITIAL_DETOUR = 1.3   # 실제 도로 거리 / 직선 거리 초기 추정값
TOLERANCE = 0.05       # 목표 거리 ±5% 안이면 성공
SCORING_TOLERANCE = 0.15
MAX_SCORED_CANDIDATES = 6
MAX_ROUTE_OPTIONS = 3

preference_executor = ThreadPoolExecutor(max_workers=4)

LOOP_ROTATIONS = (0, math.pi / 8, math.pi / 4, 3 * math.pi / 8)
OUT_BACK_DIRECTIONS = tuple(i * math.pi / 4 for i in range(8))
# pi/2, -pi/2 = PDF의 X, Y (수직이등분선과 타원의 교점). 나머지는 추가 후보.
ELLIPSE_THETAS = (
    math.pi / 2, -math.pi / 2,
    math.pi / 3, 2 * math.pi / 3,
    -math.pi / 3, -2 * math.pi / 3,
)


def log(msg):
    print(msg, flush=True)


# ---------------------------------------------------------------------------
# 좌표 변환: 출발점 기준 평면(미터) 좌표
# ---------------------------------------------------------------------------
class LocalFrame:
    def __init__(self, lon0, lat0):
        self.lon0, self.lat0 = lon0, lat0
        self.kx = M_PER_DEG * math.cos(math.radians(lat0))

    def to_xy(self, lon, lat):
        return ((lon - self.lon0) * self.kx, (lat - self.lat0) * M_PER_DEG)

    def to_lonlat(self, x, y):
        return (self.lon0 + x / self.kx, self.lat0 + y / M_PER_DEG)


# ---------------------------------------------------------------------------
# 모드별 경유지 배치
# ---------------------------------------------------------------------------
def loop_waypoints(r, rotation):
    """방법 1: 출발점 중심 반경 r 원 위에 4개 (십자)"""
    return [
        (r * math.cos(rotation + i * math.pi / 2),
         r * math.sin(rotation + i * math.pi / 2))
        for i in range(4)
    ]


def out_back_waypoint(r, direction):
    """왕복: 반경 r 위치에 반환점 1개"""
    return [(r * math.cos(direction), r * math.sin(direction))]


def ellipse_waypoint(s_xy, e_xy, a, theta):
    """방법 2: S, E를 초점으로 하는 타원 위 점 (장반경 a, 매개변수 theta)"""
    (sx, sy), (ex, ey) = s_xy, e_xy
    cx, cy = (sx + ex) / 2, (sy + ey) / 2
    d = math.hypot(ex - sx, ey - sy)
    c = d / 2
    ux, uy = (ex - sx) / d, (ey - sy) / d   # 장축 방향
    vx, vy = -uy, ux                        # 단축 방향
    b = math.sqrt(max(a * a - c * c, 0.0))
    x = cx + a * math.cos(theta) * ux + b * math.sin(theta) * vx
    y = cy + a * math.cos(theta) * uy + b * math.sin(theta) * vy
    return [(x, y)]


# ---------------------------------------------------------------------------
# 후보 하나를 목표 거리에 맞추기 (공통 보정 루프)
# ---------------------------------------------------------------------------
@dataclass
class Candidate:
    path: list
    length: float
    label: str
    size: float = 0.0
    steps_count: int = 0
    build_request: object = None


def _route_at_size(start, build_request, size, label, mode):
    end, waypoints = build_request(size)
    route = pedestrian_route(start, end, waypoints)
    coordinates = route.coordinates
    length = route.distance_m
    steps = route.stair_segments
    if mode == "out_and_back":
        coordinates = coordinates + coordinates[-2::-1]
        length *= 2
        steps *= 2
    return Candidate(coordinates, length, label, size, steps, build_request)


def _dedupe_candidates(candidates):
    unique = {}
    for candidate in candidates:
        key = tuple((round(lon, 6), round(lat, 6)) for lon, lat in candidate.path)
        unique.setdefault(key, candidate)
    return list(unique.values())


def _build_candidate_set(specs, mode, start, target):
    """Request each candidate once, then refine up to three closest candidates once."""
    candidates, errors = [], []

    def initial(spec):
        label, build_request, size = spec
        try:
            return _route_at_size(start, build_request, size, label, mode), None
        except PedestrianRouteError as error:
            return None, error

    with ThreadPoolExecutor(max_workers=min(4, len(specs) or 1)) as executor:
        for candidate, error in executor.map(initial, specs):
            if candidate:
                candidates.append(candidate)
            if error:
                errors.append(error)

    if not candidates:
        if errors:
            raise errors[0]
        return []

    refine = [
        c for c in sorted(candidates, key=lambda item: abs(item.length - target))[:MAX_ROUTE_OPTIONS]
        if abs(c.length - target) > target * TOLERANCE
    ]

    def corrected(candidate):
        size = max(candidate.size * target / max(candidate.length, 1), 1.0)
        try:
            return candidate, _route_at_size(
                start, candidate.build_request, size, candidate.label, mode
            ), None
        except PedestrianRouteError as error:
            return candidate, None, error

    if refine:
        with ThreadPoolExecutor(max_workers=min(4, len(refine))) as executor:
            for original, updated, error in executor.map(corrected, refine):
                if updated and abs(updated.length - target) < abs(original.length - target):
                    candidates[candidates.index(original)] = updated
                elif error:
                    log(f"  [{original.label}] distance refinement failed: {error}")
    return _dedupe_candidates(candidates)


# ---------------------------------------------------------------------------
# 메인
# ---------------------------------------------------------------------------
def create_route(
    starting_point: GeoJSONPoint,
    distance: int,
    language: str = DEFAULT_LANGUAGE,
    end_point: GeoJSONPoint | None = None,
    mode: str | None = None,
    preferences: list[str] | None = None,
    preference_text: str = "",
    variation: int = 0,
) -> RunningRoute:
    return create_routes(starting_point, distance, language, end_point, mode, preferences, preference_text, variation)[0]


def create_routes(
    starting_point: GeoJSONPoint,
    distance: int,
    language: str = DEFAULT_LANGUAGE,
    end_point: GeoJSONPoint | None = None,
    mode: str | None = None,
    preferences: list[str] | None = None,
    preference_text: str = "",
    variation: int = 0,
) -> list[RunningRoute]:
    total_timer = time.perf_counter()

    if mode is None:
        mode = "point_to_point" if end_point else "loop"
    if mode not in ("loop", "out_and_back", "point_to_point"):
        raise ValueError(f"Unknown mode: {mode}")
    if mode == "point_to_point" and end_point is None:
        raise ValueError("point_to_point mode requires end_point.")
    if isinstance(variation, bool) or not isinstance(variation, int) or not 0 <= variation <= 7:
        raise ValueError("variation must be an integer from 0 to 7.")

    multipliers_future = preference_executor.submit(resolve_multipliers, preferences or [], preference_text)
    start = tuple(starting_point.coordinates)
    frame = LocalFrame(*start)
    start_xy = (0.0, 0.0)
    candidates = []

    log(f"[{mode}] Requesting TMAP pedestrian routes...")
    timer = time.perf_counter()

    if mode == "loop":
        # One TMAP request can route through up to five ordered passList points.
        # The current loop shape uses four, then returns to its start coordinate.
        initial_radius = distance / (INITIAL_DETOUR * (2 + 3 * math.sqrt(2)))
        rotation_offset = variation * math.pi / 64
        specs = []
        for base_rotation in LOOP_ROTATIONS:
            rotation = base_rotation + rotation_offset

            def build_request(radius, rotation=rotation):
                waypoints = [
                    frame.to_lonlat(*point)
                    for point in loop_waypoints(radius, rotation)
                ]
                return start, waypoints

            specs.append((f"rot {rotation:.2f}", build_request, initial_radius))
        candidates = _build_candidate_set(specs, mode, start, distance)

    elif mode == "out_and_back":
        initial_radius = distance / (2 * INITIAL_DETOUR)
        direction_offset = variation * math.pi / 64
        specs = []
        for base_direction in OUT_BACK_DIRECTIONS:
            direction = base_direction + direction_offset

            def build_request(radius, direction=direction):
                point_xy = out_back_waypoint(radius, direction)[0]
                return frame.to_lonlat(*point_xy), []

            specs.append((f"dir {math.degrees(direction):.0f}deg", build_request, initial_radius))
        candidates = _build_candidate_set(specs, mode, start, distance)

    else:  # point_to_point
        end = tuple(end_point.coordinates)
        end_xy = frame.to_xy(*end)
        straight_distance = math.dist(start_xy, end_xy)
        if straight_distance < 30:
            raise ValueError("Start and end are the same point. Use 'loop' or 'out_and_back'.")

        # Ask TMAP for a shortest-distance walk when even the direct route cannot
        # satisfy the requested distance; otherwise create ellipse-shaped detours.
        shortest_route = pedestrian_route(start, end, search_option="10")
        if shortest_route.distance_m >= distance * (1 - TOLERANCE):
            candidates.append(Candidate(
                shortest_route.coordinates,
                shortest_route.distance_m,
                "shortest",
                steps_count=shortest_route.stair_segments,
            ))
        else:
            end_xy = frame.to_xy(*end)
            c_focal = straight_distance / 2
            initial_a = max(distance / (2 * INITIAL_DETOUR), c_focal * 1.05)
            theta_offset = variation * math.pi / 64
            specs = []
            for base_theta in ELLIPSE_THETAS:
                theta = base_theta + theta_offset

                def build_request(a, theta=theta):
                    waypoint_xy = ellipse_waypoint(start_xy, end_xy, a, theta)[0]
                    return end, [frame.to_lonlat(*waypoint_xy)]

                specs.append((f"theta {math.degrees(theta):.0f}deg", build_request, initial_a))
            candidates = _build_candidate_set(specs, mode, start, distance)

    log(f"  TMAP pedestrian routing took {time.perf_counter() - timer:.2f}s")

    if not candidates:
        raise ValueError("Could not find a connected pedestrian route near the requested points.")

    ranked = sorted(_dedupe_candidates(candidates), key=lambda c: abs(c.length - distance))
    closest = ranked[0]

    if closest.label != "shortest" and abs(closest.length - distance) > distance * 0.5:
        raise ValueError(
            f"Could not find a route within 50% of {distance} m. "
            f"Closest route was {round(closest.length)} m."
        )

    pool = [c for c in ranked if abs(c.length - distance) <= distance * SCORING_TOLERANCE] or [closest]
    pool = pool[:MAX_SCORED_CANDIDATES]
    coordinates = [c.path for c in pool]

    signals = [count_signalized_crossings(route_coordinates) for route_coordinates in coordinates]
    profiles = climb_profiles(coordinates, reversible=mode == "loop") or [None] * len(pool)
    for i, profile in enumerate(profiles):
        if profile is not None and profile.reversed:
            coordinates[i] = coordinates[i][::-1]
    steps_counts = [candidate.steps_count for candidate in pool]
    multipliers = multipliers_future.result()
    weights = to_weights(multipliers)
    log(f"  preference multipliers {multipliers}")
    climbs, terrain_note = climb_amounts(profiles, steps_counts, [c.length for c in pool], weights.per_climb_m)

    features = [
        RouteFeatures(
            distance_m=round(c.length),
            total_elevation_gain_m=profile.total_gain_m if profile else None,
            traffic_light_count=signal_count,
            uphill_segments=profile.uphill_segments if profile else [],
            terrain_note=terrain_note,
        )
        for c, signal_count, profile in zip(pool, signals, profiles)
    ]
    scores = [
        score_route(climb, f.traffic_light_count, c.length, distance, weights)
        for c, f, climb in zip(pool, features, climbs)
    ]
    chosen = sorted(range(len(pool)), key=lambda i: scores[i])[:MAX_ROUTE_OPTIONS]

    with ThreadPoolExecutor(max_workers=len(chosen)) as executor:
        briefings = list(executor.map(lambda i: generate_briefing(features[i], language), chosen))

    log(
        f"Total {time.perf_counter() - total_timer:.2f}s, "
        + ", ".join(f"{pool[i].label} {pool[i].length:.0f}m score {scores[i]:.1f}" for i in chosen)
    )

    return [
        RunningRoute(
            distance=features[i].distance_m,
            briefing=briefing,
            route=[GeoJSONLineString(coordinates=coordinates[i])],
            is_shortest_path=pool[i].label == "shortest",
            traffic_light_count=features[i].traffic_light_count,
            elevation_gain_m=features[i].total_elevation_gain_m,
            score=round(scores[i], 1),
        )
        for i, briefing in zip(chosen, briefings)
    ]
