"""Run shared stellar scheduling reproduction and production menu render."""
import argparse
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
    args = parser.parse_args()
    args.probe = None
    args.structure_inventory = False
    args.audit_profile = {'class': 'StellarIndependentChecks',
        'classes': ['StellarIndependentChecks', 'StellarIvGuiChecks', 'StellarCommonChecks'],
        'helper': 'stellar-independent-audit.jar', 'property': '-Dgtl.stellarIndependent.audit=true',
        'marker': 'stellar-independent.marker', 'output': 'stellar-independent.json',
        'jvm_args': ['-Dgtl.enhancedcore.memoryAuditProductionTicks=true'],
        'options': {'lang': 'zh_cn'}}
    root = (ROOT / '_audit/stellar-independent-20261112').resolve()
    target = (root / args.name).resolve()
    if target.parent != root:
        parser.error('Fixture name must stay inside the task directory')
    receipt = prepare(args, target)
    # The copied player list can predate this registered sample; extend only the isolated fixture.
    allowlist = target / 'config/GTL-Enhancedcore/galaxy_connections.txt'
    text = allowlist.read_text(encoding='utf-8') if allowlist.exists() else ''
    sample = 'gtl_enhancedcore:platinum_refining_matrix'
    if sample not in {line.strip() for line in text.splitlines()}:
        allowlist.parent.mkdir(parents=True, exist_ok=True)
        allowlist.write_text(text.rstrip() + '\n' + sample + '\n', encoding='utf-8')
    return run(args, target, receipt)


if __name__ == '__main__':
    raise SystemExit(main())
