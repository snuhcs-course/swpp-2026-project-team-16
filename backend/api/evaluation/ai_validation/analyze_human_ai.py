"""Compare independent human rubric ratings with saved LLM-judge ratings."""

from __future__ import annotations

import argparse
import csv
import json
import random
from collections import defaultdict
from pathlib import Path



def read_jsonl(path):
    path = Path(path)
    if not path.exists():
        return []
    values = []
    for line in path.read_text(encoding="utf-8").splitlines():
        if not line.strip():
            continue
        try:
            values.append(json.loads(line))
        except json.JSONDecodeError:
            continue
    return values


def average_ranks(values):
    order = sorted(range(len(values)), key=lambda i: values[i])
    ranks = [0.0] * len(values)
    i = 0
    while i < len(order):
        j = i + 1
        while j < len(order) and values[order[j]] == values[order[i]]:
            j += 1
        average = (i + 1 + j) / 2
        for k in range(i, j):
            ranks[order[k]] = average
        i = j
    return ranks


def pearson(xs, ys):
    if len(xs) < 3:
        return None
    mx, my = sum(xs) / len(xs), sum(ys) / len(ys)
    dx, dy = [x - mx for x in xs], [y - my for y in ys]
    denom_x = sum(x * x for x in dx) ** 0.5
    denom_y = sum(y * y for y in dy) ** 0.5
    if denom_x == 0 or denom_y == 0:
        return None
    return sum(x * y for x, y in zip(dx, dy)) / (denom_x * denom_y)


def spearman(xs, ys):
    if len(xs) < 3:
        return None
    return pearson(average_ranks(xs), average_ranks(ys))


def bootstrap_ci(xs, ys, seed=20261202, iterations=2000):
    if len(xs) < 5:
        return None
    rng = random.Random(seed)
    values = []
    n = len(xs)
    for _ in range(iterations):
        indexes = [rng.randrange(n) for _ in range(n)]
        rho = spearman([xs[i] for i in indexes], [ys[i] for i in indexes])
        if rho is not None:
            values.append(rho)
    if not values:
        return None
    values.sort()
    return [round(values[int(0.025 * (len(values) - 1))], 3), round(values[int(0.975 * (len(values) - 1))], 3)]


def score_group(items):
    if not items:
        return {"n": 0, "spearman_rho": None, "bootstrap_95_ci": None}
    human_mean = [(item["human_a"] + item["human_b"]) / 2 for item in items]
    judge = [item["ai_judge"] for item in items]
    a = [item["human_a"] for item in items]
    b = [item["human_b"] for item in items]
    errors = [abs(mean - score) for mean, score in zip(human_mean, judge)]
    rho = spearman(human_mean, judge)
    human_rho = spearman(a, b)
    return {
        "n": len(items),
        "spearman_rho": round(rho, 3) if rho is not None else None,
        "bootstrap_95_ci": bootstrap_ci(human_mean, judge),
        "mean_absolute_error": round(sum(errors) / len(errors), 3),
        "exact_agreement_rate": round(sum(error == 0 for error in errors) / len(errors), 3),
        "within_one_point_rate": round(sum(error <= 1 for error in errors) / len(errors), 3),
        "human_human_spearman_rho": round(human_rho, 3) if human_rho is not None else None,
    }


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--ratings-csv", required=True, help="CSV exported from the workbook's Human Ratings sheet.")
    parser.add_argument("--results-dir", default="ai_validation_results")
    parser.add_argument("--output", default="ai_validation_results/human_ai_agreement.json")
    args = parser.parse_args(argv)

    ratings = []
    with Path(args.ratings_csv).open(encoding="utf-8-sig", newline="") as file:
        rows = list(csv.reader(file))
    header_index = None
    column = {}
    for index, row in enumerate(rows):
        normalized = [cell.strip().lower().replace(" ", "_") for cell in row]
        if all(name in normalized for name in ("feature", "case_id", "dimension", "human_a", "human_b")):
            header_index = index
            column = {name: normalized.index(name) for name in ("feature", "case_id", "dimension", "human_a", "human_b")}
            break
    if header_index is None:
        raise SystemExit("Could not find a header row containing feature, case_id, dimension, Human A, and Human B.")
    for row in rows[header_index + 1:]:
        try:
            a, b = int(row[column["human_a"]]), int(row[column["human_b"]])
            feature, case_id, dimension = (row[column[key]].strip() for key in ("feature", "case_id", "dimension"))
        except (IndexError, TypeError, ValueError):
            continue
        if not 1 <= a <= 5 or not 1 <= b <= 5 or not feature or not case_id or not dimension:
            continue
        ratings.append({"feature": feature, "case_id": case_id, "dimension": dimension, "human_a": a, "human_b": b})

    judged = {}
    for feature in ("briefing", "coaching"):
        for item in read_jsonl(Path(args.results_dir) / f"{feature}_judge.jsonl"):
            if item.get("status") != "ok":
                continue
            for dimension, value in item.get("scores", {}).get("dimensions", {}).items():
                judged[(feature, item["case_id"], dimension)] = value.get("score")
    groups = defaultdict(list)
    for row in ratings:
        key = (row["feature"], row["dimension"])
        judge = judged.get((row["feature"], row["case_id"], row["dimension"]))
        if judge is not None:
            groups[key].append({**row, "ai_judge": judge})
    report = {
        "interpretation": "Exploratory agreement only. Small scenario samples and shared model biases limit generalization.",
        "groups": {f"{feature}.{dimension}": score_group(items) for (feature, dimension), items in sorted(groups.items())},
        "n_human_rating_rows": len(ratings),
    }
    target = Path(args.output)
    target.parent.mkdir(parents=True, exist_ok=True)
    target.write_text(json.dumps(report, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print(target)
    print(json.dumps(report, ensure_ascii=False, indent=2))


if __name__ == "__main__":
    main()
