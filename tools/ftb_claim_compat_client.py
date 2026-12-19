"""Real FTB claim screen and server packet audit in a fresh isolated world."""
import argparse
from pathlib import Path
from frame_pacing_client import prepare, run
from memory_client import ROOT, DEFAULT_JAVA


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--name', required=True)
    parser.add_argument('--source', type=Path, default=Path('C:/Minecraft/.minecraft/versions/GregTech Leisure-Enhanced'))
    parser.add_argument('--core', type=Path, required=True)
    parser.add_argument('--helper', type=Path, required=True)
    parser.add_argument('--java', type=Path, default=DEFAULT_JAVA)
    parser.add_argument('--timeout', type=int, default=1500)
    parser.add_argument('--prepare-only', action='store_true')
    args = parser.parse_args()
    args.probe = None
    args.structure_inventory = False
    args.audit_profile = {
        'class': 'FtbClaimCompatibilityChecks',
        'classes': ['FtbClaimCompatibilityChecks', 'DataItemBehaviorCompatibilityChecks'],
        'helper': 'ftb-claim-compat-audit.jar',
        'property': '-Dgtl.enhancedcore.ftbClaimAudit=true',
        'jvm_args': ['-Dgtl.enhancedcore.memoryAuditProductionTicks=true', '-Dmixin.debug.export=true'],
        'marker': 'ftb-claim.marker', 'output': 'ftb-claim-checks.json',
        'options': {'lang': 'zh_cn', 'guiScale': '2', 'maxFps': '60'},
    }
    root = (ROOT / '_audit/gtlcore-compat-20261107').resolve()
    target = (root / args.name).resolve()
    if not target.is_relative_to(root) or target == root:
        parser.error('Run directory must remain inside task audit root')
    receipt = prepare(args, target)
    receipt['worldOpened'] = 'fresh isolated ftb-claim-audit only'
    return 0 if args.prepare_only else run(args, target, receipt)


if __name__ == '__main__':
    raise SystemExit(main())
