"""Build deterministic, synthetic AI-validation fixtures (no API calls)."""

from __future__ import annotations

import json
import math
from pathlib import Path


ROOT = Path(__file__).parent / "fixtures"


def pace_cases():
    # Twenty explicit semantic plans, each expressed in five clear Korean ways.
    # The paraphrase variants test prompt robustness without changing the gold labels.
    patterns = [
        (3000, "마지막 1km는 5:30 페이스", [(2000, 3000, 330)]),
        (4000, None, []),
        (5000, None, []),
        (8000, "처음 1km는 6:50 페이스", [(0, 1000, 410)]),
        (5000, "2km부터 3km까지는 6:00 페이스", [(2000, 3000, 360)]),
        (6000, "3km부터 5km까지는 6:30 페이스", [(3000, 5000, 390)]),
        (10000, None, []),
        (4000, None, []),
        (3000, "2km부터 마지막까지는 5:30 페이스", [(2000, 3000, 330)]),
        (5000, "마지막 500m는 5:20 페이스", [(4500, 5000, 320)]),
        (3000, "처음 1km는 6:30, 마지막 1km는 5:30 페이스", [(0, 1000, 390), (2000, 3000, 330)]),
        (5000, "처음 1km는 7:00, 1km부터 3km까지는 6:00 페이스", [(0, 1000, 420), (1000, 3000, 360)]),
        (4000, "워밍업 첫 1km 7:00, 마지막 1km 5:30 페이스", [(0, 1000, 420), (3000, 4000, 330)]),
        (6000, "처음 2km 6:30, 다음 2km 6:00, 마지막 2km 5:30 페이스", [(0, 2000, 390), (2000, 4000, 360), (4000, 6000, 330)]),
        (4000, "첫 1km 7:00, 그 다음 2km 6:00, 마지막 1km 5:30 페이스", [(0, 1000, 420), (1000, 3000, 360), (3000, 4000, 330)]),
        (5000, "2~3km 구간 6:00, 마지막 1km 5:30 페이스", [(2000, 3000, 360), (4000, 5000, 330)]),
        (6000, "첫 2km 7:00, 3~4km 6:30, 마지막 2km 6:00 페이스", [(0, 2000, 420), (3000, 4000, 390), (4000, 6000, 360)]),
        (3000, "처음 2km 6:30, 마지막 1km 5:30 페이스", [(0, 2000, 390), (2000, 3000, 330)]),
        (8000, "처음 3km 6:30, 다음 3km 6:00, 마지막 2km 5:30 페이스", [(0, 3000, 390), (3000, 6000, 360), (6000, 8000, 330)]),
        (10000, "첫 2km 7:00, 2~8km 6:30, 마지막 2km 6:00 페이스", [(0, 2000, 420), (2000, 8000, 390), (8000, 10000, 360)]),
    ]
    prefixes = [
        "오늘은 {d}km로 달릴게. {p}",
        "총 거리는 {d}km로 정했어. 구간별로 {p}.",
        "{d}km 코스를 만들고 싶어. {p}.",
        "전체 {d}km야. {p}.",
        "거리는 {d}km로 고정하고, {p}.",
    ]
    no_interval_phrases = [
        "오늘은 편하게 달리고 싶어",
        "구간을 나누지 말고 자연스럽게 뛰고 싶어",
        "일정한 리듬으로 부담 없이 달릴래",
        "속도를 따로 정하지 않고 컨디션에 맞춰 달릴게",
        "특별한 페이스 변화 없이 달리고 싶어",
    ]
    cases = []
    for idx, (distance, description, segments) in enumerate(patterns, 1):
        for variant, prefix in enumerate(prefixes, 1):
            case_id = f"PP-{idx:02d}-{variant}"
            cases.append({
                "case_id": case_id,
                "family_id": f"PP-{idx:02d}",
                "category": ("no_explicit_intervals" if not segments else "single_section" if len(segments) == 1 else "multi_section"),
                "language": "ko",
                "selected_distance_m": distance,
                "selected_pace_min_s": 360,
                "selected_pace_max_s": 390,
                "text": (
                    f"총 {distance / 1000:g}km로 달릴게. {no_interval_phrases[variant - 1]}"
                    if description is None
                    else prefix.format(d=f"{distance / 1000:g}", p=description)
                ),
                "expected": {
                    "distance_m": distance,
                    "pace_min_s": 360,
                    "pace_max_s": 390,
                    "segments": [
                        {"start_m": start, "end_m": end, "pace_s": pace}
                        for start, end, pace in segments
                    ],
                },
            })
    return cases


def briefing_cases():
    cases = [
        ("BR-01", 3000, 0, 0, 0, [], None, "short flat route; no crossings or hills"),
        ("BR-02", 5000, 42, 2, 4, [{"start_km": 2.0, "length_m": 300, "elevation_gain_m": 18}], None, "one moderate uphill"),
        ("BR-03", 7000, 95, 4, 7, [{"start_km": 1.5, "length_m": 450, "elevation_gain_m": 25}, {"start_km": 5.0, "length_m": 600, "elevation_gain_m": 31}], None, "two separated uphills"),
        ("BR-04", 4000, 16, 1, 2, [], "no_hills", "mostly flat note"),
        ("BR-05", 6000, 72, 6, 9, [{"start_km": 4.0, "length_m": 250, "elevation_gain_m": 12}], None, "many crossings and late uphill"),
        ("BR-06", 5000, None, 3, 5, [], None, "unknown total elevation"),
        ("BR-07", 2500, 20, 0, 1, [], "sloped_start", "sloped start note"),
        ("BR-08", 10000, 130, 8, 12, [{"start_km": 2.0, "length_m": 500, "elevation_gain_m": 35}, {"start_km": 7.5, "length_m": 400, "elevation_gain_m": 28}], None, "long route with hills"),
        ("BR-09", 3500, 0, 2, None, [], None, "crosswalk count unavailable"),
        ("BR-10", 5200, 33, 3, 6, [{"start_km": 0.8, "length_m": 200, "elevation_gain_m": 10}], None, "early uphill"),
        ("BR-11", 8000, 61, 0, 0, [], None, "zero signalized crossings"),
        ("BR-12", 4200, 48, 2, 3, [{"start_km": 1.0, "length_m": 220, "elevation_gain_m": 11}], None, "English output case"),
        ("BR-13", 2000, 8, 0, 0, [], "no_hills", "very short flat route"),
        ("BR-14", 15000, 210, 10, 16, [{"start_km": 3.0, "length_m": 700, "elevation_gain_m": 52}, {"start_km": 11.0, "length_m": 900, "elevation_gain_m": 64}], None, "long route with two substantial climbs"),
        ("BR-15", 6500, 55, 0, 8, [{"start_km": 2.5, "length_m": 350, "elevation_gain_m": 20}], None, "hill with no traffic lights"),
        ("BR-16", 4500, 12, 7, 0, [], None, "many lights and no crosswalks reported"),
        ("BR-17", 9000, 0, 1, 2, [], "no_hills", "zero elevation gain with flat note"),
        ("BR-18", 5500, 88, 5, 4, [{"start_km": 0.4, "length_m": 180, "elevation_gain_m": 14}, {"start_km": 4.2, "length_m": 500, "elevation_gain_m": 38}], None, "early and late climbs"),
        ("BR-19", 7500, 105, 3, 10, [{"start_km": 1.0, "length_m": 800, "elevation_gain_m": 48}], None, "long early climb"),
        ("BR-20", 3200, None, 0, None, [], None, "unknown elevation and crossing counts"),
        ("BR-21", 12000, 160, 9, 14, [{"start_km": 2.0, "length_m": 450, "elevation_gain_m": 32}, {"start_km": 6.0, "length_m": 550, "elevation_gain_m": 44}, {"start_km": 10.0, "length_m": 300, "elevation_gain_m": 24}], None, "three climbs across a long route"),
        ("BR-22", 5000, 25, 4, 5, [{"start_km": 4.3, "length_m": 250, "elevation_gain_m": 15}], None, "mostly flat with a late short climb"),
        ("BR-23", 6800, 70, 2, 11, [{"start_km": 3.1, "length_m": 650, "elevation_gain_m": 41}], None, "few lights and many crosswalks"),
        ("BR-24", 2800, 35, 1, 2, [{"start_km": 0.2, "length_m": 300, "elevation_gain_m": 25}], "sloped_start", "steep start on a short route"),
        ("BR-25", 10500, 118, 12, 6, [{"start_km": 5.0, "length_m": 1000, "elevation_gain_m": 60}], None, "long sustained climb and many lights"),
        ("BR-26", 4000, 5, None, 3, [], None, "traffic light count unavailable"),
        ("BR-27", 8200, 92, 6, 8, [{"start_km": 1.2, "length_m": 300, "elevation_gain_m": 16}, {"start_km": 3.8, "length_m": 450, "elevation_gain_m": 29}, {"start_km": 6.5, "length_m": 250, "elevation_gain_m": 18}], None, "three short separated climbs"),
        ("BR-28", 6200, 44, 0, 7, [{"start_km": 2.0, "length_m": 500, "elevation_gain_m": 28}], None, "one climb and no traffic lights"),
        ("BR-29", 14000, None, 11, 18, [{"start_km": 4.0, "length_m": 600, "elevation_gain_m": 37}], None, "long route with incomplete total elevation"),
        ("BR-30", 3600, 18, 3, 4, [], "no_hills", "short route with no mapped uphill segments"),
        ("BR-31", 9800, 145, 5, 12, [{"start_km": 0.8, "length_m": 400, "elevation_gain_m": 30}, {"start_km": 8.0, "length_m": 750, "elevation_gain_m": 55}], None, "climbs near route start and finish"),
        ("BR-32", 7200, 66, 8, 2, [{"start_km": 3.5, "length_m": 400, "elevation_gain_m": 27}], None, "many lights and few crosswalks"),
        ("BR-33", 5100, 0, 0, 0, [], None, "all crossing counts and elevation are zero"),
        ("BR-34", 11500, 185, 4, 15, [{"start_km": 2.2, "length_m": 900, "elevation_gain_m": 70}, {"start_km": 8.2, "length_m": 650, "elevation_gain_m": 45}], None, "large elevation with two climbs"),
        ("BR-35", 4300, 27, 2, 5, [{"start_km": 2.8, "length_m": 280, "elevation_gain_m": 17}], None, "climb in final third"),
        ("BR-36", 8700, 74, 7, 9, [{"start_km": 1.7, "length_m": 520, "elevation_gain_m": 33}], "sloped_start", "sloped start and later mapped uphill"),
        ("BR-37", 3000, None, 0, 1, [], "no_hills", "short route with unknown elevation"),
        ("BR-38", 13200, 205, 13, 20, [{"start_km": 1.5, "length_m": 450, "elevation_gain_m": 32}, {"start_km": 5.0, "length_m": 1200, "elevation_gain_m": 86}, {"start_km": 10.5, "length_m": 500, "elevation_gain_m": 35}], None, "long hilly route with many crossings"),
        ("BR-39", 5700, 39, 1, 0, [{"start_km": 1.0, "length_m": 240, "elevation_gain_m": 13}], None, "one light and zero crosswalks"),
        ("BR-40", 7600, 81, 4, 6, [{"start_km": 2.0, "length_m": 300, "elevation_gain_m": 20}, {"start_km": 5.8, "length_m": 600, "elevation_gain_m": 39}], None, "two separated climbs"),
    ]
    result = []
    for row in cases:
        case_id, distance, gain, lights, crosswalks, hills, note, title = row
        result.append({
            "case_id": case_id,
            "title": title,
            "language": "en" if case_id in {"BR-12", "BR-20", "BR-33"} else "ko",
            "route_features": {
                "distance_m": distance,
                "total_elevation_gain_m": gain,
                "traffic_light_count": lights,
                "crosswalk_count": crosswalks,
                "uphill_segments": hills,
                "terrain_note": note,
            },
            "required_facts": {
                "distance_m": distance,
                "traffic_light_count": lights,
                "total_elevation_gain_m": gain,
                "uphill_segments": hills,
                "terrain_note": note,
            },
        })
    return result


def _coordinate(base_lat, base_lon, distance_m, case_index):
    # Synthetic, near-Seoul-looking track coordinates. They are generated, not recorded GPS.
    # Piecewise headings make the mock path less like a straight line; distance_m remains authoritative.
    bearing_deg = [10, 28, -8, 17][(int(distance_m // 500) + case_index) % 4]
    rad = math.radians(bearing_deg)
    north = distance_m * math.cos(rad)
    east = distance_m * math.sin(rad)
    lat = base_lat + north / 111_320
    lon = base_lon + east / (111_320 * math.cos(math.radians(base_lat)))
    return round(lat, 6), round(lon, 6)


def _timeline(paces, index):
    base_lat = 37.5 + (index % 5) * 0.01
    base_lon = 127.0 + (index % 7) * 0.01
    rows = []
    elapsed = 0
    for km_index, pace in enumerate(paces):
        for step in range(5):
            if km_index and step == 0:
                continue
            distance_m = km_index * 1000 + step * 250
            sample_elapsed = sum(paces[:km_index]) + int(round(pace * step / 4))
            lat, lon = _coordinate(base_lat, base_lon, distance_m, index)
            rows.append({
                "elapsed_s": sample_elapsed,
                "distance_m": distance_m,
                "latitude": lat,
                "longitude": lon,
                "speed_kmh": round(3600 / pace, 2) if step else None,
            })
    return rows


def coaching_cases():
    specs = [
        ("steady_on_target", [372, 368, 371], "time", "good", 350, 380, [], "3개 구간 목표 안에서 안정적으로 달림"),
        ("steady_finish_priority", [390, 395, 398], "finish", "good", 360, 390, [], "완주 우선이며 약간 느리지만 안정적"),
        ("slowing_finish_priority", [390, 420, 450], "finish", "good", 360, 390, [], "완주가 우선이고 페이스가 계속 느려짐"),
        ("slowing_time_focus", [370, 405, 430], "time", "good", 360, 390, [], "기록 단축 목표인데 최근 페이스 저하"),
        ("low_condition", [400, 420, 430], "finish", "low", 390, 420, [], "컨디션이 좋지 않고 완주 우선"),
        ("negative_split", [410, 395, 380], "time", "good", 350, 380, [], "점진적으로 페이스가 빨라짐"),
        ("variable_pace", [350, 420, 365], "time", "good", 360, 390, [], "페이스 변동이 큼"),
        ("fast_of_target", [330, 340, 345], "finish", "good", 360, 390, [], "목표보다 빠르게 달림, 완주 우선"),
        ("uphill_soon", [375, 380, 390], "finish", "good", 370, 400, [{"distance_ahead_m": 180, "length_m": 350}], "180m 앞에 350m 오르막"),
        ("long_uphill_soon", [390, 400, 410], "finish", "low", 380, 410, [{"distance_ahead_m": 90, "length_m": 700}], "90m 앞에 긴 오르막"),
        ("no_plan_steady", [370, 372, 371], None, "good", None, None, [], "자유 달리기, 목표 없음"),
        ("no_plan_fading", [360, 395, 430], None, "good", None, None, [], "자유 달리기, 페이스가 느려짐"),
        ("next_segment_faster", [390, 385, 380], "time", "good", 360, 390, [], "다음 구간 목표가 이전보다 빠름"),
        ("interval_recovery_next", [385, 350, 400, 345], "time", "good", 390, 420, [], "빠른 구간 다음 회복 구간"),
        ("very_slow_with_distance_left", [430, 440, 450], "finish", "low", 420, 450, [], "느리지만 남은 거리가 많고 완주 우선"),
        ("consistent_easy_effort", [420, 418, 421, 419], "finish", "good", 410, 440, [], "편안하고 일관된 페이스"),
        ("hill_and_fading", [380, 405, 430], "finish", "good", 390, 420, [{"distance_ahead_m": 250, "length_m": 500}], "페이스 저하와 오르막 예정"),
        ("last_split_fast_time_focus", [390, 380, 350], "time", "good", 350, 380, [], "마지막 구간에서 목표 범위 안으로 빨라짐"),
        ("four_km_fade_with_hill", [370, 395, 425, 445], "finish", "good", 390, 420, [{"distance_ahead_m": 300, "length_m": 450}], "페이스가 점차 느려지고 300m 앞에 오르막"),
        ("steady_below_target_finish", [405, 408, 410, 407], "finish", "good", 370, 400, [], "목표보다 느리지만 일정하게 완주 우선"),
        ("steady_below_target_time", [405, 408, 410, 407], "time", "good", 370, 400, [], "목표보다 느리고 기록 단축이 우선"),
        ("short_remaining_distance", [380, 395, 420, 430], "finish", "good", 390, 420, [], "완주까지 1km 남은 시점에서 페이스가 하락"),
        ("long_remaining_distance", [380, 395, 420], "finish", "good", 390, 420, [], "완주까지 7km 남은 초반에 페이스가 하락"),
        ("no_plan_hill_approaching", [390, 395, 400], None, "good", None, None, [{"distance_ahead_m": 120, "length_m": 600}], "자유 달리기이며 120m 앞에 긴 오르막"),
        ("low_condition_fast_pace", [340, 350, 355], "finish", "low", 360, 390, [], "컨디션이 낮은데 목표보다 빠르게 달림"),
        ("low_condition_hill_and_fade", [400, 425, 450, 460], "finish", "low", 420, 450, [{"distance_ahead_m": 80, "length_m": 800}], "컨디션 저하와 페이스 하락, 가까운 긴 오르막"),
        ("pace_surge_then_drop", [360, 330, 430, 390], "time", "good", 360, 390, [], "중간에 급격한 페이스 변화가 있음"),
        ("progressive_negative_split_finish", [430, 415, 400, 385], "finish", "good", 380, 410, [], "완주 우선으로 점진적으로 빨라짐"),
        ("progressive_negative_split_time", [430, 415, 400, 385], "time", "good", 370, 400, [], "기록 우선으로 점진적으로 빨라짐"),
        ("target_changes_to_recovery", [360, 355, 350], "time", "good", 410, 440, [], "다음 구간 목표가 빠른 구간에서 회복 페이스로 바뀜"),
        ("target_changes_to_faster", [420, 415, 410], "time", "good", 360, 390, [], "다음 구간 목표가 느린 구간에서 빠른 구간으로 바뀜"),
        ("hill_ahead_after_fast_splits", [345, 350, 355], "finish", "good", 360, 390, [{"distance_ahead_m": 150, "length_m": 500}], "목표보다 빠르게 달렸고 오르막이 가까움"),
        ("hill_ahead_after_slow_splits", [430, 440, 450], "finish", "good", 390, 420, [{"distance_ahead_m": 200, "length_m": 400}], "목표보다 느린 흐름과 오르막 예정"),
        ("no_plan_variable_pace", [350, 420, 365, 430], None, "good", None, None, [], "자유 달리기 중 페이스가 크게 변함"),
        ("no_plan_low_condition", [410, 420, 430], None, "low", None, None, [], "자유 달리기이며 컨디션이 낮음"),
        ("six_km_consistent_target", [375, 372, 378, 374, 376, 373], "time", "good", 360, 390, [], "6개 구간 동안 안정적으로 목표 안에 있음"),
        ("six_km_fading_finish", [370, 380, 395, 410, 430, 450], "finish", "good", 390, 420, [], "긴 구간 동안 페이스가 점차 느려짐"),
        ("six_km_fading_time", [370, 380, 395, 410, 430, 450], "time", "good", 390, 420, [], "기록 우선이지만 장거리 페이스가 저하됨"),
        ("two_km_early_coaching", [380, 390], "finish", "good", 370, 400, [], "초반 2km 진행 시점의 코칭"),
        ("late_run_low_condition", [380, 390, 405, 420, 440], "finish", "low", 390, 420, [], "후반부 컨디션 저하와 페이스 하락"),
    ]
    scenarios = []
    remaining_km_by_scenario = {"short_remaining_distance": 1, "long_remaining_distance": 7}
    for i, (key, paces, focus, condition, lo, hi, hills, note) in enumerate(specs, 1):
        total_m = (len(paces) + remaining_km_by_scenario.get(key, 2)) * 1000
        pace_segments = []
        if lo is not None:
            # The current target is uniform unless this is the explicitly changing-target case.
            pace_segments = [{"start_m": 0, "end_m": total_m, "pace_min_s": lo, "pace_max_s": hi}]
            if key == "next_segment_faster":
                pace_segments = [
                    {"start_m": 0, "end_m": 3000, "pace_min_s": 390, "pace_max_s": 420},
                    {"start_m": 3000, "end_m": total_m, "pace_min_s": 360, "pace_max_s": 390},
                ]
            elif key == "interval_recovery_next":
                pace_segments = [
                    {"start_m": 0, "end_m": 3000, "pace_min_s": 330, "pace_max_s": 360},
                    {"start_m": 3000, "end_m": total_m, "pace_min_s": 390, "pace_max_s": 420},
                ]
            elif key == "target_changes_to_recovery":
                pace_segments = [
                    {"start_m": 0, "end_m": 3000, "pace_min_s": 350, "pace_max_s": 380},
                    {"start_m": 3000, "end_m": total_m, "pace_min_s": lo, "pace_max_s": hi},
                ]
            elif key == "target_changes_to_faster":
                pace_segments = [
                    {"start_m": 0, "end_m": 3000, "pace_min_s": 410, "pace_max_s": 440},
                    {"start_m": 3000, "end_m": total_m, "pace_min_s": lo, "pace_max_s": hi},
                ]
        scenarios.append({
            "case_id": f"LC-{i:02d}",
            "scenario": key,
            "scenario_note": note,
            "language": "ko",
            "completed_km": len(paces),
            "distance_m": len(paces) * 1000,
            "elapsed_s": sum(paces),
            "split_paces_s": paces,
            "plan": None if lo is None else {
                "distance_m": total_m,
                "pace_min_s": lo,
                "pace_max_s": hi,
                "pace_segments": pace_segments,
                "focus": focus,
                "condition": condition,
                "coach_note": note[:60],
            },
            "next_target_pace_min_s": lo,
            "next_target_pace_max_s": hi,
            "upcoming_hills": hills,
            "gps_timeline": _timeline(paces, i),
        })
    return scenarios


def save(name, value):
    ROOT.mkdir(parents=True, exist_ok=True)
    (ROOT / name).write_text(json.dumps(value, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")


if __name__ == "__main__":
    save("pace_plan_cases.json", pace_cases())
    save("briefing_cases.json", briefing_cases())
    save("live_coaching_cases.json", coaching_cases())
    print("Wrote 100 pace-plan, 40 briefing and 40 coaching scenarios; no external calls made.")
