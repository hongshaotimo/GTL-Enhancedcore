"""Launch WA-1 and assembled JEI previews in a fresh, muted Forge client."""
import argparse
import re
import shutil
from pathlib import Path
from frame_pacing_client import prepare, run
from memory_client import DEFAULT_JAVA, ROOT

p = argparse.ArgumentParser(description=__doc__)
p.add_argument('--name', required=True)
p.add_argument('--source', type=Path, default=Path('C:/Minecraft/.minecraft/versions/GregTech Leisure-Enhanced'))
p.add_argument('--core', type=Path, required=True)
p.add_argument('--helper', type=Path, required=True)
p.add_argument('--shader-pack', help='Installed shader ZIP to test through Oculus')
test = p.add_mutually_exclusive_group()
test.add_argument('--preview-only', action='store_true')
test.add_argument('--access-only', action='store_true')
test.add_argument('--campus-only', action='store_true')
p.add_argument('--timeout', type=int, default=650)
a = p.parse_args()
if not re.fullmatch('[A-Za-z0-9_-]+', a.name):
    p.error('Use a fresh simple name')
a.java, a.probe, a.structure_inventory = DEFAULT_JAVA, None, False
a.audit_profile = {
    'class': 'WeatherAnchorClientChecks', 'classes': ['WeatherAnchorClientChecks', 'PreviewJeiAudit'],
    'helper': 'wa1-audit.jar', 'marker': 'wa1.marker', 'property': '-Dgtl.wa1.audit=true', 'output': 'wa1.json',
    'heap': '10G', 'jvm_args': ['-Dgtl.enhancedcore.memoryAuditProductionTicks=true'],
    'options': {'soundCategory_master': '0.0', 'renderDistance': '18', 'simulationDistance': '8',
                'graphicsMode': '1', 'renderClouds': 'false', 'lang': 'zh_cn', 'guiScale': '2', 'maxFps': '120'},
}
if a.preview_only:
    a.audit_profile['jvm_args'].append('-Dgtl.wa1.previewOnly=true')
if a.access_only:
    a.audit_profile['jvm_args'].append('-Dgtl.wa1.accessOnly=true')
if a.campus_only:
    a.audit_profile['jvm_args'].append('-Dgtl.wa1.campusOnly=true')
target = ROOT / '_work/wa1-20261214' / a.name
receipt = prepare(a, target)
shaders = 'enableShaders=false\n'
if a.shader_pack:
    if Path(a.shader_pack).name != a.shader_pack or not (a.source / 'shaderpacks' / a.shader_pack).is_file():
        p.error('Use the name of an installed shader ZIP')
    (target / 'shaderpacks').mkdir(exist_ok=True)
    shutil.copy2(a.source / 'shaderpacks' / a.shader_pack, target / 'shaderpacks' / a.shader_pack)
    pack = ''.join(c if ord(c) < 128 else f'\\u{ord(c):04x}' for c in a.shader_pack)
    shaders = f'enableShaders=true\nshaderPack={pack}\n'
(target / 'config/oculus.properties').write_text(shaders, encoding='ascii')
options = (target / 'options.txt').read_text(encoding='utf-8').splitlines()
if [line for line in options if line.startswith('soundCategory_master:')] != ['soundCategory_master:0.0']:
    raise RuntimeError('Refusing to start an unmuted Minecraft client')
raise SystemExit(run(a, target, receipt))
