"""Run CT-1 in a new muted Forge instance, using the production JAR."""
import argparse
import re
import shutil
from pathlib import Path

from frame_pacing_client import prepare, run
from memory_client import DEFAULT_JAVA, ROOT


def main():
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument('--name', required=True)
    p.add_argument('--source', type=Path, default=Path('C:/Minecraft/.minecraft/versions/GregTech Leisure-Enhanced'))
    p.add_argument('--core', type=Path, required=True)
    p.add_argument('--helper', type=Path, required=True)
    p.add_argument('--shader-pack')
    p.add_argument('--quick', action='store_true', help='Skip the real 2000-tick wait, not the other checks')
    p.add_argument('--timeout', type=int, default=900)
    args = p.parse_args()
    if not re.fullmatch(r'[a-zA-Z0-9_-]+', args.name):
        p.error('Use a fresh simple name')
    args.java, args.probe = DEFAULT_JAVA, None
    args.structure_inventory = False
    args.audit_profile = {'class': 'CausalityClientChecks', 'helper': 'causality-audit.jar',
                          'property': '-Dgtl.causality.audit=true', 'marker': 'causality.marker',
                          'jvm_args': ['-Dgtl.enhancedcore.memoryAuditProductionTicks=true'],
                          'output': 'causality.json', 'heap': '10G',
                          'options': {'soundCategory_master': '0.0', 'renderDistance': '32', 'simulationDistance': '9',
                                      'graphicsMode': '1', 'renderClouds': 'false', 'lang': 'zh_cn', 'guiScale': '2'}}
    target = ROOT / '_work/causality-ct1' / args.name
    receipt = prepare(args, target)
    if args.quick:
        (target / 'quick.marker').touch()
    shaders = 'enableShaders=false\n'
    if args.shader_pack:
        if Path(args.shader_pack).name != args.shader_pack:
            p.error('Use the name of an installed shader zip')
        (target / 'shaderpacks').mkdir()
        shutil.copy2(args.source / 'shaderpacks' / args.shader_pack, target / 'shaderpacks' / args.shader_pack)
        pack = ''.join(c if ord(c) < 128 else f'\\u{ord(c):04x}' for c in args.shader_pack)
        shaders += f'shaderPack={pack}\n'
        (target / 'shader.marker').touch()
    (target / 'config/oculus.properties').write_text(shaders, encoding='ascii')
    settings = (target / 'options.txt').read_text(encoding='utf-8').splitlines()
    if [s for s in settings if s.startswith('soundCategory_master:')] != ['soundCategory_master:0.0']:
        raise RuntimeError('Refusing to start an unmuted client')
    return run(args, target, receipt)


if __name__ == '__main__':
    raise SystemExit(main())
