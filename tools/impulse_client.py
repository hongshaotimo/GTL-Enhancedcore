"""Run Impulse-2 against a fresh, muted copy of the installed Forge instance."""
import argparse
import re
from pathlib import Path

from frame_pacing_client import prepare, run
from memory_client import DEFAULT_JAVA, ROOT


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--name', required=True)
    parser.add_argument('--source', type=Path, default=Path('C:/Minecraft/.minecraft/versions/GregTech Leisure-Enhanced'))
    parser.add_argument('--core', type=Path, required=True)
    parser.add_argument('--helper', type=Path, required=True)
    parser.add_argument('--timeout', type=int)
    parser.add_argument('--runtime', action='store_true', help='Run full real item and fluid recipes')
    args = parser.parse_args()
    if not re.fullmatch(r'[a-zA-Z0-9_-]+', args.name):
        parser.error('Use a fresh simple name')
    args.java, args.probe, args.structure_inventory = DEFAULT_JAVA, None, False
    args.audit_profile = {
        'class': 'ImpulseClientChecks', 'classes': ['ImpulseClientChecks', 'PreviewJeiAudit', 'ModelReadiness'], 'helper': 'impulse-audit.jar', 'marker': 'impulse.marker',
        'property': '-Dgtl.impulse.audit=true', 'output': 'impulse.json', 'heap': '10G',
        'jvm_args': ['-Dgtl.enhancedcore.memoryAuditProductionTicks=true'],
        'options': {'soundCategory_master': '0.0', 'renderDistance': '32', 'simulationDistance': '9',
                    'graphicsMode': '1', 'renderClouds': 'false', 'lang': 'zh_cn', 'guiScale': '2'},
    }
    if args.runtime:
        args.audit_profile.update({'class': 'ImpulseRuntimeChecks', 'classes': ['ImpulseRuntimeChecks', 'ModelReadiness'],
                                   'property': '-Dgtl.impulse.runtime=true'})
    args.timeout = args.timeout if args.timeout is not None else (2400 if args.runtime else 720)
    target = ROOT / '_work/impulse2-20261213' / args.name
    receipt = prepare(args, target)
    (target / 'config/oculus.properties').write_text('enableShaders=false\n', encoding='ascii')
    options = (target / 'options.txt').read_text(encoding='utf-8').splitlines()
    if [line for line in options if line.startswith('soundCategory_master:')] != ['soundCategory_master:0.0']:
        raise RuntimeError('Refusing to start an unmuted Minecraft client')
    return run(args, target, receipt)


if __name__ == '__main__':
    raise SystemExit(main())
