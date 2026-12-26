"""V11 architectural kit. Coordinates are blocks above grade, local front is north.

All materials are static. In particular, the cyan light is a strip of sea
lanterns behind glass or a soffit, never a light block, entity or particle.
CampusScene rotates the geometry only, so use no directional stair states.
"""

PALETTE = {
    'stone': 'polished_andesite', 'kerb': 'polished_diorite', 'quartz': 'smooth_quartz',
    'ivory': 'white_concrete', 'alloy': 'light_gray_concrete', 'basalt': 'deepslate_tiles',
    'steel': 'gray_concrete', 'teal': 'waxed_oxidized_cut_copper', 'turquoise': 'cyan_concrete',
    'copper': 'waxed_exposed_cut_copper', 'bronze': 'yellow_terracotta', 'fern': 'green_terracotta',
    'blue': 'light_blue_concrete', 'violet': 'purple_terracotta',
    'lens': 'light_blue_stained_glass', 'glass': 'cyan_stained_glass', 'smoke': 'gray_stained_glass',
    'light': 'sea_lantern', 'warm': 'ochre_froglight', 'wood': 'stripped_spruce_wood',
    'seat': 'spruce_slab[type=bottom]', 'cap': 'smooth_quartz_slab[type=bottom]',
    'lid': 'deepslate_tile_slab[type=bottom]', 'lining': 'spruce_slab[type=top]',
    'hedge': 'azalea_leaves[persistent=true]', 'flowers': 'flowering_azalea_leaves[persistent=true]',
    'leaf': 'oak_leaves[persistent=true]', 'lime': 'birch_leaves[persistent=true]',
    'bark': 'dark_oak_wood', 'birch': 'birch_wood',
}


class Kit:
    def __init__(self):
        self.parts = {}

    def part(self, name):
        shapes = self.parts[name] = []

        def box(material, x, y, z, xx=None, yy=None, zz=None, *, kind='box'):
            end = (x if xx is None else xx, y if yy is None else yy, z if zz is None else zz)
            bounds = [op(i, j) for op in (min, max) for i, j in zip((x, y, z), end)]
            shapes.append({'type': kind, 'material': material, 'bounds': bounds})

        return box


def planting(kit):
    # Three profiles for the avenue, the terraces and the narrow service cuts.
    # Branches enter the crowns, with no unsupported fringe on the underside.
    for name, leaves, bark, h in (
        ('linden', 'leaf', 'bark', 6), ('birch', 'lime', 'birch', 8), ('azalea', 'hedge', 'bark', 5)
    ):
        b = kit.part(name)
        if name == 'birch':
            b(leaves, -2, h-3, -2, 2, h+4, 2, kind='ellipsoid')
            b(leaves, -1, h+1, -1, 1, h+6, 1, kind='ellipsoid')
            b(leaves, -2, h-4, -1, 0, h+1, 1, kind='ellipsoid')
        else:
            b(leaves, -3, h-2, -3, 3, h+2, 3, kind='ellipsoid')
            b(leaves, -2, h, -2, 2, h+4, 2, kind='ellipsoid')
            b('flowers' if name == 'azalea' else leaves, -3, h-1, -1, -1, h+2, 2, kind='ellipsoid')
            b(leaves, 0, h-2, -3, 3, h+1, 0, kind='ellipsoid')
            b(bark, -1, h-1, 0, 1, h-1, 0)
            b(bark, 0, h, -1, 0, h, 1)
        b(bark, 0, 1, 0, 0, h+1, 0)

    b = kit.part('bed')
    b('stone', -3, 1, -1, 3, 1, 1)
    b('hedge', -2, 1, -1, 2, 2, 0)
    b('flowers', -2, 2, 0, -1, 2, 0)
    b('flowers', 2, 2, -1)
    b('wood', -2, 1, 1, 2, 1, 1)
    for x in (-3, 3):
        b('cap', x, 2, -1, x, 2, 1)
        b('warm', x, 1, 0)

    b = kit.part('verge')
    b('hedge', -3, 1, 0, 3, 1, 0)
    b('flowers', -1, 1, 0, 0, 1, 0)
    for x in (-4, 4):
        b('kerb', x, 1, 0)
        b('lid', x, 2, 0)

    b = kit.part('bench')
    b('seat', -1, 1, 0, 1, 1, 0)
    b('wood', -1, 1, 1, 1, 1, 1)
    for x in (-2, 2):
        b('stone', x, 1, 0, x, 1, 1)
        b('warm', x, 1, 1)


def lamps(kit):
    # Bracket faces the pavement. The luminous core is inset one below
    # the head rather than relying on a hanging block at a chunk seam.
    b = kit.part('avenue')
    b('basalt', 0, 1, 0, 0, 2, 0)
    b('steel', 0, 3, 0, 0, 8, 0)
    b('teal', 0, 3, 0)
    b('ivory', 0, 8, -3, 0, 8, 0)
    b('light', 0, 7, -3, 0, 7, -2)
    b('steel', 0, 7, -1)
    b('lid', 0, 9, -3, 0, 9, 0)

    b = kit.part('bollard')
    b('basalt', 0, 1, 0)
    b('warm', 0, 2, 0)
    b('lid', 0, 3, 0)

    b = kit.part('blade')
    b('steel', 0, 1, 0, 0, 5, 0)
    b('light', 0, 3, 0, 0, 4, 0)
    b('quartz', 0, 1, 1, 0, 6, 1)
    b('cap', 0, 7, 1)

    b = kit.part('beacon')
    b('basalt', -1, 1, -1, 1, 2, 1)
    b('steel', -1, 3, 0, 1, 15, 0)
    b('light', 0, 3, -1, 0, 13, -1)
    b('glass', -1, 4, -1, -1, 13, -1)
    b('teal', -1, 14, -1, 0, 14, -1)
    b('quartz', 1, 3, -1, 1, 18, 1)
    b('quartz', -1, 3, 1, -1, 16, 1)
    b('light', 0, 11, 1, 0, 15, 1)
    b('cap', 1, 19, -1, 1, 19, 1)


def canopy(kit):
    # A split cantilever with slatted ceiling, open to the water on one
    # side and a glazed windbreak / seat on the other. 13 x 7 overall.
    b = kit.part('shelter')
    for x in (-5, 5):
        b('basalt', x-1, 1, 1, x+1, 1, 2)
        b('steel', x, 2, 1, x, 6, 2)
        b('warm', x, 4, 1)
        b('steel', x, 5, -1, x, 5, 0)
        b('quartz', x, 6, -3, x, 6, 3)
    b('steel', -5, 5, 2, 5, 5, 2)
    b('glass', -4, 1, 2, 4, 4, 2)
    b('wood', -3, 1, 1, 3, 1, 1)
    b('seat', -3, 1, 0, 3, 1, 0)
    b('lens', -4, 6, -2, 4, 6, 2)
    for x in (-4, -2, 0, 2, 4):
        b('lining', x, 5, -2, x, 5, 1)
    for z in (-3, 3):
        b('ivory', -6, 6, z, 6, 6, z)
    b('light', -2, 6, -3, 2, 6, -3)
    b('cap', -6, 7, -3, 6, 7, -3)
    b('teal', -6, 6, 0, -6, 6, 2)
    b('teal', 6, 6, 0, 6, 6, 2)

    # Swept, low dock rail: no obstacle on the rear promenade.
    b = kit.part('balcony')
    b('glass', -5, 1, -3, 5, 1, -3)
    b('lid', -5, 2, -3, 5, 2, -3)
    for x in (-6, 6):
        b('stone', x, 1, -3, x, 1, -1)
        b('warm', x, 2, -3)
        b('cap', x, 3, -3)
    b('seat', -2, 1, 0, 2, 1, 0)
    b('wood', -2, 1, 1, 2, 1, 1)
    for x in (-5, 5):
        b('hedge', x-1, 1, 1, x+1, 1, 1)
        b('flowers', x, 2, 1)


def portal(kit, side, high):
    """Paired offset fins framing the distant machines, with a lobby at street level."""
    h = 24 if high else 17
    b = kit.part(('north' if high else 'east') + ('_left' if side == -1 else '_right'))
    # Local +x points outward on the right pier. Mirrors swap the office wing.
    s = side
    b('basalt', -6, 1, -4, 6, 1, 5)
    b('steel', -s, 1, -4, s, h, 3)
    b('teal', -s, 2, -5, s, h-2, -5)
    b('light', 0, 3, -5, 0, h-3, -5)
    b('glass', s*2, 2, -3, s*6, h-5, 4)
    b('lens', s*2, 2, 4, s*6, h-5, 4)
    b('glass', -s*2, 2, -4, -s*6, h-1, 2)
    for z in (-5, 3):
        for x in (-6, -2):
            b('quartz', s*x, 1, z, s*x, h+2, z)
        b('quartz', -6*s, h+2, z, -2*s, h+2, z)
        b('light', -5*s, h+1, z, -3*s, h+1, z)
        for x in (2, 4, 6):
            b('alloy', s*x, 6, z+1, s*x, h-4, z+1)
    for x in (-6, -2):
        b('quartz', s*x, h+2, -4, s*x, h+2, 2)
        b('quartz', s*x, 1, -4, s*x, 1, 2)
    b('steel', -6*s, h, -4, -2*s, h, 2)
    b('light', -6*s, h+1, -4, -6*s, h+1, 2)
    b('ivory', s, h-4, -4, 7*s, h-4, 5)
    for y in range(6, h-4, 5):
        b('steel', -s*6, y, -4, s*6, y, 4)
        b('ivory', 2*s, y, -5, 7*s, y, 5)
        b('teal', 2*s, y+1, -4, 6*s, y+1, -4)
    # Open canopy and two laminated timber soffits on both street fronts.
    for z in (-6, 6):
        b('steel', -7, 6, z, 7, 6, z)
        b('cap', -7, 7, z, 7, 7, z)
        b('warm', -2, 5, z, 2, 5, z)
        b('ivory', 6*s, 1, z, 6*s, 5, z)
        b('wood', 2*s, 1, z, 2*s, 5, z)
        b('wood', -6*s, 1, z, -6*s, 5, z)
        b('lining', -5*s, 5, z, -3*s, 5, z)
        b('quartz', -7, 6, z + (1 if z > 0 else -1), 7, 6, z + (1 if z > 0 else -1))
    b('quartz', -7, 6, -5, 7, 6, 5)
    b('cap', -7, 7, -5, -7, 7, 5)
    b('teal', 7, 6, -5, 7, 6, 5)
    b('warm', -s*4, 4, -4)
    b('warm', s*4, 4, 4)


def gallery(kit):
    # Open four-way conservatory at the corners of the AE parterre.
    b = kit.part('atrium')
    for x in (-6, 6):
        for z in (-6, 6):
            b('basalt', x-1, 1, z-1, x+1, 1, z+1)
            b('steel', x, 2, z, x, 12, z)
            b('quartz', x, 2, z+z//6, x, 9, z+z//6)
            b('wood', x+x//6, 2, z, x+x//6, 9, z)
            b('warm', x, 9, z)
        b('glass', x, 1, -5, x, 7, -3)
        b('glass', x, 1, 3, x, 7, 5)
        b('lens', -5, 1, x, -3, 7, x)
        b('lens', 3, 1, x, 5, 7, x)
        b('quartz', x, 8, -8, x, 8, 8)
        b('quartz', -8, 8, x, 8, 8, x)
        b('light', -2, 8, x, 2, 8, x)
        b('light', x, 8, -2, x, 8, 2)
        b('wood', x, 12, -6, x, 12, 6)
        b('wood', -6, 12, x, 6, 12, x)
        b('seat', x//2, 1, -4, x//2, 1, -2)
        b('hedge', x//2, 1, 3, x//2, 2, 4)
        b('flowers', x//2, 2, 3)
    b('lens', -5, 12, -5, 5, 12, 5)
    b('light', -1, 12, -1, 1, 12, 1)
    for x in range(-6, 7, 2):
        b('cap', x, 13, -7, x, 13, 7)
    for i in (-8, 8):
        b('teal', i, 8, -8, i, 8, 8)
        b('teal', -8, 8, i, 8, 8, i)
        b('cap', -8, 9, i, 8, 9, i)
        b('cap', i, 9, -7, i, 9, 7)

    # A shaded inspection walk or exposed pipe rack. The walkway underneath
    # the trusses stays at least three blocks wide and four blocks high.
    for factory in (False, True):
        b = kit.part('pipes' if factory else 'arcade')
        for x in (-7, 0, 7):
            for z in (-2, 2):
                b('basalt', x, 1, z)
                b('steel', x, 2, z, x, 6, z)
                b('copper' if factory else 'teal', x, 3, z)
            b('alloy', x, 6, -3, x, 6, 3)
            b('warm', x, 5, 0)
        for z in (-3, 3):
            b('steel' if factory else 'ivory', -7, 6, z, 7, 6, z)
            b('lid' if factory else 'cap', -7, 7, z, 7, 7, z)
        if factory:
            for z, mat in ((-2, 'copper'), (0, 'steel'), (1, 'alloy')):
                b(mat, -7, 7, z, 7, 7, z)
                for x in (-7, 7):
                    b(mat, x, 6, z, x, 8, z)
            for x in (-4, 4):
                b('alloy', x, 6, -3, x, 6, 3)
                b('warm', x, 6, -3)
        else:
            for x in (-6, 1):
                b('lens', x, 6, -2, x+5, 6, 2)
                b('glass', x, 1, 2, x+5, 4, 2)
                b('wood', x, 1, 1, x+5, 1, 1)
                b('seat', x, 1, 0, x+5, 1, 0)


def sculpture(kit):
    # A split annulus set on a dark plinth in the reflecting basins.
    b = kit.part('orbit')
    b('basalt', -4, 1, -1, 4, 1, 1)
    b('light', -1, 1, -1, 1, 1, 1)
    for side in (-1, 1):
        z = 0 if side > 0 else -1
        for x, y, u, v in ((1, 2, 3, 3), (3, 3, 5, 4), (5, 4, 6, 7),
                            (5, 7, 5, 9), (3, 9, 5, 10), (1, 10, 3, 11)):
            b('quartz' if side > 0 else 'teal', x*side, y, z, u*side, v, z+1)
        b('light', side, 10, z, side, 11, z+1)
        b('copper', 2*side, 3, z)


def workshop(kit):
    """A 7 x 3 service bay for the first machines, outside the working aisle."""
    for name in ('manifold', 'nursery', 'awning'):
        b = kit.part(name)
        for x in (-3, 3):
            b('basalt', x, 1, 0)
            b('steel' if name == 'manifold' else 'wood', x, 2, 0, x, 4, 0)
            b('kerb', x, 4, -1, x, 4, 1)
        if name == 'manifold':
            b('steel', -3, 4, 0, 3, 4, 0)
            b('copper', -3, 4, -1, 3, 4, -1)
            b('alloy', -3, 4, 1, 3, 4, 1)
            b('warm', -1, 3, 0, 1, 3, 0)
            for x in (-3, 3):
                b('copper', x, 1, -1, x, 3, -1)
                b('lid', x, 5, -1, x, 5, 1)
        else:
            b('teal', -3, 4, 1, 3, 4, 1)
            b('lens', -2, 4, 0, 2, 4, 0)
            b('quartz', -3, 4, -1, 3, 4, -1)
            b('light', 0, 4, -1)
            b('wood', -2, 1, 1, 2, 1, 1)
            if name == 'awning':
                b('seat', -2, 1, 0, 2, 1, 0)
                b('glass', -2, 2, 1, 2, 3, 1)
            else:
                b('hedge', -2, 2, 1, 2, 2, 1)
                b('flowers', -1, 2, 1, 0, 3, 1)
                for x in (-3, -1, 1, 3):
                    b('cap', x, 5, -1, x, 5, 1)


def templates():
    kit = Kit()
    planting(kit)
    lamps(kit)
    canopy(kit)
    for s in (-1, 1):
        for high in (False, True):
            portal(kit, s, high)
    gallery(kit)
    sculpture(kit)
    workshop(kit)
    return kit.parts
