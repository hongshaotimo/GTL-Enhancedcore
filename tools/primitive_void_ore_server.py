"""Run primitive void ore circuit routing checks in a new, isolated Forge 47.4.16 world."""
import argparse
import json
import os
from pathlib import Path
import re
import shutil
import socket
import subprocess
import sys
import time
import personal_plot_management_server as common

ROOT = Path(__file__).resolve().parents[1]
BASE = ROOT / '_audit/primitive-void-ore-20261107'
PREFIX = 'com/gtl/enhancedcore/audit/PrimitiveVoidOreRuntimeChecks'


def prepare(args, target):
    runtime, source = args.runtime.resolve(), args.source.resolve()
    forge = runtime / common.FORGE_ARGS
    contents = forge.read_text(encoding='utf-8')
    if '--launchTarget forgeserver' not in contents or '--fml.forgeVersion 47.4.16' not in contents:
        raise ValueError('Expected cached dedicated Forge 47.4.16 runtime')
    eula = (runtime / 'eula.txt').read_text(encoding='utf-8-sig')
    if 'eula=true' not in eula.splitlines():
        raise ValueError('Cached runtime requires an already accepted EULA')
    library_root = (runtime / 'libraries').as_posix()
    if any(c.isspace() for c in library_root) or '--gameDir' in contents or '--world' in contents:
        raise ValueError('Invalid runtime arguments')
    for relative in set(re.findall(r'libraries[/\\][^;\s]+\.jar', contents)):
        if not (runtime / relative).is_file():
            raise ValueError('Missing cached library ' + relative)
    target.mkdir(parents=True)
    (target / 'mods').mkdir()
    (target / 'config').mkdir()
    (target / 'tmp').mkdir()
    # Only recipe/registration configuration needed for this pack's common mods. No
    # quest data, player state, saves, or server recipe scripts are copied.
    copied = []
    for name in ('gtceu.yaml', 'gtlcore.yaml', 'gtladditions.yaml'):
        original = source / 'config' / name
        if original.is_file():
            shutil.copy2(original, target / 'config' / name)
            copied.append({'name': name, 'sha256': common.sha(original)})
    startup = target / 'kubejs/startup_scripts'
    startup.mkdir(parents=True)
    registration_scripts = []
    for name in ('armor_registration.js', 'block_registration.js', 'item_registration.js'):
        original = source / 'kubejs/startup_scripts' / name
        shutil.copy2(original, startup / name)
        registration_scripts.append({'name': name, 'sha256': common.sha(original)})
    current = {identity: jar for jar in (source / 'mods').glob('*.jar') for identity in common.mod_ids(jar)}
    inputs, installed = [], set()
    for original in (runtime / 'mods').glob('*.jar'):
        identities = common.mod_ids(original)
        if identities & {'gtl_enhancedcore', 'enhancedcore_audit', 'gtl_frameprobe'}:
            continue
        selected = next((current[i] for i in sorted(identities) if i in current), original)
        destination = target / 'mods' / selected.name
        if destination.exists():
            continue
        identities = common.mod_ids(selected)
        if installed & identities:
            raise ValueError('Duplicate mod IDs: ' + repr(installed & identities))
        installed.update(identities)
        os.link(selected, destination)
        inputs.append({'source': str(selected), 'name': selected.name, 'sha256': common.sha(selected)})
    if 'gtl_enhancedcore' not in common.mod_ids(args.core) or 'enhancedcore_audit' not in common.mod_ids(args.helper):
        raise ValueError('Unexpected core/helper MOD ID')
    shutil.copy2(args.core, target / 'mods' / args.core.name)
    common.HELPER_PREFIX = PREFIX
    helper = target / 'mods/primitive-void-ore-audit.jar'
    common.focused_helper(args.helper, helper)
    (target / 'eula.txt').write_text(eula, encoding='utf-8')
    (target / 'primitive-void-ore.marker').write_text('Fresh isolated dedicated fixture. No player worlds accessed.\n', encoding='utf-8')
    (target / 'server.properties').write_text(
        f'server-ip=127.0.0.1\nserver-port={args.port}\nlevel-name=audit-world\nonline-mode=false\n'
        'enable-query=false\nenable-rcon=false\nspawn-protection=0\nview-distance=2\nsimulation-distance=2\n'
        'max-players=1\nallow-nether=true\nmax-tick-time=180000\nlevel-type=minecraft:flat\n'
        'generate-structures=false\nmotd=Isolated primitive void ore routing audit\n', encoding='ascii')
    contents = contents.replace('libraries/', library_root + '/').replace('libraries' + chr(92), library_root + '/')
    contents = contents.replace('-DlibraryDirectory=libraries', '-DlibraryDirectory=' + library_root)
    (target / 'forge-server.args').write_text(contents, encoding='utf-8')
    receipt = {'core': str(args.core), 'coreSha256': common.sha(args.core), 'helperSha256': common.sha(helper),
               'runtime': str(runtime), 'launchArgsSha256': common.sha(target / 'forge-server.args'),
               'mode': args.mode, 'port': args.port, 'sourceWorldRead': False, 'worldsCopied': False,
               'librariesCopied': False, 'serverRecipeScriptsCopied': False, 'startupRegistrationScripts': registration_scripts,
               'configurationCopies': copied, 'hardlinkedMods': inputs}
    # This test-only dimension is created before the first world load. No player or source worlds are read.
    pack = target / 'audit-world/datapacks/primitive-void-audit'
    dimension = pack / 'data/enhancedcore_audit/dimension/void_test.json'
    dimension.parent.mkdir(parents=True)
    (pack / 'pack.mcmeta').write_text(json.dumps({'pack': {'pack_format': 15, 'description': 'Disposable primitive void ore audit dimension'}}), encoding='utf-8')
    dimension.write_text(json.dumps({'type': 'minecraft:overworld', 'generator': {'type': 'minecraft:flat', 'settings': {
        'biome': 'minecraft:plains', 'layers': [], 'lakes': False, 'features': False, 'structure_overrides': []}}}), encoding='utf-8')
    receipt['fixtureDimension'] = 'enhancedcore_audit:void_test'
    receipt['fixtureDimensionSha256'] = common.sha(dimension)
    (target / 'inputs.json').write_text(json.dumps(receipt, ensure_ascii=False, indent=2), encoding='utf-8')
    return receipt


def main():
    sys.stdout.reconfigure(encoding='utf-8', errors='replace')
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--core', type=Path, required=True)
    parser.add_argument('--helper', type=Path, required=True)
    parser.add_argument('--runtime', type=Path, default=common.DEFAULT_RUNTIME)
    parser.add_argument('--source', type=Path, default=common.DEFAULT_SOURCE)
    parser.add_argument('--java', type=Path, default=common.DEFAULT_JAVA)
    parser.add_argument('--name', required=True)
    parser.set_defaults(mode='patched')
    parser.add_argument('--port', type=int, default=0)
    parser.add_argument('--timeout', type=int, default=600)
    parser.add_argument('--prepare-only', action='store_true')
    args = parser.parse_args()
    if not re.fullmatch(r'[a-z0-9][a-z0-9-]{0,63}', args.name):
        parser.error('Invalid fixture name')
    args.core, args.helper = args.core.resolve(strict=True), args.helper.resolve(strict=True)
    target = (BASE / args.name).resolve()
    if (target / 'report.json').exists():
        raise ValueError('Preserve existing report; use a new fixture name')
    if args.port == 0:
        with socket.socket() as probe:
            probe.bind(('127.0.0.1', 0)); args.port = probe.getsockname()[1]
    receipt = json.loads((target / 'inputs.json').read_text(encoding='utf-8')) if target.exists() else prepare(args, target)
    if receipt['mode'] != args.mode or receipt['coreSha256'] != common.sha(args.core):
        raise ValueError('Prepared input receipt does not match request')
    helper = target / 'mods/primitive-void-ore-audit.jar'
    if common.sha(helper) != receipt['helperSha256'] or common.sha(target / 'forge-server.args') != receipt['launchArgsSha256']:
        raise ValueError('Prepared fixture input changed')
    if common.sha(target / 'mods' / args.core.name) != receipt['coreSha256']:
        raise ValueError('Prepared fixture core changed')
    if common.sha(target / 'audit-world/datapacks/primitive-void-audit/data/enhancedcore_audit/dimension/void_test.json') != receipt['fixtureDimensionSha256']:
        raise ValueError('Prepared fixture custom dimension changed')
    if args.prepare_only:
        print(json.dumps({'status': 'PREPARED', 'fixture': str(target), 'receipt': receipt}, ensure_ascii=False)); return
    with socket.socket() as probe:
        probe.bind(('127.0.0.1', receipt['port']))
    command = [str(args.java), '-Xms256M', '-Xmx4G', '-Dfile.encoding=UTF-8', '-Djava.io.tmpdir=' + str(target / 'tmp'),
               '-Dgtl.enhancedcore.skipHardwareReport=true', '-Dgtl.primitiveVoidOre.audit=true', '-Dgtl.primitiveVoidOre.mode=' + args.mode,
               '-Dgtl.primitiveVoidOre.fixture=' + str(target), '-Djava.net.preferIPv4Stack=true',
               '-Dhttps.proxyHost=127.0.0.1', '-Dhttps.proxyPort=9', '-Dhttp.proxyHost=127.0.0.1', '-Dhttp.proxyPort=9',
               '@forge-server.args', 'nogui']
    environment = dict(os.environ); environment.update(TEMP='C:/Windows/Temp', TMP='C:/Windows/Temp')
    for key in ('_JAVA_OPTIONS', 'JAVA_TOOL_OPTIONS', 'JDK_JAVA_OPTIONS'): environment.pop(key, None)
    start = time.monotonic()
    log = target / 'server.log'
    with log.open('w', encoding='utf-8') as output:
        process = subprocess.Popen(command, cwd=target, env=environment, stdin=subprocess.DEVNULL,
                                   stdout=output, stderr=subprocess.STDOUT, creationflags=subprocess.CREATE_NO_WINDOW)
        print(json.dumps({'pid': process.pid, 'fixture': str(target), 'mode': args.mode}), flush=True)
        try: code = process.wait(timeout=args.timeout)
        except subprocess.TimeoutExpired:
            process.terminate(); process.wait(timeout=30); raise RuntimeError('Owned fixture server timed out')
    report = json.loads((target / 'report.json').read_text(encoding='utf-8')) if (target / 'report.json').exists() else {}
    lines = log.read_text(encoding='utf-8', errors='replace').splitlines()
    signatures = ('Exception caught during firing event:', 'Exception in server tick loop', 'Encountered an unexpected exception',
                  'net.minecraft.ReportedException:', 'Mixin apply failed', 'Critical injection failure', '[PRIMITIVE_VOID_ORE] FAIL')
    failures = [{'line': i, 'text': line[:1200]} for i, line in enumerate(lines, 1) if any(s in line for s in signatures)]
    result = {'status': 'PASS' if code == 0 and report.get('status') == 'PASS' and not failures else 'FAIL',
              'exitCode': code, 'elapsedSeconds': round(time.monotonic() - start, 2), 'coreSha256': receipt['coreSha256'],
              'helperSha256': receipt['helperSha256'], 'runtimeFailures': failures,
              'loggedErrors': [{'line': i, 'text': line[:1200]} for i, line in enumerate(lines, 1) if '/ERROR]' in line],
              'report': report}
    (target / 'run.json').write_text(json.dumps(result, ensure_ascii=False, indent=2), encoding='utf-8')
    (target / 'summary.log').write_text('\n'.join(line for line in lines if '[PRIMITIVE_VOID_ORE]' in line) + '\n', encoding='utf-8')
    print(json.dumps(result, ensure_ascii=False), flush=True)
    if result['status'] != 'PASS':
        print('\n'.join(lines[-70:])); raise RuntimeError('Primitive void ore routing audit failed')


if __name__ == '__main__': main()
