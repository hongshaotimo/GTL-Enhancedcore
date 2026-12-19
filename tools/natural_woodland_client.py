"""Read current structure envelopes or visit the new park in a fresh muted Forge client."""
import argparse
import json
from pathlib import Path

from frame_pacing_client import DEFAULT_JAVA, ROOT, prepare, run


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('name')
    parser.add_argument('--core', type=Path, required=True)
    parser.add_argument('--helper', type=Path, required=True)
    parser.add_argument('--source', type=Path, default=Path('C:/Minecraft/.minecraft/versions/GregTech Leisure-Enhanced'))
    parser.add_argument('--java', type=Path, default=DEFAULT_JAVA)
    parser.add_argument('--timeout', type=int, default=380)
    parser.add_argument('--survey', action='store_true', help='Export current structure envelopes without opening a world')
    parser.add_argument('--shore-only', action='store_true', help='Capture only the lake terrace close-up')
    args = parser.parse_args()
    sandbox = (ROOT / '_work/natural-woodland').resolve()
    target = (sandbox / args.name).resolve()
    if target == sandbox or not target.is_relative_to(sandbox):
        parser.error('The instance must stay inside the natural woodland inspection directory')
    args.probe = None
    args.audit_profile = {
        'class': 'NaturalWoodlandSurvey' if args.survey else 'WoodlandSaveBuilder',
        'helper': 'natural-woodland-audit.jar', 'heap': '8G',
        'marker': 'natural-woodland.marker' if args.survey else 'woodland-save.marker',
        'output': 'survey-checks.json' if args.survey else 'woodland-save.json',
        'property': '-Dgtl.enhancedcore.' + ('naturalWoodlandSurvey' if args.survey else 'woodlandInspect') + '=true',
        'jvm_args': ['-Dgtl.enhancedcore.memoryAuditProductionTicks=true', '-Dgtl.enhancedcore.woodlandViewDistance=12'],
        'options': {'lang': 'zh_cn', 'soundCategory_master': '0.0', 'guiScale': '2', 'renderDistance': '12', 'renderClouds': '"false"'},
    }
    receipt = prepare(args, target)
    if args.survey:
        (target / 'survey-input.json').write_text('["*"]', encoding='utf-8')
    else:
        views = [
            dict(name='shore', x=120.5, y=-45.5, z=163.5, targetX=151.5, targetY=-47, targetZ=188.5),
            dict(name='entry', x=.5, y=-51.9, z=6.5, targetX=.5, targetY=-49, targetZ=39.5),
            dict(name='lake', x=-1134.5, y=29, z=1195.5, targetX=-1076.5, targetY=-52, targetZ=1286.5),
            dict(name='atlas', x=.5, y=-44, z=24.5, targetX=.5, targetY=-49, targetZ=100.5, atlas='taixu_turbid_array'),
        ]
        (target / 'views.json').write_text(json.dumps(views[:1] if args.shore_only else views), encoding='utf-8')
    options = (target / 'options.txt').read_text(encoding='utf-8').splitlines()
    if [line for line in options if line.startswith('soundCategory_master:')] != ['soundCategory_master:0.0']:
        raise SystemExit('Isolated client not muted; not launching')
    return run(args, target, receipt)


if __name__ == '__main__':
    raise SystemExit(main())
