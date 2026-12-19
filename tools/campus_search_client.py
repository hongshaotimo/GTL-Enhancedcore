"""Targeted Chinese pinyin UI and removed-preset acceptance; no world or network."""
import argparse
import json
from pathlib import Path

from frame_pacing_client import prepare, run
from memory_client import DEFAULT_JAVA, ROOT


SIZES = ('960x600', '1280x720', '640x480')
CATEGORIES = {'full-pinyin', 'initials', 'pinyin-uppercase', 'initials-uppercase',
              'pinyin-terms', 'initials-terms', 'chinese', 'resource-id', 'english-terms',
              'upgrade-id-alias', 'upgrade-chinese-alias', 'upgrade-pinyin', 'repeated-slot', 'no-result'}


def validate_evidence(result, target):
    """A legacy helper PASS cannot stand in for actually typed pinyin evidence."""
    issues = []
    checks = result.get('checks', {})
    dictionary = checks.get('pinyinDictionary', {})
    if checks.get('schemaVersion') != 2 or checks.get('status') != 'PASS':
        issues.append('Expected the targeted schema2 helper PASS')
    if dictionary.get('visible') is not True or dictionary.get('resource') != 'me/towdium/pinin/data.txt' or dictionary.get('bytes', 0) <= 1000:
        issues.append('PinIn dictionary was not observed through the production loader')
    if checks.get('creatorChecked') is not True or checks.get('worldOpened') is not False or checks.get('syntheticTeleporterSession') is not True:
        issues.append('Creator/session/no-world scope evidence missing')
    creators = checks.get('presetRegistryChecks', [])
    if {entry.get('framebuffer') for entry in creators} != set(SIZES) or len(creators) != 3:
        issues.append('OP creator must run at all three sizes')
    for entry in creators:
        ids = entry.get('registryIds', [])
        if not entry.get('opRootClicked') or not entry.get('naturalCardSelected') or not entry.get('celestialAbsent') or 'quartz_works' not in ids or 'celestial_megastructure' in ids:
            issues.append('Creator did not prove the retained factory/natural cards and removed celestial card')
    expected = {(size, 'quartz_works', mode) for size in SIZES for mode in ('preview', 'synthetic-teleporter')}
    expected |= {('960x600', 'natural_woodland', mode) for mode in ('preview', 'synthetic-teleporter')}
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
    if set(groups) != expected or len(rows) != 8 * len(CATEGORIES):
        issues.append('Incomplete factory three-size/woodland one-size query matrix')
    for group, entries in groups.items():
        if {row.get('category') for row in entries} != CATEGORIES or len(entries) != len(CATEGORIES):
            issues.append('Missing/duplicate query categories for ' + str(group))
    navigation = checks.get('navigationEvents', [])
    for size, preset, mode in expected:
        name = ('factory-' if preset == 'quartz_works' else 'woodland-') + ('preview' if mode == 'preview' else 'session')
        events = [row for row in navigation if row.get('framebuffer') == size and row.get('group') == name]
        names = {row.get('event') for row in events}
        required = {'next-click', 'search-focus-click', 'enter', 'shift-enter', 'resize'}
        if mode == 'synthetic-teleporter':
            required |= {'clear-click', 'focused-e', 'map-focus-click', 'close-e'}
        if names != required or any(row.get('renderFramesBeforeEvent', 0) < 6 for row in events):
            issues.append('Cross-frame real navigation evidence incomplete for ' + name + '/' + size)
    captures = checks.get('screenshots', [])
    if not captures or any(not (target / shot.get('file', '')).is_file() for shot in captures):
        issues.append('Actual rendered screenshot evidence missing')
    return issues


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--name', required=True)
    parser.add_argument('--source', type=Path, default=Path('C:/Minecraft/.minecraft/versions/GregTech Leisure-Enhanced'))
    parser.add_argument('--core', type=Path, required=True)
    parser.add_argument('--helper', type=Path, required=True)
    parser.add_argument('--java', type=Path, default=DEFAULT_JAVA)
    parser.add_argument('--timeout', type=int, default=1200)
    parser.add_argument('--lang', choices=('zh_cn',), default='zh_cn', help='Pinyin acceptance requires actual Chinese display aliases')
    parser.add_argument('--prepare-only', action='store_true')
    args = parser.parse_args()
    args.probe = None
    args.structure_inventory = False
    args.audit_profile = {
        'class': 'CampusSearchClientChecks', 'classes': ['CampusSearchClientChecks'],
        'helper': 'campus-search-audit.jar',
        'property': '-Dgtl.enhancedcore.campusSearchAudit=true',
        'jvm_args': ['-Dgtl.enhancedcore.memoryAuditProductionTicks=true'],
        'marker': 'campus-search.marker', 'output': 'campus-search-checks.json',
        'options': {'lang': args.lang, 'renderDistance': '4', 'guiScale': '2'},
    }
    audit_root = (ROOT / '_audit/campus-pinyin-remove-20261105').resolve()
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
