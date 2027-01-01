"""Check packaged resources, mixin targets, translations and migration invariants using local files."""
from __future__ import annotations

import argparse
import gzip
import hashlib
import json
import re
import struct
import zipfile

if __package__:
    from .packed_shm import matches_resource, packed_name, verify_pose_companions
else:
    from packed_shm import matches_resource, packed_name, verify_pose_companions
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]


def verify_class_namespace(artifact: Path):
    """Forge's module layer rejects packages shared with another mod."""
    with zipfile.ZipFile(artifact) as jar:
        foreign = [name for name in jar.namelist()
                   if name.endswith('.class') and not name.startswith('com/gtl/enhancedcore/')]
    assert not foreign, f'Classes outside the mod namespace (split-package risk): {foreign}'


def verify_frozen_campuses(artifact: Path):
    """Check registered campus resources plus the shared FrozenCampusLayouts terrain."""
    root = 'data/gtl_enhancedcore/worldgen/'
    with zipfile.ZipFile(artifact) as jar:
        def resource(name: str):
            if not name.startswith(root) or '..' in name or not name.endswith('.json'):
                raise ValueError(f'Invalid campus resource: {name}')
            raw = jar.read(name)
            if raw != (ROOT / 'src/main/resources' / name).read_bytes():
                raise ValueError(f'Packaged campus differs from source: {name}')
            return json.loads(raw)

        registry = resource(root + 'campus_presets.json')
        if registry['schemaVersion'] != 1 or not registry['presets']:
            raise ValueError('Missing or unsupported campus registry')
        seen = set()
        for preset in registry['presets']:
            if not preset['id'] or preset['id'] in seen:
                raise ValueError(f'Invalid or duplicate campus ID: {preset["id"]}')
            seen.add(preset['id'])
            for key in ('catalogResource', 'layoutResource', 'architectureResource'):
                resource(preset[key].removeprefix('/'))
        layout = json.loads(gzip.decompress(jar.read(root + 'campus_woodland_layout.json.gz')))
        digest = hashlib.sha256(jar.read(root + 'planned_campus_machines.json')).hexdigest()
        if layout['schemaVersion'] != 1 or layout['catalogSha256'] != digest:
            raise ValueError('Frozen woodland layout and catalog differ')


def verify_structure_loading():
    """Keep all project-owned voxel layouts in resources, including Mixin previews."""
    java = ROOT/'src/main/java/com/gtl/enhancedcore'
    loader = java/'common/structure/StructurePatterns.java'
    # Retain strings/characters while dropping comments, so examples in comments are harmless.
    comments = re.compile(r'("(?:[^"\\]|\\.)*"|\'(?:[^\'\\]|\\.)*\')|//[^\n]*|/\*[\s\S]*?\*/')
    paths_checked = set()
    for path in java.rglob('*.java'):
        source = comments.sub(lambda match: match[1] or ' ', path.read_text(encoding='utf-8'))
        # The tier codec reads a packed coordinate. Keep testing all geometry builder calls.
        if path == java/'common/detection/CensusPlan.java' and re.search(
                r'\bvar\s+codec\s*=\s*StructureTierLayout\.Companion\s*;', source):
            source = re.sub(r'\bint\s+z\s*=\s*codec\.aisle\(packed\)\s*,\s*y\s*=\s*codec\.row\(packed\)'
                            r'\s*,\s*x\s*=\s*codec\.column\(packed\)\s*;', '', source)
        assert not re.search(r'\.aisle\s*\(|\bAISLE_\d+\b', source), \
            f'Inline structure geometry in {path}; use StructurePatterns.start(resource)'
        if path != loader:
            assert not re.search(r'FactoryBlockPattern\s*\.\s*start\s*\(|new\s+FactoryBlockPattern\s*\(', source), \
                f'Geometry bypasses the file loader in {path}'
        # Only the legacy ASL-1 bytecode selector references AL-K1. Its replacement is a real input.
        if path == java/'mixin/asl/Asl1StructureResourceMixin.java':
            source = source.replace('@Constant(stringValue="/data/gtl_enhancedcore/structures/'
                                    'assembly_line/assembly_line_alk1.pattern.gz")', '')
        for resource in re.findall(r'"(/data/gtl_enhancedcore/structures/[^"\n]+\.(?:pattern|stages)\.gz)"', source):
            assert (ROOT/'src/main/resources'/resource.lstrip('/')).is_file(), \
                f'Missing structure resource {resource} referenced by {path}'
            paths_checked.add(resource)
    return len(paths_checked)


def verify_special_geometry(artifact: Path):
    """Check the assembled AAL grid, paid NFS atlas and fixed TTA preview against their model inputs."""
    structures = 'data/gtl_enhancedcore/structures/'
    models = 'assets/gtl_enhancedcore/models/formed/'
    with zipfile.ZipFile(artifact) as jar:
        def resource(name):
            raw = (ROOT/'src/main/resources'/name).read_bytes()
            assert raw == jar.read(name), f'Packaged structure input differs: {name}'
            return raw

        hollow = json.loads(resource(structures + 'hollow/manifest.json'))['resources']

        def grid(name, signature, size):
            raw = gzip.decompress(resource(structures + name))
            assert hashlib.sha256(raw).hexdigest() == signature, f'Grid signature mismatch: {name}'
            review = hollow.get('/' + structures + name, {})
            if 'optimizedResource' in review:
                assert review['optimizedResource'] == '/' + structures + 'hollow/' + name, name
                selected = gzip.decompress(resource(structures + 'hollow/' + name))
                assert selected == raw, f'Alternate grid disagrees with model: {name}'
            header, *rows = raw.splitlines()
            w, h, d = size
            assert header == f'{w} {h} {d}'.encode() and len(rows) == h*d and all(len(r) == w for r in rows), name
            return rows

        def timeline(name):
            return json.loads(resource(models + name + '.timeline.json'))['gridSha256']

        aal = json.loads(resource(structures + 'advanced_assembly_line/variable.json'))
        assert (aal['min'], aal['max'], aal['controller']) == (7, 63, [35, 3, 40]), 'AAL repeat or anchor'
        pieces = [grid(f'advanced_assembly_line/{name}.pattern.gz', aal['pieces'][name]['sha256'], (w, 43, 41))
                  for name, w in [('head', 52), ('repeat', 1), ('tail', 52)]]
        full = b'167 43 41\n' + b''.join(head + repeat * 63 + tail + b'\n' for head, repeat, tail in zip(*pieces))
        assert hashlib.sha256(full).hexdigest() == timeline('advanced_assembly_line'), 'AAL full grid mismatch'

        # The four models sign the master grid. The ADD stage atlas has no separate model signature.
        nano = {timeline(f'nano_forge_series_{tier}') for tier in range(1, 5)}
        assert len(nano) == 1, 'Inconsistent NFS tier grids'
        grid('nano_forge_series.pattern.gz', nano.pop(), (100, 157, 101))
        grid('nano_forge_series.stages.gz', '6e3f900a9531034aed94b26ba0dbcec88216640dc40737881c9005d29f2f8c0e',
             (100, 157, 101))
        tta = json.loads(resource(structures + 'gtl/upgrades_20261102.json'))['taixu_turbid_array']
        assert tta['sha256'] == timeline('taixu_turbid_array'), 'TTA preview and pattern disagree'
        rows = grid('gtl/taixu_turbid_array.pattern.gz', tta['sha256'], (25, 19, 17))
        assert all(rows[16*19 + y][x] == ord('#') for x, y in [(7, 1), (16, 1), (17, 1), (10, 2), (14, 2)]), \
            'TTA preview requires five existing sockets'


def class_members(data: bytes):
    offset = 8
    def u1():
        nonlocal offset
        value = data[offset]
        offset += 1
        return value
    def u2():
        nonlocal offset
        value = struct.unpack_from('>H', data, offset)[0]
        offset += 2
        return value
    def u4():
        nonlocal offset
        value = struct.unpack_from('>I', data, offset)[0]
        offset += 4
        return value
    pool = [None] * u2()
    index = 1
    while index < len(pool):
        tag = u1()
        if tag == 1:
            length = u2()
            pool[index] = data[offset:offset+length].decode('utf-8', 'replace')
            offset += length
        elif tag in (3, 4, 9, 10, 11, 12, 17, 18): offset += 4
        elif tag in (5, 6): offset += 8; index += 1
        elif tag in (7, 8, 16, 19, 20): pool[index] = u2()
        elif tag == 15: offset += 3
        else: raise ValueError(f'Unknown class tag {tag}')
        index += 1
    u2(); u2()
    parent = u2()
    parent_name = pool[pool[parent]] if parent else None
    interfaces = [pool[pool[u2()]] for _ in range(u2())]
    def members():
        nonlocal offset
        result = set()
        for _ in range(u2()):
            u2()
            result.add(pool[u2()])
            u2()
            for _ in range(u2()):
                u2()
                length = u4()
                offset += length
        return result
    return members(), members(), [name for name in [parent_name, *interfaces] if name]


def has_optional_injector(source: str, method_name: str) -> bool:
    for match in re.finditer(r'@(?:Inject|Redirect|ModifyVariable|ModifyArg|ModifyConstant|ModifyReturnValue)\s*\(', source):
        declaration = re.search(r'\n\s+(?:private|protected|public)\s+', source[match.start():])
        if declaration is None:
            continue
        annotation = source[match.start():match.start()+declaration.start()]
        if f'"{method_name}"' in annotation and re.search(r'\brequire\s*=\s*0\b', annotation):
            return True
    return False


def main():
    if not __debug__:
        raise RuntimeError("Artifact verification must run with Python assertions enabled")
    parser = argparse.ArgumentParser()
    scope = parser.add_mutually_exclusive_group()
    scope.add_argument("--resources-only", action="store_true",
                       help="Also verify languages, packed assets and pose streams before deployment")
    scope.add_argument("--namespace-only", action="store_true",
                        help="Check packaged class ownership without runtime-only integrations")
    parser.add_argument("--optional-jar", type=Path, action="append", default=[],
                        help="Runtime-only optional integration JAR to verify without adding a build dependency")
    parser.add_argument("--artifact", type=Path, help="Production JAR from an isolated build directory")
    args = parser.parse_args()
    version = re.search(r'^modVersion=(.+)$', (ROOT/'gradle.properties').read_text(), re.M)[1].strip()
    artifact = args.artifact or ROOT/f'build/libs/GTL-Enhancedcore-{version}.jar'
    verify_class_namespace(artifact)
    verify_frozen_campuses(artifact)
    structure_paths_checked = verify_structure_loading()
    verify_special_geometry(artifact)
    if args.namespace_only:
        print(f'Production class namespace verified: {artifact.name}')
        print(f'Structure file-loading policy verified: {structure_paths_checked} literal resource paths')
        return
    java = ROOT/'src/main/java/com/gtl/enhancedcore'
    assets = ROOT/'src/main/resources/assets/gtl_enhancedcore'
    languages = {name: json.loads((assets/f'lang/{name}.json').read_text(encoding='utf-8')) for name in ['zh_cn', 'en_us']}
    assert languages['zh_cn'].keys() == languages['en_us'].keys(), 'Language key mismatch'
    for path in java.rglob('*.java'):
        source = path.read_text(encoding='utf-8')
        refs = re.findall(r'"((?:tooltip|gui|message|itemGroup)\.gtl_enhancedcore\.[\w.]+|gtl_enhancedcore\.[\w.]+)"', source)
        for key in refs:
            if key.endswith('.') or key.endswith('.json'): continue
            if key == 'gtl_enhancedcore.healing':
                # Player NBT storage, not the distinct translatable milestone.
                assert path.name == 'HealingRewards.java' and source.count('"' + key + '"') == 1
                assert f'private static final String KEY = "{key}"' in source
                assert 'getCompound(KEY)' in source and 'putFloat(KEY,' in source
                assert not re.search(r'translatable\(\s*KEY\b', source)
                assert key + '.milestone' in languages['zh_cn']
                continue
            if key == 'tooltip.gtl_enhancedcore.overlimit_crafting_storage':
                assert path.name == 'OverlimitCraftingStorageRegistration.java'
                assert f'String key = "{key}"' in source and source.count('"' + key + '"') == 1
                suffixes = re.findall(r'translatable\(\s*key\s*\+\s*"(\.[\w.]+)"', source)
                assert {'.capacity', '.parallel', '.connection'} <= set(suffixes), path
                for suffix in suffixes:
                    assert key + suffix in languages['zh_cn'], f'Missing storage tooltip {key + suffix} in {path}'
                continue
            if key == 'gtl_enhancedcore.personal_plot.created_':
                # This is a success-status prefix, not a rendered translation key.
                assert f'notice.startsWith("{key}")' in source, f'Unexpected status prefix use in {path}'
                for suffix in ('ready', 'restart_client', 'restart_server'):
                    assert key + suffix in languages['zh_cn'], f'Missing creation status {key + suffix} in {path}'
                continue
            if key == 'gtl_enhancedcore.diagnostic.iv_native_':
                suffixes = re.findall(r'\bnativeDetail\("([\w.]+)"', source)
                assert suffixes, f'Dynamic diagnostic family has no checked callers in {path}'
                for suffix in suffixes:
                    assert key + suffix in languages['zh_cn'], f'Missing dynamic translation {key + suffix} in {path}'
                continue
            assert key in languages['zh_cn'], f'Missing translation {key} in {path}'
    with zipfile.ZipFile(artifact) as jar:
        assert f'version = "{version}"' in jar.read('META-INF/mods.toml').decode(), 'JAR version mismatch'
        assert 'gtl_enhancedcore.refmap.json' in jar.namelist(), 'Missing mixin refmap'
        injector_mappings = json.loads(jar.read('gtl_enhancedcore.refmap.json')).get('mappings', {})
        assert not any('_Part' in name and name.endswith('.class') for name in jar.namelist()), 'Generated voxel classes remain'
        assert not any(name.startswith('com/gtl/enhancedcore/audit/') for name in jar.namelist()), 'Test helper leaked into production jar'
        retired = set((ROOT/'src/pack/retired-resources.txt').read_text('utf-8').splitlines())
        assert not retired.intersection(jar.NameToInfo), 'Retired asset in production JAR'
        from sys import path as module_path
        module_path.insert(0, str(ROOT/'src/pack'))
        try:
            from derived_fields import authoring_fields
            derived = set(authoring_fields(jar, authored=ROOT/'src/main/resources'))
        finally:
            module_path.pop(0)
        for path in (ROOT/'src/main/resources').rglob('*'):
            if path.is_file() and path.suffix in {'.gz', '.png', '.obj', '.mtl', '.json', '.mcmeta', '.vsh', '.fsh', '.glsl', '.cfg'}:
                name = path.relative_to(ROOT/'src/main/resources').as_posix()
                if name in retired or (name.startswith('assets/gtl_enhancedcore/models/formed/')
                                       and name.endswith('.pose.gz')):
                    continue  # SPM1 is regenerated and validated against the entire rig below.
                if name in derived and name not in jar.NameToInfo:
                    continue
                entry = packed_name(jar, name)
                assert matches_resource(name, jar.read(entry), path.read_bytes()), f'Packaged resource mismatch: {name}'
                if entry != name and name + '.mcmeta' in jar.NameToInfo:
                    assert jar.read(entry + '.mcmeta') == jar.read(name + '.mcmeta'), f'Texture metadata mismatch: {entry}'
        pose_count = verify_pose_companions(jar, ROOT/'src/main/resources', retired)
    if args.resources_only:
        print(f"Verified namespace, languages, resources and {pose_count} pose streams: {artifact.name}")
        return
    dependency_classes = {}
    dependency_files = json.loads((ROOT/'gradle/local-dependencies.json').read_text())
    jars = [ROOT/'libs'/name for name in sum(dependency_files.values(), [])] + args.optional_jar
    for path in jars:
        with zipfile.ZipFile(path) as jar:
            for member in jar.namelist():
                if member.endswith('.class'): dependency_classes[member[:-6]] = jar.read(member)
    def all_members(name, seen=None):
        seen = set() if seen is None else seen
        if name in seen or name not in dependency_classes: return set(), set()
        seen.add(name)
        fields, methods, parents = class_members(dependency_classes[name])
        for parent in parents:
            pf, pm = all_members(parent, seen)
            fields |= pf; methods |= pm
        return fields, methods
    def dynamic_member(source, target, method):
        # @Dynamic names the exact dependency Mixin which contributes a required
        # method. Verify its declared method and target instead of treating it optional.
        for provider, annotation in re.findall(r'@Dynamic\("([\w.]+)"\)([\s\S]*?)(?=\n\s+(?:private|public|protected)\s)', source):
            if f'"{method}"' not in annotation:
                continue
            data = dependency_classes.get(provider.replace('.', '/'))
            if data is not None and method in class_members(data)[1] and target.encode() in data:
                return True
        # GTLCore fix2 adds this private iterator method by Mixin, not in
        # GTCEu's base class. Require the pinned actual provider implementation.
        if (target, method) == (
                'com/gregtechceu/gtceu/api/recipe/lookup/RecipeIterator',
                'gtlCore$findNextRecipeSet') and (
                '@Dynamic("GTLCore RecipeIteratorMixin supplies the complete search used by both addons")' in source
                and 'class RecipeTreeCollectMixin' in source):
            provider = dependency_classes.get('org/gtlcore/gtlcore/mixin/gtm/api/recipe/RecipeIteratorMixin')
            interface = dependency_classes.get('org/gtlcore/gtlcore/api/recipe/IRecipeIterator')
            return (provider is not None and interface is not None
                    and hashlib.sha256(provider).hexdigest() == '5b59e424061bb0646975796a2e7994dd66de4e392e1aa385f8774f24b9a58d71'
                    and method in class_members(provider)[1]
                    and 'diveIngredientTreeFindRecipeCollection' in class_members(interface)[1]
                    and all(token in provider for token in (
                        b'Lorg/spongepowered/asm/mixin/Mixin;', ('L'+target+';').encode(),
                        b'()Z', b'diveIngredientTreeFindRecipeCollection',
                        b'org/gtlcore/gtlcore/api/recipe/IRecipeIterator')))
        # ADD 3.3.1Custom implements this exact getter through a soft interface:
        # Mixin strips gtladditions$ before our priority=900 RETURN injection runs.
        # The dependency class therefore declares only the prefixed method. Do not
        # allow arbitrary absent members or infer a soft interface from its name.
        if (target, method) == (
                'com/gregtechceu/gtceu/api/machine/multiblock/WorkableElectricMultiblockMachine',
                'getWirelessNetworkEnergyHandler') and (
                '@Dynamic("GTLAdditions WorkableElectricMultiblockMachineMixin soft interface")' in source
                and 'class GalaxyControllerWirelessHandlerMixin' in source):
            provider = dependency_classes.get(
                'com/gtladd/gtladditions/mixin/gtlcore/machine/WorkableElectricMultiblockMachineMixin')
            interface = dependency_classes.get(
                'com/gtladd/gtladditions/api/machine/IWirelessElectricMultiblockMachine')
            descriptor = b'()Lcom/gtladd/gtladditions/api/machine/trait/IWirelessNetworkEnergyHandler;'
            return (provider is not None and interface is not None
                    and 'gtladditions$' + method in class_members(provider)[1]
                    and method in class_members(interface)[1]
                    and descriptor in provider and descriptor in interface
                    and all(token in provider for token in (
                        b'Lorg/spongepowered/asm/mixin/Mixin;', target.encode(),
                        b'Lorg/spongepowered/asm/mixin/Implements;',
                        b'Lorg/spongepowered/asm/mixin/Interface;', b'gtladditions$',
                        b'Lcom/gtladd/gtladditions/api/machine/IWirelessElectricMultiblockMachine;')))
        return False
    access_transformers_checked = 0
    at_path = ROOT/'src/main/resources/META-INF/accesstransformer.cfg'
    if at_path.is_file():
        for line in at_path.read_text(encoding='utf-8').splitlines():
            rule = line.partition('#')[0].strip()
            if not rule:
                continue
            access, target, field = rule.split()
            assert access == 'public-f', f'Unexpected access transformer mode: {rule}'
            resolved = target.replace('.', '/')
            assert resolved in dependency_classes, f'Missing access transformer target {resolved}'
            assert field in all_members(resolved)[0], f'Missing access transformer field {rule}'
            access_transformers_checked += 1
    mixins = json.loads((ROOT/'src/main/resources/gtl_enhancedcore.mixins.json').read_text())
    def inherits(name, base, seen=None):
        if name == base: return True
        seen = set() if seen is None else seen
        if name in seen or name not in dependency_classes: return False
        seen.add(name)
        return any(inherits(parent, base, seen) for parent in class_members(dependency_classes[name])[2])
    capacity_coverage = {}
    for method, base, mixin_name in [
        ('getMaxParallel', 'com/gregtechceu/gtceu/api/machine/multiblock/WorkableElectricMultiblockMachine', 'GalaxyMachineCapacityMixin'),
        ('getMultipleThreads', 'com/gregtechceu/gtceu/api/machine/trait/RecipeLogic', 'GalaxyThreadCapacityMixin')
    ]:
        declared = {name for name, data in dependency_classes.items()
                    if method in class_members(data)[1] and inherits(name, base)}
        source = (java/f'mixin/gtladditions/{mixin_name}.java').read_text(encoding='utf-8')
        targets = {name.replace('.', '/') for name in re.findall(r'"([\w.$]+)"', source)}
        # ADD 3.6.12 delegates these getters to the hooked superclass. Ore adds a hatch bonus,
        # while BSL only delegates with a certificate and returns one otherwise. Pin both
        # actual implementations so a changed branch or second grant fails the audit.
        inherited = set()
        if method == 'getMultipleThreads':
            parent = 'com/gtladd/gtladditions/api/machine/logic/GTLAddMultipleRecipesLogic'
            assert parent in targets and parent in declared, 'Missing common ADD thread hook'
            delegated = {
                'OreProcessorMachine$Companion$OreProcessorRecipeLogic': '11355fbb3d1d3b567d5d94c610a5b2d45dbc2dbd70cb10f4b4de9d2e3601711a',
                'BiologicalSimulationLaboratory$BiologicalSimulationLaboratoryLogic': '6d65bebff5bfe149a69031818dce84377aa9fe44b003e07da6d4b5316f442531',
            }
            for simple, digest in delegated.items():
                owner = 'com/gtladd/gtladditions/common/machine/multiblock/controller/' + simple
                assert owner in declared and owner not in targets, f'Missing or double-granted getter: {owner}'
                data = dependency_classes[owner]
                assert class_members(data)[2][0] == parent and hashlib.sha256(data).hexdigest() == digest, \
                    f'Unreviewed thread delegation: {owner}'
                inherited.add(owner)
        assert declared <= targets | inherited, f'Galaxy capacity override coverage missing {sorted(declared - targets - inherited)}'
        capacity_coverage[method] = len(declared)
    # Some integrations deliberately Mixin into our own packaged renderer and
    # structure classes. Verify their actual bytecode, after checking dependency
    # capacity declarations, rather than assuming such targets belong to a mod.
    with zipfile.ZipFile(artifact) as own_jar:
        for member in own_jar.namelist():
            if member.endswith('.class'):
                owner = member[:-6]
                assert owner not in dependency_classes, f'Packaged class shadows dependency: {owner}'
                dependency_classes[owner] = own_jar.read(member)
    checked = 0
    for name in mixins['mixins'] + mixins['client']:
        path = java/'mixin'/Path(name.replace('.', '/') + '.java')
        assert path.is_file(), f'Missing configured mixin {name}'
        source = path.read_text(encoding='utf-8')
        imports = {x.split('.')[-1]: x.replace('.', '/') for x in re.findall(r'(?:^|(?<=;))\s*import\s+([\w.]+)\s*;', source, re.M)}
        annotation = re.search(r'@Mixin\(([\s\S]*?)\)\s*(?:@[\w.]+(?:\([^)]*\))?\s*)*(?:public\s+)?(?:abstract\s+|final\s+)?(?:class|interface)\s+', source)
        assert annotation, name
        targets = re.findall(r'([\w.$]+)\.class', annotation[1])
        targets += re.findall(r'"([\w.$]+)"', annotation[1]) if 'targets' in annotation[1] else []
        for target in targets:
            outer, separator, nested = target.partition('.')
            resolved = (imports[outer] + '$' + nested.replace('.', '$')) if separator and outer in imports else imports.get(target, target.replace('.', '/'))
            # A simple class literal can be introduced by a wildcard import.
            # Resolve the exact dependency class, rejecting ambiguous imports rather
            # than treating missing targets as optional.
            if outer not in imports and not resolved.startswith('net/minecraft/') and resolved not in dependency_classes:
                wildcard_packages = re.findall(r'(?:^|(?<=;))\s*import\s+([\w.]+)\.\*\s*;', source, re.M)
                nested_name = target.replace('.', '$')
                candidates = {package.replace('.', '/') + '/' + nested_name for package in wildcard_packages}
                hits = candidates & dependency_classes.keys()
                assert len(hits) <= 1, f'Ambiguous wildcard mixin target {name}: {target}: {sorted(hits)}'
                if hits: resolved = next(iter(hits))
            if resolved.startswith('net/minecraft/'): continue  # audited by the Mixin AP with official mappings
            assert resolved in dependency_classes, f'{name}: Missing mixin target {resolved}'
            fields, methods = all_members(resolved)
            for method in re.findall(r'@(?:Inject|Redirect|ModifyVariable|ModifyArg|ModifyConstant|ModifyReturnValue)[\s\S]*?method\s*=\s*"([^"]+)"', source):
                name_only = method.split('(')[0]
                # A third-party class can override a vanilla method: the class remains
                # unmapped while that injector uses the AP-generated method refmap.
                mapped = injector_mappings.get('com/gtl/enhancedcore/mixin/' + name.replace('.', '/'), {}).get(method, '')
                mapped_owner, separator, mapped_signature = mapped.removeprefix('L').partition(';')
                mapped_member = separator and mapped_owner == resolved and mapped_signature.split('(')[0] in methods
                assert name_only in methods or mapped_member or has_optional_injector(source, name_only) or dynamic_member(source, resolved, name_only), \
                    f'{name}: required target method {method} absent in {resolved}'
            for field in re.findall(r'@Accessor\("([^"]+)"\)', source):
                assert field in fields, f'{name}: target field {field} absent in {resolved}'
            for method in re.findall(r'@Invoker\("([^"]+)"\)', source):
                assert method in methods, f'{name}: invoker target {method} absent in {resolved}'
            checked += 1
    baseline = json.loads((ROOT/'src/test/resources/registration-baseline.json').read_text())
    original_ids = set(baseline['literal_machine_ids'])
    registration_sources = list((java/'common/registration').glob('*.java'))
    # The passive hatch moved to Production.registerPart, not out of the
    # registry. Include that actual registration source in the unchanged ID check.
    registration_sources.append(java/'common/production/Production.java')
    current = '\n'.join(p.read_text(encoding='utf-8') for p in registration_sources)
    assert original_ids == set(re.findall(r'\.(?:machine|multiblock)\("([^"]+)"', current)), 'Unexpected registered machine ID changes'
    assert set(baseline['tiered_machine_ids']) == set(re.findall(r'registerTieredMultiblock\("([^"]+)"', current)), 'Tiered machine IDs changed'
    plus = (java/'common/machine/GTLEnhancedcoreMachines.java').read_text(encoding='utf-8')
    plus_ids = re.findall(r'PlusFactoryRegistration\.registerPlusFactory\("([a-z0-9_]+)"', plus)
    assert sorted(plus_ids) == sorted(baseline['plus_factory_ids']), 'Plus factory registrations changed'
    wireless = (java/'common/registration/WirelessMachineRegistration.java').read_text(encoding='utf-8')
    for constant, key in [('RESONATOR_TIERS', 'resonator_tiers'), ('CHARGER_TIERS', 'charger_tiers')]:
        tiers = re.search(constant + r' = \{([\s\S]*?)\}', wireless)[1]
        assert baseline[key] == re.findall(r'GTValues\.(\w+)', tiers), constant + ' changed'
    report = {'artifact': str(artifact), 'sha256': hashlib.sha256(artifact.read_bytes()).hexdigest(),
              'language_keys': len(languages['zh_cn']), 'mixin_targets_checked': checked,
              'access_transformers_checked': access_transformers_checked,
              'structure_resources': len(list((ROOT/'src/main/resources/data/gtl_enhancedcore/structures').rglob('*.pattern.gz'))),
              'structure_paths_checked': structure_paths_checked,
              'registered_machine_ids_preserved': sum(map(len, baseline.values()))}
    report['pose_streams_verified'] = pose_count
    report['galaxy_capacity_declarations_checked'] = capacity_coverage
    (ROOT/'build/reports').mkdir(exist_ok=True)
    (ROOT/'build/reports/artifact-audit.json').write_text(json.dumps(report, ensure_ascii=False, indent=2)+'\n', encoding='utf-8')
    print(json.dumps(report, ensure_ascii=False))


if __name__ == '__main__': main()
