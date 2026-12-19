"""Render the two changed cosmic effects through registered BERs, with two views each."""
import argparse
import json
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
    parser.add_argument('--java', type=Path, default=DEFAULT_JAVA)
    parser.add_argument('--timeout', type=int, default=480)
    args = parser.parse_args()
    if not re.fullmatch(r'[A-Za-z0-9_-]+', args.name):
        parser.error('Use a simple fresh run name')
    args.probe = None
    args.structure_inventory = False
    args.audit_profile = {'class': 'CosmicVfxClientChecks', 'helper': 'cosmic-vfx-audit.jar',
                          'property': '-Dgtl.cosmicVfx.audit=true', 'marker': 'cosmic-vfx.marker',
                          'output': 'cosmic-vfx.json'}
    target = ROOT / '_work/cosmic-vfx-20261113' / args.name
    receipt = prepare(args, target)
    (target / 'config/GTL-Enhancedcore/galaxy_effects.properties').write_text('quality=2\n', encoding='utf-8')
    code = run(args, target, receipt)
    signatures = ('Shader compilation failed', 'Could not compile shader', 'Mixin apply failed',
                  'GL_INVALID_', 'OpenGL Error')
    log = (target / 'client.log').read_text(encoding='utf-8', errors='replace')
    errors = [line[:800] for line in log.splitlines() if any(s in line for s in signatures)]
    expected = [f'{machine}-{view}.png' for machine in ('arcanic_astrograph', 'stellar_vortex_space_station')
                for view in ('front', 'diagonal')]
    missing = [file for file in expected if not (target / file).is_file()]
    result = {'complete': code == 0 and not errors and not missing, 'shaderErrors': errors,
              'missingImages': missing, 'images': [str(target / file) for file in expected],
              'scope': 'Production effect pixels only; no saved world or structure formation.'}
    (target / 'result.json').write_text(json.dumps(result, indent=2), encoding='utf-8')
    print(json.dumps(result), flush=True)
    return 0 if result['complete'] else 1


if __name__ == '__main__':
    raise SystemExit(main())
