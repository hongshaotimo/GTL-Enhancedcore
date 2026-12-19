"""Render planned campus screens and sample real chunks in a fresh isolated Forge world."""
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
    parser.add_argument('--lang', choices=('en_us', 'zh_cn'), default='zh_cn')
    parser.add_argument('--prepare-only', action='store_true')
    parser.add_argument('--ui-only', action='store_true', help='Render all three screen sizes without creating a world')
    parser.add_argument('--inventory-only', action='store_true', help='Export live registered multiblock patterns at the title screen')
    parser.add_argument('--world-only', action='store_true', help='Create a fresh world without repeating editor screenshots')
    parser.add_argument('--machine-frames', action='store_true', help='Enable optional tall machine helper frames in this fresh world')
    args = parser.parse_args()
    if sum((args.ui_only, args.world_only, args.inventory_only)) > 1:
        parser.error('--ui-only, --world-only and --inventory-only are mutually exclusive')
    args.probe = None
    args.structure_inventory = False
    args.audit_profile = {
        'class': 'PlannedCampusClientChecks', 'classes': ['PlannedCampusClientChecks'],
        'helper': 'planned-campus-audit.jar',
        'property': '-Dgtl.enhancedcore.plannedCampusAudit=true',
        'jvm_args': ['-Dgtl.enhancedcore.memoryAuditProductionTicks=true',
                     '-Dgtl.enhancedcore.plannedCampusUiOnly=' + str(args.ui_only).lower(),
                     '-Dgtl.enhancedcore.plannedCampusWorldOnly=' + str(args.world_only).lower(),
                     '-Dgtl.enhancedcore.plannedCampusFrames=' + str(args.machine_frames).lower()],
        'marker': 'planned-campus.marker', 'output': 'planned-campus-checks.json',
        'options': {'lang': args.lang, 'renderDistance': '8', 'guiScale': '2'},
    }
    args.audit_profile['jvm_args'].append('-Dgtl.enhancedcore.plannedCampusInventoryOnly=' + str(args.inventory_only).lower())
    audit_root = (ROOT / '_audit/planned-campus-20261103').resolve()
    target = (audit_root / args.name).resolve()
    if not target.is_relative_to(audit_root) or target == audit_root:
        parser.error('Run directory must stay in the planned campus audit root')
    receipt = prepare(args, target)
    print(json.dumps({'stage': 'prepared', 'target': str(target)}), flush=True)
    return 0 if args.prepare_only else run(args, target, receipt)


if __name__ == '__main__':
    raise SystemExit(main())
