"""The park kit: low planted furniture, light timber arcades, entrance bridges."""

from furniture import Kit
from botany import planting


def seats(kit):
    # A seat's front faces -Z. Planters always include soil under each stem.
    b = kit.part('bench')
    b('seat', -2, 1, 0, 2, 1, 0)
    b('wood', -2, 1, 1, 2, 1, 1)
    b('seat', -2, 2, 1, 2, 2, 1)
    for x in (-2, 2):
        b('slab', x, 1, 0)
        b('basalt', x, 1, 1)
    b = kit.part('bed')
    b('stone', -3, 1, -1, 3, 1, 1)
    b('wood', -2, 1, -1, 2, 1, -1)
    b('moss', -2, 1, 0, 2, 1, 0)
    b('hedge', -2, 2, 1, 2, 2, 1)
    for i, m in enumerate(('snow', 'violetBloom', 'daisy', 'violetBloom', 'snow')):
        b(m, i - 2, 2, 0)
    for x in (-3, 3):
        b('warm', x, 1, 0)
        b('cap', x, 2, -1, x, 2, 1)
    b = kit.part('verge')
    b('hedge', -3, 1, 0, 3, 1, 0)
    b('flowers', -2, 1, 0, -1, 1, 0)
    b('flowers', 2, 1, 0)
    b = kit.part('boxwood')
    b('hedge', -2, 1, -1, 2, 1, 1, kind='ellipsoid')
    b('hedge', -1, 1, 0, 1, 2, 0)
    b('flowers', 0, 2, 0, 1, 2, 0)
    b = kit.part('rockery')
    b('rock', -2, 1, 0, 0, 2, 1, kind='ellipsoid')
    b('granite', -1, 1, -1, 0, 3, 0, kind='ellipsoid')
    b('rock', 0, 1, -1, 2, 1, 0)
    b('hedge', 1, 1, 0, 2, 2, 1, kind='ellipsoid')
    b('flowers', 2, 2, 1)


def lights(kit):
    b = kit.part('avenue')
    b('basalt', 0, 1, 0)
    b('post', 0, 2, 0, 0, 7, 0)
    b('wood', 0, 8, 0)
    b('edge', 0, 8, -3, 0, 8, -1)
    b('lid', 0, 9, -3, 0, 9, 0)
    b('warm', 0, 8, -3, 0, 8, -2)
    b = kit.part('bollard')
    b('warm', 0, 1, 0)
    b('lid', 0, 2, 0)
    b = kit.part('blade')
    b('basalt', 0, 1, 0)
    b('post', 0, 2, 0, 0, 4, 0)
    b('warm', 0, 5, 0)
    b('lid', 0, 6, 0)
    # Paired entry markers have a sheltered light and a folded white top.
    b = kit.part('beacon')
    b('basalt', -1, 1, -1, 1, 1, 1)
    b('wood', 0, 2, 0, 0, 9, 0)
    b('warm', 0, 3, -1, 0, 8, -1)
    for s in (-1, 1):
        b('steel', s, 2, 0, s, 9, 0)
        b('quartz', s, 5, 1, s, 10, 1)
    b('quartz', -1, 10, -1, 1, 10, 0)
    b('slat', -1, 9, -1, 1, 9, -1)


def shelter(kit, name, span, open_back):
    """Low, transparent roof with recesses for flowers, warm lights and seats."""
    b = kit.part(name)
    r = span - 1
    for s in (-1, 1):
        x = s * r
        b('basalt', x, 1, 1, x, 1, 2)
        b('wood', x, 2, 1, x, 5, 1)
        b('steel', x, 2, 2, x, 6, 2)
        b('wood', x, 5, -1, x, 5, 0)
        b('quartz', x, 6, -3, x, 6, 3)
        b('warm', x, 5, 0)
        b('seat', x - 2 * s, 1, 0, x - s, 1, 0)
        b('wood', x - 2 * s, 1, 1, x - s, 1, 1)
        if open_back:
            b('moss', x - 2 * s, 1, 2, x - s, 1, 2)
            b('seedling', x - 2 * s, 2, 2)
            b('bud', x - s, 2, 2)
    b('mist', 1 - r, 6, -2, r - 1, 6, 2)
    for z in (-3, 3):
        b('quartz', -span, 6, z, span, 6, z)
        b('slat', -span, 5, z, span, 5, z)
    for x in range(2 - r, r, 2):
        b('maple', x, 6, -2, x, 6, 2)
    for x in (-span, span):
        b('quartz', x, 6, -3, x, 6, 3)
        b('hedge', x, 1, 0, x, 1, 2)
        b('flowers', x, 2, 1)
    if not open_back:
        b('clear', 1 - r, 1, 2, r - 1, 4, 2)
        b('wood', 1 - r, 5, 2, r - 1, 5, 2)
        b('seat', 1 - r, 1, 0, r - 1, 1, 0)
        b('wood', 1 - r, 1, 1, r - 1, 1, 1)
    b('warm', -1, 5, -2, 1, 5, -2)


def arcade(kit):
    shelter(kit, 'arcade', 7, True)
    shelter(kit, 'shelter', 6, False)
    # A continuous slatted promenade is built from these genuinely open bays.
    b = kit.part('pergola')
    for s in (-1, 1):
        z = 3 * s
        for x in (-6, 6):
            b('basalt', x, 1, z)
            b('wood', x, 2, z, x, 6, z)
            b('warm', x, 5, z)
        b('beam', -7, 6, z, 7, 6, z)
        b('cap', -7, 7, z, 7, 7, z)
        b('seat', -4, 1, 2 * s, 4, 1, 2 * s)
        b('wood', -4, 1, z, 4, 1, z)
        b('hedge', -4, 2, z, -3, 2, z)
        b('flowers', 3, 2, z, 4, 2, z)
    for x in range(-6, 7, 2):
        b('maple', x, 6, -2, x, 6, 2)
    b('mist', -5, 7, -2, 5, 7, 2)
    for x in (-4, 4):
        b('warm', x, 6, 0)

    # Compact kiosks for the narrow parcels; the back stays open on two sides.
    b = kit.part('alcove')
    for x in (-2, 2):
        b('wood', x, 1, 1, x, 4, 1)
        b('wood', x, 4, 0)
        b('warm', x, 4, -1)
        b('moss', x, 1, 0)
        b('bud', x, 2, 0)
    b('quartz', -3, 5, -1, 3, 5, 1)
    b('mist', -1, 5, 0, 1, 5, 0)
    b('slat', -1, 4, -1, 1, 4, -1)
    b('wood', -1, 1, 1, 1, 1, 1)
    b('seat', -1, 1, 0, 1, 1, 0)
    b('clear', -1, 2, 1, 1, 4, 1)


def concourse(kit):
    """Four identical open skywalks. The two switchback stairs use half steps.

    Local Z=-10 faces the central plaza. Both stairs rise 7+7 metres and
    turn on a full landing. No orientation-dependent stair block states.
    """
    b = kit.part('concourse')
    # The bridge crosses the boulevard between two offset winter gardens.
    # Its clear walking band is 7 m wide and opens onto the four long axes.
    b('steel', -17, 13, -6, 17, 13, 6)
    b('plank', -17, 14, -5, 17, 14, 5)
    for z in (-6, 6):
        sign = z // 6
        b('quartz', -17, 13, z, 17, 14, z)
        b('slat', -16, 12, z, 16, 12, z)
        b('wood', -16, 14, z - sign, 16, 14, z - sign)
        b('clear', -15, 15, z, 15, 16, z)
        b('rail', -15, 17, z, 15, 17, z)
        # Alternate open windows and spill-over planted balconies.
        for x in (-12, 0, 12):
            b('stone', x - 3, 14, z + sign, x + 3, 14, z + sign)
            b('hedge', x - 3, 15, z + sign, x + 3, 15, z + sign)
            b('flowers', x - 2, 15, z + sign, x, 15, z + sign)
            b('moss', x - 2, 15, z, x + 2, 15, z)
            for u in (-2, 0, 2):
                b('bud' if u == 0 else 'seedling', x + u, 16, z)
            b('warm', x - 2, 14, z + sign)
            b('warm', x + 2, 14, z + sign)
            b('wood', x - 2, 15, z - sign, x + 2, 15, z - sign)
            b('seat', x - 2, 15, z - 2 * sign, x + 2, 15, z - 2 * sign)
        for x in (-5, 5):
            b('teal', x, 15, z, x, 19, z)
            b('warm', x, 18, z)
    for x in range(-15, 16, 3):
        b('beam', x, 12, -5, x, 12, 5)
        b('warm', x, 12, -2, x, 12, 2)
    # Skylights between the white ribbons, and a narrow glazed canopy which
    # leaves the balustrades and the grove behind the bridge visible.
    b('lens', -16, 20, -5, 16, 20, 5)
    for z in (-6, 6):
        b('ivory', -17, 20, z, 17, 20, z)
        b('wood', -16, 19, z, 16, 19, z)
        b('cap', -17, 21, z, 17, 21, z)
        b('warm', -1, 19, z, 1, 19, z)
    for x in range(-15, 16, 3):
        b('maple', x, 20, -5, x, 20, 5)
    # Stepped soffits at the abutments make the bridge read as a single
    # span rather than a flat unsupported bar.
    for s in (-1, 1):
        for x in range(9, 15):
            low = 12 - round(4 * ((x - 9) / 5) ** 2)
            b('wood', s * x, low, -4, s * x, 12, 4)
            for z in (-5, 5):
                b('quartz', s * x, low, z, s * x, 12, z)
                b('light', s * x, low + 1, z)
        # Clear width 3 on each flight, 4 on the return landing. There is
        # no wall at the top of the stair or on its approach from the hub.
        for j in range(14):
            z = j - 7
            y = 1 + j // 2
            b('quartz', s * 19, 1, z, s * 21, y, z)
            b('quartz', s * 23, 7, 6 - j, s * 25, y + 7, 6 - j)
            if j % 2 == 0:
                b('cap', s * 19, y, z, s * 21, y, z)
                b('cap', s * 23, y + 7, 6 - j, s * 25, y + 7, 6 - j)
            b('wood', s * 22, 1, z, s * 22, 14 - j // 2, z)
            b('clear', s * 18, y, z, s * 18, y + 1, z)
            b('clear', s * 26, y + 7, 6 - j, s * 26, y + 8, 6 - j)
            if j % 4 == 1:
                b('warm', s * 18, y, z)
                b('warm', s * 26, y + 7, 6 - j)
        b('basalt', s * 18, 1, 7, s * 26, 6, 9)
        b('quartz', s * 18, 7, 7, s * 26, 7, 9)
        b('clear', s * 18, 8, 9, s * 26, 9, 9)
        b('clear', s * 18, 8, 7, s * 18, 9, 8)
        b('clear', s * 26, 8, 7, s * 26, 9, 8)
        # The upper landing turns toward the middle of the bridge over
        # the first flight. The short side wall ends at the handrail.
        b('steel', s * 15, 13, -10, s * 26, 13, -8)
        b('plank', s * 15, 14, -10, s * 26, 14, -8)
        b('plank', s * 15, 14, -8, s * 18, 14, 0)
        b('clear', s * 15, 15, -10, s * 26, 16, -10)
        b('clear', s * 26, 15, -9, s * 26, 16, -7)
        b('quartz', s * 15, 13, -10, s * 26, 13, -10)
        b('warm', s * 20, 13, -10, s * 23, 13, -10)
        # Two outward-facing glazed towers contain the stairs, with a
        # staggered silhouette, a continuous brass fin and green terraces.
        for edge in (-1, 1):
            z = 7 * edge
            b('steel', s * 14, 1, z, s * 16, 12, z)
            b('quartz', s * 14, 1, z, s * 14, 13, z)
            b('light', s * 15, 3, z, s * 15, 10, z)
            b('wood', s * 17, 1, z, s * 17, 12, z)
            b('quartz', s * 27, 1, z - 1, s * 28, 24, z + 1)
            b('teal', s * 27, 2, z + 2 * edge, s * 28, 22, z + 2 * edge)
            b('light', s * 27, 5, z + 2 * edge, s * 27, 21, z + 2 * edge)
            b('maple', s * 25, 17, z, s * 26, 23, z)
            b('clear', s * 19, 17, z, s * 24, 23, z)
            b('quartz', s * 17, 19, z, s * 18, 26, z)
            b('wood', s * 19, 18, z, s * 19, 25, z)
            b('teal', s * 20, 19, z, s * 20, 24, z)
            b('light', s * 18, 20, z, s * 18, 24, z)
            b('quartz', s * 17, 26, z, s * 20, 26, z)
            b('quartz', s * 17, 24, z, s * 28, 24, z)
            b('quartz', s * 18, 17, z + edge, s * 27, 17, z + edge)
            b('hedge', s * 20, 18, z + edge, s * 25, 18, z + edge)
            b('flowers', s * 22, 18, z + edge, s * 23, 18, z + edge)
            for t in (-1, 0, 1):
                b('maple', s * (21 + 2 * t), 19, z + edge, s * (21 + 2 * t), 22, z + edge)
        b('glass', s * 27, 1, -5, s * 27, 23, 5)
        b('glass', s * 17, 1, -6, s * 17, 12, 6)
        b('glass', s * 17, 18, -6, s * 17, 25, 6)
        b('basalt', s * 28, 1, -5, s * 28, 1, 5)
        for z in range(-5, 6, 2):
            b('wood', s * 28, 2, z, s * 28, 21, z)
        for y in (8, 16, 23):
            b('quartz', s * 28, y, -6, s * 29, y, 6)
            b('hedge', s * 29, y + 1, -5, s * 29, y + 1, 5)
            b('flowers', s * 29, y + 1, -2, s * 29, y + 1, 1)
        b('quartz', s * 17, 24, -6, s * 28, 24, 6)
        b('cap', s * 17, 25, -7, s * 28, 25, 7)
        b('quartz', s * 17, 26, -6, s * 20, 26, 6)
        b('glass', s * 20, 25, -6, s * 20, 25, 6)
        for z in (-8, 8):
            b('moss', s * 13, 1, z, s * 17, 1, z)
            b('hedge', s * 13, 2, z, s * 17, 2, z)
            b('flowers', s * 14, 2, z, s * 15, 2, z)
            b('warm', s * 13, 1, z)


def waterworks(kit):
    """Low stepped fountains. Four courses of water fall into a closed bowl.

    Each source has a ledge and a solid sill. On the three wider bowls,
    the lip has four one-block spillways over a lower water surface.
    """
    for name, r in (('spring', 3), ('iris', 6), ('cascade', 8), ('lotus', 11)):
        b = kit.part(name)

        def disc(m, y, radius):
            b(m, -radius, y, -radius, radius, y, radius, kind='ellipsoid')

        disc('basalt', 1, r)
        disc('teal', 1, r - 1)
        disc('quartz', 2, r)
        disc('water', 2, r - 1)
        for s in (-1, 1):
            b('light', s * (r - 1), 1, 0)
            b('light', 0, 1, s * (r - 1))
        if r == 3:
            disc('teal', 2, 1)
            disc('quartz', 3, 1)
            b('warm', 0, 3, 0)
            disc('quartz', 4, 1)
            b('foam', 0, 5, 0)
            for s in (-1, 1):
                b('fall', s * 2, 3, 0, s * 2, 4, 0)
                b('fall', 0, 3, s * 2, 0, 4, s * 2)
                b('water', s, 4, 0)
                b('water', 0, 4, s)
            continue
        height = 6 if r < 10 else 7

        # A central lantern in a shallow scalloped cup, then four independent
        # cascades. Spillways are set back at least two cells from the rim.
        def course(bottom, top, radius):
            for y in range(bottom, top):
                disc('teal' if y == bottom else 'quartz', y, 1)
            disc('brass', top - 2, radius - 1)
            disc('quartz', top - 1, radius)
            disc('light', top - 1, radius - 1)
            disc('quartz', top, radius)
            disc('water', top, radius - 1)
            for s in (-1, 1):
                b('water', s * radius, top, 0)
                b('water', 0, top, s * radius)
                b('fall', s * (radius + 1), bottom + 1, 0, s * (radius + 1), top, 0)
                b('fall', 0, bottom + 1, s * (radius + 1), 0, top, s * (radius + 1))

        course(2, height, r - 3)
        if r >= 8:
            course(height, height + 4, r - 6)
            height += 4
        disc('teal', height, 1)
        b('brass', 0, height + 1, 0)
        disc('foam', height + 2, 1)
        b('foam', 0, height + 3, 0)
        for s in (-1, 1):
            b('warm', s * r, 2, 0)
            b('warm', 0, 2, s * r)


def build_kit():
    kit = Kit()
    planting(kit)
    seats(kit)
    lights(kit)
    arcade(kit)
    concourse(kit)
    waterworks(kit)
    return kit.parts
