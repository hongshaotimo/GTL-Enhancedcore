"""Generate the populated woodland save in an isolated, muted Forge client."""
import argparse
from pathlib import Path
import shutil

from frame_pacing_client import DEFAULT_JAVA, ROOT, prepare, run


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('name')
    parser.add_argument('--source', type=Path, default=Path('C:/Minecraft/.minecraft/versions/GregTech Leisure-Enhanced'))
    parser.add_argument('--core', type=Path, required=True)
    parser.add_argument('--helper', type=Path, required=True)
    parser.add_argument('--java', type=Path, default=DEFAULT_JAVA)
    parser.add_argument('--timeout', type=int, default=7200)
    parser.add_argument('--reopen-from', type=Path, help='Reopen a copy of an already generated save')
    parser.add_argument('--repair', action='store_true', help='Correct missing fluid outputs in installed towers')
    parser.add_argument('--prioritize-hosts', action='store_true', help='Restore fixed-site host shells and build the vertical Taixu controller')
    parser.add_argument('--preset', choices=['natural_woodland_v11'], default='natural_woodland_v11')
    parser.add_argument('--views', type=Path, help='JSON array of camera views in absolute coordinates')
    parser.add_argument('--groundcover', type=Path, help='Low meadow plants below suspended machines in the copied world')
    parser.add_argument('--inspect', action='store_true', help='Photograph a copied save without building or reforming machines')
    args = parser.parse_args()
    if args.inspect and not (args.reopen_from and args.views):
        parser.error('--inspect requires --reopen-from and --views')
    sandbox = (ROOT / '_work/natural-woodland').resolve()
    target = (sandbox / args.name).resolve()
    if target.parent != sandbox or target.exists():
        parser.error('Use a new instance name directly within the woodland work directory')
    args.probe = None
    args.audit_profile = {
        'copy_mods': True,
        'class': 'WoodlandSaveBuilder', 'helper': 'woodland-save-helper.jar', 'marker': 'woodland-save.marker',
        'output': 'woodland-save.json', 'property': '-Dgtl.enhancedcore.woodlandSave=true',
        'jvm_args': ['-Dgtl.enhancedcore.memoryAuditProductionTicks=true', f'-Dgtl.enhancedcore.woodlandPreset={args.preset}'],
        'options': {'soundCategory_master': '0.0', 'lang': 'zh_cn', 'renderDistance': '3', 'simulationDistance': '5'},
    }
    if args.views:
        args.audit_profile['heap'] = '10G'
        args.audit_profile['options'].update(guiScale='2', renderClouds='"false"')
        args.audit_profile['jvm_args'].append('-Dgtl.enhancedcore.woodlandViewDistance=22')
        if args.inspect or args.reopen_from:
            args.audit_profile['options']['renderDistance'] = '22'
    if args.inspect:
        args.audit_profile['jvm_args'].append('-Dgtl.enhancedcore.woodlandInspect=true')
    if args.reopen_from:
        # A photographed full-park world holds far more native structure/chunk data than a fresh build.
        args.audit_profile['heap'] = '10G'
        args.audit_profile['jvm_args'].append('-Dgtl.enhancedcore.woodlandReopen=true')
    if args.repair:
        args.audit_profile['jvm_args'].append('-Dgtl.enhancedcore.woodlandRepair=true')
    if args.prioritize_hosts:
        args.audit_profile['jvm_args'].append('-Dgtl.enhancedcore.woodlandPrioritizeHosts=true')
    receipt = prepare(args, target)
    if args.reopen_from:
        import nbtlib
        world = target / 'saves/Natural-Woodland-Machines'
        shutil.copytree(args.reopen_from, world, ignore=shutil.ignore_patterns('session.lock'))
        level = nbtlib.load(world / 'level.dat')
        level['Data']['confirmedExperimentalSettings'] = nbtlib.Byte(1)
        level.save()
    if args.views:
        shutil.copy2(args.views, target / 'views.json')
    if args.groundcover:
        shutil.copy2(args.groundcover, target / 'groundcover.json')
    if not args.inspect:
        shutil.copy2(ROOT / f'src/main/resources/data/gtl_enhancedcore/worldgen/{args.preset}_machines.json', target / 'campus-machines.json')
    options = (target / 'options.txt').read_text(encoding='utf-8').splitlines()
    if [line for line in options if line.startswith('soundCategory_master:')] != ['soundCategory_master:0.0']:
        raise SystemExit('Isolated client not muted; not launching')
    return run(args, target, receipt)


if __name__ == '__main__':
    raise SystemExit(main())
