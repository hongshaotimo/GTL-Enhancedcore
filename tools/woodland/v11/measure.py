"""Recompute V11 controller-relative inclusive extents from Enhancedcore source resources."""
import argparse
import gzip
import json
from itertools import combinations
from pathlib import Path
import re
import sys

HERE = Path(__file__).resolve().parent
if __package__:
    from ..plan import ALTERNATIVES, FACES, box_turn
    from . import measure_crosscheck, measure_subspace
else:
    sys.path.insert(0, str(HERE.parent))
    from plan import ALTERNATIVES, FACES, box_turn
    import measure_crosscheck
    import measure_subspace

ROOT = HERE.parents[2]
MAIN = ROOT / 'src/main'
JAVA = MAIN / 'java/com/gtl/enhancedcore'
COMMON = JAVA / 'common'
DATA = MAIN / 'resources/data/gtl_enhancedcore/structures'
RENDER = JAVA / 'client/renderer'
ORE = 'gtl_enhancedcore:me_ore_processing_center'
THRONE = 'gtladditions:forge_of_the_antichrist'
ALIASES = {
    'bxjljzstructure': 'platinum_refining_matrix',
    'dragonfieldproliferationcorestructure': 'dragon_field_proliferation_core',
    'integrated_universal_factory': 'universal_joint_factory',
    'neutron_control_factory_sq1': 'neutron_control_factory',
    'ore_plant': 'basic_ore_processing_plant',
    'steam_platform': 'industrial_steam_platform',
    'stellarconfinementfusionreactorstructure': 'stellar_confinement_fusion_reactor',
    'voidconstrainedminingfieldstructure': 'void_constrained_mining_field',
    'qdys': 'infinity_singularity_compressor',
    'large_cracker_lr01': 'large_cracker',
    'desulfurizer_ds01': 'desulfurizer',
    'assembly_line/assembly_line_asl1': 'assembly_line',
    'advanced_assembly_line/head': 'advanced_assembly_line',
}
SYMBOL = {
    'infinity_singularity_compressor': '~',
    'nano_forge_series': '@',
    'create_aggregation': '@',
    'large_furnace': 'A',
    'assembly_line': 'S',
    'advanced_assembly_line': '@',
    'neutron_activator': 'G',
    **dict.fromkeys('alloy_blast_smelter electric_implosion_compressor large_fragment_world_collection_machine '
                    'large_gas_collector mega_blast_furnace compressed_fusion_reactor_series fusion_reactor_series '
                    'me_ore_processing_center large_cracker desulfurizer'.split(), 'S'),
}


def read(path):
    return json.loads(path.read_text(encoding='utf-8'))


def union(*boxes):
    return [fn(row[i] for row in boxes) for fn, axes in ((min, range(3)), (max, range(3, 6))) for i in axes]


def grid(path):
    with gzip.open(path, 'rb') as f:
        w, h, d = map(int, f.readline().split())
        rows = f.read().splitlines()
    if len(rows) != h*d or any(len(row) != w for row in rows):
        raise ValueError(f'Invalid grid {path}')
    return (w, h, d), b''.join(rows)


def transform(a, b, axes=(-1, 2, -3), offset=(0, 0, 0)):
    # Each signed index identifies the source axis for world X, Y and Z.
    def project(t):
        return [o + (1 if ax > 0 else -1) * t[abs(ax) - 1] for ax, o in zip(axes, offset)]
    p, q = project(a), project(b)
    return [fn(x, y) for fn in (min, max) for x, y in zip(p, q)]


def pattern(name, path):
    (w, h, d), cells = grid(path)
    symbol = SYMBOL.get(name)
    if symbol is None:
        symbol = next(marker for marker in ('@', 'C', '~') if cells.count(marker.encode()) == 1)
    if cells.count(symbol.encode()) != 1:
        raise ValueError(f'{path}: expected one controller {symbol}')
    i = cells.index(symbol.encode())
    x, y, z = i % w, i // w % h, i // (w*h)
    axes = (-1, 2, -3)  # LEFT, UP, FRONT for a north-facing unflipped machine
    if name == 'advanced_assembly_line':
        repeat, _ = grid(path.with_name('repeat.pattern.gz'))
        tail, _ = grid(path.with_name('tail.pattern.gz'))
        if (w, h, d) != tail or repeat != (1, h, d):
            raise ValueError('AAL-1 section mismatch')
        w += 63 + tail[0]
    elif name == 'assembly_line':
        d += 15 - 1
        axes = (3, 2, 1)
    elif name == 'neutron_activator':
        d += 200 - 1
        axes = (1, 3, 2)
    elif name in ('desulfurizer', 'large_cracker'):
        axes = (1, 2, 3)
    elif name == 'taixu_turbid_array':
        axes = (-1, -3, -2)
    box = transform((-x, -y, -z), (w-1-x, h-1-y, d-1-z), axes)
    return box, (x, y, z)


def inputs(ids):
    file_map = {k.split(':')[1]: k for k in ids}
    for path in sorted(DATA.rglob('*.pattern.gz')):
        key = path.relative_to(DATA).as_posix().removesuffix('.pattern.gz')
        name = ALIASES.get(key, key.removeprefix('gtl/'))
        if name == 'plus_factory':
            for plus in sorted(n for n in file_map if n.endswith('_plus')):
                yield file_map[plus], path
        elif name in file_map and name != 'nano_core':
            yield file_map[name], path


def model_bounds():
    for site in sorted(COMMON.glob('*/*Site.java')):
        body = site.read_text('utf-8')
        pair = re.search(r'p\.pos\(([-\d,]+)\).*?p\.pos\(([-\d,]+)\)', body)
        if not pair:
            continue
        mid = ':'.join(re.search(r'ID=new ResourceLocation\("(\w+)","(\w+)"\)', body).groups())
        contact = COMMON / 'structure' / site.name.replace('Site', 'Contacts')
        placement = contact.read_text('utf-8')
        if mid == 'gtceu:advanced_assembly_line':
            offset = (35, -3, 18)
        elif mid == 'gtceu:large_gas_collector':
            offset = (0, -2, 6)
        else:
            y, z = map(int, re.search(r'Placement\.at\(m,front,up,mirror,(-?\d+),(-?\d+)\)', placement).groups())
            x = re.search(r's\.pos\((-?\d+),0,0\)|s\.origin\(\)\.offset\(s\.x\(\)\.multiply\((-?\d+)\)', placement)
            offset = (int(x.group(1) or x.group(2)) if x else 0, y, -z)
        corners = [list(map(int, s.split(','))) for s in pair.groups()]
        yield mid, transform(*corners, offset=offset), site.stem
    yield 'gtceu:assembly_line', [-16, -5, -1, 32, 14, 13], 'Asl1Site'
    yield 'gtceu:space_elevator', [-52, -6, -53, 52, 122, 55], 'Se1Contacts'
    yield 'gtl_enhancedcore:stellar_vortex_space_station', [-260, -98, -114, 260, 178, 198], 'StellarShell'
    yield 'gtl_enhancedcore:causality_terminal', [-240, -44, -11, 240, 262, 229], 'CausalityShell'
    yield 'gtl_enhancedcore:infinity_singularity_compressor', [-150, -18, -67, 150, 117, 233], 'ImpulseShell'
    yield 'gtladditions:arcanic_astrograph', [-161, -11, -3, 161, 203, 193], 'AstrographShell'
    yield 'gtladditions:space_infinity_integrated_ore_processor', [-196, -59, -6, 196, 227, 180], 'MeridianShell'
    yield 'gtladditions:forge_of_the_antichrist', [-165, -5, -23, 165, 219, 196], 'ThroneShell'
    yield 'gtceu:star_ultimate_material_forge_factory', [-47, -17, 59, 47, 77, 153], 'StellarForgeField'
    yield 'gtceu:create_aggregation', [-114, -170, -82, 114, 62, 146], 'CreateAggregation'
    yield 'gtl_enhancedcore:fusion_reactor_series', [-19, -1, -2, 19, 30, 26], 'FusionSeriesRenderer'
    yield 'gtl_enhancedcore:compressed_fusion_reactor_series', [-37, -2, -6, 37, 50, 59], 'CompressedFusionSeriesRenderer'
    yield 'gtl_enhancedcore:nano_forge_series', [-41, -69, -18, 41, 69, 70], 'Nfs1Contacts'
    yield 'gtceu:alloy_blast_smelter', [-5, -1, 0, 5, 6, 6], 'FactoryAttachmentRenderer'
    yield 'gtceu:super_particle_collider', [-68, -27, 0, 62, 27, 138], 'Spq4Renderer'
    yield 'gtl_enhancedcore:neutron_control_factory', [-11, -1, 0, 11, 20, 20], 'FourthBatchAttachments'
    yield 'gtl_enhancedcore:large_furnace', [-4, 2, -1, 4, 4, 1], 'LF-1'
    yield 'gtladditions:draconic_collapse_core', [-61, -61, -28, 61, 61, 94], 'DraconicModel'
    # OrbitalMachineShell.Spec: origin is expressed in UP and FRONT. Its art
    # frame flips X/Z relative to the pattern. Convert block centres to inclusive boxes.
    orbital = (COMMON / 'structure/OrbitalMachineShell.java').read_text('utf8')
    for name, spec in re.findall(r'\w+\("(\w+)", ([-.f,\d ]+)\)', orbital):
        if name == 'universal_joint_factory':
            continue  # Ujf2Site owns the new shape.
        y, z, x0, x1, y1, z0, z1, _, _ = map(float, spec.replace('f', '').split(','))
        own = name in ('dragon_field_proliferation_core', 'star_core_stripper', 'stellar_confinement_fusion_reactor')
        mid = ('gtl_enhancedcore:' if own else 'gtceu:') + name
        box = [-int(x1), int(y) - int(not own), int(-z-z1+.5), int(x0), int(y)+int(y1), int(-z+z0-.5)]
        yield mid, box, 'OrbitalMachineShell'
    # UHV envelopes are inflated in the pattern basis. Prefer newer Site
    # contracts for machines that have since switched to a different layout.
    uhv = (RENDER / 'machine/UhvLayout.java').read_text('utf8')
    for name, dimensions in re.findall(r'\w+\("(\w+)",([\d,]+)\)', uhv):
        if name not in ('mega_extractor', 'biosphere_iii', 'fishing_ground', 'large_pyrolyse_oven',
                        'lanthanide_refining_hub'):
            continue
        w, h, d, x, y, z, r = map(int, dimensions.split(','))
        namespace = {'biosphere_iii': 'gtladditions', 'lanthanide_refining_hub': 'gtl_enhancedcore'}
        box = transform((-x-r, -y-r, -z-r), (w-1-x+r, h-1-y+r, d-1-z+r))
        yield namespace.get(name, 'gtceu') + ':' + name, box, 'UhvLayout'


# These source envelopes coincide with their full controller-relative grids.
COINCIDENT = {
    'gtceu:desulfurizer': 'FactoryAttachmentRenderer',
    'gtceu:large_cracker': 'FactoryAttachmentRenderer',
    'gtceu:wood_distillation': 'FactoryAttachmentRenderer',
    'gtceu:mega_blast_furnace': 'FourthBatchAttachments',
    'gtceu:neutron_activator': 'NeutronY1Renderer',
    'gtceu:door_of_create': 'GateShell',
    'gtceu:eye_of_harmony': 'HarmonyShell',
    'gtceu:electric_implosion_compressor': 'Eic2Contacts',
    'gtl_enhancedcore:weather_anchor': 'WeatherAnchorShell',
    ORE: 'OreCenterShell',
}


def staged(name, path, anchor):
    """Match StructureTierLayout. Exclude wildcards but include required air and every socket."""
    axes, cells = grid(path)
    w, h, _ = axes
    if name == 'nano_forge_series':
        shape, cells = grid(DATA / 'nano_forge_series.stages.gz')
        if shape != axes:
            raise ValueError('Nano stage/grid mismatch')
        groups = ['1', '2', '3', '4']
    elif name == 'me_ore_processing_center':
        src = (COMMON / 'machine/ore/OreWorks.java').read_text('utf8')
        symbols = re.search(r'SYMBOLS\s*=\s*\{([^}]+)\}', src)[1]
        groups = [s + str(i + 1) for i, s in enumerate(re.findall(r'"(\w+)"', symbols))]
        groups[0] += 'S#'
    else:
        owner = 'CompressedFusionSeriesPattern' if name.startswith('compressed') else 'FusionSeriesPattern'
        src = (COMMON / 'structure' / (owner + '.java')).read_text('utf8')
        cases = re.findall(r'case ([^;]+?) -> (\d);', src.split('private static int requiredStage')[1])
        groups = [''.join(re.findall(r"'([^ ])'", case)) for case, stage in cases]
    if set(cells) - set((' ' + ''.join(groups)).encode()):
        raise ValueError(f'{name}: unrecognised tier cells')
    import numpy as np
    out = {}
    x, y, z = anchor
    for tier, group in enumerate(groups, 1):
        lookup = np.zeros(256, dtype=bool)
        lookup[list(group.encode())] = True
        shape = lookup[np.frombuffer(cells, dtype=np.uint8)].reshape((-1, h, w))
        active = [np.flatnonzero(shape.any(axis=axis)) for axis in ((0, 1), (0, 2), (1, 2))]
        lo = [int(q[0]) - c for q, c in zip(active, anchor)]
        hi = [int(q[-1]) - c for q, c in zip(active, anchor)]
        out[str(tier)] = union(out[str(tier - 1)] if tier > 1 else [0]*6, transform(lo, hi))
    out['0'] = out['1']
    return out


def module_grid(name, path, anchor, modules):
    """The two elevators connect two blocks behind and two below each module controller."""
    (w, h, _), data = grid(path)
    x, y, z = anchor
    sockets = {(x - i % w, i // w % h - y, z - i // (w*h)) for i in (m.start() for m in re.finditer(b'Q', data))}
    back = {'north': (0, 1), 'east': (-1, 0), 'south': (0, -1), 'west': (1, 0)}
    fixes = []
    for slot in modules:
        cx, cy, cz = slot['controller']
        # Four inner MKII modules face away from the centre seam. Older exports
        # said EAST/WEST at these four seats, missing Q and overlapping each other.
        if name == 'space_elevator_mkii' and abs(cx) == 21 and cz in (2, 4):
            expected = 'north' if cz == 4 else 'south'
            if slot['front'] != expected:
                slot['bounds'] = box_turn(slot['bounds'], FACES.index(expected) - FACES.index(slot['front']))
                slot['front'] = expected
                fixes.append([cx, cy, cz, expected])
        dx, dz = back[slot['front']]
        cell = (cx + 2*dx, cy - 2, cz + 2*dz)
        if slot['up'] != 'up' or cell not in sockets:
            raise ValueError(f'{name}: stale module seat at {slot["controller"]}')
        sockets.remove(cell)
    if sockets:
        raise ValueError(f'{name}: unassigned sockets {sockets}')
    return fixes


def throne_modules(survey, meshes):
    """ThronePlan seats are 19 blocks apart. Only the optical bridges may intersect."""
    def moved(box, point):
        return [v + point[i % 3] for i, v in enumerate(box)]

    def intersections(boxes):
        return sum(all(max(a[i], b[i]) <= min(a[i+3], b[i+3]) for i in range(3))
                   for a, b in combinations(boxes, 2))

    host = survey[THRONE]
    slots = host['modules']
    modules = [survey['gtladditions:' + name] for name, asset in meshes.items() if 'contact' in asset]
    if len(modules) != 5 or len(slots) != 16:
        raise ValueError('ThronePlan module list changed')
    hard = union(*(union(m['bounds'], m['model']) for m in modules))
    optical = union(*(asset['optical'] for asset in meshes.values() if 'contact' in asset))
    bodies, links = [], []
    for j, slot in enumerate(slots):
        expected = [(51 + 19*(j & 3)) * (-1 if j & 4 else 1), 5 if j < 8 else 27, 22 if j < 8 else 61]
        if slot['controller'] != expected or (slot['front'], slot['up']) != ('north', 'up'):
            raise ValueError(f'ThronePlan seat {j} changed')
        bodies.append(moved(union(hard, slot['bounds']), expected))
        links.append(moved(optical, expected))
    if intersections(bodies):
        raise ValueError('Thermal module structures, rigid meshes or contact masks overlap')
    host['model'] = union(host['model'], *links, *bodies)
    return dict(connectors=len(slots), moduleEnvelope=hard, solidOverlaps=0, linkOverlaps=intersections(links))


TIER_MAX = {
    ORE: 5,
    'gtl_enhancedcore:fusion_reactor_series': 5,
    'gtl_enhancedcore:compressed_fusion_reactor_series': 5,
    'gtl_enhancedcore:nano_forge_series': 4,
    'gtladditions:exotic_chemical_complex': 3,
    'gtladditions:heart_of_the_cosmos': 3,
}
DIRECTIONS = {'east': 0, 'west': 0, 'up': 1, 'down': 1, 'north': 2, 'south': 2}


def validate_box(mid, box, controller=True):
    if (not isinstance(box, list) or len(box) != 6 or any(type(v) != int for v in box)
            or any(a > b or (controller and not a <= 0 <= b) for a, b in zip(box, box[3:]))):
        raise ValueError(f'{mid}: invalid controller-relative box {box!r}')


def checked_export(path):
    path = Path(path)
    checks = read(path.with_name('survey-checks.json'))
    survey = read(path)
    if (not isinstance(survey, dict) or checks.get('status') != 'PASS'
            or checks.get('failures') != {} or checks.get('machines') != len(survey)):
        raise ValueError('Incomplete NaturalWoodlandSurvey: expected PASS, matching machine count and no failures')
    request = path.with_name('survey-input.json')
    if request.exists():
        requested = read(request)
        if not isinstance(requested, list) or '*' not in requested:
            raise ValueError('NaturalWoodlandSurvey must request ["*"] for the full registry')
    return survey


def comparison(reference, evidence, measured):
    """Describe a mixed-client export. Never feed it into the layout or overwrite offline inputs."""
    fields = measure_crosscheck.FIELDS
    comparison_ids = reference.keys() & measured.keys()

    def group(ids):
        common = ids & comparison_ids
        differences = {}
        for key in fields:
            changed = sorted(mid for mid in common if reference[mid].get(key) != measured[mid].get(key))
            if changed:
                differences[key] = changed
        return dict(expected=len(ids), matched=len(common), absent=sorted(ids - common), differing=differences)

    cross_checked = {mid for mid, ev in evidence.items() if ev['structureSource'] == measure_crosscheck.SOURCE}
    subspace = {mid for mid, ev in evidence.items() if ev['structureSource'] == 'subspace-grid'}
    return dict(runtimeCount=len(measured), runtimeOnly=sorted(measured.keys() - reference.keys()),
                all=group(reference.keys()), crossChecked=group(cross_checked), subspace=group(subspace),
                matchingSubspaceSeats=sum(len(reference[mid]['modules']) for mid in subspace & comparison_ids
                                          if 'modules' in reference[mid]
                                          and reference[mid]['modules'] == measured[mid].get('modules')))


def runtime_survey(path, known):
    """Validate NaturalWoodlandSurvey output before mixing in source and renderer coverage."""
    survey = checked_export(path)
    if survey.keys() != known.keys():
        added = sorted(survey.keys() - known.keys())
        missing = sorted(known.keys() - survey.keys())
        raise ValueError(f'New IDs requiring allocation: {added}. Missing registry IDs: {missing}')
    for mid, row in survey.items():
        if not isinstance(row, dict) or not row.get('key') or not row.get('name'):
            raise ValueError(f'{mid}: missing name or description key')
        validate_box(mid, row.get('bounds'))
        facing = 'down' if mid.endswith(':taixu_turbid_array') else 'north'
        if 'model' in row:
            validate_box(mid, row['model'], False)
            model_facing = row.get('modelFacing')
            if facing == 'down' and model_facing == ['down', 'north']:
                # Taixu's canonical projection already looks down. Its yaw is
                # defined by the up vector, not the usual horizontal front.
                row.pop('modelFacing')
            elif model_facing is not None and (facing == 'down' or model_facing[:1] != ['north']):
                raise ValueError(f'{mid}: review model orientation before planning')
        if 'facings' in row:
            if facing not in row['facings'] or set(row['facings']) - DIRECTIONS.keys():
                raise ValueError(f'{mid}: invalid facings')
        tiers = row.get('tiers', {})
        if mid in TIER_MAX or tiers:
            if (not isinstance(tiers, dict) or len(tiers) <= TIER_MAX.get(mid, 0)
                    or set(tiers) != set(map(str, range(len(tiers))))):
                raise ValueError(f'{mid}: incomplete upgrade tiers')
            for box in tiers.values():
                validate_box(mid, box)
        slots = row.get('modules', [])
        expected = known[mid].get('modules', [])
        if not isinstance(slots, list) or len(slots) != len(expected):
            raise ValueError(f'{mid}: expected {len(expected)} module seats')
        occupied = set()
        family = mid.split(':')[1]
        variants = ALTERNATIVES.get(family, [slot['id'] for slot in expected])
        for slot in slots:
            pos = slot.get('controller')
            if (not isinstance(pos, list) or len(pos) != 3 or any(type(v) != int for v in pos)
                    or tuple(pos) in occupied or slot.get('id') not in variants or slot['id'] not in survey):
                raise ValueError(f'{mid}: unknown, missing or duplicate module at {pos!r}')
            occupied.add(tuple(pos))
            f, u = slot.get('front'), slot.get('up')
            if f not in DIRECTIONS or u not in DIRECTIONS or DIRECTIONS[f] == DIRECTIONS[u]:
                raise ValueError(f'{mid}: invalid module axes at {pos}')
            validate_box(mid, slot.get('bounds'))
        if family not in ALTERNATIVES and sorted(s['id'] for s in slots) != sorted(variants):
            raise ValueError(f'{mid}: non-interchangeable module list changed')
        if mid in (measure_subspace.NEXUS, measure_subspace.HUB):
            def seat_map(records):
                return {tuple(s['controller']): (s['front'], s['up']) for s in records}
            if seat_map(slots) != seat_map(expected):
                raise ValueError(f'{mid}: SubSpace runtime connectors differ from the locked layout')
    return survey


def measure(runtime=None, stock=None, meshes=None):
    survey = read(HERE.parent / 'survey.json')
    # The SubSpace branch ships Nexus in place of Light Hunter. Its older
    # HUB is still registered, but hidden by LegacyMachineCreativeTabEvents.
    survey.pop('gtladditions:light_hunter_space_station')
    subspace = measure_subspace.load()
    survey[ORE] = dict(name='ME 矿石处理中心', key='block.gtl_enhancedcore.me_ore_processing_center',
                       facings=['east', 'north', 'south', 'west'])
    if runtime is None:
        # Historical visual boxes refer to old art revisions, including EIC-V1.
        for row in survey.values():
            for field in ('model', 'modelFacing', 'fallback'):
                row.pop(field, None)
    survey.update(subspace)
    if runtime is not None:
        survey = runtime_survey(runtime, survey)
    evidence = {mid: {} for mid in survey}
    for mid, source in subspace.items():
        row = survey[mid]
        row['bounds'] = union(row['bounds'], source['bounds'])
        evidence[mid]['subspace'] = measure_subspace.JAR
        if 'modules' in source:
            evidence[mid]['connectors'] = len(source['modules'])
        if 'model' in source:
            row['model'] = union(row.get('model', source['model']), source['model'])
            evidence[mid].update(model='NexusBounds', beamTop=949)
    if stock is None:
        stock = read(HERE / 'survey_gtceu.json')
    for mid, record in stock['machines'].items():
        survey[mid]['bounds'] = (union(survey[mid]['bounds'], record['bounds'])
                                 if runtime is not None else record['bounds'])
        evidence[mid]['gtceu'] = record['source']
    for mid, path in inputs(survey):
        name = mid.split(':')[1]
        box, anchor = pattern(name, path)
        survey[mid]['bounds'] = union(survey[mid]['bounds'], box) if runtime is not None else box
        evidence[mid].update(grid=path.relative_to(DATA).as_posix(), anchor=anchor)
        if name in ('nano_forge_series', 'me_ore_processing_center', 'fusion_reactor_series',
                    'compressed_fusion_reactor_series'):
            measured = staged(name, path, anchor)
            if runtime is not None:
                measured.update({tier: union(bounds, measured.get(tier, bounds))
                                 for tier, bounds in survey[mid]['tiers'].items()})
            survey[mid]['tiers'] = measured
            evidence[mid]['tiers'] = survey[mid]['tiers']
        if name in ('space_elevator', 'space_elevator_mkii'):
            evidence[mid]['aligned'] = module_grid(name, path, anchor, survey[mid]['modules'])
            evidence[mid]['connectors'] = len(survey[mid]['modules'])
        if name == 'taixu_turbid_array':
            survey[mid]['bounds'] = union(survey[mid]['bounds'], [-6, 0, -6, 6, 35, 6])
    for mid, source in COINCIDENT.items():
        survey[mid]['model'] = union(survey[mid].get('model', survey[mid]['bounds']), survey[mid]['bounds'])
        evidence[mid]['model'] = source
    for mid, box, source in model_bounds():
        survey[mid]['model'] = union(survey[mid].get('model', box), box) if runtime is not None else box
        evidence[mid]['model'] = source
    if meshes is None:
        meshes = read(HERE / 'survey_mesh.json')
    by_name = {k.split(':')[1]: k for k in survey}
    for name, asset in meshes.items():
        key = 'nano_forge_series' if name.startswith('nano_forge_series_') else name
        mid = by_name[key]
        row = survey[mid]
        if 'contact' in asset:
            if 'model' in row:
                asset = dict(asset, optical=union(asset['optical'], row['model']))
                meshes[name] = asset
            row['model'] = union(asset['rigid'], asset['contact'])
            evidence[mid].update(mesh=[name], opticalOwner=THRONE)
            continue
        box = union(asset['rigid'], asset['field'])
        if key in ('space_elevator', 'space_elevator_mkii'):
            # A rendered tether may continue above the world. Reserve its entire
            # XZ column, but never turn it into thousands of buildable blocks.
            evidence[mid]['tetherTop'] = box[4]
            box[4] = row['bounds'][4]
        row['model'] = union(row.get('model', box), box)
        evidence[mid].setdefault('mesh', []).append(name)
    evidence[THRONE].update(throne_modules(survey, meshes))
    return survey, evidence


def load_survey(runtime=None):
    return measure(runtime=runtime)[0]


def audit(survey, evidence, runtime):
    """Produce a readable, per-ID provenance ledger. A grid is not proof of active registration."""
    historical = read(HERE.parent / 'survey.json')
    older = read(ROOT / 'tools/fixtures/planned_campus_runtime_inventory.json')
    previous = {row['id']: row for row in older['machines']}
    cross_checked = measure_crosscheck.load() if runtime is None else {}
    measure_crosscheck.check_rows(survey, cross_checked)
    registration = (COMMON / 'machine/GTLEnhancedcoreMachines.java').read_text('utf-8')
    fields = re.findall(r'private static (?:volatile )?MultiblockMachineDefinition (\w+);', registration)
    own = [mid for mid in survey if mid.startswith('gtl_enhancedcore:')]
    if len(fields) != len(own) or any('grid' not in evidence[mid] for mid in own):
        raise ValueError('Review Enhancedcore registrations and add new machine IDs before regenerating')
    grids = sum('grid' in r for r in evidence.values())
    if grids != 116:
        raise ValueError('Expected 116 grid assignments. Check aliases and missing resources')
    for mid, row in survey.items():
        ev = evidence[mid]
        validate_box(mid, row['bounds'])
        ev['bounds'] = row['bounds']
        if runtime is not None:
            ev['structureSource'] = 'runtime-union'
        elif 'grid' in ev:
            ev['structureSource'] = 'grid' if mid in own else 'replacement-candidate'
        elif 'gtceu' in ev:
            ev['structureSource'] = 'stock-bytecode'
        elif 'subspace' in ev:
            ev['structureSource'] = 'subspace-grid'
        else:
            ev['structureSource'] = measure_crosscheck.SOURCE if mid in cross_checked else 'historical-only'
            # This older, differently versioned inventory uses ground offsets.
            # Compare every axis, but never bless either historical input as current.
            if mid in previous:
                old = previous[mid]
                offset = old['groundOffset']
                bounds = [-v for v in offset] + [s - v - 1 for s, v in zip(old['size'], offset)]
                ev['olderInventory'] = 'match' if bounds == row['bounds'] else 'different'
            else:
                ev['olderInventory'] = 'absent'
        if mid in historical and historical[mid]['bounds'] != row['bounds']:
            ev['previousBounds'] = historical[mid]['bounds']
        if 'model' in row:
            ev['modelBounds'] = row['model']
        if 'tiers' in row:
            if 'tiers' not in ev:
                ev['tiers'] = row['tiers']
                ev['tierSource'] = ('runtime' if runtime is not None else
                                    measure_crosscheck.SOURCE if mid in cross_checked else 'historical-only')
            else:
                ev['tierSource'] = 'source' if runtime is None else 'runtime-union'
        if 'modules' in row:
            ev['moduleSeats'] = len(row['modules'])
            ev['seatSource'] = ('runtime' if runtime is not None else
                                'source-checked' if 'connectors' in ev else
                                measure_crosscheck.SOURCE if mid in cross_checked else 'historical-only')
    return dict(registry='runtime' if runtime is not None else 'offline-candidates',
                candidates=len(survey), enhancedcore=len(own), grids=grids,
                stock=sum('gtceu' in e for e in evidence.values()),
                subspace=sum('subspace' in e for e in evidence.values()),
                crossCheckedStructures=sum(e['structureSource'] == measure_crosscheck.SOURCE for e in evidence.values()),
                historicalStructures=sum(e['structureSource'] == 'historical-only' for e in evidence.values()),
                changedFromHistory=sum('previousBounds' in e for e in evidence.values()),
                models=sum('model' in row for row in survey.values()),
                meshes=sum(len(e.get('mesh', [])) for e in evidence.values()),
                modularHosts=sum('modules' in row for row in survey.values()),
                seats=sum(len(row.get('modules', [])) for row in survey.values()))


def fixture(name, data, check):
    path = HERE / name
    if name == 'survey_gtceu.json':
        body = json.dumps(data, sort_keys=True, indent=2) + '\n'
    else:
        body = '{\n' + ',\n'.join('  ' + json.dumps(k) + ': ' + json.dumps(data[k], sort_keys=True)
                                  for k in sorted(data)) + '\n}\n'
    if check:
        if path.read_text('utf-8') != body:
            raise ValueError(f'Stale {name}. Review changes before regenerating offline evidence')
    else:
        path.write_text(body, encoding='utf-8', newline='\n')


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    mode = parser.add_mutually_exclusive_group()
    mode.add_argument('--runtime', type=Path, help='Validate a complete matching registry without writing fixtures')
    mode.add_argument('--compare-runtime', type=Path, help='Report differences in a mixed-client export, read-only')
    parser.add_argument('--deep', action='store_true', help='Remeasure GTCEu bytecode and packed model tracks')
    parser.add_argument('--check', action='store_true', help='Compare offline evidence without modifying any file')
    args = parser.parse_args()
    read_only = args.check or args.runtime is not None or args.compare_runtime is not None
    if args.deep:
        from measure_gtceu import stock
        from measure_mesh import scan
        # Runtime diagnostics should not alter or rely on an unchecked replacement of the offline fixtures.
        machines = stock(ROOT / 'libs/gtceu-1.20.1-1.4.4.jar')
        measure_subspace.refresh(read_only)
        meshes = scan()
        fixture('survey_gtceu.json', machines, read_only)
        fixture('survey_mesh.json', meshes, read_only)
    survey, evidence = measure(runtime=args.runtime)
    summary = audit(survey, evidence, args.runtime)
    if args.compare_runtime:
        print(json.dumps(comparison(survey, evidence, checked_export(args.compare_runtime)), indent=2))
        return
    if args.runtime is None:
        fixture('bounds.json', evidence, args.check)
    print(json.dumps(summary, sort_keys=True))


if __name__ == '__main__':
    main()
