"""Strict three-machine production BER screenshots in a disposable title-screen Forge client.

Build auditRuntimeJar and reobfAuditRuntimeJar before running. No player world is opened.
Finished instances are removed after their receipts, screenshots and complete logs are preserved.
"""
import argparse
import json
import re
import shutil
import zipfile
from pathlib import Path

from frame_pacing_client import prepare, run, runtime_failure_signals
from memory_client import DEFAULT_JAVA, ROOT, mod_ids, sha256

VALIDATION = ROOT / '_work/celestial-vfx-20261107/validation'
MACHINES = ('eye_of_harmony', 'arcanic_astrograph', 'heart_of_the_universe')


def preserve_and_cleanup(target, evidence):
    """Only remove the exact instance created by this invocation, after retaining evidence."""
    target = target.resolve()
    if target.parent != evidence.resolve() or target.name != 'instance':
        raise ValueError('Unexpected cleanup target')
    if not (target / 'celestial-effects.marker').is_file():
        raise ValueError('Missing explicit disposable instance marker')
    for path in target.rglob('*'):
        if path.is_symlink() or path.is_junction():
            raise ValueError('Refusing cleanup through a symlink/junction: ' + str(path))
    files = list(target.rglob('*'))
    file_count = sum(path.is_file() for path in files)
    logical_bytes = sum(path.stat().st_size for path in files if path.is_file())
    for path in target.glob('*'):
        if path.is_file() and path.suffix in ('.png', '.json', '.txt'):
            shutil.copy2(path, evidence / path.name)
    archive = evidence / 'runtime-logs.zip'
    with zipfile.ZipFile(archive, 'x', zipfile.ZIP_DEFLATED) as output:
        for path in files:
            if path.is_file() and (path.suffix in ('.log', '.txt') or 'crash-reports' in path.parts):
                output.write(path, path.relative_to(target))
    with zipfile.ZipFile(archive) as output:
        if output.testzip() is not None:
            raise ValueError('Log archive verification failed')
    shutil.rmtree(target)
    result = {'target': str(target), 'removed': not target.exists(), 'fileCount': file_count,
              'logicalBytesIncludingHardlinks': logical_bytes, 'logArchiveSha256': sha256(archive)}
    (evidence / 'cleanup.json').write_text(json.dumps(result, indent=2), encoding='utf-8')


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--name', required=True)
    parser.add_argument('--source', type=Path, default=Path('C:/Minecraft/.minecraft/versions/GregTech Leisure-Enhanced'))
    parser.add_argument('--core', type=Path, required=True)
    parser.add_argument('--helper', type=Path, required=True)
    parser.add_argument('--java', type=Path, default=DEFAULT_JAVA)
    parser.add_argument('--timeout', type=int, default=480)
    parser.add_argument('--prepare-only', action='store_true')
    args = parser.parse_args()
    if not re.fullmatch(r'[A-Za-z0-9_-]+', args.name):
        parser.error('Use a simple fresh run name')
    evidence = (VALIDATION / args.name).resolve()
    if evidence.exists():
        parser.error('Use a fresh name; existing evidence is preserved')
    if mod_ids(args.core) != {'gtl_enhancedcore'}:
        parser.error('Candidate must contain exactly the production MOD ID')
    target = evidence / 'instance'
    args.probe = None
    args.structure_inventory = False
    args.audit_profile = {'class': 'CelestialEffectsClientChecks',
                          'classes': ['CelestialEffectsClientChecks', 'CelestialEffectsClientChecksVisual'],
                          'helper': 'celestial-effects-audit.jar',
                          'property': '-Dgtl.enhancedcore.celestialEffectsAudit=true',
                          'marker': 'celestial-effects.marker', 'output': 'celestial-effects-checks.json'}
    receipt = prepare(args, target)
    print(json.dumps({'stage': 'prepared', 'target': str(target), 'coreSha256': receipt['coreSha256']}), flush=True)
    if args.prepare_only:
        return 0
    code = run(args, target, receipt)
    # The complete process log is scanned, including shutdown after helper PASS.
    log = target / 'client.log'
    signals = runtime_failure_signals(log)
    extra_signatures = ('Mixin apply failed', 'Shader compilation failed', 'Could not compile shader',
                        'GL_INVALID_', 'OpenGL Error', 'java.lang.IllegalStateException:',
                        'java.lang.NullPointerException:', 'java.lang.NoSuchMethodError:')
    extra = [{'line': number, 'text': line[:1000]}
             for number, line in enumerate(log.read_text(encoding='utf-8', errors='replace').splitlines(), 1)
             if any(signature in line for signature in extra_signatures)]
    expected = [f'{machine}-{angle}-t{time}-actual.png' for machine in MACHINES
                for angle in ('front', 'diagonal', 'near', 'close') for time in (10000, 10040, 10080)]
    missing = [name for name in expected if not (target / name).is_file()]
    result = {'complete': code == 0 and not signals and not extra and not missing,
              'runtimeErrors': signals + extra, 'expectedScreenshots': len(expected), 'missingScreenshots': missing,
              'coreSha256': receipt['coreSha256'], 'sourceWorldRead': False, 'worldOpened': False,
              'scope': 'Registered transformed BERs, isolated active fixtures; 36 screenshots across front/diagonal/near/close views and three times, close camera inside 21.5 world blocks; not world/recipe/performance validation'}
    (target / 'validation.json').write_text(json.dumps(result, ensure_ascii=False, indent=2), encoding='utf-8')
    preserve_and_cleanup(target, evidence)
    print(json.dumps(result, ensure_ascii=False), flush=True)
    return 0 if result['complete'] else 1


if __name__ == '__main__':
    raise SystemExit(main())
