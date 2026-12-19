"""Render the refined V2 in a fresh client instance without touching any player world."""
import argparse
from pathlib import Path

from frame_pacing_client import DEFAULT_JAVA, ROOT, prepare, run


def main():
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('name')
    parser.add_argument('--source', type=Path, default=Path('C:/Minecraft/.minecraft/versions/GregTech Leisure-Enhanced'))
    parser.add_argument('--core', type=Path, required=True)
    parser.add_argument('--helper', type=Path, required=True)
    parser.add_argument('--java', type=Path, default=DEFAULT_JAVA)
    parser.add_argument('--timeout', type=int, default=660)
    args=parser.parse_args()
    args.probe=None
    args.audit_profile={
        'class':'WoodlandCampusClientChecks', 'helper':'woodland-campus-audit.jar',
        'property':'-Dgtl.enhancedcore.woodlandCampusAudit=true',
        'jvm_args':['-Dgtl.enhancedcore.memoryAuditProductionTicks=true'],
        'marker':'woodland-campus.marker', 'output':'woodland-campus-checks.json',
        'options':{'lang':'zh_cn','renderDistance':'10','renderClouds':'"false"','guiScale':'2'},
    }
    sandbox=(ROOT/'_audit/woodland-v2-20261129').resolve()
    target=(sandbox/args.name).resolve()
    if not target.is_relative_to(sandbox) or target==sandbox:
        parser.error('The instance must stay inside the woodland inspection directory')
    return run(args,target,prepare(args,target))


if __name__=='__main__':
    raise SystemExit(main())
