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
        assert not re.search(r'\.aisle\s*\(|\bAISLE_\d+\b', source), \
            f'Inline structure geometry in {path}; use StructurePatterns.start(resource)'
        if path != loader:
            assert not re.search(r'FactoryBlockPattern\s*\.\s*start\s*\(|new\s+FactoryBlockPattern\s*\(', source), \
                f'Geometry bypasses the file loader in {path}'
        for resource in re.findall(r'"(/data/gtl_enhancedcore/structures/[^"\n]+\.pattern\.gz)"', source):
            assert (ROOT/'src/main/resources'/resource.lstrip('/')).is_file(), \
                f'Missing structure resource {resource} referenced by {path}'
            paths_checked.add(resource)
    return len(paths_checked)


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
    args = parser.parse_args()
    version = re.search(r'^modVersion=(.+)$', (ROOT/'gradle.properties').read_text(), re.M)[1].strip()
    artifact = ROOT/f'build/libs/GTL-Enhancedcore-{version}.jar'
    verify_class_namespace(artifact)
    verify_frozen_campuses(artifact)
    structure_paths_checked = verify_structure_loading()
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
        for path in (ROOT/'src/main/resources').rglob('*'):
            if path.is_file() and path.suffix in {'.gz', '.png', '.obj', '.mtl', '.json', '.mcmeta', '.vsh', '.fsh', '.glsl', '.cfg'}:
                name = path.relative_to(ROOT/'src/main/resources').as_posix()
                entry = packed_name(jar, name)
                assert matches_resource(name, jar.read(entry), path.read_bytes()), f'Packaged resource mismatch: {name}'
                if entry != name and name + '.mcmeta' in jar.NameToInfo:
                    assert jar.read(entry + '.mcmeta') == jar.read(name + '.mcmeta'), f'Texture metadata mismatch: {entry}'
        pose_count = verify_pose_companions(jar, ROOT/'src/main/resources')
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
        # The ore processor calls its enhanced superclass getter before adding a
        # hatch bonus; a second injection would grant ordinary threads twice.
        inherited = {'com/gtladd/gtladditions/common/machine/multiblock/controller/OreProcessorMachine$Companion$OreProcessorRecipeLogic'} if method == 'getMultipleThreads' else set()
        assert declared <= targets | inherited, f'Galaxy capacity override coverage missing {sorted(declared - targets - inherited)}'
        capacity_coverage[method] = len(declared)
    checked = 0
    for name in mixins['mixins'] + mixins['client']:
        path = java/'mixin'/Path(name.replace('.', '/') + '.java')
        assert path.is_file(), f'Missing configured mixin {name}'
        source = path.read_text(encoding='utf-8')
        imports = {x.split('.')[-1]: x.replace('.', '/') for x in re.findall(r'^import ([\w.]+);', source, re.M)}
        annotation = re.search(r'@Mixin\(([\s\S]*?)\)\s*(?:@[\w.]+(?:\([^)]*\))?\s*)*(?:public\s+)?(?:abstract\s+|final\s+)?(?:class|interface)\s+', source)
        assert annotation, name
        targets = re.findall(r'([\w.$]+)\.class', annotation[1])
        targets += re.findall(r'"([\w.$]+)"', annotation[1]) if 'targets' in annotation[1] else []
        for target in targets:
            outer, separator, nested = target.partition('.')
            resolved = (imports[outer] + '$' + nested.replace('.', '$')) if separator and outer in imports else imports.get(target, target.replace('.', '/'))
            if resolved.startswith('net/minecraft/'): continue  # audited by the Mixin AP with official mappings
            assert resolved in dependency_classes, f'Missing mixin target {resolved}'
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
    current = '\n'.join(p.read_text(encoding='utf-8') for p in (java/'common/registration').glob('*.java'))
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
