"""Render the actual primitive void ore tooltip in an isolated title-screen client."""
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
    args.audit_profile = {'class': 'PrimitiveVoidOreClientChecks', 'helper': 'primitive-void-client-audit.jar',
                          'property': '-Dgtl.primitiveVoidOre.clientAudit=true', 'marker': 'primitive-void-client.marker',
                          'output': 'primitive-void-client.json', 'options': {'lang': 'zh_cn'}}
    audit_root = (ROOT / '_audit/primitive-void-ore-20261107').resolve()
    target = (audit_root / args.name).resolve()
    if not target.is_relative_to(audit_root) or target == audit_root:
        parser.error('Fixture must stay inside the primitive ore audit directory')
    receipt = prepare(args, target)
    return run(args, target, receipt)


if __name__ == '__main__':
    raise SystemExit(main())
