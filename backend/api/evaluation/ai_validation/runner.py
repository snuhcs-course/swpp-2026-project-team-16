"""Reproducible AI validation for RunTime's pace planner, briefing and live coach.

Run from the backend directory. No model call occurs unless --call or --judge is set.
Outputs are appended after each case so interrupted runs can be resumed safely.
"""

from __future__ import annotations

import argparse
import csv
import json
import math
import os
import statistics
import time
from pathlib import Path

from dotenv import load_dotenv

from api.route_algorithm.briefing import (
    RouteFeatures,
    UphillSegment,
    build_briefing_prompt,
    fallback_briefing,
    generate_briefing,
)
from api.route_algorithm.llm import LLMError, generate_text
from api.services.live_run_coach import generate_live_coaching, validate_live_coach_request
from api.services.run_coach import (
    RUN_TYPES,
    RunningStyle,
    _json_object,
    _pace_segments_from_goal,
    build_goal_prompt,
    plan_from_goal,
)


HERE = Path(__file__).resolve().parent
FIXTURES = HERE / "fixtures"
RUBRIC_PATH = HERE / "rubric.json"
DIMENSIONS = {
    "briefing": list(json.loads(RUBRIC_PATH.read_text(encoding="utf-8"))["briefing"]["dimensions"]),
    "coaching": list(json.loads(RUBRIC_PATH.read_text(encoding="utf-8"))["coaching"]["dimensions"]),
}


def read_json(path):
    return json.loads(Path(path).read_text(encoding="utf-8"))


def append_jsonl(path, item):
    path.parent.mkdir(parents=True, exist_ok=True)
    with path.open("a", encoding="utf-8") as file:
        file.write(json.dumps(item, ensure_ascii=False) + "\n")
        file.flush()


def read_jsonl(path):
    if not path.exists():
        return []
    rows = []
    for line in path.read_text(encoding="utf-8").splitlines():
        if line.strip():
            try:
                rows.append(json.loads(line))
            except json.JSONDecodeError:
                # A torn final line from a forced shutdown is ignored; earlier records remain usable.
                continue
    return rows


def _write_csv(path, rows, fieldnames):
    path.parent.mkdir(parents=True, exist_ok=True)
    with path.open("w", newline="", encoding="utf-8-sig") as file:
        writer = csv.DictWriter(file, fieldnames=fieldnames, extrasaction="ignore")
        writer.writeheader()
        for row in rows:
            writer.writerow({
                key: json.dumps(value, ensure_ascii=False) if isinstance(value, (dict, list)) else value
                for key, value in row.items()
            })


def _run_llm(prompt, timeout, model=None):
    kwargs = {"timeout": timeout, "retries": 0}
    if model:
        kwargs["model"] = model
    return generate_text(prompt, **kwargs)


def _parse_model_plan(raw, case):
    distance = case["selected_distance_m"]
    data = _json_object(raw)
    if data.get("run_type") not in RUN_TYPES:
        raise ValueError("invalid run_type")
    distance_km = data.get("distance_km")
    if distance_km is not None and (
        isinstance(distance_km, bool) or not isinstance(distance_km, (int, float))
    ):
        raise ValueError("invalid distance_km")
    explicit_pace = data.get("explicit_pace_s")
    if explicit_pace is not None and (
        isinstance(explicit_pace, bool) or not isinstance(explicit_pace, int)
    ):
        raise ValueError("invalid explicit_pace_s")
    # Validate the model's actual response shape (km fields), then score the
    # production-normalized plan, whose user-selected distance is authoritative.
    _pace_segments_from_goal(data.get("pace_segments", []), distance)
    return data


def score_plan(case, plan, parse_ok):
    expected = case["expected"]
    predicted = plan.get("pace_segments", [])
    expected_segments = expected["segments"]
    count_exact = len(predicted) == len(expected_segments)
    matched = min(len(predicted), len(expected_segments))
    boundary_ok = []
    pace_ok = []
    boundary_errors = []
    pace_errors = []
    for index in range(matched):
        gold = expected_segments[index]
        actual = predicted[index]
        start_error = abs(actual["start_m"] - gold["start_m"])
        end_error = abs(actual["end_m"] - gold["end_m"])
        pace_error = abs(round((actual["pace_min_s"] + actual["pace_max_s"]) / 2) - gold["pace_s"])
        boundary_errors.extend((start_error, end_error))
        pace_errors.append(pace_error)
        boundary_ok.append(start_error <= 100 and end_error <= 100)
        pace_ok.append(pace_error <= 15)
    distance_exact = plan.get("distance_m") == expected["distance_m"]
    selected_range_exact = (
        plan.get("pace_min_s") == expected["pace_min_s"]
        and plan.get("pace_max_s") == expected["pace_max_s"]
    )
    boundary_all = count_exact and len(boundary_ok) == len(expected_segments) and all(boundary_ok)
    pace_all = count_exact and len(pace_ok) == len(expected_segments) and all(pace_ok)
    full_pass = bool(parse_ok and distance_exact and selected_range_exact and count_exact and boundary_all and pace_all)
    return {
        "distance_exact": distance_exact,
        "selected_pace_range_exact": selected_range_exact,
        "segment_count_exact": count_exact,
        "boundary_within_100m": boundary_all,
        "pace_center_within_15s": pace_all,
        "boundary_mae_m": round(statistics.mean(boundary_errors), 1) if boundary_errors else None,
        "pace_center_mae_s": round(statistics.mean(pace_errors), 1) if pace_errors else None,
        "valid_model_json": bool(parse_ok),
        "case_pass": full_pass,
    }


def _load_plan_cases():
    return read_json(FIXTURES / "pace_plan_cases.json")


def _run_plan_case(case, timeout):
    style = RunningStyle(comfortable_pace_s=390, weekly_runs=3)
    prompt = build_goal_prompt(
        case["text"], style, case["language"], case["selected_distance_m"],
        case["selected_pace_min_s"], case["selected_pace_max_s"],
    )
    started = time.monotonic()
    raw = _run_llm(prompt, timeout)
    latency = round(time.monotonic() - started, 3)
    parse_ok = True
    try:
        _parse_model_plan(raw, case)
    except (ValueError, TypeError, KeyError):
        parse_ok = False
    # Use the production post-processing path on the exact same model response.
    plan = plan_from_goal(
        case["text"], style, case["selected_distance_m"], case["language"],
        llm=lambda _prompt: raw,
        pace_min_s=case["selected_pace_min_s"],
        pace_max_s=case["selected_pace_max_s"],
    )
    return {
        "feature": "pace",
        "case_id": case["case_id"],
        "family_id": case["family_id"],
        "category": case["category"],
        "status": "ok",
        "input": {"text": case["text"], "selected_distance_m": case["selected_distance_m"]},
        "expected": case["expected"],
        "raw_response": raw,
        "plan": plan,
        "metrics": score_plan(case, plan, parse_ok),
        "latency_s": latency,
    }


def _features(case):
    data = case["route_features"]
    return RouteFeatures(
        distance_m=data["distance_m"],
        total_elevation_gain_m=data["total_elevation_gain_m"],
        traffic_light_count=data["traffic_light_count"],
        crosswalk_count=data["crosswalk_count"],
        uphill_segments=[UphillSegment(**item) for item in data["uphill_segments"]],
        terrain_note=data["terrain_note"],
    )


def _split_paces_from_timeline(timeline):
    """Derive completed-km paces from the synthetic distance/time GPS samples."""
    if not isinstance(timeline, list) or not timeline:
        raise ValueError("GPS timeline is empty")
    samples = {}
    for point in timeline:
        distance = point.get("distance_m")
        elapsed = point.get("elapsed_s")
        if isinstance(distance, int) and distance % 1000 == 0 and isinstance(elapsed, int):
            samples[distance] = elapsed
    last_distance = max(samples)
    paces = []
    for boundary in range(1000, last_distance + 1, 1000):
        before, after = samples.get(boundary - 1000), samples.get(boundary)
        if before is None or after is None or after <= before:
            raise ValueError(f"GPS timeline has a missing or invalid {boundary}m split")
        paces.append(after - before)
    if not paces:
        raise ValueError("GPS timeline contains no completed kilometer")
    return paces


def _run_briefing_case(case, timeout):
    features = _features(case)
    prompt = build_briefing_prompt(features, case["language"])
    started = time.monotonic()
    raw = _run_llm(prompt, timeout)
    latency = round(time.monotonic() - started, 3)
    text = generate_briefing(features, case["language"], llm=lambda _prompt: raw)
    fallback = fallback_briefing(features, case["language"])
    return {
        "feature": "briefing",
        "case_id": case["case_id"],
        "title": case["title"],
        "status": "ok",
        "input": case["route_features"],
        "required_facts": case["required_facts"],
        "raw_response": raw,
        "output": text,
        "fallback_used": text == fallback,
        "latency_s": latency,
    }


def _run_coaching_case(case, timeout):
    split_paces = _split_paces_from_timeline(case["gps_timeline"])
    if split_paces != case["split_paces_s"]:
        raise ValueError(f"GPS timeline paces do not match fixture labels: {case['case_id']}")
    payload = {
        "completed_km": case["completed_km"],
        "distance_m": case["distance_m"],
        "elapsed_s": case["elapsed_s"],
        "split_paces_s": split_paces,
        "plan": case["plan"],
        "next_target_pace_min_s": case["next_target_pace_min_s"],
        "next_target_pace_max_s": case["next_target_pace_max_s"],
        "upcoming_hills": case["upcoming_hills"],
    }
    context, error = validate_live_coach_request(payload)
    if error:
        raise ValueError(f"invalid fixture {case['case_id']}: {error}")
    from api.services.live_run_coach import build_live_coach_prompt
    prompt = build_live_coach_prompt(context, case["language"])
    started = time.monotonic()
    raw = _run_llm(prompt, timeout)
    latency = round(time.monotonic() - started, 3)
    output = generate_live_coaching(context, case["language"], llm=lambda _prompt: raw)
    compact = {key: value for key, value in payload.items() if key != "plan"}
    compact["plan"] = case["plan"]
    return {
        "feature": "coaching",
        "case_id": case["case_id"],
        "scenario": case["scenario"],
        "scenario_note": case["scenario_note"],
        "status": "ok",
        "input": compact,
        "gps_sample_count": len(case["gps_timeline"]),
        "gps_timeline": case["gps_timeline"],
        "raw_response": raw,
        "output": output,
        "latency_s": latency,
    }


def _selected_cases(feature, family_id=None):
    filename = {
        "pace": "pace_plan_cases.json",
        "briefing": "briefing_cases.json",
        "coaching": "live_coaching_cases.json",
    }[feature]
    cases = read_json(FIXTURES / filename)
    if family_id:
        cases = [case for case in cases if case.get("family_id") == family_id]
    return cases


def _write_feature_csv(feature, rows, output_dir):
    if feature == "pace":
        fields = ["feature", "case_id", "family_id", "category", "status", "selected_distance_m", "expected_distance_m", "actual_distance_m", "expected_segments", "actual_segments", "distance_exact", "selected_pace_range_exact", "segment_count_exact", "boundary_within_100m", "pace_center_within_15s", "case_pass", "valid_model_json", "boundary_mae_m", "pace_center_mae_s", "latency_s", "raw_response", "error"]
        flat_rows = []
        for row in rows:
            metrics, plan = row.get("metrics", {}), row.get("plan", {})
            flat_rows.append({
                **row,
                "selected_distance_m": (row.get("input") or {}).get("selected_distance_m"),
                "expected_distance_m": (row.get("expected") or {}).get("distance_m"),
                "actual_distance_m": plan.get("distance_m"),
                "expected_segments": (row.get("expected") or {}).get("segments"),
                "actual_segments": plan.get("pace_segments"),
                **metrics,
            })
    else:
        fields = ["feature", "case_id", "title", "scenario", "scenario_note", "status", "input", "required_facts", "output", "fallback_used", "latency_s", "gps_sample_count", "error"]
        flat_rows = rows
    _write_csv(output_dir / f"{feature}_results.csv", flat_rows, fields)


def _write_judge_csv(feature, rows, output_dir):
    fields = ["feature", "case_id", "status", *DIMENSIONS[feature], "critical_failure", "critical_failure_reason", "latency_s", "error"]
    flattened = []
    for row in rows:
        scores = row.get("scores", {})
        dimensions = scores.get("dimensions", {})
        flattened.append({
            "feature": feature,
            "case_id": row.get("case_id"),
            "status": row.get("status"),
            **{name: (dimensions.get(name) or {}).get("score", "") for name in DIMENSIONS[feature]},
            "critical_failure": (scores.get("critical_failure") or {}).get("found", ""),
            "critical_failure_reason": (scores.get("critical_failure") or {}).get("reason", ""),
            "latency_s": row.get("latency_s", ""),
            "error": row.get("error", ""),
        })
    _write_csv(output_dir / f"{feature}_judge_results.csv", flattened, fields)


def _aggregate_pace(rows):
    successful = [row for row in rows if row.get("status") == "ok"]
    metrics = [row["metrics"] for row in successful]
    families = {}
    for row in successful:
        families.setdefault(row.get("family_id", ""), []).append(row["metrics"])
    metric_keys = ["distance_exact", "selected_pace_range_exact", "segment_count_exact", "boundary_within_100m", "pace_center_within_15s", "case_pass", "valid_model_json"]
    summary = {"n_total": len(rows), "n_success": len(successful), "n_errors": len(rows) - len(successful)}
    for key in metric_keys:
        summary[f"{key}_rate"] = round(sum(bool(item[key]) for item in metrics) / len(metrics), 4) if metrics else None
    summary["boundary_mae_m"] = round(statistics.mean([m["boundary_mae_m"] for m in metrics if m["boundary_mae_m"] is not None]), 2) if metrics else None
    summary["pace_center_mae_s"] = round(statistics.mean([m["pace_center_mae_s"] for m in metrics if m["pace_center_mae_s"] is not None]), 2) if metrics else None
    family_pass_rates = [sum(bool(m["case_pass"]) for m in values) / len(values) for values in families.values() if values]
    summary["macro_family_case_pass_rate"] = round(statistics.mean(family_pass_rates), 4) if family_pass_rates else None
    latencies = [row["latency_s"] for row in successful if row.get("latency_s") is not None]
    summary["median_latency_s"] = round(statistics.median(latencies), 3) if latencies else None
    summary["p95_latency_s"] = _percentile(latencies, 0.95)
    summary["completed_call_under_10s_rate"] = round(sum(value <= 10 for value in latencies) / len(latencies), 4) if latencies else None
    summary["completed_call_under_15s_rate"] = round(sum(value <= 15 for value in latencies) / len(latencies), 4) if latencies else None
    return summary


def _percentile(values, quantile):
    if not values:
        return None
    ordered = sorted(values)
    index = max(0, min(len(ordered) - 1, math.ceil(quantile * len(ordered)) - 1))
    return round(ordered[index], 3)


def _score_judge_output(raw, feature):
    data = _json_object(raw)
    dimensions = DIMENSIONS[feature]
    scores = data.get("scores", data)
    normalized = {}
    for dimension in dimensions:
        item = scores.get(dimension)
        if isinstance(item, int):
            score, reason = item, ""
        elif isinstance(item, dict):
            score, reason = item.get("score"), item.get("reason", "")
        else:
            raise ValueError(f"Missing judge dimension: {dimension}")
        if isinstance(score, bool) or not isinstance(score, int) or not 1 <= score <= 5:
            raise ValueError(f"Invalid judge score for {dimension}")
        normalized[dimension] = {"score": score, "reason": str(reason)[:400]}
    critical = data.get("critical_failure", {})
    if isinstance(critical, bool):
        critical_found, critical_reason = critical, ""
    elif isinstance(critical, dict) and isinstance(critical.get("found"), bool):
        critical_found, critical_reason = critical["found"], str(critical.get("reason", ""))[:400]
    else:
        raise ValueError("Judge must return critical_failure.found as a boolean")
    return {"dimensions": normalized, "critical_failure": {"found": critical_found, "reason": critical_reason}}


def _judge_prompt(feature, result, rubric):
    dimensions = rubric[feature]["dimensions"]
    system = (
        "You are an independent evaluator for an AI running app. Score the generated text using only the supplied facts and rubric. "
        "Return JSON only: {\"scores\": {dimension_key: {\"score\": integer 1-5, \"reason\": short string}}, "
        "\"critical_failure\": {\"found\": boolean, \"reason\": short string}}. "
        "Do not infer missing facts. Do not see or guess human ratings. Be strict and consistent."
    )
    if feature == "briefing":
        context = {"route_features": result.get("input"), "required_facts": result.get("required_facts")}
    else:
        context = result.get("input")
    user = {
        "feature": feature,
        "scenario_id": result.get("case_id"),
        "known_context": context,
        "generated_output": result.get("output"),
        "rubric_scale": rubric["scale"],
        "dimensions": dimensions,
        "critical_failures": rubric[feature].get("critical_failures", []),
    }
    return {"system": system, "user": json.dumps(user, ensure_ascii=False)}


def run_validation(args):
    load_dotenv()
    features = ["briefing", "coaching"] if args.judge and args.feature == "all" else (["pace", "briefing", "coaching"] if args.feature == "all" else [args.feature])
    out_dir = Path(args.output_dir).resolve()
    out_dir.mkdir(parents=True, exist_ok=True)
    if not os.getenv("GOOGLE_API_KEY"):
        raise SystemExit("GOOGLE_API_KEY is missing. Set it in backend/.env before using --call or --judge.")

    if args.judge:
        if args.feature == "pace":
            raise SystemExit("The pace planner is scored against gold cases; AI judging is only for briefing and coaching.")
        rubric = read_json(RUBRIC_PATH)
        estimated_judges = sum(
            min(args.limit, sum(item.get("status") == "ok" for item in read_jsonl(out_dir / f"{feature}_results.jsonl")))
            for feature in features
        )
        if estimated_judges > 25 and not args.confirm_large:
            raise SystemExit(f"This judge run can make {estimated_judges} LLM calls. Re-run with --confirm-large to proceed.")
        for feature in features:
            source = out_dir / f"{feature}_results.jsonl"
            if not source.exists():
                raise SystemExit(f"Missing {source}. Generate outputs first with --call.")
            existing = read_jsonl(out_dir / f"{feature}_judge.jsonl")
            done = {item["case_id"] for item in existing if item.get("status") == "ok"}
            results = [item for item in read_jsonl(source) if item.get("status") == "ok" and item["case_id"] not in done]
            if args.limit is not None:
                results = results[:args.limit]
            for index, result in enumerate(results):
                started = time.monotonic()
                try:
                    prompt = _judge_prompt(feature, result, rubric)
                    raw = _run_llm(prompt, args.timeout_seconds, args.judge_model or os.getenv("GEMINI_JUDGE_MODEL"))
                    row = {
                        "feature": feature,
                        "case_id": result["case_id"],
                        "status": "ok",
                        "scores": _score_judge_output(raw, feature),
                        "raw_response": raw,
                        "latency_s": round(time.monotonic() - started, 3),
                    }
                except Exception as error:
                    row = {"feature": feature, "case_id": result["case_id"], "status": "error", "error": f"{type(error).__name__}: {error}"}
                append_jsonl(out_dir / f"{feature}_judge.jsonl", row)
                detail = f" — {row['error']}" if row.get("error") else ""
                print(f"[{feature} judge {index + 1}/{len(results)}] {result['case_id']}: {row['status']}{detail}", flush=True)
                if args.sleep_seconds > 0:
                    time.sleep(args.sleep_seconds)
            _write_judge_csv(feature, read_jsonl(out_dir / f"{feature}_judge.jsonl"), out_dir)
        return

    if not args.call:
        raise SystemExit("Set --call to generate model outputs, or --judge to score saved outputs.")
    total_requested = sum(len(_selected_cases(feature, args.family_id if feature == "pace" else None)) for feature in features)
    effective = sum(min(args.limit, len(_selected_cases(feature, args.family_id if feature == "pace" else None))) if args.limit is not None else len(_selected_cases(feature, args.family_id if feature == "pace" else None)) for feature in features)
    if effective > 25 and not args.confirm_large:
        raise SystemExit(f"This run can make {effective} LLM calls. Re-run with --confirm-large to proceed; a 10-second gap alone takes at least {(effective - 1) * args.sleep_seconds}s.")
    for feature in features:
        all_cases = _selected_cases(feature, args.family_id if feature == "pace" else None)
        existing = read_jsonl(out_dir / f"{feature}_results.jsonl")
        done = {item["case_id"] for item in existing if item.get("status") == "ok"} if args.resume else set()
        cases = [case for case in all_cases if case["case_id"] not in done]
        if args.limit is not None:
            cases = cases[:args.limit]
        rows = []
        evaluator = {"pace": _run_plan_case, "briefing": _run_briefing_case, "coaching": _run_coaching_case}[feature]
        for index, case in enumerate(cases):
            try:
                row = evaluator(case, args.timeout_seconds)
            except Exception as error:
                row = {"feature": feature, "case_id": case["case_id"], "status": "error", "error": f"{type(error).__name__}: {error}"}
            append_jsonl(out_dir / f"{feature}_results.jsonl", row)
            rows.append(row)
            detail = f" — {row['error']}" if row.get("error") else ""
            print(f"[{feature} {index + 1}/{len(cases)}] {case['case_id']}: {row['status']}" + (f" ({row.get('latency_s')}s)" if row.get("latency_s") else "") + detail, flush=True)
            if args.sleep_seconds > 0:
                time.sleep(args.sleep_seconds)
        complete = read_jsonl(out_dir / f"{feature}_results.jsonl")
        _write_feature_csv(feature, complete, out_dir)
        if feature == "pace":
            summary = _aggregate_pace(complete)
            (out_dir / "pace_metrics.json").write_text(json.dumps(summary, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
            print("Pace plan metric summary:")
            print(json.dumps(summary, ensure_ascii=False, indent=2))
        else:
            latencies = [item["latency_s"] for item in complete if item.get("status") == "ok" and item.get("latency_s") is not None]
            summary = {
                "feature": feature,
                "n_total": len(complete),
                "n_success": sum(item.get("status") == "ok" for item in complete),
                "n_errors": sum(item.get("status") != "ok" for item in complete),
                "fallback_count": sum(item.get("fallback_used", False) for item in complete),
                "median_latency_s": round(statistics.median(latencies), 3) if latencies else None,
                "p95_latency_s": _percentile(latencies, 0.95),
                "completed_call_under_10s_rate": round(sum(value <= 10 for value in latencies) / len(latencies), 4) if latencies else None,
                "completed_call_under_15s_rate": round(sum(value <= 15 for value in latencies) / len(latencies), 4) if latencies else None,
            }
            (out_dir / f"{feature}_metrics.json").write_text(json.dumps(summary, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
            print(json.dumps(summary, ensure_ascii=False, indent=2))


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--feature", choices=["pace", "briefing", "coaching", "all"], required=True)
    mode = parser.add_mutually_exclusive_group(required=True)
    mode.add_argument("--call", action="store_true", help="Call the production Gemini integration for scenarios.")
    mode.add_argument("--judge", action="store_true", help="LLM-score saved briefing/coaching outputs with the rubric.")
    parser.add_argument("--limit", type=int, default=10, help="Maximum calls per selected feature in this batch (default: 10).")
    parser.add_argument("--sleep-seconds", type=float, default=10, help="Delay between calls (default: 10 seconds).")
    parser.add_argument("--timeout-seconds", type=float, default=30, help="Per-call HTTP timeout (default: 30 seconds so slower outputs can be captured; request spacing is separately 10 seconds).")
    parser.add_argument("--output-dir", default="ai_validation_results", help="Directory for local JSONL/CSV results.")
    parser.add_argument("--resume", action="store_true", help="Skip case IDs with a successful saved result.")
    parser.add_argument("--family-id", help="Run only one pace-plan family, e.g. PP-01 (five paraphrases).")
    parser.add_argument("--judge-model", help="Optional separate Gemini model name for AI judging.")
    parser.add_argument("--confirm-large", action="store_true", help="Required when --call would make more than 25 LLM calls.")
    args = parser.parse_args(argv)
    if args.limit is not None and args.limit < 1:
        parser.error("--limit must be at least 1")
    if args.sleep_seconds < 0 or args.timeout_seconds < 1:
        parser.error("sleep must be nonnegative and timeout must be positive")
    run_validation(args)


if __name__ == "__main__":
    main()
