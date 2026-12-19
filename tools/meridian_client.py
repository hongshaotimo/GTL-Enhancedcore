"""Run Meridian-2 against a fresh, muted copy of the installed Forge instance."""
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
    parser.add_argument('--real', action='store_true', help='Run a native recipe via actual hatches')
    parser.add_argument('--rotate', action='store_true', help='Rebuild every orientation in an isolated world')
    parser.add_argument('--tuned', action='store_true', help='Set installed ADD spectral hatch to its exact RGB')
    parser.add_argument('--original', action='store_true', help='Verify native ADD fallback without replacement')
    args = parser.parse_args()
    if args.rotate and args.real or args.original and (args.real or args.rotate):
        parser.error('Use --rotate, --real or --original separately')
    if args.tuned and not args.real:
        parser.error('--tuned requires --real')
    if not re.fullmatch(r'[a-zA-Z0-9_-]+', args.name):
        parser.error('Use a fresh simple name')
    args.java, args.probe, args.structure_inventory = DEFAULT_JAVA, None, False
    args.audit_profile = {
        'class': 'MeridianClientChecks', 'classes': ['MeridianClientChecks', 'PreviewJeiAudit', 'ModelReadiness'], 'helper': 'meridian-audit.jar', 'marker': 'meridian.marker',
        'property': '-Dgtl.meridian.audit=true', 'output': 'meridian.json', 'heap': '10G',
        'jvm_args': ['-Dgtl.enhancedcore.memoryAuditProductionTicks=true'],
        'options': {'soundCategory_master': '0.0', 'renderDistance': '32', 'simulationDistance': '9',
                    'graphicsMode': '1', 'renderClouds': 'false', 'lang': 'zh_cn', 'guiScale': '2'},
    }
    if args.real:
        args.audit_profile['jvm_args'].append('-Dgtl.meridian.real=true')
    for flag in ('rotate', 'tuned', 'original'):
        if getattr(args, flag):
            args.audit_profile['jvm_args'].append(f'-Dgtl.meridian.{flag}=true')
    args.timeout = args.timeout if args.timeout is not None else 900
    target = ROOT / '_work/meridian-20261215' / args.name
    receipt = prepare(args, target)
    if args.original:
        config = target / 'config/GTL-Enhancedcore/startup.properties'
        config.write_text(config.read_text().replace('replaceOriginalStructures=true', 'replaceOriginalStructures=false'))
    (target / 'config/oculus.properties').write_text('enableShaders=false\n', encoding='ascii')
    options = (target / 'options.txt').read_text(encoding='utf-8').splitlines()
    if [line for line in options if line.startswith('soundCategory_master:')] != ['soundCategory_master:0.0']:
        raise RuntimeError('Refusing to start an unmuted Minecraft client')
    return run(args, target, receipt)


if __name__ == '__main__':
    raise SystemExit(main())
