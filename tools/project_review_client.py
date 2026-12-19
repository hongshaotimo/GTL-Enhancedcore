"""One fresh Forge world for the concrete project review fixes, without player saves."""
import argparse
import json
from pathlib import Path
import shutil

from frame_pacing_client import prepare, run
from memory_client import DEFAULT_JAVA, ROOT


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--name', default='run533')
    parser.add_argument('--source', type=Path, default=Path('C:/Minecraft/.minecraft/versions/GregTech Leisure-Enhanced'))
    parser.add_argument('--core', type=Path, required=True)
    parser.add_argument('--helper', type=Path, required=True)
    parser.add_argument('--java', type=Path, default=DEFAULT_JAVA)
    parser.add_argument('--timeout', type=int, default=1200)
    parser.add_argument('--fusion-only', action='store_true')
    args = parser.parse_args()
    args.probe = None
    args.structure_inventory = False
    args.audit_profile = {
        'class': 'ProjectReviewChecks',
        'classes': ['ProjectReviewChecks', 'CopyKeysClientChecks', 'ClaimReplacementChecks',
                    'MachinePacketPermissionChecks', 'IvTimeAccelerationChecks', 'FusionDisplayChecks',
                    'StellarIvGuiChecks', 'PreviewJeiAudit'],
        'helper': 'project-review-audit.jar', 'property': '-Dgtl.enhancedcore.projectReview=true',
        'marker': 'project-review.marker', 'output': 'project-review.json',
        'jvm_args': ['-Dgtl.enhancedcore.memoryAuditProductionTicks=true'],
        'options': {'lang': 'zh_cn', 'renderDistance': '2', 'simulationDistance': '5'},
    }
    if args.fusion_only:
        args.audit_profile['jvm_args'].append('-Dgtl.enhancedcore.projectReviewFusionOnly=true')
    root = (ROOT / '_audit/project-review-20261117').resolve()
    target = (root / args.name).resolve()
    if target.parent != root:
        parser.error('Run must stay directly inside the project review directory')
    receipt = prepare(args, target)
    print(json.dumps({'stage': 'prepared', 'target': str(target)}), flush=True)
    code = run(args, target, receipt)
    output = ROOT / '_work/project-review-20261117' / args.name
    output.mkdir(parents=True, exist_ok=True)
    for name in ('project-review.json', 'run.json', 'fusion-one-parallel.png'):
        if (target / name).exists():
            shutil.copy2(target / name, output / name)
    return code


if __name__ == '__main__':
    raise SystemExit(main())
