"""Isolated Forge validation for performance changes, without opening a player world."""
import argparse
import json
from pathlib import Path
from frame_pacing_client import prepare, run
from memory_client import DEFAULT_JAVA, ROOT


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--name', required=True)
    parser.add_argument('--source', type=Path, default=Path('C:/Minecraft/.minecraft/versions/GregTech Leisure-Enhanced'))
    parser.add_argument('--core', type=Path, required=True)
    parser.add_argument('--helper', type=Path, required=True)
    parser.add_argument('--java', type=Path, default=DEFAULT_JAVA)
    parser.add_argument('--timeout', type=int, default=540)
    parser.add_argument('--lang', choices=('en_us', 'zh_cn'), default='en_us')
    parser.add_argument('--prepare-only', action='store_true')
    args = parser.parse_args()
    args.probe = None
    args.structure_inventory = False
    args.audit_profile = {'class': 'PerformanceClientChecks', 'helper': 'performance-audit.jar',
                          'classes': ['PerformanceClientChecks', 'BloomPerformanceChecks', 'BloomWorldChecks', 'EmptyRecipePerformanceChecks',
                                      'AePerformanceChecks', 'PreviewPerformanceChecks', 'StructurePerformanceChecks',
                                      'StructurePerformanceWorldChecks', 'StellarIvGuiChecks', 'ChamberPreviewUiChecks'],
                          'property': '-Dgtl.enhancedcore.performanceAudit=true',
                          'marker': 'performance.marker', 'output': 'performance-checks.json',
                          'options': {'lang': args.lang}}
    audit_root = (ROOT / '_audit/performance-20261102').resolve()
    target = (audit_root / args.name).resolve()
    if not target.is_relative_to(audit_root) or target == audit_root:
        parser.error('Run directory must stay in the task audit root')
    receipt = prepare(args, target)
    print(json.dumps({'stage': 'prepared', 'target': str(target)}), flush=True)
    return 0 if args.prepare_only else run(args, target, receipt)


if __name__ == '__main__':
    raise SystemExit(main())
