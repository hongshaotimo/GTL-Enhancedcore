"""Read current structure envelopes or visit the new park in a fresh muted Forge client."""
import argparse
import json
from pathlib import Path

from frame_pacing_client import DEFAULT_JAVA, ROOT, prepare, run


def campus_views(shore_only):
    # Use the offline camera definitions. The client teleports the spectator's feet,
    # and waits until the target chunk is loaded, even for high aerial views.
    from woodland.v11.preview.views import PRESET, VIEWS, WORLDGEN

    presets = json.loads((WORLDGEN / 'campus_presets.json').read_bytes())['presets']
    preset = next(p for p in presets if p['id'] == PRESET)
    floor = preset['terrain']['dimensions']['defaultSurfaceY'] + 1
    views = []
    for name in (['lake'] if shore_only else VIEWS):
        (x, h, z), (tx, th, tz), _, night, _ = VIEWS[name]
        scale = 144 / max(144, abs(tx - x), abs(tz - z))
        y = floor + h - 1.62
        views.append(dict(name=name, x=x + .5, y=y, z=z + .5, targetX=x + .5 + (tx - x) * scale,
                          targetY=y + (th - h) * scale, targetZ=z + .5 + (tz - z) * scale,
                          time=16000 if night else 3400))
    if not shore_only:
        views.append(dict(name='atlas', x=.5, y=floor + 8, z=24.5, targetX=.5, targetY=floor,
                          targetZ=100.5, atlas='taixu_turbid_array'))
    return views


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('name')
    parser.add_argument('--core', type=Path, required=True)
    parser.add_argument('--helper', type=Path, required=True)
    parser.add_argument('--source', type=Path, default=Path('C:/Minecraft/.minecraft/versions/GregTech Leisure-Enhanced'))
    parser.add_argument('--java', type=Path, default=DEFAULT_JAVA)
    parser.add_argument('--timeout', type=int, default=1200)
    parser.add_argument('--survey', action='store_true', help='Export current structure envelopes without opening a world')
    parser.add_argument('--shore-only', action='store_true', help='Capture only the lake terrace close-up')
    parser.add_argument('--sample', action='append', help='Build and verify ID#ordinal or ID#ordinal/slot-N in a fresh world (1-based)')
    args = parser.parse_args()
    if args.survey and (args.shore_only or args.sample):
        parser.error('Survey does not enter a world')
    sandbox = (ROOT / '_work/natural-woodland').resolve()
    target = (sandbox / args.name).resolve()
    if target == sandbox or not target.is_relative_to(sandbox):
        parser.error('The instance must stay inside the natural woodland inspection directory')
    args.probe = None
    args.audit_profile = {
        'copy_mods': True,
        'class': 'NaturalWoodlandSurvey' if args.survey else 'WoodlandSaveBuilder',
        'helper': 'natural-woodland-audit.jar', 'heap': '8G',
        'marker': 'natural-woodland.marker' if args.survey else 'woodland-save.marker',
        'output': 'survey-checks.json' if args.survey else 'woodland-save.json',
        'property': '-Dgtl.enhancedcore.' + ('naturalWoodlandSurvey' if args.survey else 'woodlandInspect') + '=true',
        'jvm_args': ['-Dgtl.enhancedcore.memoryAuditProductionTicks=true', '-Dgtl.enhancedcore.woodlandViewDistance=12'],
        'options': {'lang': 'zh_cn', 'soundCategory_master': '0.0', 'guiScale': '2', 'renderDistance': '12', 'renderClouds': '"false"'},
    }
    if args.sample:
        args.audit_profile['jvm_args'].append('-Dgtl.enhancedcore.woodlandSamples=true')
    receipt = prepare(args, target)
    if args.survey:
        (target / 'survey-input.json').write_text('["*"]', encoding='utf-8')
    else:
        (target / 'views.json').write_text(json.dumps(campus_views(args.shore_only)), encoding='utf-8')
        if args.sample:
            (target / 'woodland-samples.json').write_text(json.dumps(args.sample), encoding='utf-8')
    options = (target / 'options.txt').read_text(encoding='utf-8').splitlines()
    if [line for line in options if line.startswith('soundCategory_master:')] != ['soundCategory_master:0.0']:
        raise SystemExit('Isolated client not muted; not launching')
    return run(args, target, receipt)


if __name__ == '__main__':
    raise SystemExit(main())
