"""One isolated session: 77 named air buffers, three map sizes, search, cached HUD and Alt air travel."""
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
        'class': 'AssemblyManagerClientChecks', 'helper': 'assembly-manager-audit.jar',
        'property': '-Dgtl.enhancedcore.assemblyManagerAudit=true',
        'jvm_args': ['-Dgtl.enhancedcore.memoryAuditProductionTicks=true'],
        'marker': 'assembly-manager.marker', 'output': 'assembly-manager-checks.json',
        'options': {'lang': 'zh_cn', 'renderDistance': '2', 'simulationDistance': '5', 'guiScale': '2'},
    }
    root = (ROOT / '_audit/assembly-manager-20261109').resolve()
    target = (root / args.name).resolve()
    if not target.is_relative_to(root) or target == root:
        parser.error('Run name must stay in the isolated assembly-manager audit root')
    # prepare copies only runtime config/script inputs, hardlinks dependency JARs,
    # and shares immutable launcher libraries/assets. No saves, backups or caches.
    receipt = prepare(args, target)
    print(json.dumps({'stage': 'prepared', 'target': str(target)}), flush=True)
    return 0 if args.prepare_only else run(args, target, receipt)


if __name__ == '__main__':
    raise SystemExit(main())
