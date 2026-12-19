"""Real Forge idle recipe call-site checks at an isolated title screen; no saves opened."""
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
    parser.add_argument('--timeout', type=int, default=480)
    parser.add_argument('--prepare-only', action='store_true')
    args = parser.parse_args()
    args.probe = None
    args.structure_inventory = False
    args.audit_profile = {
        'class': 'IdleRecipeSearchChecks',
        'classes': ['IdleRecipeSearchChecks', 'StellarIvGuiChecks'],
        'helper': 'idle-recipe-audit.jar',
        'property': '-Dgtl.enhancedcore.idleRecipeAudit=true',
        'marker': 'idle-recipe.marker',
        'output': 'idle-recipe-checks.json',
        # The shared hidden-window environment agent pauses recipe ticks by default.
        # This audit must execute the production bytecode and every merged tick hook.
        'jvm_args': ['-Dgtl.enhancedcore.memoryAuditProductionTicks=true'],
    }
    audit_root = (ROOT / '_audit/idle-recipe-20261107').resolve()
    target = (audit_root / args.name).resolve()
    if not target.is_relative_to(audit_root) or target == audit_root:
        parser.error('Run directory must stay inside the idle recipe audit root')
    receipt = prepare(args, target)
    print(json.dumps({'stage': 'prepared', 'target': str(target)}), flush=True)
    return 0 if args.prepare_only else run(args, target, receipt)


if __name__ == '__main__':
    raise SystemExit(main())
