from unittest import mock

from django.test import SimpleTestCase

from api.route_algorithm.algorithm import create_route, create_routes
from api.route_algorithm.classes import GeoJSONPoint
from api.route_algorithm.elevation import ElevationError
from api.route_algorithm.llm import LLMError
from api.tests.fakes import SNU, fake_elevations, fake_pedestrian_route


@mock.patch("api.route_algorithm.briefing.generate_text", side_effect=LLMError("offline"))
class RouteGenerationTests(SimpleTestCase):
    def setUp(self):
        self.start = GeoJSONPoint(coordinates=SNU)
        patcher = mock.patch("api.route_algorithm.elevation.fetch_elevations", side_effect=fake_elevations)
        self.elevation = patcher.start()
        self.addCleanup(patcher.stop)
        patcher = mock.patch("api.route_algorithm.algorithm.count_signalized_crossings", return_value=0)
        self.crossings = patcher.start()
        self.addCleanup(patcher.stop)
        patcher = mock.patch(
            "api.route_algorithm.algorithm.pedestrian_route",
            side_effect=fake_pedestrian_route,
        )
        self.tmap = patcher.start()
        self.addCleanup(patcher.stop)

    def test_loop_returns_to_start_near_target_distance(self, llm):
        route = create_route(self.start, 3000, "ko")
        coordinates = route.route[0].coordinates

        self.assertEqual(coordinates[0], coordinates[-1])
        self.assertLessEqual(abs(route.distance - 3000), 3000 * 0.15)
        self.assertIn("코스입니다", route.briefing)
        self.assertTrue(all(call.args[2] and len(call.args[2]) == 4 for call in self.tmap.call_args_list))

    def test_point_to_point_ends_at_the_selected_destination(self, llm):
        end = GeoJSONPoint(coordinates=(SNU[0] + 0.009, SNU[1]))
        route = create_route(self.start, 2000, "en", end_point=end)
        last_lon, last_lat = route.route[0].coordinates[-1]

        self.assertAlmostEqual(last_lon, end.coordinates[0], delta=0.001)
        self.assertAlmostEqual(last_lat, end.coordinates[1], delta=0.001)
        self.assertLessEqual(abs(route.distance - 2000), 2000 * 0.5)
        self.assertFalse(route.is_shortest_path)

    def test_short_requested_distance_uses_tmap_shortest_walk(self, llm):
        end = GeoJSONPoint(coordinates=(SNU[0] + 0.009, SNU[1]))
        route = create_route(self.start, 500, "ko", end_point=end)

        self.assertTrue(route.is_shortest_path)
        self.assertGreater(route.distance, 500)
        self.assertEqual(self.tmap.call_args.kwargs["search_option"], "10")

    def test_same_start_and_end_are_rejected_before_request(self, llm):
        with self.assertRaisesRegex(ValueError, "Start and end are the same point"):
            create_route(self.start, 2000, "ko", end_point=GeoJSONPoint(coordinates=SNU))
        self.tmap.assert_not_called()

    def test_returns_three_distinct_routes_sorted_by_score(self, llm):
        routes = create_routes(self.start, 3000, "ko")

        self.assertEqual(len(routes), 3)
        self.assertEqual(len({tuple(route.route[0].coordinates) for route in routes}), 3)
        self.assertEqual([route.score for route in routes], sorted(route.score for route in routes))

    def test_briefing_uses_measured_climb_and_signal_count(self, llm):
        self.crossings.return_value = 2
        route = create_route(self.start, 3000, "ko")

        self.assertIsNotNone(route.elevation_gain_m)
        self.assertGreater(route.elevation_gain_m, 0)
        self.assertEqual(route.traffic_light_count, 2)
        self.assertIn(f"누적 상승 {route.elevation_gain_m}m", route.briefing)
        self.assertIn("보행신호 횡단 2회", route.briefing)

    def test_routes_still_work_when_elevation_provider_fails(self, llm):
        self.elevation.side_effect = ElevationError("offline")
        route = create_route(self.start, 3000, "ko")

        self.assertIsNone(route.elevation_gain_m)
        self.assertNotIn("누적 상승", route.briefing)

    def test_rejects_unknown_mode_and_invalid_variation(self, llm):
        with self.assertRaisesRegex(ValueError, "Unknown mode"):
            create_route(self.start, 2000, "ko", mode="zigzag")
        with self.assertRaisesRegex(ValueError, "variation"):
            create_route(self.start, 2000, "ko", variation=8)
