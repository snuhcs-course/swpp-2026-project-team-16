import math

import networkx as nx

from api.services.tmap import PedestrianRoute


SNU = (126.952, 37.46)


def grid_graph(center=SNU, size=31, spacing_m=100):
    lon0, lat0 = center
    dlat = spacing_m / 111_000
    dlon = spacing_m / (111_000 * math.cos(math.radians(lat0)))
    offset = size // 2
    graph = nx.MultiDiGraph(crs="epsg:4326")

    def node_id(i, j):
        return i * size + j

    for i in range(size):
        for j in range(size):
            graph.add_node(node_id(i, j), x=lon0 + (j - offset) * dlon, y=lat0 + (i - offset) * dlat)

    for i in range(size):
        for j in range(size):
            for di, dj in ((0, 1), (1, 0)):
                ni, nj = i + di, j + dj
                if ni < size and nj < size:
                    a, b = node_id(i, j), node_id(ni, nj)
                    graph.add_edge(a, b, length=spacing_m)
                    graph.add_edge(b, a, length=spacing_m)

    return graph


def fake_elevations(points, grade=0.05):
    return [(lat - SNU[1]) * 111_000 * grade for _, lat in points]


def fake_pedestrian_route(start, end, waypoints=None, search_option="0"):
    """Deterministic stand-in for a TMAP walking route in backend tests."""
    points = [tuple(start), *(tuple(point) for point in (waypoints or [])), tuple(end)]
    length = 0.0
    for (lon1, lat1), (lon2, lat2) in zip(points, points[1:]):
        dx = (lon2 - lon1) * 111_000 * math.cos(math.radians((lat1 + lat2) / 2))
        dy = (lat2 - lat1) * 111_000
        length += math.hypot(dx, dy)
    return PedestrianRoute(points, max(1, round(length * 1.3)), 0)
