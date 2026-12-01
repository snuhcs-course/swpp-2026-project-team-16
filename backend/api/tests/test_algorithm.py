from unittest import mock

import networkx as nx
from django.test import SimpleTestCase

from api.route_algorithm.algorithm import connect, create_route, create_routes, path_coordinates
from api.route_algorithm.classes import GeoJSONPoint
from api.route_algorithm.elevation import ElevationError
from api.route_algorithm.llm import LLMError
from api.tests.fakes import SNU, fake_elevations, grid_graph


class ConnectRouteTests(SimpleTestCase):
    def test_avoids_reusing_an_earlier_segment_when_a_detour_exists(self):
        graph = nx.MultiGraph()
        graph.add_edge("a", "b", length=1)
        graph.add_edge("b", "c", length=1)
        graph.add_edge("c", "d", length=2.5)
        graph.add_edge("b", "d", length=1)

        path = connect(graph, ["a", "c", "d"])

        self.assertEqual(path, ["a", "b", "c", "d"])
        self.assertEqual(path.count("b"), 1)

    def test_connect_supports_simple_graphs(self):
        graph = nx.Graph()
        graph.add_edge("a", "b", length=2)
        graph.add_edge("b", "c", length=3)

        self.assertEqual(connect(graph, ["a", "c"]), ["a", "b", "c"])

    def test_does_not_immediately_reverse_at_a_waypoint_when_an_alternative_exists(self):
        graph = nx.MultiGraph()
        graph.add_node("start", x=0, y=0)
        graph.add_node("approach", x=1, y=0)
        graph.add_node("waypoint", x=2, y=0)
        graph.add_node("detour", x=2, y=1)
        graph.add_node("finish", x=3, y=1)
        graph.add_edge("start", "approach", length=1)
        graph.add_edge("approach", "waypoint", length=1)
        graph.add_edge("approach", "finish", length=1)
        graph.add_edge("waypoint", "detour", length=1)
        graph.add_edge("detour", "finish", length=1)

        path = connect(graph, ["start", "waypoint", "finish"])

        self.assertEqual(path, ["start", "approach", "waypoint", "detour", "finish"])

    def test_allows_reversal_when_the_street_graph_has_no_alternative(self):
        graph = nx.MultiGraph()
        graph.add_edge("start", "approach", length=1)
        graph.add_edge("approach", "waypoint", length=1)
        graph.add_edge("approach", "finish", length=1)

        self.assertEqual(connect(graph, ["start", "waypoint", "finish"]),
                         ["start", "approach", "waypoint", "approach", "finish"])

    def test_path_coordinates_expand_simplified_edge_geometry_in_both_directions(self):
        graph = nx.MultiGraph()
        graph.add_node("a", x=0, y=0)
        graph.add_node("b", x=2, y=0)
        graph.add_edge("a", "b", length=3, geometry=((0, 0), (1, 1), (2, 0)))

        self.assertEqual(path_coordinates(graph, ["a", "b"]), [(0, 0), (1, 1), (2, 0)])
        self.assertEqual(path_coordinates(graph, ["b", "a"]), [(2, 0), (1, 1), (0, 0)])


@mock.patch("api.route_algorithm.briefing.generate_text", side_effect=LLMError("offline"))
@mock.patch("api.route_algorithm.algorithm.ox.graph.graph_from_point")
class CreateRouteTests(SimpleTestCase):
    def setUp(self):
        self.graph = grid_graph()
        self.start = GeoJSONPoint(coordinates=SNU)
        patcher = mock.patch("api.route_algorithm.street_graph.local_graph", return_value=None)
        patcher.start()
        self.addCleanup(patcher.stop)
        patcher = mock.patch("api.route_algorithm.elevation.fetch_elevations", side_effect=fake_elevations)
        self.elevation = patcher.start()
        self.addCleanup(patcher.stop)
        patcher = mock.patch("api.route_algorithm.algorithm.count_signalized_crossings", return_value=0)
        self.crossings = patcher.start()
        self.addCleanup(patcher.stop)

    def test_loop_returns_to_start_near_target_distance(self, download, llm):
        download.return_value = self.graph
        route = create_route(self.start, 3000, "ko")
        coordinates = route.route[0].coordinates
        self.assertEqual(coordinates[0], coordinates[-1])
        self.assertLessEqual(abs(route.distance - 3000), 3000 * 0.5)
        self.assertIn(f"{route.distance / 1000:.2f}".rstrip("0").rstrip("."), route.briefing)

    def test_point_to_point_ends_near_end_point(self, download, llm):
        download.return_value = self.graph
        end = GeoJSONPoint(coordinates=(SNU[0] + 0.009, SNU[1]))
        route = create_route(self.start, 2000, "en", end_point=end)
        last_lon, last_lat = route.route[0].coordinates[-1]
        self.assertAlmostEqual(last_lon, end.coordinates[0], delta=0.001)
        self.assertAlmostEqual(last_lat, end.coordinates[1], delta=0.001)
        self.assertLessEqual(abs(route.distance - 2000), 2000 * 0.5)

    def test_short_distance_falls_back_to_shortest_path(self, download, llm):
        download.return_value = self.graph
        end = GeoJSONPoint(coordinates=(SNU[0] + 0.009, SNU[1]))
        route = create_route(self.start, 500, "ko", end_point=end)
        self.assertTrue(route.is_shortest_path)
        self.assertGreater(route.distance, 500)
        self.assertTrue(route.to_dict()["is_shortest_path"])

    def test_regular_routes_are_not_shortest_path(self, download, llm):
        download.return_value = self.graph
        end = GeoJSONPoint(coordinates=(SNU[0] + 0.009, SNU[1]))
        self.assertFalse(create_route(self.start, 2000, "ko", end_point=end).is_shortest_path)
        self.assertFalse(create_route(self.start, 3000, "ko").is_shortest_path)

    def test_point_to_point_rejects_same_point(self, download, llm):
        with self.assertRaises(ValueError):
            create_route(self.start, 2000, "ko", end_point=GeoJSONPoint(coordinates=SNU))
        download.assert_not_called()

    def test_unknown_mode_raises(self, download, llm):
        with self.assertRaises(ValueError):
            create_route(self.start, 2000, "ko", mode="zigzag")


@mock.patch("api.route_algorithm.briefing.generate_text", side_effect=LLMError("offline"))
@mock.patch("api.route_algorithm.algorithm.ox.graph.graph_from_point")
class CreateRoutesTests(SimpleTestCase):
    def setUp(self):
        self.graph = grid_graph()
        self.start = GeoJSONPoint(coordinates=SNU)
        patcher = mock.patch("api.route_algorithm.street_graph.local_graph", return_value=None)
        patcher.start()
        self.addCleanup(patcher.stop)
        patcher = mock.patch("api.route_algorithm.algorithm.count_signalized_crossings", return_value=0)
        self.crossings = patcher.start()
        self.addCleanup(patcher.stop)

    def create(self, elevations=fake_elevations):
        with mock.patch("api.route_algorithm.elevation.fetch_elevations", side_effect=elevations):
            return create_routes(self.start, 3000, "ko")

    def test_returns_up_to_three_distinct_routes_ranked_by_score(self, download, llm):
        download.return_value = self.graph
        routes = self.create()

        self.assertEqual(len(routes), 3)
        self.assertEqual(len({tuple(r.route[0].coordinates) for r in routes}), len(routes))
        self.assertEqual([r.score for r in routes], sorted(r.score for r in routes))

    def test_briefing_uses_measured_climb_and_signals(self, download, llm):
        self.crossings.return_value = 2
        download.return_value = self.graph
        route = self.create()[0]

        self.assertIsNotNone(route.elevation_gain_m)
        self.assertGreater(route.elevation_gain_m, 0)
        self.assertEqual(route.traffic_light_count, 2)
        self.assertIn(f"누적 상승 {route.elevation_gain_m}m", route.briefing)
        self.assertIn(f"보행신호 횡단 {route.traffic_light_count}회", route.briefing)

    def test_ranks_by_score_not_only_distance(self, download, llm):
        download.return_value = self.graph
        with mock.patch(
            "api.route_algorithm.algorithm.score_route",
            side_effect=lambda gain, signals, length, target, weights: -length,
        ):
            routes = self.create()

        self.assertEqual([r.distance for r in routes], sorted((r.distance for r in routes), reverse=True))
        self.assertNotEqual(routes[0].distance, 3000)

    def test_scores_with_preference_weights(self, download, llm):
        download.return_value = self.graph
        with (
            mock.patch("api.route_algorithm.elevation.fetch_elevations", side_effect=fake_elevations),
            mock.patch("api.route_algorithm.algorithm.score_route", return_value=0) as score,
        ):
            create_routes(self.start, 3000, "ko", preferences=["flat", "few_signals"])

        weights = score.call_args.args[4]
        self.assertEqual(weights.per_climb_m, 3.0)
        self.assertEqual(weights.per_traffic_light, 30.0)
        self.assertEqual(weights.per_distance_error_percent, 5.0)

    def test_works_without_elevation(self, download, llm):
        download.return_value = self.graph
        routes = self.create(elevations=ElevationError("down"))

        self.assertTrue(routes)
        self.assertIsNone(routes[0].elevation_gain_m)
        self.assertNotIn("누적 상승", routes[0].briefing)

    def test_uses_signalized_crossing_count_for_generated_route(self, download, llm):
        self.crossings.return_value = 4
        download.return_value = self.graph
        route = self.create()[0]
        self.assertEqual(route.traffic_light_count, 4)
        self.assertTrue(self.crossings.called)
