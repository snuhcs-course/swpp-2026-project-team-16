from unittest import TestCase, mock

import requests

from api.services.tmap import (
    PedestrianRouteError,
    _parse_pedestrian_route,
    pedestrian_route,
)


SAMPLE_ROUTE = {
    "type": "FeatureCollection",
    "features": [
        {
            "type": "Feature",
            "geometry": {"type": "Point", "coordinates": [126.9, 37.5]},
            "properties": {"pointType": "SP", "totalDistance": 240, "totalTime": 120},
        },
        {
            "type": "Feature",
            "geometry": {"type": "LineString", "coordinates": [[126.9, 37.5], [126.901, 37.5]]},
            "properties": {"facilityType": "11", "facilityName": "일반보행자도로"},
        },
        {
            "type": "Feature",
            "geometry": {"type": "LineString", "coordinates": [[126.901, 37.5], [126.902, 37.5]]},
            "properties": {"facilityType": "17", "facilityName": "계단"},
        },
    ],
}


class PedestrianRouteParsingTests(TestCase):
    def test_parses_walking_geometry_total_distance_and_stairs(self):
        route = _parse_pedestrian_route(SAMPLE_ROUTE)

        self.assertEqual(route.coordinates, [(126.9, 37.5), (126.901, 37.5), (126.902, 37.5)])
        self.assertEqual(route.distance_m, 240)
        self.assertEqual(route.stair_segments, 1)

    def test_rejects_missing_linestring_geometry(self):
        with self.assertRaises(PedestrianRouteError):
            _parse_pedestrian_route({"type": "FeatureCollection", "features": []})

    def test_computes_length_if_tmap_does_not_return_total_distance(self):
        data = {"features": [SAMPLE_ROUTE["features"][1]]}
        route = _parse_pedestrian_route(data)
        self.assertGreater(route.distance_m, 80)

    def test_does_not_treat_general_pedestrian_road_as_stairs(self):
        line = dict(SAMPLE_ROUTE["features"][2])
        line["properties"] = {"facilityType": "17", "facilityName": "일반보행자도로"}
        route = _parse_pedestrian_route({"features": [line]})
        self.assertEqual(route.stair_segments, 0)


class PedestrianRouteRequestTests(TestCase):
    def response(self, payload=SAMPLE_ROUTE, status=200):
        response = mock.Mock()
        response.status_code = status
        response.json.return_value = payload
        if status >= 400:
            response.raise_for_status.side_effect = requests.HTTPError(f"HTTP {status}")
        return response

    def test_posts_wgs84_ordered_waypoints_using_server_app_key(self):
        requester = mock.Mock(return_value=self.response())

        pedestrian_route(
            (126.9, 37.5),
            (126.902, 37.5),
            [(126.901, 37.5)],
            api_key="secret-key",
            requester=requester,
        )

        args, kwargs = requester.call_args
        self.assertEqual(args[0], "https://apis.openapi.sk.com/tmap/routes/pedestrian")
        self.assertEqual(kwargs["params"], {"version": "1"})
        self.assertEqual(kwargs["headers"]["appKey"], "secret-key")
        self.assertEqual(kwargs["json"]["reqCoordType"], "WGS84GEO")
        self.assertEqual(kwargs["json"]["resCoordType"], "WGS84GEO")
        self.assertEqual(kwargs["json"]["passList"], "126.9010000,37.5000000")
        self.assertEqual(kwargs["json"]["searchOption"], "0")

    def test_requires_key_and_limits_waypoints(self):
        with mock.patch.dict("os.environ", {"TMAP_APP_KEY": ""}):
            with self.assertRaisesRegex(PedestrianRouteError, "TMAP_APP_KEY"):
                pedestrian_route((126.9, 37.5), (126.91, 37.5), requester=mock.Mock())

        with self.assertRaisesRegex(PedestrianRouteError, "at most five"):
            pedestrian_route(
                (126.9, 37.5),
                (126.91, 37.5),
                [(126.901 + index * 0.001, 37.5) for index in range(6)],
                api_key="key",
                requester=mock.Mock(),
            )

    def test_converts_api_failure_to_pedestrian_route_error(self):
        requester = mock.Mock(return_value=self.response(status=503))
        with self.assertRaises(PedestrianRouteError):
            pedestrian_route((126.9, 37.5), (126.91, 37.5), api_key="key", requester=requester)
