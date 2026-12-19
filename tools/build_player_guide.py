"""Package the offline player guide and its local game assets as one HTML file."""
import base64
import json
from pathlib import Path
from PIL import Image, ImageDraw

ROOT = Path(__file__).resolve().parents[1]
SOURCE = ROOT / 'docs/player-guide'
ASSETS = SOURCE / 'assets'
RESOURCES = ROOT / 'src/main/resources'
OUTPUT = ROOT / '模组介绍·玩家版.html'


def data_uri(path):
    kind = {'.png': 'image/png', '.webp': 'image/webp', '.svg': 'image/svg+xml'}[path.suffix]
    return f'data:{kind};base64,' + base64.b64encode(path.read_bytes()).decode('ascii')


def custom_plan():
    image = Image.new('RGB', (1000, 1000), '#d9ddd0')
    d = ImageDraw.Draw(image)
    for x in range(60, 1000, 220):
        for z in range(60, 1000, 220):
            d.rectangle((x, z, x+180, z+180), fill='#e4e5da', outline='#a1ada1', width=4)
            d.rectangle((x+14, z+14, x+166, z+166), outline='#c5ccb8', width=2)
    for v in (30, 250, 470, 690, 910):
        d.line((v, 0, v, 1000), fill='#6f817b', width=23); d.line((0, v, 1000, v), fill='#6f817b', width=23)
        for a in range(0, 1000, 35):
            d.line((v, a, v, a+17), fill='#e0d7b2', width=2); d.line((a, v, a+17, v), fill='#e0d7b2', width=2)
    return image


def main():
    ASSETS.mkdir(parents=True, exist_ok=True)
    gallery = json.loads((SOURCE / 'campus-gallery.json').read_text(encoding='utf-8'))
    campuses = {
        campus: [{**photo, 'src': data_uri(SOURCE / photo['src'])} for photo in photos]
        for campus, photos in gallery.items()
    }
    custom = ASSETS / 'custom-plan.webp'
    custom_plan().save(custom, 'WEBP', quality=90)
    icons = RESOURCES / 'assets/gtl_enhancedcore/textures/item'
    assets = {'pattern': data_uri(icons / 'pattern_generator.png'), 'manager': data_uri(icons / 'assembly_manager.png'),
              'circuit': data_uri(RESOURCES / 'assets/gtl_enhancedcore/textures/block/machine/part/circuit_encoder_hatch.png'),
              'quartz': campuses['quartz'][0]['src'], 'woodland': campuses['woodland'][1]['src'], 'custom': data_uri(custom)}
    machines = json.loads((SOURCE / 'machines.json').read_text(encoding='utf-8'))
    models = json.loads((SOURCE / 'models.json').read_text(encoding='utf-8'))
    # Keep the distributable focused on the player-visible content and viewer payload.
    models.pop('exportNotes', None)
    used = {m['model'] for m in machines if m['model']} | {'stellar_vortex_space_station'}
    models['models'] = {k: v for k, v in models['models'].items() if k in used}
    missing = sorted(used - models['models'].keys())
    if missing:
        raise ValueError(f'Missing catalogue structures: {missing}')
    bundle = json.dumps({'assets': assets, 'campuses': campuses, 'machines': machines, 'models': models}, ensure_ascii=False, separators=(',', ':')).replace('<', '\\u003c')
    favicon = '<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 64 64"><rect width="64" height="64" fill="#f0ad45"/><path d="M29 16H12v31h17V31H20v6h3v4h-5V22h11zm4 0h20v6h-7v25h-6V22h-7z" fill="#121719"/><path d="M49 53h11m-5.5-5.5v11" stroke="#121719" stroke-width="3"/></svg>'
    favicon_uri = 'data:image/svg+xml;base64,' + base64.b64encode(favicon.encode()).decode()
    replacements = {'STYLES': (SOURCE / 'styles.css').read_text(encoding='utf-8'), 'VIEWER': (SOURCE / 'viewer.js').read_text(encoding='utf-8'),
                    'APP': (SOURCE / 'app.js').read_text(encoding='utf-8'), 'GUIDE_DATA': bundle, 'FAVICON': favicon_uri,
                    'PATTERN_ICON': assets['pattern'], 'MANAGER_ICON': assets['manager'], 'CIRCUIT_ICON': assets['circuit'], 'CAMPUS_IMAGE': assets['quartz']}
    html = (SOURCE / 'index.template.html').read_text(encoding='utf-8')
    for key, value in replacements.items():
        html = html.replace('@@' + key + '@@', value)
    if '@@' in html:
        raise ValueError('Unresolved HTML placeholder')
    OUTPUT.write_text(html, encoding='utf-8', newline='')
    preview = ROOT / '_work/player-web-20261110/preview'
    preview.mkdir(parents=True, exist_ok=True)
    (preview / 'index.html').write_text(html, encoding='utf-8', newline='')
    print(json.dumps({'output': str(OUTPUT), 'machines': len(machines), 'models': len(models['models']), 'bytes': OUTPUT.stat().st_size}, ensure_ascii=False))


if __name__ == '__main__':
    main()
