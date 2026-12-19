"""Inspect every transformed multiblock for misplaced controller candidates; title screen only."""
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
    parser.add_argument('--timeout', type=int, default=420)
    parser.add_argument('--prepare-only', action='store_true')
    parser.add_argument('--visual', action='store_true', help='Open a new disposable world and capture the real Fuxi JEI preview')
    args = parser.parse_args()
    args.probe = None
    args.structure_inventory = False
    args.audit_profile = {'class': 'ControllerCandidateClientChecks', 'helper': 'controller-candidates-audit.jar',
                          'classes': ['ControllerCandidateClientChecks', 'FuxiControllerVisualChecks'],
                          'property': '-Dgtl.enhancedcore.controllerCandidateAudit=true',
                          'marker': 'controller-candidates.marker', 'output': 'controller-candidates.json'}
    if args.visual:
        args.audit_profile['jvm_args'] = ['-Dgtl.enhancedcore.fuxiControllerVisualAudit=true']
    audit_root = (ROOT / '_audit/controller-candidates-20261103').resolve()
    target = (audit_root / args.name).resolve()
    if not target.is_relative_to(audit_root) or target == audit_root:
        parser.error('Run directory must stay inside the controller census audit root')
    receipt = prepare(args, target)
    print(json.dumps({'stage': 'prepared', 'target': str(target)}), flush=True)
    return 0 if args.prepare_only else run(args, target, receipt)


if __name__ == '__main__':
    raise SystemExit(main())
