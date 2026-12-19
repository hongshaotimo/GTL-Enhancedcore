"""Lay out the full-size woodland park around its existing boulevards and lake woods."""
import argparse
import gzip
import json

from revise_natural_woodland import WORLDGEN, STATION, contains, encode, footprint, overlaps, read, walk, walk_bounds

PRESET = 'natural_woodland_v5'
BOUNDS = (-1232, -1232, 1231, 1231)
HEART = 'gtladditions:heart_of_the_cosmos'
GRAPH = 'gtladditions:arcanic_astrograph'
# x, z, extra height, court bounds and a ground-level arrival (before any steps).
SITES = {
    (HEART, 0): (-276, -984, 12, (-293, -1024, -62, -741), (-161, -1020)),
    (STATION, 0): (1000, 522, 8, (981, 505, 1204, 608), (979, 558)),
    (STATION, 1): (1000, 704, 8, (981, 687, 1204, 790), (979, 740)),
    (GRAPH, 0): (501, 973, 0, (489, 949, 803, 1143), (646, 952)),
    ('gtceu:nano_core', 0): (1000, 45, 0, (985, 28, 1114, 157), (1050, 31)),
    ('gtl_enhancedcore:causality_terminal', 0): (-1140, -345, 0, (-1156, -361, -945, -248), (-1050, -355)),
    ('gtceu:advanced_neutron_activator', 0): (628, -1094, 0, (610, -1117, 769, -1008), (689, -1114)),
    ('gtceu:mage_assembler', 0): (193, 1011, 0, (178, 984, 327, 1140), (252, 989)),
}


def bounds_object(box):
    return dict(zip(('minX', 'minZ', 'maxX', 'maxZ'), box))


def move(plot, x, z, dy, court, forecourt):
    dx, dz = x - plot['x'], z - plot['z']
    delta = (dx, dy, dz)
    plot.update(x=x, z=z, courtBounds=court, forecourt=forecourt)
    if dy:
        plot['elevation'] = dy
    plot['controller'] = [c + n for c, n in zip(plot['controller'], delta)]
    for marker in plot.get('controllerMarkers', []):
        marker['controller'] = [c + n for c, n in zip(marker['controller'], delta)]
        marker['bounds'] = [c + n for c, n in zip(marker['bounds'], delta * 2)]


def outer_roads(original):
    """Move the edge loop and continue the old carriageways and flanking walks at their original axes."""
    lo, _, hi, _ = BOUNDS
    outer = [r for r in original if abs(r['axis']) == 988 and r['halfWidth'] == 12]
    additions = [dict(r, axis=lo+12 if r['axis'] < 0 else hi+1-12, start=lo, end=hi) for r in outer]
    for road in original:
        if road in outer or (road['start'], road['end']) != (-1000, 999):
            continue
        additions += [dict(road, start=lo, end=-1001), dict(road, start=1000, end=hi)]
    return outer, additions


# Keep the low grass and flowers in the direct view, with taller groups outside these openings.
QUIET = [(-262, -1192, -65, -1001), (-300, -1013, -55, -737), (976, 493, 1203, 609), (976, 685, 1203, 803), (490, 949, 803, 1143)]

# Outside the former border: alternate lakeside walks, woods and planted rest stops rather than a bare buffer band.
# Within it: the new gardens occupy the removed yards, not the existing lake basins.
PARKS = [
    ((-1188, -1188, -1024, -1030), 1), ((-1014, -1188, -468, -1030), 6),
    ((-352, -1189, -271, -1030), 2), ((50, -1190, 348, -1014), 3),
    ((473, -1189, 599, -1009), 1), ((834, -1187, 1177, -1010), 7),
    ((-1189, -955, -1010, -453), 3), ((-1191, 53, -1012, 351), 4),
    ((-1189, 464, -1011, 948), 1), ((-1188, 1018, -1030, 1188), 2),
    ((-993, 1018, -462, 1188), 6), ((-349, 1014, -52, 1189), 4),
    ((54, 1020, 157, 1187), 2), ((848, 1020, 1186, 1187), 0),
    ((1022, 843, 1185, 1000), 1), ((1009, 199, 1188, 356), 2),
    ((1010, -364, 1188, -53), 4), ((1009, -963, 1188, -452), 0),
    ((1001, 611, 1189, 682), 2),
    ((445, 602, 646, 665), 4), ((449, 718, 719, 849), 7),
    ((768, 712, 931, 772), 2), ((588, 50, 685, 136), 2),
    ((-781, -345, -623, -272), 2), ((566, -504, 672, -448), 1),
    ((200, 449, 305, 547), 2),
]


def scene():
    """The large machines keep their exact dimensions; the garden under them becomes part of the architecture."""
    palette = dict(soil='minecraft:grass_block', rock='minecraft:stone_bricks', trim='minecraft:polished_andesite',
                   shadow='minecraft:tuff', pale='minecraft:smooth_stone', pavers='minecraft:andesite',
                   wood='minecraft:spruce_planks', stair='minecraft:smooth_stone_slab', earth='minecraft:coarse_dirt',
                   hedge='minecraft:azalea_leaves[persistent=true]', flower='minecraft:flowering_azalea_leaves[persistent=true]',
                   white='minecraft:oxeye_daisy', lilac='minecraft:allium',
                   post='minecraft:stone_brick_wall[up=true]',
                   lantern='minecraft:lantern', soul='minecraft:soul_lantern', inlay='minecraft:sea_lantern')
    # Surface and path palettes are restrained; lighting is mostly recessed or on a single slender post.
    shapes = []

    def box(x0, y0, z0, x1, y1, z1, material):
        shapes.append(dict(type='box', bounds=[x0, y0, z0, x1, y1, z1], material=material))

    def disc(x0, z0, x1, z1, y, material):
        shapes.append(dict(type='cylinder', axis='y', bounds=[x0, y, z0, x1, y, z1], material=material))

    def curb(box2, low, high, material, corner):
        x0, z0, x1, z1 = box2
        shapes.append(dict(type='polygon', axis='y', bounds=[x0, low, z0, x1, high, z1], material=material,
                           points=[(x0+corner,z0), (x1-corner,z0), (x1,z0+corner), (x1,z1-corner),
                                   (x1-corner,z1), (x0+corner,z1), (x0,z1-corner), (x0,z0+corner)]))

    def lamp(x, y, z, style):
        box(x,y,z,x,y+1,z,'post')
        box(x,y+2,z,x,y+2,z,style)

    def planter(x, y, z, along_x, variation):
        dx, dz = (3, 1) if along_x else (1, 3)
        box(x-dx,y,z-dz,x+dx,y,z+dz,'trim')
        box(x-dx+1,y,z-dz+1,x+dx-1,y,z+dz-1,'earth')
        for i in range(-2,3):
            a, b = (x+i,z) if along_x else (x,z+i)
            block = ('flower' if variation % 2 == 0 else 'hedge') if abs(i) <= 1 else ('white' if variation % 3 == 0 else 'lilac')
            box(a,y+1,b,a,y+1,b,block)

    def seat(x, z, along_x):
        dx, dz = (2,0) if along_x else (0,2)
        box(x-dx,0,z-dz,x+dx,0,z+dz,'pavers')
        box(x-dx,1,z-dz,x+dx,1,z+dz,'wood')

    def ramp(across, first, rise, width, west):
        for i in range(rise * 2):
            along = first + i
            height = (i + 1) // 2
            area = (along, across-width, along, across+width) if west else (across-width, along, across+width, along)
            x0,z0,x1,z1 = area
            box(x0,0,z0,x1,height,z1,'rock')
            top = height + (i % 2 == 0)
            box(x0,top,z0,x1,top,z1,'stair' if i % 2 == 0 else 'pale')

    # Terraced north observatory. The paddock rolls away into framed meadows instead of a tall sheer concrete deck.
    curb((-293,-1000,-62,-741),1,3,'shadow',16)
    curb((-291,-996,-65,-744),2,6,'rock',13)
    curb((-286,-991,-71,-750),6,10,'trim',8)
    curb((-281,-986,-74,-753),10,12,'soil',2)
    disc(-271,-977,-85,-768,12,'pavers')
    disc(-265,-970,-91,-775,12,'soil')
    disc(-218,-926,-137,-819,12,'pale')
    disc(-213,-920,-142,-825,12,'soil')
    box(-165,12,-986,-157,12,-755,'pavers')
    box(-274,12,-892,-82,12,-885,'pavers')
    box(-167,0,-1195,-155,0,-1001,'pale')
    disc(-191,-1140,-131,-1080,0,'pavers')
    disc(-186,-1135,-136,-1085,0,'soil')
    box(-165,0,-1140,-157,0,-1080,'pale')
    box(-192,0,-1114,-130,0,-1106,'pale')
    ramp(-161,-1010,12,8,False)
    for z in (-1172,-1145,-1110,-1071,-1044,-1016):
        for x in (-173,-149):
            lamp(x,1,z,'lantern' if z % 2 == 0 else 'soul')
        for x in (-180,-142):
            planter(x,0,z,False,z)
    for x in (-187,-135):
        seat(x,-1128,False)
        seat(x,-1092,False)
    for x in (-284,-72):
        for z in (-968,-770):
            box(x-1,10,z-1,x+1,10,z+1,'trim')
            lamp(x,11,z,'soul')

    # The matching docks are side by side, looking west across the retained lake/meadow edge.
    for cz in (558,740):
        curb((990,cz-50,1202,cz+50),1,2,'shadow',12)
        curb((993,cz-45,1200,cz+45),2,5,'rock',7)
        curb((997,cz-40,1194,cz+40),5,8,'soil',3)
        box(997,8,cz-5,1193,8,cz+5,'pale')
        for z in (cz-28,cz+25):
            box(1002,8,z,1189,8,z+3,'pavers')
        for x in (1011,1055,1099,1143,1184):
            box(x,8,cz-29,x+1,8,cz+28,'pavers')
            for z in (cz-29,cz-5,cz+5,cz+28):
                box(x,8,z,x+1,8,z,'inlay')
        ramp(cz,981,8,6,True)
        for side in (-1,1):
            lamp(986,1,cz+side*9,'lantern')
            for x in (1010,1052,1094,1136,1178):
                planter(x,8,cz+side*38,True,x//42)
                box(x-6,8,cz+side*39,x-6,8,cz+side*39,'inlay')
            seat(983,cz+side*15,False)
            planter(986,0,cz+side*26,False,side)

    # The astrograph has its own lawn instead of a second giant grey forecourt behind the stations.
    box(501,0,973,791,0,1121,'soil')
    disc(513,978,779,1118,0,'pavers')
    disc(519,983,773,1113,0,'soil')
    disc(587,996,705,1101,0,'pale')
    disc(595,1004,697,1093,0,'soil')
    box(642,0,949,650,0,1121,'pavers')
    box(511,0,1047,781,0,1054,'pavers')
    for x in (604,688):
        lamp(x,1,964,'soul')
        planter(x,0,957,True,x)
        seat(x,951,True)
    return dict(palette=palette, shapes=shapes)


def build():
    base = 'natural_woodland_v4'
    layout = read(WORLDGEN / f'{base}_layout.json')
    catalog = read(WORLDGEN / f'{base}_machines.json')
    architecture = read(WORLDGEN / f'{base}_architecture.json')
    with gzip.open(WORLDGEN / 'campus_woodland_layout.json.gz', 'rt', encoding='utf-8') as stream:
        original = json.load(stream)['plan']
    original_modules = [m for p in layout['plots'] for m in p.get('controllerMarkers', [])]
    machines = {m['id']: m for m in catalog['reservations']}
    if not SITES.keys() <= {(p['id'],p['slotIndex']) for p in layout['plots']}:
        raise ValueError('An edited site no longer exists in the previous layout')
    layout['bounds'] = BOUNDS
    for plot in layout['plots']:
        key = (plot['id'], plot['slotIndex'])
        if key in SITES:
            move(plot,*SITES[key])
        layout['maxStructureHeight'] = max(layout['maxStructureHeight'], machines[plot['id']]['size'][1] + plot.get('elevation',0) + 1)

    retired, extended = outer_roads(original['streets'])
    # Local walks under the old heart location retire; replace them with a real approach from the new perimeter.
    architecture['removeWalks'] += retired
    retired_approach = [walk(False,-910,-289,-33), walk(True,-287,-912,-909), walk(True,-34,-912,-909),
                        walk(False,632,434,453), walk(False,692,434,684), walk(False,687,682,747),
                        walk(True,747,687,736), walk(False,735,745,753)]
    architecture['addWalks'] = [r for r in architecture['addWalks'] if r not in retired_approach] + extended
    add = architecture['addWalks'].append
    # Court entrances and scenic footpaths, kept continuous to the boulevard network.
    for w in [walk(False, -1110, -370, -33), walk(True, -161, -1220, -1010),
              walk(True, 979, 428, 950), walk(False, 430, 979, 1220), walk(False, 950, 803, 979),
              walk(False, 32, 978, 1052), walk(True, 1050, 12, 29),
              walk(False, -358, -1220, -946), walk(False, -1114, 430, 689),
              walk(False, 989, 32, 252), walk(False, 952, 430, 835),
              walk(True, -1001, -1028, -452), walk(False, -1190, -1220, -432),
              walk(False, -1010, 431, 1220), walk(True, 1197, -1009, -451),
              walk(False, 1189, -1220, -431), walk(False, 1010, -1220, -431),
              walk(True, -1040, 432, 1010), walk(True, 835, 951, 1190),
              walk(False, 1007, 835, 1220), walk(False, 186, 1008, 1220)]:
        add(w)
    architecture.update(addParks=[dict(bounds=bounds_object(b),variant=variant) for b,variant in PARKS],
                        quietLawns=[bounds_object(b) for b in QUIET], scene=scene())

    roads = [walk_bounds(w) for w in original['streets'] if w not in architecture['removeWalks']] + [walk_bounds(w) for w in architecture['addWalks']]
    old_lakes = {tuple(park['bounds'].values()) for local in original['index'].values() for park in local['landscapes']
                 if park['variant'] % 3 == 0 and min(park['bounds']['maxX']-park['bounds']['minX'],park['bounds']['maxZ']-park['bounds']['minZ']) >= 64}
    reserved = [tuple(layout['aeBounds']), *[footprint(w['x'],w['z'],w['width'],w['depth']) for w in original['workshops']]]
    for p in layout['plots']:
        w, _, d = machines[p['id']]['size']
        envelope = footprint(p['x'],p['z'],w,d)
        court = p.get('courtBounds', (envelope[0]-8,envelope[1]-12,envelope[2]+8,envelope[3]+8))
        if not contains(BOUNDS,court) or not contains(court,envelope) or any(overlaps(envelope,b) for b in [*roads,*old_lakes]) or any(overlaps(court,b) for b in reserved):
            raise ValueError(f'Occupied or out of bounds: {p["id"]} {envelope} {court}')
        reserved.append(court)
    sites = [tuple(p['controller']) for plot in layout['plots'] for p in [plot,*plot.get('controllerMarkers',[])]]
    assert len(sites) == len(set(sites)) and len(sites) == len(layout['plots']) + len(original_modules)
    for i,(park, _) in enumerate(PARKS):
        collisions = [other for other in [*reserved,*old_lakes,*[b for b,_ in PARKS[:i]]] if overlaps(park,other)]
        if not contains(BOUNDS,park) or collisions:
            raise ValueError(f'Park overlaps an existing machine, lake or garden: {park} vs {collisions}')
    return dict(machines=catalog,layout=layout,architecture=architecture)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--check', action='store_true')
    args = parser.parse_args()
    for kind, data in build().items():
        path = WORLDGEN / f'{PRESET}_{kind}.json'
        text = encode(data) + '\n'
        if args.check:
            if text != path.read_text(encoding='utf-8'):
                raise SystemExit(f'Resource differs: {path.name}')
        else:
            path.write_text(text,encoding='utf-8',newline='\n')


if __name__ == '__main__':
    main()
