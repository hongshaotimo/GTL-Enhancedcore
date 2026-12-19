"""Run the Astrograph render-state leak audit in a disposable title-screen client."""
import argparse
import os
import json
import re
import shutil
import zipfile
from pathlib import Path

from frame_pacing_client import prepare, run, runtime_failure_signals
from memory_client import DEFAULT_JAVA, ROOT, mod_ids, sha256

ROOT_OUT = ROOT / '_work/astrograph-black-screen-20261107/validation'


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--name', required=True)
    parser.add_argument('--source', type=Path, default=Path('C:/Minecraft/.minecraft/versions/GregTech Leisure-Enhanced'))
    parser.add_argument('--core', type=Path, required=True)
    parser.add_argument('--helper', type=Path, required=True)
    parser.add_argument('--java', type=Path, default=DEFAULT_JAVA)
    parser.add_argument('--timeout', type=int, default=600)
    parser.add_argument('--prepare-only', action='store_true')
    parser.add_argument('--shaderpack', help='Optional source shaderpack filename to select in the disposable Oculus config')
    args = parser.parse_args()
    if not re.fullmatch(r'[A-Za-z0-9_-]+', args.name): parser.error('Use a simple fresh run name')
    evidence = (ROOT_OUT / args.name).resolve()
    if evidence.exists(): parser.error('Existing evidence is never overwritten')
    if mod_ids(args.core) != {'gtl_enhancedcore'}: parser.error('Candidate must contain only production MOD ID')
    target = evidence / 'instance'
    args.probe = None; args.structure_inventory = False
    args.audit_profile = {'class': 'CelestialRenderStateChecks', 'classes': ['CelestialRenderStateChecks'],
                          'helper': 'celestial-state-audit.jar', 'property': '-Dgtl.celestialState.audit=true',
                          'marker': 'celestial-state.marker', 'output': 'celestial-state.json',
                          'options': {'lang': 'en_us', 'maxFps': '60', 'enableVsync': 'false'}}
    receipt = prepare(args, target)
    packs = args.source / 'shaderpacks'
    if packs.is_dir():
        (target / 'shaderpacks').mkdir()
        for source in packs.glob('*.zip'):
            os.link(source, target / 'shaderpacks' / source.name)
            receipt['inputs'].append({'source': str(source), 'sha256': sha256(source)})
    if args.shaderpack:
        if Path(args.shaderpack).name != args.shaderpack or not (target / 'shaderpacks' / args.shaderpack).is_file():
            raise ValueError('Selected shaderpack must be an existing source ZIP filename')
        config = target / 'config/oculus.properties'
        lines = config.read_text(encoding='utf-8').splitlines() if config.exists() else []
        lines = [line for line in lines if not line.startswith(('shaderPack=', 'enableShaders='))]
        config.write_text('\n'.join(lines + ['shaderPack=' + args.shaderpack, 'enableShaders=true']) + '\n', encoding='utf-8')
    (target / 'inputs.json').write_text(json.dumps(receipt, indent=2), encoding='utf-8')
    print(json.dumps({'stage': 'prepared', 'target': str(target), 'coreSha256': receipt['coreSha256']}), flush=True)
    if args.prepare_only: return 0
    code = run(args, target, receipt)
    log = target / 'client.log'
    errors = runtime_failure_signals(log)
    debug_errors = [{'line': number, 'text': line[:1000]}
                    for number, line in enumerate(log.read_text(encoding='utf-8', errors='replace').splitlines(), 1)
                    if '[CELESTIAL_GL_ERROR]' in line]
    report_path = target / 'celestial-state.json'
    report = json.loads(report_path.read_text(encoding='utf-8')) if report_path.is_file() else {}
    pngs = list(target.glob('*.png'))
    result = {'complete': code == 0 and report.get('status') == 'PASS' and not errors and not debug_errors,
              'exitCode': code, 'runtimeErrors': errors, 'glDebugErrors': debug_errors, 'report': report,
              'screenshotCount': len(pngs), 'coreSha256': receipt['coreSha256'],
              'sourceWorldRead': False, 'worldOpened': False,
              'oculusWorldPipelineVerified': report.get('oculusWorldPipelineVerified', False)}
    (target / 'validation.json').write_text(json.dumps(result, ensure_ascii=False, indent=2), encoding='utf-8')
    evidence.mkdir(parents=True, exist_ok=True)
    for path in target.glob('*'):
        if path.is_file() and path.suffix in ('.png', '.json'):
            shutil.copy2(path, evidence / path.name)
    archive = evidence / 'runtime-logs.zip'
    with zipfile.ZipFile(archive, 'x', zipfile.ZIP_DEFLATED) as output:
        for path in target.rglob('*'):
            if path.is_file() and (path.suffix == '.log' or 'crash-reports' in path.parts):
                output.write(path, path.relative_to(target))
    with zipfile.ZipFile(archive) as output:
        if output.testzip() is not None: raise ValueError('Log archive verification failed')
    if target.resolve().parent != evidence.resolve() or target.name != 'instance' or not (target / 'celestial-state.marker').is_file():
        raise ValueError('Unexpected cleanup target')
    for path in target.rglob('*'):
        if path.is_symlink() or path.is_junction(): raise ValueError('Refusing cleanup through link: ' + str(path))
    shutil.rmtree(target)
    result['cleanup'] = {'removed': not target.exists(), 'logSha256': sha256(archive)}
    (evidence / 'cleanup.json').write_text(json.dumps(result['cleanup'], indent=2), encoding='utf-8')
    print(json.dumps({key: value for key, value in result.items() if key != 'report'}, ensure_ascii=False), flush=True)
    return 0 if result['complete'] else 1


if __name__ == '__main__': raise SystemExit(main())
