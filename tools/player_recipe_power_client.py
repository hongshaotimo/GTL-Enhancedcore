"""One actual Forge title-screen recipe/isolated-power reproduction; no world or screenshots."""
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
    args = parser.parse_args()
    args.probe = None
    args.structure_inventory = False
    args.audit_profile = {'class': 'PlayerRecipePowerChecks', 'classes': ['PlayerRecipePowerChecks', 'StellarIvGuiChecks'],
                          'helper': 'player-recipe-power-audit.jar', 'property': '-Dgtl.playerRecipePower.audit=true',
                          'marker': 'player-recipe-power.marker', 'output': 'player-recipe-power.json',
                          'options': {'lang': 'zh_cn'}}
    root = (ROOT / '_audit/player-recipe-power-20261117').resolve()
    target = (root / args.name).resolve()
    if target.parent != root:
        parser.error('Run must stay inside the task fixture directory')
    receipt = prepare(args, target)
    allowlist = target / 'config/GTL-Enhancedcore/galaxy_connections.txt'
    text = allowlist.read_text(encoding='utf-8') if allowlist.exists() else ''
    existing = {line.strip() for line in text.splitlines()}
    samples = ['gtceu:mage_assembler', 'gtceu:dimensionally_transcendent_mixer',
               'gtl_enhancedcore:platinum_refining_matrix']
    missing = [sample for sample in samples if sample not in existing]
    if missing:
        allowlist.parent.mkdir(parents=True, exist_ok=True)
        allowlist.write_text(text.rstrip() + '\n' + '\n'.join(missing) + '\n', encoding='utf-8')
    return 0 if args.prepare_only else run(args, target, receipt)


if __name__ == '__main__':
    raise SystemExit(main())
