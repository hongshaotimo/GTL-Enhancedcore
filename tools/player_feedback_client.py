"""One isolated portable-campus-teleporter interaction and three rendered screenshots."""
import argparse
import json
from pathlib import Path
from frame_pacing_client import prepare, run
from memory_client import ROOT, DEFAULT_JAVA, sha256


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--name', required=True)
    parser.add_argument('--source', type=Path, default=Path('C:/Minecraft/.minecraft/versions/GregTech Leisure-Enhanced'))
    parser.add_argument('--core', type=Path, required=True)
    parser.add_argument('--helper', type=Path, required=True)
    parser.add_argument('--java', type=Path, default=DEFAULT_JAVA)
    parser.add_argument('--timeout', type=int, default=900)
    parser.add_argument('--prepare-only', action='store_true')
    parser.add_argument('--run-prepared', action='store_true')
    args = parser.parse_args()
    args.probe = None
    args.structure_inventory = False
    args.audit_profile = {
        'class': 'PlayerFeedbackClientChecks', 'helper': 'player-feedback-audit.jar',
        'property': '-Dgtl.enhancedcore.playerFeedbackAudit=true',
        'jvm_args': ['-Dgtl.enhancedcore.memoryAuditProductionTicks=true'],
        'marker': 'player-feedback.marker', 'output': 'player-feedback-checks.json',
        'options': {'lang': 'zh_cn', 'renderDistance': '2', 'simulationDistance': '5', 'guiScale': '2'},
    }
    root = (ROOT / '_audit/player-feedback-20261116').resolve()
    target = (root / args.name).resolve()
    if not target.is_relative_to(root) or target == root:
        parser.error('Run name must stay in the isolated player-feedback directory')
    if args.run_prepared:
        receipt = json.loads((target / 'inputs.json').read_text(encoding='utf-8'))
        if (sha256(target / 'mods' / args.core.name) != receipt['coreSha256']
                or sha256(target / 'mods/player-feedback-audit.jar') != receipt['helperSha256']
                or sha256(target / 'launch.args') != receipt['launchArgsSha256']):
            parser.error('Prepared inputs changed; use a fresh run name')
    else:
        receipt = prepare(args, target)
    print(json.dumps({'stage': 'prepared', 'target': str(target)}), flush=True)
    return 0 if args.prepare_only else run(args, target, receipt)


if __name__ == '__main__':
    raise SystemExit(main())
