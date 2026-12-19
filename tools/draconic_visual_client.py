"""Capture the draconic blueprint and effects in a fresh muted Forge world."""
import argparse
from pathlib import Path
import re
import shutil

from frame_pacing_client import prepare, run
from memory_client import DEFAULT_JAVA, ROOT


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--name', required=True)
    parser.add_argument('--source', type=Path, default=Path('C:/Minecraft/.minecraft/versions/GregTech Leisure-Enhanced'))
    parser.add_argument('--core', type=Path, required=True)
    parser.add_argument('--helper', type=Path, required=True)
    parser.add_argument('--java', type=Path, default=DEFAULT_JAVA)
    parser.add_argument('--shader-pack')
    parser.add_argument('--timeout', type=int, default=480)
    args = parser.parse_args()
    if not re.fullmatch(r'[A-Za-z0-9_-]+', args.name):
        parser.error('Use a simple fresh run name')
    args.probe = None
    args.structure_inventory = False
    args.audit_profile = {'class': 'DraconicVisualClientChecks', 'helper': 'draconic-visual-audit.jar',
                          'property': '-Dgtl.draconicVisual.audit=true', 'marker': 'draconic-visual.marker',
                          'jvm_args': ['-Dgtl.draconicVisual.requireShaderPack=true'] if args.shader_pack else [],
                          'output': 'draconic-visual.json', 'heap': '8G',
                          'options': {'soundCategory_master': '0.0', 'renderDistance': '12', 'graphicsMode': '1', 'simulationDistance': '10'}}
    target = ROOT / '_work/draconic-visual-20261211' / args.name
    receipt = prepare(args, target)
    (target / 'config/GTL-Enhancedcore/galaxy_effects.properties').write_text('quality=2\n', encoding='utf-8')
    shaders = 'enableShaders=false\n'
    if args.shader_pack:
        if Path(args.shader_pack).name != args.shader_pack:
            parser.error('Use the name of an installed shader zip')
        (target / 'shaderpacks').mkdir()
        shutil.copy2(args.source / 'shaderpacks' / args.shader_pack, target / 'shaderpacks' / args.shader_pack)
        pack = ''.join(c if ord(c) < 128 else f'\\u{ord(c):04x}' for c in args.shader_pack)
        shaders = f'enableShaders=true\nshaderPack={pack}\n'
    (target / 'config/oculus.properties').write_text(shaders, encoding='ascii')
    options = (target / 'options.txt').read_text(encoding='utf-8').splitlines()
    if [line for line in options if line.startswith('soundCategory_master:')] != ['soundCategory_master:0.0']:
        raise RuntimeError('Refusing to start an unmuted client')
    return run(args, target, receipt)


if __name__ == '__main__':
    raise SystemExit(main())
