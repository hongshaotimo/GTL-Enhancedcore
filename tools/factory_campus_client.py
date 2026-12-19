"""Render Quartz Works UI and a few real indoor/outdoor sites in a fresh isolated Forge world."""
import argparse
import json
from pathlib import Path

from frame_pacing_client import prepare, run
from memory_client import DEFAULT_JAVA, ROOT


def validate_atlas_receipts(target, require_ui):
    """Reject UI evidence captured before the production Atlas texture was ready."""
    report_path = target / 'factory-campus-checks.json'
    if not report_path.is_file():
        return {'ok': False, 'issues': ['Missing factory-campus-checks.json after the client run'],
                'atlasScreenshots': 0}

    report = json.loads(report_path.read_text(encoding='utf-8'))
    atlas = [item for item in report.get('screenshots', [])
             if Path(str(item.get('file', ''))).name.startswith('factory-atlas-')]
    issues = []
    if require_ui and len(atlas) != 3:
        issues.append('Expected three Atlas screenshots for the three GUI sizes, found ' + str(len(atlas)))
    for item in atlas:
        file = str(item.get('file', '<unnamed Atlas screenshot>'))
        if item.get('atlasReady') is not True:
            issues.append(file + ' does not prove Atlas image readiness (atlasReady=true required)')
        uploads = item.get('atlasTextureUploads')
        if not isinstance(uploads, (int, float)) or isinstance(uploads, bool) or uploads <= 0:
            issues.append(file + ' does not prove a completed texture upload (atlasTextureUploads>0 required)')
        wait_millis = item.get('atlasWaitMillis')
        if (not isinstance(wait_millis, (int, float)) or isinstance(wait_millis, bool)
                or wait_millis < 0):
            issues.append(file + ' is missing a non-negative Atlas wait duration (atlasWaitMillis)')

    result = {'ok': not issues, 'issues': issues, 'atlasScreenshots': len(atlas)}
    if issues:
        failures = list(report.get('failures', []))
        failures.extend('Atlas screenshot postcondition: ' + issue for issue in issues)
        report['status'] = 'FAIL'
        report['failures'] = failures
        report_path.write_text(json.dumps(report, ensure_ascii=False, indent=2) + '\n', encoding='utf-8')
    return result


def validate_teleporter_receipt(target, require_world):
    """A world run must prove the generated device opened and closed a real session."""
    if not require_world:
        return {'ok': True, 'issues': [], 'required': False}
    report_path = target / 'factory-campus-checks.json'
    if not report_path.is_file():
        return {'ok': False, 'issues': ['Missing central-teleporter world-run receipt'], 'required': True}
    report = json.loads(report_path.read_text(encoding='utf-8'))
    device = report.get('centralTeleporter', {})
    issues = []
    for key in ('rightClicked', 'opened', 'closedOnServer'):
        if device.get(key) is not True:
            issues.append('Generated central teleporter did not prove ' + key + '=true')
    if report.get('worldOpened') is not True or report.get('serverStopped') is not True:
        issues.append('Real teleporter evidence requires a fresh world that opened and shut down cleanly')
    if not any(Path(str(item.get('file', ''))).name == 'world-central-teleporter-right-click.png'
               for item in report.get('screenshots', [])):
        issues.append('Missing the real central-teleporter right-click screenshot')
    result = {'ok': not issues, 'issues': issues, 'required': True}
    if issues:
        report['status'] = 'FAIL'
        report['failures'] = [*report.get('failures', []),
                              *('Central teleporter postcondition: ' + issue for issue in issues)]
        report_path.write_text(json.dumps(report, ensure_ascii=False, indent=2) + '\n', encoding='utf-8')
    return result


def apply_atlas_validation(target, validation, teleporter_validation=None):
    """Make the top-level run receipt reflect screenshot and device postconditions."""
    run_path = target / 'run.json'
    if not run_path.is_file() or (validation['ok'] and (teleporter_validation is None or teleporter_validation['ok'])):
        return
    result = json.loads(run_path.read_text(encoding='utf-8'))
    result['complete'] = False
    report_path = target / 'factory-campus-checks.json'
    result['checks'] = json.loads(report_path.read_text(encoding='utf-8')) if report_path.is_file() else {
        'status': 'FAIL', 'failures': validation['issues']}
    result['atlasValidation'] = validation
    if teleporter_validation is not None:
        result['centralTeleporterValidation'] = teleporter_validation
    run_path.write_text(json.dumps(result, ensure_ascii=False, indent=2) + '\n', encoding='utf-8')


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--name', required=True)
    parser.add_argument('--source', type=Path, default=Path('C:/Minecraft/.minecraft/versions/GregTech Leisure-Enhanced'))
    parser.add_argument('--core', type=Path, required=True)
    parser.add_argument('--helper', type=Path, required=True)
    parser.add_argument('--java', type=Path, default=DEFAULT_JAVA)
    parser.add_argument('--timeout', type=int, default=1800)
    parser.add_argument('--lang', choices=('en_us', 'zh_cn'), default='zh_cn')
    parser.add_argument('--prepare-only', action='store_true')
    mode = parser.add_mutually_exclusive_group()
    mode.add_argument('--ui-only', action='store_true', help='Capture three actual GUI sizes without creating a world')
    mode.add_argument('--world-only', action='store_true', help='Sample and capture local generated sites without repeating UI captures')
    args = parser.parse_args()
    args.probe = None
    args.structure_inventory = False
    args.audit_profile = {
        'class': 'FactoryCampusClientChecks', 'classes': ['FactoryCampusClientChecks'],
        'helper': 'factory-campus-audit.jar',
        'property': '-Dgtl.enhancedcore.factoryCampusAudit=true',
        'jvm_args': ['-Dgtl.enhancedcore.memoryAuditProductionTicks=true',
                     '-Dgtl.enhancedcore.factoryCampusUiOnly=' + str(args.ui_only).lower(),
                     '-Dgtl.enhancedcore.factoryCampusWorldOnly=' + str(args.world_only).lower()],
        'marker': 'factory-campus.marker', 'output': 'factory-campus-checks.json',
        'options': {'lang': args.lang, 'renderDistance': '6', 'guiScale': '2'},
    }
    audit_root = (ROOT / '_audit/factory-campus-20261104').resolve()
    target = (audit_root / args.name).resolve()
    if not target.is_relative_to(audit_root) or target == audit_root:
        parser.error('Run directory must stay inside the factory campus audit root')
    receipt = prepare(args, target)
    print(json.dumps({'stage': 'prepared', 'target': str(target)}), flush=True)
    if args.prepare_only:
        return 0
    exit_code = run(args, target, receipt)
    atlas_validation = validate_atlas_receipts(target, require_ui=not args.world_only)
    teleporter_validation = validate_teleporter_receipt(target, require_world=not args.ui_only)
    apply_atlas_validation(target, atlas_validation, teleporter_validation)
    if not atlas_validation['ok']:
        print(json.dumps({'stage': 'atlas-validation', **atlas_validation}, ensure_ascii=False), flush=True)
    if not teleporter_validation['ok']:
        print(json.dumps({'stage': 'central-teleporter-validation', **teleporter_validation}, ensure_ascii=False), flush=True)
    if not atlas_validation['ok'] or not teleporter_validation['ok']:
        return 1
    return exit_code


if __name__ == '__main__':
    raise SystemExit(main())
