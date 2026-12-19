"""EH-2 integration: no real saves or live mod changes. Launch a new muted Forge fixture."""
import argparse
import re
from pathlib import Path
from frame_pacing_client import prepare, run
from memory_client import DEFAULT_JAVA, ROOT

def main():
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--name', required=True)
    parser.add_argument('--source', type=Path, default=Path('C:/Minecraft/.minecraft/versions/GregTech Leisure-Enhanced'))
    parser.add_argument('--core', type=Path, required=True)
    parser.add_argument('--helper', type=Path, required=True)
    parser.add_argument('--timeout', type=int, default=1100)
    parser.add_argument('--original', action='store_true', help='Check the native fallback at the title screen')
    parser.add_argument('--rotate', action='store_true', help='Also reconstruct four facings and mirror states')
    args=parser.parse_args()
    if not re.fullmatch('[a-zA-Z0-9_-]+',args.name):
        parser.error('Use a fresh simple name')
    args.java,args.probe,args.structure_inventory=DEFAULT_JAVA,None,False
    args.audit_profile={
        'class':'HarmonyEyeClientChecks','classes':['HarmonyEyeClientChecks','PreviewJeiAudit'],
        'helper':'eh2-audit.jar','marker':'eh2.marker','property':'-Dgtl.eh2.audit=true','output':'eh2.json','heap':'11G',
        'jvm_args':['-Dgtl.enhancedcore.memoryAuditProductionTicks=true'],
        'options':{'soundCategory_master':'0.0','renderDistance':'28','simulationDistance':'10',
                   'graphicsMode':'1','renderClouds':'false','lang':'zh_cn','guiScale':'2','maxFps':'125'}
    }
    for flag in ('rotate','original'):
        if getattr(args,flag):args.audit_profile['jvm_args'].append(f'-Dgtl.eh2.{flag}=true')
    target=ROOT/'_work/eh2-20261215'/args.name
    receipt=prepare(args,target)
    launch=target/'launch.args'
    lines=launch.read_text(encoding='utf8').splitlines()
    if lines[-4:]!=['"--width"','"960"','"--height"','"600"']: raise RuntimeError('Unexpected dimensions')
    lines[-3],lines[-1]='"1600"','"1000"'
    launch.write_text('\n'.join(lines),encoding='utf8')
    config=target/'config/GTL-Enhancedcore/startup.properties'
    if args.original:
        config.write_text(config.read_text().replace('replaceOriginalStructures=true','replaceOriginalStructures=false'))
    (target/'config/oculus.properties').write_text('enableShaders=false\n',encoding='ascii')
    (target/'config/GTL-Enhancedcore/galaxy_effects.properties').write_text('quality=3\n',encoding='ascii')
    if [line for line in (target/'options.txt').read_text(encoding='utf8').splitlines() if line.startswith('soundCategory_master:')]!=['soundCategory_master:0.0']:
        raise RuntimeError('Refusing to launch an unmuted client')
    if (target/'saves').exists():raise RuntimeError('Fresh instances only')
    return run(args,target,receipt)

if __name__=='__main__':
    raise SystemExit(main())
