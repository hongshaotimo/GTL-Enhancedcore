"""Spreading trees for the park, compact crowns for its streets and courtyards.

The leaf lobes have a woody arm inside the crown. Stems stay on grade at
the origin; their height, spread and branch clearances drive placement.
"""

from math import cos, sin, pi
from furniture import PALETTE

COLORS = {
    'spruce_leaves': 0x31574D,
    'mangrove_leaves': 0x487548,
    'cherry_leaves': 0xE9A3BC,
    'dark_oak_leaves': 0x365B35,
    'oak_leaves': 0x547E3C,
    'birch_leaves': 0x7F9F4C,
    'azalea_leaves': 0x679341,
    'flowering_azalea_leaves': 0x8EAB56,
    'spruce_wood': 0x58402D,
    'cherry_wood': 0x492C36,
    'oak_wood': 0x655334,
    'stripped_oak_wood': 0xB19555,
    'mangrove_wood': 0x4D3931,
    'moss_carpet': 0x718F4C,
    'rooted_dirt': 0x8B694A,
    'podzol': 0x805E3C,
    'grass': 0x86AE58,
    'fern': 0x639445,
    'lily_of_the_valley': 0xD1DFC3,
    'white_tulip': 0xE6E3CB,
    'pink_tulip': 0xF8BAC6,
    'orange_tulip': 0xEB9751,
    'blue_orchid': 0x59C2CE,
    'oxeye_daisy': 0xDFE8CC,
    'allium': 0xB99BCD,
    'cornflower': 0x639BD4,
    'azure_bluet': 0xD6E5C7,
    'dandelion': 0xE3C455,
    'pink_petals': 0xDBA0B2,
    'lily_pad': 0x478451,
    'azalea': 0x82A748,
    'flowering_azalea': 0xAAAC72,
    'spore_blossom': 0xCF7293,
    'tall_grass': 0x779C4B,
    'large_fern': 0x628544,
    'lilac': 0xC49DCC,
    'peony': 0xE8AFBF,
    'seagrass': 0x398C7C,
    'sea_pickle': 0x79B895,
    'mossy_cobblestone': 0x767F57,
    'tuff': 0x69706B,
    'andesite': 0x929397,
    'stone': 0x888788,
    'sandstone': 0xDAC797,
    'prismarine': 0x529C98,
    'dark_prismarine': 0x345B5C,
    'prismarine_bricks': 0x64AA9F,
    'smooth_sandstone': 0xDDCC98,
    'light_gray_terracotta': 0x887265,
    'stone_brick_slab': 0x7B7D76,
    'quartz_slab': 0xEAE6DB,
    'polished_andesite_slab': 0x8A9393,
    'polished_blackstone_wall': 0x343039,
    'deepslate_tile_wall': 0x343A40,
    'dark_oak_slab': 0x49331F,
    'oak_slab': 0xC39759,
    'dark_oak_planks': 0x543720,
    'calcite': 0xDFDEDA,
    'cut_sandstone': 0xDBC899,
    'polished_blackstone': 0x34313A,
    'pearlescent_froglight': 0xF5E5D4,
    'white_stained_glass': 0xE0E6E9,
    'light_gray_stained_glass': 0xABB6B6,
    'glass': 0xCBDDE0,
    'stripped_birch_wood': 0xD2BE84,
    'birch_planks': 0xC2AD7C,
    'warped_planks': 0x315D58,
    'brown_terracotta': 0x64432D,
    'copper_block': 0xBF764F,
    'waxed_cut_copper': 0xBC6C50,
}

MATS = dict(
    PALETTE,
    deep='dark_oak_leaves[persistent=true]',
    reed='mangrove_leaves[persistent=true]',
    pine='spruce_leaves[persistent=true]',
    pink='cherry_leaves[persistent=true]',
    prune='cherry_wood',
    cedar='spruce_wood',
    fork='oak_wood',
    willow='mangrove_wood',
    post='deepslate_tile_wall',
    slab='polished_andesite_slab[type=bottom]',
    plank='spruce_planks',
    maple='stripped_oak_wood',
    sand='stripped_birch_wood',
    pale='birch_planks',
    slat='oak_slab[type=top]',
    beam='dark_oak_planks',
    edge='dark_oak_slab[type=top]',
    mist='white_stained_glass',
    clear='light_gray_stained_glass',
    brass='waxed_cut_copper',
    water='water',
    fall='water[level=8]',
    moss='moss_block',
    rock='tuff',
    granite='andesite',
    bud='flowering_azalea',
    seedling='azalea',
    grass='grass_block',
    daisy='oxeye_daisy',
    violetBloom='allium',
    blueBloom='cornflower',
    snow='lily_of_the_valley',
    feather='fern',
    foam='pearlescent_froglight',
)

# Radius of the actual crown and height of its lowest branches. The garden
# designer reserves those radii even for an asymmetric tree facing inwards.
TREES = {}


def crown(kit, name, wood, leaves, radius, bottom, height, phase=0):
    """Four asymmetric shoulders, a crown leader and split secondary tips."""
    b = kit.part(name)
    TREES[name] = radius, bottom
    edge = radius - 2 if radius < 5 else round(radius * 0.52)
    a, c = leaves
    large = radius >= 5

    def lobe(m, x, y, z, rx, lo, rz, hi):
        b(m, x - rx, y - lo, z - rz, x + rx, y + hi, z + rz, kind='ellipsoid')

    lobe(a, 0, height - 2, 0, radius - 2, 3, radius - 2, 2)
    arms = []
    for k in range(4):
        dx, dz = ((1, 0), (0, 1), (-1, 0), (0, -1))[k]
        left = (1, 0, -1, 0)[(k + phase) % 4]
        r = radius - edge
        y = bottom + (2 if large else 1) + (3, 1, 0, 2)[(k + phase) % 4]
        y = min(height - 2, y)
        x, z = edge * dx, edge * dz
        ux, uz = x - left * dz, z + left * dx
        lobe(
            c if k == (phase + 1) % 4 else a,
            ux,
            y,
            uz,
            min(r + abs(dz), radius - abs(ux)),
            min(2, y - bottom),
            min(r + abs(dx), radius - abs(uz)),
            min(3, height - 1 - y),
        )
        if large:
            lobe(a, x + 2 * dz, y + 1, z - 2 * dx, r, 1, r, min(2, height - y - 1))
        arms.append((x, z, y, dx, dz))
    # A short branch meets the stem along its entire edge. Smaller trees
    # only need the stem. Coalesce those boxes without changing any voxel.
    for x, z, y, dx, dz in arms:
        if edge < 2:
            continue
        dy = max(bottom - 1, y - 2)
        if edge > 2:
            b(wood, dx, dy, dz, x - dx * 2, dy, z - dz * 2)
        b(wood, x - dx, dy, z - dz, x - dx, y, z - dz)
        if large:
            b(wood, x, y, z)
    b(wood, 0, 1, 0, 0, height - 2, 0)
    if large:
        b(wood, 0, 1, 1, 0, bottom - 1, 1)
        b(wood, -1, 1, 0, -1, 2, 0)


def willow(kit):
    b = kit.part('willow')
    TREES['willow'] = 7, 2
    # The divided trunk leans over the water. A light fringe makes the
    # profile legible from the far bank without a solid curtain of leaves.
    b('reed', -5, 8, -5, 5, 14, 5, kind='ellipsoid')
    for i in range(8):
        t = i * pi / 4
        x, z = round(4 * cos(t)), round(4 * sin(t))
        y = (7, 8, 8, 9, 7, 9, 8, 7)[i]
        b('reed', x - 3, y - 1, z - 3, x + 3, y + 3, z + 3, kind='ellipsoid')
        for j in (-1, 1):
            u, v = round(6 * cos(t + 0.19 * j)), round(6 * sin(t + 0.19 * j))
            b('reed' if j > 0 else 'leaf', u, 2 + (i + 2 * j) % 4, v, u, y + 1, v)
        if z:
            b('willow', x, 6, 0, x, 6, z)
        b('willow', x, 7, z, x, y, z)
    b('willow', -4, 6, 0, 4, 6, 0)
    b('willow', 0, 1, 0, 0, 11, 0)
    b('willow', 1, 1, 0, 1, 6, 0)
    b('willow', 0, 1, -1, 0, 4, -1)


def planting(kit):
    # Narrow columnar trees, broad shade trees, specimen cherries and pines.
    for name, wood, leaves, r, low, top, phase in (
        ('linden', 'fork', ('leaf', 'hedge'), 3, 5, 12, 0),
        ('azalea', 'bark', ('hedge', 'flowers'), 3, 4, 10, 3),
        ('cherry', 'prune', ('pink', 'pink'), 4, 5, 12, 1),
        ('elm', 'fork', ('leaf', 'leaf'), 4, 5, 13, 2),
        ('maple', 'cedar', ('lime', 'lime'), 4, 5, 14, 0),
        ('copper_beech', 'bark', ('deep', 'leaf'), 5, 6, 15, 1),
        ('grove_oak', 'bark', ('deep', 'deep'), 6, 6, 17, 2),
        ('plane', 'fork', ('leaf', 'leaf'), 6, 7, 17, 0),
        ('blossom', 'prune', ('pink', 'pink'), 6, 5, 15, 2),
        ('laurel', 'bark', ('hedge', 'flowers'), 5, 5, 13, 3),
    ):
        crown(kit, name, wood, leaves, r, low, top, phase)
    for name, h, r, mat, bark in (
        ('birch', 14, 2, 'lime', 'birch'),
        ('poplar', 18, 3, 'lime', 'birch'),
        ('hornbeam', 13, 2, 'leaf', 'fork'),
        ('cypress', 16, 2, 'pine', 'cedar'),
    ):
        b = kit.part(name)
        TREES[name] = r, 4
        b(mat, -r, 4, -r, r, h - 3, r, kind='ellipsoid')
        b(mat, 1 - r, 7, 1 - r, r - 1, h, r - 1, kind='ellipsoid')
        b(mat, 1 - r, 5, -r, r - 1, h - 5, 0, kind='ellipsoid')
        b(bark, 0, 1, 0, 0, h - 3, 0)
        b(bark, 0, 7, -1, 0, 7, 1)
    for name, h, r in (('fir', 17, 4), ('cedar', 23, 5), ('firlet', 11, 2)):
        b = kit.part(name)
        TREES[name] = r, 3
        for y in range(h - 2, 4, -3):
            w = min(r, 1 + (h - y) // 3)
            b('pine', -w, y - 1, -w, w, y + 1, w, kind='ellipsoid')
            b('pine', 1 - w, y - 2, 1 - w, w - 1, y + 2, w - 1, kind='ellipsoid')
            if w >= 3:
                b('cedar', 1 - w, y, 0, w - 1, y, 0)
                b('cedar', 0, y, 1 - w, 0, y, w - 1)
        b('cedar', 0, 1, 0, 0, h - 1, 0)
    willow(kit)
