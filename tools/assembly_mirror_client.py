"""One isolated real-client session: AE network sources, item persistence and mirror management."""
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
    parser.add_argument('--timeout', type=int, default=1200)
    parser.add_argument('--prepare-only', action='store_true')
    args = parser.parse_args()
    args.probe = None
    args.structure_inventory = False
    args.audit_profile = {
        'class': 'AssemblyMirrorClientChecks', 'helper': 'assembly-mirror-audit.jar',
        'property': '-Dgtl.enhancedcore.assemblyMirrorAudit=true',
        'jvm_args': ['-Dgtl.enhancedcore.memoryAuditProductionTicks=true'],
        'marker': 'assembly-mirror.marker', 'output': 'assembly-mirror-checks.json',
        'options': {'lang': 'zh_cn', 'renderDistance': '2', 'simulationDistance': '5', 'guiScale': '2'},
    }
    root = (ROOT / '_audit/assembly-mirror-20261110').resolve()
    target = (root / args.name).resolve()
    if not target.is_relative_to(root) or target == root:
        parser.error('Run name must stay in the isolated assembly-mirror audit root')
    receipt = prepare(args, target)
    print(json.dumps({'stage': 'prepared', 'target': str(target)}), flush=True)
    return 0 if args.prepare_only else run(args, target, receipt)


if __name__ == '__main__':
    raise SystemExit(main())
