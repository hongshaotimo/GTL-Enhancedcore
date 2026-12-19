"""Build air-only optical paths against the shipping forge, never edit its geometry."""
from pathlib import Path
import gzip
import heapq
import json
import math

ROOT = Path(__file__).resolve().parents[1]
SHAPE = ROOT / "src/main/resources/data/gtl_enhancedcore/structures/gtl/star_ultimate_material_forge_factory.pattern.gz"
OUTPUT = ROOT / "src/main/resources/assets/gtl_enhancedcore/stellar_forge_paths.json"
lines = gzip.decompress(SHAPE.read_bytes()).decode("ascii").splitlines()
W, H, D = map(int, lines[0].split())
rows = lines[1:]


def block(p):
    x, y, z = (math.floor(v + .5) for v in p)
    return rows[(z + 106) * H + y + 69][x + 106]


def clear(p, margin=.25):
    return all(block((p[0]+x, p[1]+y, p[2]+z)) == " "
               for x in (-margin, margin) for y in (-margin, margin) for z in (-margin, margin))


def segment(a, b):
    n = max(1, math.ceil(math.dist(a, b) * 12))
    return all(clear(tuple(a[j] + (b[j]-a[j])*i/n for j in range(3))) for i in range(n+1))


def route(start, end):
    queue = [(0, start)]
    costs = {start: 0}
    parents = {}
    while queue:
        _, p = heapq.heappop(queue)
        if p == end:
            path = [p]
            while p != start:
                p = parents[p]
                path.append(p)
            path.reverse()
            smooth = [path[0]]
            i = 0
            while i < len(path)-1:
                j = len(path)-1
                while j > i+1 and not segment(path[i], path[j]):
                    j -= 1
                smooth.append(path[j])
                i = j
            return smooth
        for axis in range(3):
            for sign in (-1, 1):
                q = list(p)
                q[axis] += sign
                q = tuple(q)
                if not (10 <= q[0] <= 48 and -11 <= q[1] <= 9 and -8 <= q[2] <= 8) or not clear(q):
                    continue
                cost = costs[p] + 1 + .025*abs(q[2])
                if cost < costs.get(q, math.inf):
                    costs[q] = cost
                    parents[q] = p
                    heapq.heappush(queue, (cost+math.dist(q, end), q))
    raise ValueError("No clear pulse channel")


def rotate(p, quarter):
    x, y, z = p
    for _ in range(quarter):
        x, z = -z, x
    return [x, y, z]


def build():
    # Six exposed field generators; the buried decorative generators are not valid endpoints.
    generators = [(22,-8,4),(4,-8,22),(-4,-8,22),(-22,-8,-4),(-4,-8,-22),(4,-8,-22)]
    arcs = []
    for end in generators:
        direction = [end[0], 0, end[2]]
        length = math.hypot(direction[0], direction[2])
        direction = [v/length for v in direction]
        start = [direction[0]*12.1, 3.0, direction[2]*12.1]
        control = [direction[0]*14.2-direction[2]*2.4, 12.0, direction[2]*14.2+direction[0]*2.4]
        stop = list(end)
        axis = 0 if abs(end[0]) > abs(end[2]) else 2
        stop[axis] -= math.copysign(.85, stop[axis])
        path = []
        for i in range(49):
            t = i/48
            path.append([(1-t)**2*start[j]+2*t*(1-t)*control[j]+t*t*stop[j] for j in range(3)])
        arcs.append(path)
    feeds = []
    for q in range(4):
        end = rotate((22,-8,0), q)
        start = [v*11.4/math.sqrt(22**2+8**2) for v in end]
        feeds.append([start, end])
    channel = route((22,-8,0), (46,6,0))
    channels = [[rotate(p,q) for p in channel] for q in range(4)]
    # Four outward waves split around the outer ring. Segments are deliberately separated.
    waves = []
    for q in range(4):
        for side in (-1, 1):
            for step in range(7):
                a = q*math.pi/2 + side*(.03 + step*math.pi/28)
                b = a + side*.075
                path = [[46*math.cos(t),6,46*math.sin(t)] for t in (a,(a+b)/2,b)]
                waves.append({"delay":step*.13, "path":path})
    for kind, paths in (("arcs",arcs),("feeds",feeds),("channels",channels),("waves",[v["path"] for v in waves])):
        for index, path in enumerate(paths):
            for a,b in zip(path,path[1:]):
                assert segment(a,b), (kind,index,a,b,"Optical path intersects structure")
    return {"center":[0,30,-106],"coronaRadius":15,"cycleSeconds":9,
            "generators":generators,"arcs":arcs,"feeds":feeds,"channels":channels,"waves":waves}


if __name__ == "__main__":
    spec=build()
    OUTPUT.write_text(json.dumps(spec,separators=(",",":"))+"\n",encoding="utf-8")
    print("Validated six magnetic arcs, four feeds, four air-routed channels and 56 ring segments.")
