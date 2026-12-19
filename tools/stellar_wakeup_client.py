"""Check stellar handoff or related recipe admission in one hidden Forge client; no player world."""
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
    parser.add_argument('--timeout', type=int, default=420)
    parser.add_argument('--prepare-only', action='store_true')
    parser.add_argument('--controlled-recovery', action='store_true', help='Model an old cancelled subscription on the real antientropy native trait')
    parser.add_argument('--recipe-review', action='store_true', help='Check wakeup, pattern selector payment, input probability and work ownership together')
    args = parser.parse_args()
    args.probe = None
    args.structure_inventory = False
    args.audit_profile = {'class': 'StellarWakeupChecks', 'classes': ['StellarWakeupChecks', 'StellarIvGuiChecks',
                          'StellarSelectorChecks', 'StellarInputRollChecks', 'StellarOwnershipChecks',
                          'StellarChanceAdmissionChecks'],
                          'helper': 'stellar-wakeup-audit.jar', 'property': '-Dgtl.stellarWakeup.audit=true',
                          'marker': 'stellar-wakeup.marker', 'output': 'stellar-wakeup.json',
                          'jvm_args': ['-Dgtl.enhancedcore.memoryAuditProductionTicks=true'],
                          'options': {'lang': 'zh_cn'}}
    if args.controlled_recovery:
        args.audit_profile['jvm_args'].append('-Dgtl.stellarWakeup.controlledRecovery=true')
    if args.recipe_review:
        args.audit_profile['jvm_args'].append('-Dgtl.stellarWakeup.recipeReview=true')
    root = (ROOT / '_audit/stellar-wakeup-20261117').resolve()
    target = (root / args.name).resolve()
    if target.parent != root:
        parser.error('Run must stay inside the task fixture directory')
    receipt = prepare(args, target)
    allowlist = target / 'config/GTL-Enhancedcore/galaxy_connections.txt'
    text = allowlist.read_text(encoding='utf-8') if allowlist.exists() else ''
    samples = ['gtladditions:lucid_etchdreamer']
    if args.controlled_recovery or args.recipe_review:
        samples.append('gtladditions:antientropy_condensation_center')
    missing = [sample for sample in samples if sample not in {line.strip() for line in text.splitlines()}]
    if missing:
        allowlist.parent.mkdir(parents=True, exist_ok=True)
        allowlist.write_text(text.rstrip() + '\n' + '\n'.join(missing) + '\n', encoding='utf-8')
    return 0 if args.prepare_only else run(args, target, receipt)


if __name__ == '__main__':
    raise SystemExit(main())
