"""Woodland v13 Chinese pinyin, workshop and preset UI acceptance without opening a world."""
import argparse
import json
from pathlib import Path

from frame_pacing_client import prepare, run
from memory_client import DEFAULT_JAVA, ROOT


SIZES = ('960x600', '1280x720', '640x480')
PRESET = 'natural_woodland_v13'
CATEGORIES = {'full-pinyin', 'initials', 'pinyin-uppercase', 'initials-uppercase',
              'ore-compact', 'ore-spaced', 'ore-initials', 'ore-id',
              'forge-original', 'forge-variant',
              'pinyin-terms', 'initials-terms', 'chinese', 'resource-id', 'english-terms',
              'upgrade-id-alias', 'upgrade-chinese-alias', 'upgrade-pinyin', 'shared-workshop', 'repeated-slot', 'no-result'}


def validate_evidence(result, target):
    """A legacy helper PASS cannot stand in for actually typed pinyin evidence."""
    issues = []
    checks = result.get('checks', {})
    dictionary = checks.get('pinyinDictionary', {})
    if checks.get('schemaVersion') != 3 or checks.get('status') != 'PASS':
        issues.append('Expected the targeted schema3 helper PASS')
    if dictionary.get('visible') is not True or dictionary.get('resource') != 'me/towdium/pinin/data.txt' or dictionary.get('bytes', 0) <= 1000:
        issues.append('PinIn dictionary was not observed through the production loader')
    if checks.get('creatorChecked') is not True or checks.get('worldOpened') is not False or checks.get('syntheticTeleporterSession') is not True:
        issues.append('Creator/session/no-world scope evidence missing')
    creators = checks.get('presetRegistryChecks', [])
    if {entry.get('framebuffer') for entry in creators} != set(SIZES) or len(creators) != 3:
        issues.append('OP creator must run at all three sizes')
    for entry in creators:
        ids = entry.get('registryIds', [])
        if not entry.get('opRootClicked') or entry.get('selectedId') != PRESET or ids != [PRESET, 'danfeng_terraces_v1']:
            issues.append('Creator did not prove both campuses are present with woodland v13 selected')
    expected = {(size, PRESET, mode) for size in SIZES for mode in ('preview', 'synthetic-teleporter')}
    groups = {}
    rows = checks.get('pinyinQueries', [])
    for row in rows:
        group = (row.get('framebuffer'), row.get('preset'), row.get('mode'))
        groups.setdefault(group, []).append(row)
        if row.get('passed') is not True or row.get('typedInput') is not True or row.get('renderFramesAfterInput', 0) < 6:
            issues.append('Query missing real typed/rendered evidence: ' + str(row.get('query')))
        ids = row.get('targetIds', [])
        if row.get('expectedId') and row['expectedId'] not in ids:
            issues.append('Canonical query result missing: ' + str(row.get('query')))
        if row.get('category') in ('full-pinyin', 'initials') and row.get('count', 0) < 1:
            issues.append('Actual full-pinyin/initials search returned no result')
        if row.get('category') == 'shared-workshop' and (row.get('count') != 1 or row.get('targetKinds') != ['WORKSHOP']):
            issues.append('Shared machine did not resolve to a single workshop')
    if set(groups) != expected or len(rows) != len(expected) * len(CATEGORIES):
        issues.append('Incomplete woodland v13 three-size query matrix')
    for group, entries in groups.items():
        if {row.get('category') for row in entries} != CATEGORIES or len(entries) != len(CATEGORIES):
            issues.append('Missing/duplicate query categories for ' + str(group))
    navigation = checks.get('navigationEvents', [])
    for size, preset, mode in expected:
        name = 'woodland-' + ('preview' if mode == 'preview' else 'session')
        events = [row for row in navigation if row.get('framebuffer') == size and row.get('group') == name]
        names = {row.get('event') for row in events}
        required = {'next-click', 'search-focus-click', 'enter', 'shift-enter', 'resize'}
        if mode == 'synthetic-teleporter':
            required |= {'clear-click', 'focused-e', 'map-focus-click', 'close-e'}
        if names != required or any(row.get('renderFramesBeforeEvent', 0) < 6 for row in events):
            issues.append('Cross-frame real navigation evidence incomplete for ' + name + '/' + size)
    captures = checks.get('screenshots', [])
    required = {f'screenshots/creator-{size}.png' for size in SIZES}
    required |= {f'screenshots/woodland-{mode}-{kind}-{size}.png' for size in SIZES
                 for mode in ('preview', 'session') for kind in ('overview', 'full-pinyin', 'initials', 'ore-compact', 'forge-variant', 'no-result')}
    if {shot.get('file') for shot in captures} != required or any(not (target / name).is_file() for name in required):
        issues.append('Actual rendered screenshot evidence missing')
    return issues


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--name', required=True)
    parser.add_argument('--source', type=Path, required=True)
    parser.add_argument('--core', type=Path, required=True)
    parser.add_argument('--helper', type=Path, required=True)
    parser.add_argument('--java', type=Path, default=DEFAULT_JAVA)
    parser.add_argument('--timeout', type=int, default=1200)
    parser.add_argument('--lang', choices=('zh_cn',), default='zh_cn', help='Pinyin acceptance requires actual Chinese display aliases')
    parser.add_argument('--prepare-only', action='store_true')
    parser.add_argument('--inventory', action='store_true', help='Compare registered GT multiblock controllers with the rendered index')
    args = parser.parse_args()
    args.probe = None
    args.structure_inventory = False
    args.audit_profile = {
        'copy_mods': args.source.resolve().drive.lower() != ROOT.resolve().drive.lower(),
        'class': 'CampusSearchClientChecks', 'classes': ['CampusSearchClientChecks'],
        'helper': 'campus-search-audit.jar',
        'property': '-Dgtl.enhancedcore.campusSearchAudit=true',
        'jvm_args': ['-Dgtl.enhancedcore.memoryAuditProductionTicks=true'],
        'marker': 'campus-search.marker', 'output': 'campus-search-checks.json',
        'options': {'lang': args.lang, 'renderDistance': '4', 'guiScale': '2'},
    }
    if args.inventory:
        args.audit_profile['jvm_args'].append('-Dgtl.enhancedcore.campusInventory=true')
    audit_root = (ROOT / '_work').resolve()
    target = (audit_root / args.name).resolve()
    if not target.is_relative_to(audit_root) or target == audit_root:
        parser.error('Run directory must stay in the campus search audit root')
    receipt = prepare(args, target)
    print(json.dumps({'stage': 'prepared', 'target': str(target)}), flush=True)
    if args.prepare_only:
        return 0
    code = run(args, target, receipt)
    result = json.loads((target / 'run.json').read_text(encoding='utf-8'))
    issues = validate_evidence(result, target)
    result['pinyinAcceptanceIssues'] = issues
    result['complete'] = result.get('complete', False) and not issues
    (target / 'run.json').write_text(json.dumps(result, ensure_ascii=False, indent=2), encoding='utf-8')
    print(json.dumps({'stage': 'pinyin-acceptance', 'complete': result['complete'],
                      'issues': issues, 'queryCount': len(result.get('checks', {}).get('pinyinQueries', []))}, ensure_ascii=False), flush=True)
    return 0 if code == 0 and result['complete'] else 1


if __name__ == '__main__':
    raise SystemExit(main())
