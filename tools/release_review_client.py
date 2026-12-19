"""One isolated Forge client: stellar/Omega, NBT replacement, mirror permissions and JEI/book."""
import argparse
import json
from pathlib import Path
import shutil

from frame_pacing_client import prepare, run
from memory_client import DEFAULT_JAVA, ROOT


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--name', default='run532-final')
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
        'class': 'ReleaseReviewChecks',
        'classes': ['ReleaseReviewChecks', 'StellarOmegaChecks', 'StellarIvGuiChecks',
                    'ClaimReplacementChecks', 'AssemblyMirrorPermissionChecks', 'PreviewJeiAudit'],
        'helper': 'release-review-audit.jar', 'property': '-Dgtl.enhancedcore.releaseReview=true',
        'marker': 'release-review.marker', 'output': 'release-review.json',
        'jvm_args': ['-Dgtl.enhancedcore.memoryAuditProductionTicks=true'],
        'options': {'lang': 'zh_cn', 'renderDistance': '2', 'simulationDistance': '5'},
    }
    root = (ROOT / '_audit/release-review-20261117').resolve()
    target = (root / args.name).resolve()
    if target.parent != root:
        parser.error('Run must stay directly inside the isolated release-review audit root')
    receipt = prepare(args, target)
    allowlist = target / 'config/GTL-Enhancedcore/galaxy_connections.txt'
    text = allowlist.read_text(encoding='utf-8')
    required = ['gtceu:field_extruder_factory', 'gtceu:mage_assembler',
                'gtl_enhancedcore:basic_ore_processing_plant',
                'gtl_enhancedcore:hyperstructural_chemical_distorter']
    missing = [item for item in required if item not in {line.strip() for line in text.splitlines()}]
    if missing:
        allowlist.write_text(text.rstrip() + '\n' + '\n'.join(missing) + '\n', encoding='utf-8')
    print(json.dumps({'stage': 'prepared', 'target': str(target)}), flush=True)
    if args.prepare_only:
        return 0
    code = run(args, target, receipt)
    output = ROOT / '_work/release-review-20261117' / args.name
    output.mkdir(parents=True, exist_ok=True)
    for name in ('release-review.json', 'run.json'):
        if (target / name).exists():
            shutil.copy2(target / name, output / name)
    return code


if __name__ == '__main__':
    raise SystemExit(main())
