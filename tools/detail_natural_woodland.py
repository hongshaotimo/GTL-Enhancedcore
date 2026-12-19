"""Polish the delivered woodland in place, retaining v6 horizontal machine positions."""
import argparse
import copy

from refine_natural_woodland import Grounds, HEART, rotated, turn_bounds
from revise_natural_woodland import WORLDGEN, encode, read

PRESET = 'natural_woodland_v7'
MOLECULAR = 'gtceu:molecular_assembler_matrix'
ORE = 'gtladditions:space_infinity_integrated_ore_processor'
BIO = 'gtladditions:biosphere_iii'
FORGE = 'gtladditions:forge_of_the_antichrist'


def replace_stone(block):
    return block.replace('minecraft:smooth_stone_slab', 'minecraft:stone_brick_slab').replace(
        'minecraft:smooth_stone', 'minecraft:stone_bricks')


class Details(Grounds):
    def __init__(self, scene):
        super().__init__()
        self.palette = {k: replace_stone(v) for k, v in scene['palette'].items()}
        self.material_names = {v: k for k, v in self.palette.items()}
        self.templates = copy.deepcopy(scene['templates'])
        self.instances = copy.deepcopy(scene['instances'])
        self.shapes = copy.deepcopy(scene['shapes'])
        self.target = self.shapes

    def begin(self, p, instance, reset=False):
        self.rotation = instance['rotation'] // 90
        w, _, d = p['size']
        self.width, self.depth = (d, w) if self.rotation % 2 else (w, d)
        self.margin = p['x'] - p['courtBounds'][0]
        self.controller = rotated((p['controller'][0]-instance['x'], 0,
                                   p['controller'][2]-instance['z']), -self.rotation)
        self.target = [] if reset else self.templates[instance['template']]
        if reset:
            self.box(-self.margin, 0, -self.margin, self.width-1+self.margin, 0,
                     self.depth-1+self.margin, 'grass')
            # Explicit clearance prevents procedural groundcover invading native required-air cells.
            self.box(0, 1, 0, self.width-1, 2, self.depth-1, 'air')

    def finish(self, instance):
        self.templates[instance['template']] = self.target
        self.target = self.shapes
        self.rotation = 0

    def surface_path(self, x0, z0, x1, z1, material='stone'):
        self.box(x0-1, 0, z0-1, x1+1, 0, z1+1, 'gravel')
        self.box(x0, 0, z0, x1, 0, z1, material)

    def water_bed(self, x0, z0, x1, z1):
        self.box(x0-1, -2, z0-1, x1+1, 0, z1+1, 'shadow')
        self.box(x0, -1, z0, x1, 0, z1, 'water')

    def side_gardens(self, light='sea', spacing=32):
        w, d, m = self.width, self.depth, self.margin
        for x in (-m+5, w+m-6):
            self.surface_path(x-1, 2, x+1, d-3)
            for z in range(12, d-5, spacing):
                self.planter(x, z, 9, 'z')
                self.bollard(x, z+10, light)

    def verge_cover(self):
        w, d, m = self.width, self.depth, self.margin
        plants = ('grass', 'fern', 'azure_bluet', 'oxeye_daisy')
        for x in range(-m+3, w+m-3, 4):
            for z in range(-m+3, d+m-3, 4):
                if 0 <= x < w and 0 <= z < d:
                    continue
                if self.floor_material(x,z) != 'minecraft:grass_block':
                    continue
                if any(s['bounds'][0] <= x <= s['bounds'][3] and s['bounds'][2] <= z <= s['bounds'][5]
                       and s['bounds'][1] <= 1 <= s['bounds'][4] for s in self.target):
                    continue
                self.box(x, 1, z, x, 1, z, plants[(x*7+z*13)%len(plants)])

    def ore(self):
        w, d, m = self.width, self.depth, self.margin
        cx, cz = (w-1)//2, (d-1)//2
        # A connected maintenance circuit with recessed planted panels, not a striped parking field.
        self.bevel((-3, -3, w+2, d+2), 0, 'shadow', 8)
        self.bevel((0, 0, w-1, d-1), 0, 'gravel', 7)
        for x0, x1 in ((12, cx-10), (cx+10, w-13)):
            for z0, z1 in ((15, cz-11), (cz+11, d-16)):
                self.bevel((x0, z0, x1, z1), 0, 'stone', 5)
                self.bevel((x0+2, z0+2, x1-2, z1-2), 0, 'grass', 4)
                self.bevel((x0+7, z0+9, x1-7, z1-9), 0, 'moss', 5)
        self.surface_path(cx-3, -m, cx+3, d+5, 'dark')
        self.surface_path(-4, cz-3, w+3, cz+3, 'dark')
        # Water is contained by full blocks and crosses beneath the maintenance paths.
        for x in (7, w-8):
            self.water_bed(x-1, 10, x+1, d-11)
            self.surface_path(x-3, cz-4, x+3, cz+4, 'dark')
        ax, _, az = self.controller
        self.surface_path(ax-2, -m, ax+2, max(az+2, 1))
        self.side_gardens(spacing=42)
        for x in (w//4, 3*w//4):
            self.tree(x, d+m-7, x)
            self.seat(x, d+m-12, 'north', 7)
        for x in (-m+9, w+m-10):
            self.box(x-3, 0, -m+5, x+3, 0, -m+11, 'dark')
            for a in (-2, 2):
                self.box(x+a, 1, -m+7, x+a, 6, -m+7, 'wall')
            self.box(x-3, 7, -m+6, x+3, 7, -m+8, 'dark_slab')
            self.box(x, 6, -m+7, x, 6, -m+7, 'lantern[hanging=true]')

    def biology(self):
        w, d, m = self.width, self.depth, self.margin
        ax, _, az = self.controller
        cx, cz = (w-1)/2, (d-1)/2
        # A botanical circuit and a fitted round entrance terrace join every approach.
        self.disc(cx, cz, w/2+3, 0, 'stone', rz=d/2+3)
        self.disc(cx, cz, w/2, 0, 'wood', rz=d/2)
        self.disc(cx, cz, w/2-4, 0, 'grass', rz=d/2-4)
        self.disc(ax, az, 25, 0, 'stone')
        self.disc(ax, az, 22, 0, 'wood')
        self.surface_path(ax-2, -m, ax+2, d+4, 'wood')
        self.surface_path(-5, az-2, w+4, az+2, 'wood')
        for x in (-m+5, w+m-6):
            self.surface_path(x-1, 5, x+1, d-6, 'wood')
            for z in (16, d-17):
                self.planter(x, z, 9, 'z')
                self.bollard(x, z+8, 'warm')
        for x in (w//4, 3*w//4):
            self.tree(x, d+m-6, x+1)
            self.seat(x, d+m-11, 'north')
        # Low trellis entrance, each lantern is hung from a real beam.
        for x in (ax-6, ax+6):
            self.box(x, 1, -7, x, 5, -7, 'trunk')
            self.planter(x, -m+2, 5)
        self.box(ax-7, 6, -8, ax+7, 6, -6, 'wood_slab')
        self.box(ax-6, 5, -8, ax+6, 5, -8, 'spruce_fence[east=true,west=true]')
        for x in (ax-4, ax+4):
            self.box(x, 5, -7, x, 5, -7, 'lantern[hanging=true]')

    def forge(self):
        w, d, m = self.width, self.depth, self.margin
        cx, cz = (w-1)/2, (d-1)/2
        self.disc(cx, cz, w/2+4, 0, 'shadow', thickness=3, rz=d/2+4)
        self.disc(cx, cz, w/2, 0, 'stone', thickness=3, rz=d/2)
        # The structure floats 52 blocks above the garden; nothing imitates a giant supporting podium.
        for x in (w//4, 3*w//4):
            self.water_bed(x-10, 17, x+10, d-18)
            for z in (d//4, 3*d//4):
                self.surface_path(x-12, z-2, x+12, z+2, 'copper_fresh')
        ax, _, az = self.controller
        self.surface_path(ax-3, -m, ax+3, d+5, 'dark')
        self.surface_path(-5, round(cz)-2, w+4, round(cz)+2, 'copper_fresh')
        self.side_gardens('amber', 38)
        for x in (12, w-13):
            for z in (21, d//2, d-22):
                self.tree(x, z, x+z)
        for x in (ax-12, ax+12):
            self.planter(x, -m+5, 11)
            self.seat(x, -m+9, 'south', 7)
        for x in range(4, w-4, 5):
            for z in range(5, d-4, 5):
                if self.floor_material(x,z) == 'minecraft:grass_block':
                    self.box(x,1,z,x,1,z,('fern','azure_bluet','grass')[(x+z)%3])

    def heart_support(self, p):
        x, _, z = self.controller
        top = p['elevation']
        # Native controller platform is 21x17 at y=21. Only that base gets a grounded pier.
        for y in range(0, 4):
            self.bevel((x-13, z-11, x+13, z+11), y, 'shadow', 5)
        for a in (-6, 6):
            for b in (-4, 4):
                self.box(x+a-1, 4, z+b-1, x+a+1, top-4, z+b+1, 'dark')
                self.box(x+a, 4, z+b, x+a, top-4, z+b, 'copper')
                self.box(x+a-1, 6, z+b-1, x+a+1, 6, z+b+1, 'shadow')
                self.box(x+a-1, top-5, z+b-1, x+a+1, top-5, z+b+1, 'shadow')
        # Four grounded piers carry a connected capital, leaving open arches between them.
        for y in (4, top-4):
            self.box(x-7, y, z-5, x+7, y, z-3, 'shadow')
            self.box(x-7, y, z+3, x+7, y, z+5, 'shadow')
            self.box(x-7, y, z-5, x-5, y, z+5, 'shadow')
            self.box(x+5, y, z-5, x+7, y, z+5, 'shadow')
        self.box(x-2, 4, z-1, x+2, top-4, z+1, 'tinted')
        for y in (6, 11, 16):
            self.box(x, y, z, x, y, z, 'sea')
        for y, r in ((top-3, 8), (top-2, 9), (top-1, 10), (top, 10)):
            self.bevel((x-r, z-r+2, x+r, z+r-2), y, 'shadow', 4)
        # A supported stair connects the ground jetty to the original platform.
        for step in range(top):
            zz = z-8-top+step
            self.box(x-2, 1, zz, x+2, step, zz, 'dark')
            self.box(x-2, step+1, zz, x+2, step+1, zz, 'deepslate_tile_stairs[facing=south]')


def build():
    layout = copy.deepcopy(read(WORLDGEN/'natural_woodland_v6_layout.json'))
    catalog = copy.deepcopy(read(WORLDGEN/'natural_woodland_v6_machines.json'))
    architecture = copy.deepcopy(read(WORLDGEN/'natural_woodland_v6_architecture.json'))
    # Scan positions are alternatives, not four simultaneously compatible structures.
    next(m for m in catalog['reservations'] if m['id'] == MOLECULAR)['modules'] = [
        next(m for m in catalog['reservations'] if m['id'] == MOLECULAR)['modules'][0]]
    scene = Details(architecture['scene'])
    for p, instance in zip(layout['plots'], scene.instances):
        if p['id'] == MOLECULAR:
            p['controllerMarkers'] = p['controllerMarkers'][:1]
        if p['id'] == FORGE:
            dy = 52 - p['elevation']
            p['elevation'] = 52
            p['controller'][1] += dy
            for marker in p['controllerMarkers']:
                marker['controller'][1] += dy
                marker['bounds'][1] += dy
                marker['bounds'][4] += dy
        if p['id'] in (ORE, BIO, FORGE):
            scene.begin(p, instance, reset=True)
            {ORE: scene.ore, BIO: scene.biology, FORGE: scene.forge}[p['id']]()
            scene.verge_cover()
            scene.finish(instance)
        elif p['id'] == HEART:
            scene.begin(p, instance)
            scene.heart_support(p)
            scene.finish(instance)
        else:
            # Remove the isolated short pale parking stripes inside ordinary machine grounds.
            w, _, d = p['size']
            if instance['rotation'] % 180:
                w, d = d, w
            scene.templates[instance['template']] = [s for s in scene.templates[instance['template']]
                if not (s['type'] == 'box' and s['material'] == 'pale' and
                        s['bounds'][1] == s['bounds'][4] == 0 and
                        0 <= s['bounds'][0] <= s['bounds'][3] < w and
                        0 <= s['bounds'][2] <= s['bounds'][5] < d and
                        s['bounds'][5]-s['bounds'][2] == 2 and
                        s['bounds'][3]-s['bounds'][0] <= 18)]
    architecture.update(refinedLighting=True, scene=scene.export())
    layout['maxStructureHeight'] = max(p['size'][1]+p['elevation']+1 for p in layout['plots'])
    points = [tuple(s['controller']) for p in layout['plots'] for s in [p,*p.get('controllerMarkers',[])]]
    assert len(layout['plots']) == 216 and len(points) == len(set(points)) == 351
    assert not any('smooth_stone' in b for b in scene.palette.values())
    for p, instance in zip(layout['plots'], scene.instances):
        x, z = p['x'], p['z']
        w, h, d = p['size']
        floor = 1+p['elevation']
        for shape in scene.templates[instance['template']]:
            if scene.palette[shape['material']] == 'minecraft:air':
                continue
            b = turn_bounds(shape['bounds'], instance['rotation']//90)
            b = [n+(instance['x'],instance['y'],instance['z'])[j%3] for j,n in enumerate(b)]
            assert not (b[0]<x+w and b[3]>=x and b[2]<z+d and b[5]>=z and b[1]<floor+h and b[4]>=floor), (p['id'], shape)
    return dict(machines=catalog, layout=layout, architecture=architecture)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--check', action='store_true')
    args = parser.parse_args()
    data = build()
    for kind, value in data.items():
        path = WORLDGEN/f'{PRESET}_{kind}.json'
        content = encode(value)+'\n'
        if args.check:
            if path.read_text(encoding='utf-8') != content:
                raise SystemExit(f'Resource differs: {path.name}')
        else:
            path.write_text(content, encoding='utf-8', newline='\n')
    print(f'{PRESET}: retained 2816 square, 216 machine positions, 135 fitted modules')


if __name__ == '__main__':
    main()
