import threading
import time
from unittest import mock

import requests
from osmnx._errors import InsufficientResponseError
from rest_framework.test import APITestCase

from api.views.generate_route import _create_routes_with_connection_cleanup
from api.route_algorithm.algorithm import create_routes
from api.route_algorithm.llm import LLMError
from api.tests.fakes import SNU, fake_elevations, grid_graph


URL = "/api/v1/routes/generate/"
END = [SNU[0] + 0.009, SNU[1]]


def body(**extra):
    return {
        "starting_point": {"type": "Point", "coordinates": list(SNU)},
        "distance": 5000,
        **extra,
    }


class FakeMapTestCase(APITestCase):
    def setUp(self):
        patcher = mock.patch(
            "api.route_algorithm.algorithm.ox.graph.graph_from_point",
            return_value=grid_graph(),
        )
        self.download = patcher.start()
        self.addCleanup(patcher.stop)
        patcher = mock.patch("api.route_algorithm.street_graph.local_graph", return_value=None)
        patcher.start()
        self.addCleanup(patcher.stop)
        patcher = mock.patch("api.route_algorithm.elevation.fetch_elevations", side_effect=fake_elevations)
        self.elevation = patcher.start()
        self.addCleanup(patcher.stop)
        patcher = mock.patch("api.route_algorithm.algorithm.count_signalized_crossings", return_value=0)
        patcher.start()
        self.addCleanup(patcher.stop)
        patcher = mock.patch(
            "api.views.generate_route.translate_names",
            side_effect=lambda names: [f"{name} (en)" if name else "" for name in names],
        )
        self.translate = patcher.start()
        self.addCleanup(patcher.stop)


@mock.patch("api.route_algorithm.briefing.generate_text", side_effect=LLMError("offline"))
class GenerateRouteLanguageTests(FakeMapTestCase):
    def test_korean_briefing(self, llm):
        response = self.client.post(URL, body(language="ko"), format="json")
        self.assertEqual(response.status_code, 200)
        self.assertIn("코스입니다", response.data["data"]["route"]["briefing"])
        self.assertIn("한국어", llm.call_args.args[0]["system"])

    def test_english_briefing(self, llm):
        response = self.client.post(URL, body(language="en"), format="json")
        self.assertEqual(response.status_code, 200)
        self.assertIn("signalized crossings", response.data["data"]["route"]["briefing"])
        self.assertIn("in English", llm.call_args.args[0]["system"])

    def test_defaults_to_korean(self, llm):
        response = self.client.post(URL, body(), format="json")
        self.assertEqual(response.status_code, 200)
        self.assertIn("코스입니다", response.data["data"]["route"]["briefing"])

    def test_rejects_unsupported_language(self, llm):
        response = self.client.post(URL, body(language="ja"), format="json")
        self.assertEqual(response.status_code, 400)
        self.assertEqual(response.data["message"], "language must be one of: ko, en")
        llm.assert_not_called()


class GenerateRouteLLMTests(FakeMapTestCase):
    @mock.patch("api.route_algorithm.briefing.generate_text", return_value="LLM briefing text.")
    def test_uses_llm_briefing(self, llm):
        response = self.client.post(URL, body(language="en"), format="json")
        self.assertEqual(response.status_code, 200)
        self.assertEqual(response.data["data"]["route"]["briefing"], "LLM briefing text.")


@mock.patch("api.route_algorithm.briefing.generate_text", side_effect=LLMError("offline"))
class GenerateRouteOptionsTests(FakeMapTestCase):
    def test_returns_ranked_options_with_their_own_temporary_routes(self, llm):
        response = self.client.post(URL, body(distance=3000), format="json")

        self.assertEqual(response.status_code, 200)
        data = response.data["data"]
        options = data["options"]
        self.assertEqual(len(options), 3)
        self.assertEqual(len({o["temporary_route_id"] for o in options}), 3)
        self.assertEqual((data["temporary_route_id"], data["route"]), (options[0]["temporary_route_id"], options[0]["route"]))
        self.assertEqual([o["route"]["score"] for o in options], sorted(o["route"]["score"] for o in options))
        self.assertTrue(all(o["route"]["elevation_gain_m"] is not None for o in options))
        self.assertEqual(llm.call_count, 3)


@mock.patch("api.route_algorithm.briefing.generate_text", side_effect=LLMError("offline"))
class GenerateRouteEndPointTests(FakeMapTestCase):
    def post(self, **extra):
        with mock.patch("api.views.generate_route.create_routes", wraps=create_routes) as spy:
            response = self.client.post(URL, body(**extra), format="json")
        return response, spy

    def test_omitted_end_point_makes_a_loop(self, llm):
        response, spy = self.post()
        self.assertEqual(response.status_code, 200)
        self.assertIsNone(spy.call_args.kwargs["end_point"])
        coordinates = response.data["data"]["route"]["route"][0]["coordinates"]
        self.assertEqual(coordinates[0], coordinates[-1])

    def test_accepts_end_point(self, llm):
        response, spy = self.post(end_point={"type": "Point", "coordinates": END})
        self.assertEqual(response.status_code, 200)
        self.assertEqual(spy.call_args.kwargs["end_point"].coordinates, tuple(END))
        self.assertFalse(response.data["data"]["route"]["is_shortest_path"])

    def test_reports_shortest_path_when_distance_is_too_short(self, llm):
        response = self.client.post(URL, body(end_point={"type": "Point", "coordinates": END}, distance=500), format="json")
        self.assertEqual(response.status_code, 200)
        self.assertTrue(response.data["data"]["route"]["is_shortest_path"])
        self.assertGreater(response.data["data"]["route"]["distance"], 500)

    def test_rejects_invalid_end_point(self, llm):
        response, _ = self.post(end_point={"type": "LineString", "coordinates": [126.9, 37.4]})
        self.assertEqual(response.status_code, 400)
        self.assertEqual(response.data["message"], "end_point must have type Point")

        response, _ = self.post(end_point={"type": "Point", "coordinates": [200, 37.4]})
        self.assertEqual(response.status_code, 400)
        self.assertEqual(response.data["message"], "end_point longitude must be between -180 and 180")

    def test_passes_preferences_to_the_algorithm(self, llm):
        response, spy = self.post(preferences=["few_signals"], preference_text="  강변 위주로  ")
        self.assertEqual(response.status_code, 200)
        self.assertEqual(spy.call_args.kwargs["preferences"], ["few_signals"])
        self.assertEqual(spy.call_args.kwargs["preference_text"], "강변 위주로")

    def test_preferences_are_optional(self, llm):
        response, spy = self.post(preferences=None, preference_text=None)
        self.assertEqual(response.status_code, 200)
        self.assertEqual(spy.call_args.kwargs["preferences"], [])
        self.assertEqual(spy.call_args.kwargs["preference_text"], "")

    def test_passes_route_variation_to_the_algorithm(self, llm):
        response, spy = self.post(variation=3)
        self.assertEqual(response.status_code, 200)
        self.assertEqual(spy.call_args.kwargs["variation"], 3)

    def test_rejects_invalid_route_variation(self, llm):
        for variation in (-1, 8, True, "2"):
            response, spy = self.post(variation=variation)
            self.assertEqual(response.status_code, 400)
            self.assertEqual(response.data["message"], "variation must be an integer from 0 to 7")
            spy.assert_not_called()

    def test_rejects_distances_below_500m(self, llm):
        response, spy = self.post(distance=499)
        self.assertEqual(response.status_code, 400)
        self.assertEqual(response.data["message"], "distance must be at least 500")
        spy.assert_not_called()

    def test_rejects_invalid_preferences(self, llm):
        cases = [
            ({"preferences": "flat"}, "preferences must be a list of strings"),
            ({"preferences": ["fast"]}, "preferences must be from: flat, hills, few_signals, exact_distance"),
            ({"preferences": ["flat", "hills"]}, "preferences cannot include both flat and hills"),
            ({"preference_text": 3}, "preference_text must be a string"),
            ({"preference_text": "a" * 201}, "preference_text must be 200 characters or fewer"),
        ]
        for extra, message in cases:
            response, spy = self.post(**extra)
            self.assertEqual(response.status_code, 400)
            self.assertEqual(response.data["message"], message)
            spy.assert_not_called()

    def test_starting_point_is_still_required(self, llm):
        response = self.client.post(URL, {"distance": 5000}, format="json")
        self.assertEqual(response.status_code, 400)
        self.assertEqual(response.data["message"], "starting_point must be a GeoJSON Point")


@mock.patch("api.route_algorithm.briefing.generate_text", side_effect=LLMError("offline"))
class GenerateRouteErrorTests(FakeMapTestCase):
    def test_algorithm_error_returns_400(self, llm):
        response = self.client.post(URL, body(end_point={"type": "Point", "coordinates": list(SNU)}), format="json")
        self.assertEqual(response.status_code, 400)
        self.assertEqual(
            response.data["message"],
            "Start and end are the same point. Use 'loop' or 'out_and_back'.",
        )

    def test_map_download_failure_returns_503(self, llm):
        self.download.side_effect = requests.ConnectionError("offline")
        response = self.client.post(URL, body(), format="json")
        self.assertEqual(response.status_code, 503)
        self.assertEqual(response.data["status"], "error")

    def test_map_server_error_returns_503(self, llm):
        self.download.side_effect = InsufficientResponseError("rate limited")
        response = self.client.post(URL, body(), format="json")
        self.assertEqual(response.status_code, 503)
        self.assertEqual(response.data["message"], "Could not load map data. Please try again later.")

    def test_slow_route_generation_returns_503(self, llm):
        def slow_download(*args, **kwargs):
            time.sleep(0.5)
            return grid_graph()

        # The API returns at the timeout, but its worker thread continues.
        # Wait for that worker to finish before this test's LLM mock is removed,
        # otherwise its late briefing calls can leak into the next test.
        worker_finished = threading.Event()

        def tracked_worker(**kwargs):
            try:
                return _create_routes_with_connection_cleanup(**kwargs)
            finally:
                worker_finished.set()

        self.download.side_effect = slow_download
        with mock.patch("api.views.generate_route._create_routes_with_connection_cleanup", side_effect=tracked_worker):
            with mock.patch("api.views.generate_route.ROUTE_TIMEOUT_SECONDS", 0.1):
                response = self.client.post(URL, body(), format="json")
        self.assertEqual(response.status_code, 503)
        self.assertEqual(
            response.data["message"],
            "Route generation is taking too long. Please try again in a moment.",
        )
        self.assertTrue(worker_finished.wait(timeout=3), "Timed-out route worker did not finish")
