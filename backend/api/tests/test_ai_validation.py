import json
from django.test import SimpleTestCase

from api.evaluation.ai_validation.analyze_human_ai import score_group, spearman
from api.evaluation.ai_validation.runner import (
    FIXTURES,
    _parse_model_plan,
    _percentile,
    _split_paces_from_timeline,
    score_plan,
)
from api.services.live_run_coach import validate_live_coach_request


class AiValidationFixtureTests(SimpleTestCase):
    def read_cases(self, name):
        return json.loads((FIXTURES / name).read_text(encoding="utf-8"))

    def test_fixture_counts_and_pace_families_are_stable(self):
        pace = self.read_cases("pace_plan_cases.json")
        briefing = self.read_cases("briefing_cases.json")
        coaching = self.read_cases("live_coaching_cases.json")

        self.assertEqual(len(pace), 100)
        self.assertEqual(len({case["family_id"] for case in pace}), 20)
        self.assertEqual(len(briefing), 40)
        self.assertEqual(len(coaching), 40)
        self.assertEqual(len({case["case_id"] for case in briefing}), 40)
        self.assertEqual(len({case["case_id"] for case in coaching}), 40)

    def test_gold_pace_plan_passes_and_distance_mutation_fails(self):
        case = self.read_cases("pace_plan_cases.json")[0]
        segment = case["expected"]["segments"][0]
        plan = {
            "distance_m": case["expected"]["distance_m"],
            "pace_min_s": case["expected"]["pace_min_s"],
            "pace_max_s": case["expected"]["pace_max_s"],
            "pace_segments": [{
                "start_m": segment["start_m"],
                "end_m": segment["end_m"],
                "pace_min_s": segment["pace_s"] - 30,
                "pace_max_s": segment["pace_s"] + 30,
            }],
        }
        self.assertTrue(score_plan(case, plan, parse_ok=True)["case_pass"])
        plan["distance_m"] += 1000
        self.assertFalse(score_plan(case, plan, parse_ok=True)["case_pass"])

    def test_raw_plan_parser_uses_production_kilometer_response_schema(self):
        case = self.read_cases("pace_plan_cases.json")[0]
        raw = '{"run_type":"easy","distance_km":3,"explicit_pace_s":null,"pace_segments":[{"start_km":2,"end_km":3,"pace_s":330}]}'
        self.assertEqual(_parse_model_plan(raw, case)["distance_km"], 3)

    def test_all_mock_live_coaching_payloads_pass_production_validation(self):
        cases = self.read_cases("live_coaching_cases.json")
        for case in cases:
            self.assertEqual(_split_paces_from_timeline(case["gps_timeline"]), case["split_paces_s"])
            self.assertTrue(all(
                point["speed_kmh"] is None or 0 < point["speed_kmh"] < 25
                for point in case["gps_timeline"]
            ), case["case_id"])
            payload = {
                "completed_km": case["completed_km"],
                "distance_m": case["distance_m"],
                "elapsed_s": case["elapsed_s"],
                "split_paces_s": case["split_paces_s"],
                "plan": case["plan"],
                "next_target_pace_min_s": case["next_target_pace_min_s"],
                "next_target_pace_max_s": case["next_target_pace_max_s"],
                "upcoming_hills": case["upcoming_hills"],
            }
            context, error = validate_live_coach_request(payload)
            self.assertIsNone(error, case["case_id"])
            self.assertEqual(context["completed_km"], case["completed_km"])


class HumanJudgeAgreementTests(SimpleTestCase):
    def test_percentile_reports_the_slowest_value_for_small_samples(self):
        self.assertEqual(_percentile([1.0, 2.0, 3.0, 4.0], 0.95), 4.0)

    def test_spearman_detects_perfect_rank_agreement(self):
        self.assertAlmostEqual(spearman([1, 2, 3, 4], [2, 4, 6, 8]), 1.0)

    def test_score_group_reports_agreement_and_sample_size(self):
        result = score_group([
            {"human_a": 4, "human_b": 4, "ai_judge": 4},
            {"human_a": 3, "human_b": 3, "ai_judge": 3},
            {"human_a": 2, "human_b": 2, "ai_judge": 2},
            {"human_a": 5, "human_b": 5, "ai_judge": 5},
        ])
        self.assertEqual(result["n"], 4)
        self.assertEqual(result["spearman_rho"], 1.0)
        self.assertEqual(result["human_human_spearman_rho"], 1.0)

