"""Run focused personal-dimension deletion/recreation checks in a brand-new dedicated Forge fixture."""
import argparse
import hashlib
import json
import os
from pathlib import Path
import re
import shutil
import socket
import subprocess
import time
import tomllib
import zipfile

ROOT = Path(__file__).resolve().parents[1]
FIXTURE = ROOT / '_audit/personal-plot-management-20261105/server'
DEFAULT_RUNTIME = ROOT / '_work/personal-plot-upgrade-20261102/fixture-final2'
DEFAULT_SOURCE = Path('C:/Minecraft/.minecraft/versions/GregTech Leisure-Enhanced')
DEFAULT_JAVA = Path('C:/Program Files/Eclipse Adoptium/jdk-21.0.12.101-hotspot/bin/java.exe')
FORGE_ARGS = Path('libraries/net/minecraftforge/forge/1.20.1-47.4.16/win_args.txt')
HELPER_PREFIX = 'com/gtl/enhancedcore/audit/PersonalPlotManagementRuntimeChecks'
PHASES = ('template', 'seed', 'lifecycle', 'verify')


def sha(path):
    with path.open('rb') as stream:
        return hashlib.file_digest(stream, 'sha256').hexdigest()


def mod_ids(path):
    with zipfile.ZipFile(path) as archive:
        if 'META-INF/mods.toml' not in archive.namelist():
            return set()
        metadata = tomllib.loads(archive.read('META-INF/mods.toml').decode('utf-8-sig'))
        return {entry['modId'] for entry in metadata.get('mods', [])}


def focused_helper(source, destination):
    with zipfile.ZipFile(source) as src, zipfile.ZipFile(destination, 'x', zipfile.ZIP_DEFLATED) as dst:
        for name in src.namelist():
            if name == 'META-INF/mods.toml' or name.startswith(HELPER_PREFIX) and name.endswith('.class'):
                dst.writestr(src.getinfo(name), src.read(name))
        if HELPER_PREFIX + '.class' not in dst.namelist():
            raise RuntimeError('Build auditRuntimeJar/reobfAuditRuntimeJar with PersonalPlotManagementRuntimeChecks first')


def prepare(args):
    target, runtime, source = FIXTURE.resolve(), args.runtime.resolve(), args.source.resolve()
    if target.exists():
        raise ValueError('A prepared fixture already exists; its input receipt must be reused')
    forge = runtime / FORGE_ARGS
    contents = forge.read_text(encoding='utf-8')
    if '--launchTarget forgeserver' not in contents or '--fml.forgeVersion 47.4.16' not in contents:
        raise ValueError('Runtime must contain the previously verified Forge 47.4.16 dedicated launcher')
    # Existing runtime libraries are immutable inputs. The absolute library directory avoids copying
    # an old game, its mutable state, or hundreds of regenerable dependencies into this fixture.
    library_root = (runtime / 'libraries').as_posix()
    if any(character.isspace() for character in library_root):
        raise ValueError('Select an existing runtime path without whitespace for the Java argument file')
    for relative in set(re.findall(r'libraries[/\\][^;\s]+\.jar', contents)):
        if not (runtime / relative).is_file():
            raise ValueError('Missing cached runtime library: ' + relative)
    if '--gameDir' in contents or '--world' in contents:
        raise ValueError('Runtime argument file must not redirect the game/world directory')
    eula = (runtime / 'eula.txt').read_text(encoding='utf-8-sig')
    if 'eula=true' not in eula.splitlines():
        raise ValueError('The existing runtime does not have a previously accepted EULA')
    target.mkdir(parents=True)
    copied = []
    for directory in ('config', 'defaultconfigs', 'kubejs', 'packmenu', 'patchouli_books', 'quests_structures'):
        if (source / directory).is_dir():
            shutil.copytree(source / directory, target / directory,
                            ignore=shutil.ignore_patterns('logs', '.cache', 'schematics', 'schematics_raw'))
            copied.append(directory)
    (target / 'mods').mkdir()
    current = {identity: jar for jar in (source / 'mods').glob('*.jar') for identity in mod_ids(jar)}
    inputs, installed_ids = [], set()
    for original in (runtime / 'mods').glob('*.jar'):
        identities = mod_ids(original)
        if identities & {'gtl_enhancedcore', 'enhancedcore_audit', 'gtl_frameprobe'}:
            continue
        selected = next((current[identity] for identity in sorted(identities) if identity in current), original)
        destination = target / 'mods' / selected.name
        if destination.exists():
            continue
        selected_ids = mod_ids(selected)
        if installed_ids & selected_ids:
            raise ValueError('Duplicate mod ID while preparing dedicated fixture: ' + repr(installed_ids & selected_ids))
        installed_ids.update(selected_ids)
        os.link(selected, destination)
        inputs.append({'source': str(selected), 'destination': destination.name, 'sha256': sha(selected)})
    if 'gtl_enhancedcore' not in mod_ids(args.core) or 'enhancedcore_audit' not in mod_ids(args.helper):
        raise ValueError('Explicit core/helper input mod IDs do not match')
    shutil.copy2(args.core, target / 'mods' / args.core.name)
    helper = target / 'mods/personal-plot-management-server-audit.jar'
    focused_helper(args.helper, helper)
    (target / 'eula.txt').write_text(eula, encoding='utf-8')
    (target / 'tmp').mkdir()
    (target / 'personal-plot-management-server.marker').write_text('Fresh isolated dedicated fixture; no saves, level.dat, player data or chunks copied.\n', encoding='utf-8')
    (target / 'server.properties').write_text(
        f'server-ip=127.0.0.1\nserver-port={args.port}\nlevel-name=audit-world\nonline-mode=false\n'
        'enable-query=false\nenable-rcon=false\nspawn-protection=0\nview-distance=2\nsimulation-distance=2\n'
        'max-players=4\nallow-nether=false\nmax-tick-time=180000\nlevel-type=minecraft:flat\n'
        'generate-structures=false\nmotd=Isolated personal dimension lifecycle audit\n', encoding='ascii')
    contents = contents.replace('libraries/', library_root + '/').replace('libraries\\', library_root + '/')
    contents = contents.replace('-DlibraryDirectory=libraries', '-DlibraryDirectory=' + library_root)
    (target / 'forge-server.args').write_text(contents, encoding='utf-8')
    receipt = {'core': str(args.core), 'coreSha256': sha(args.core), 'helperSha256': sha(helper),
               'runtime': str(runtime), 'runtimeArgsSha256': sha(forge), 'launchArgsSha256': sha(target / 'forge-server.args'),
               'port': args.port, 'sourceWorldRead': False, 'worldsCopied': False, 'librariesCopied': False,
               'configurationCopies': copied, 'hardlinkedMods': inputs}
    (target / 'inputs.json').write_text(json.dumps(receipt, ensure_ascii=False, indent=2), encoding='utf-8')
    return receipt


def run_phase(args, phase, receipt):
    target = FIXTURE.resolve()
    report_path = target / ('report-' + phase + '.json')
    if report_path.exists():
        report = json.loads(report_path.read_text(encoding='utf-8'))
        if report.get('status') == 'PASS':
            print(json.dumps({'phase': phase, 'status': 'existing-pass', 'assertions': report.get('assertions')}), flush=True)
            return report
        raise ValueError('Preserve the failed phase report before explicitly retrying this fixture')
    if phase != PHASES[0]:
        previous = target / ('report-' + PHASES[PHASES.index(phase) - 1] + '.json')
        if not previous.exists() or json.loads(previous.read_text(encoding='utf-8')).get('status') != 'PASS':
            raise ValueError('Run and pass the preceding independent JVM phase first')
    if not (target / 'personal-plot-management-server.marker').is_file():
        raise ValueError('Missing fixture marker')
    if sha(target / 'mods' / Path(receipt['core']).name) != receipt['coreSha256'] or sha(args.core) != receipt['coreSha256']:
        raise ValueError('Core differs from prepared fixture receipt')
    if sha(target / 'mods/personal-plot-management-server-audit.jar') != receipt['helperSha256']:
        raise ValueError('Focused helper differs from prepared fixture receipt')
    if sha(target / 'forge-server.args') != receipt['launchArgsSha256']:
        raise ValueError('Launcher arguments differ from prepared fixture receipt')
    with socket.socket() as probe:
        probe.bind(('127.0.0.1', receipt['port']))
    command = [str(args.java), '-Xms256M', '-Xmx4G', '-Dfile.encoding=UTF-8', '-Djava.io.tmpdir=' + str(target / 'tmp'),
               '-Dgtl.enhancedcore.skipHardwareReport=true', '-Dgtl.personalPlotManagement.audit=true', '-Djava.net.preferIPv4Stack=true',
               '-Dgtl.personalPlotManagement.fixture=' + str(target), '-Dgtl.personalPlotManagement.phase=' + phase,
               '-Dhttps.proxyHost=127.0.0.1', '-Dhttps.proxyPort=9', '-Dhttp.proxyHost=127.0.0.1', '-Dhttp.proxyPort=9',
               '@forge-server.args', 'nogui']
    environment = dict(os.environ)
    environment.update(TEMP='C:/Windows/Temp', TMP='C:/Windows/Temp')
    for name in ('_JAVA_OPTIONS', 'JAVA_TOOL_OPTIONS', 'JDK_JAVA_OPTIONS'):
        environment.pop(name, None)
    start = time.monotonic()
    log = target / ('server-' + phase + '.log')
    with log.open('w', encoding='utf-8') as output:
        process = subprocess.Popen(command, cwd=target, env=environment, stdin=subprocess.DEVNULL,
                                   stdout=output, stderr=subprocess.STDOUT, creationflags=subprocess.CREATE_NO_WINDOW)
        print(json.dumps({'phase': phase, 'pid': process.pid, 'fixture': str(target)}), flush=True)
        try:
            code = process.wait(timeout=args.timeout)
        except subprocess.TimeoutExpired:
            process.terminate()
            process.wait(timeout=30)
            raise RuntimeError('Timed out; terminated only this runner-owned dedicated server process')
    report = json.loads(report_path.read_text(encoding='utf-8')) if report_path.exists() else {}
    lines = log.read_text(encoding='utf-8', errors='replace').splitlines()
    signatures = ('Exception caught during firing event:', 'Exception in server tick loop', 'Encountered an unexpected exception',
                  'net.minecraft.ReportedException:', 'Personal dimension deletion remains pending', '[PERSONAL_PLOT_MANAGEMENT] FAIL')
    failures = [{'line': number, 'text': line[:1200]} for number, line in enumerate(lines, 1) if any(value in line for value in signatures)]
    result = {'status': 'PASS' if code == 0 and report.get('status') == 'PASS' and not failures else 'FAIL',
              'phase': phase, 'exitCode': code, 'elapsedSeconds': round(time.monotonic() - start, 2),
              'coreSha256': receipt['coreSha256'], 'helperSha256': receipt['helperSha256'], 'runtimeFailures': failures, 'report': report}
    (target / ('run-' + phase + '.json')).write_text(json.dumps(result, ensure_ascii=False, indent=2), encoding='utf-8')
    (target / ('summary-' + phase + '.log')).write_text('\n'.join(line for line in lines if '[PERSONAL_PLOT_MANAGEMENT]' in line) + '\n', encoding='utf-8')
    print(json.dumps(result, ensure_ascii=False), flush=True)
    if result['status'] != 'PASS':
        print('\n'.join(lines[-100:]), flush=True)
        raise RuntimeError('Personal dimension management dedicated lifecycle failed')
    return result


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--core', type=Path, required=True)
    parser.add_argument('--helper', type=Path, required=True)
    parser.add_argument('--runtime', type=Path, default=DEFAULT_RUNTIME)
    parser.add_argument('--source', type=Path, default=DEFAULT_SOURCE)
    parser.add_argument('--java', type=Path, default=DEFAULT_JAVA)
    parser.add_argument('--port', type=int, default=25873)
    parser.add_argument('--timeout', type=int, default=600)
    parser.add_argument('--phase', choices=PHASES)
    parser.add_argument('--prepare-only', action='store_true')
    parser.add_argument('--name', default='server', help='Fresh isolated run name; failed evidence is preserved')
    args = parser.parse_args()
    if not re.fullmatch(r'[a-z0-9][a-z0-9-]{0,63}', args.name):
        parser.error('Invalid fixture name')
    global FIXTURE
    FIXTURE = ROOT / '_audit/personal-plot-management-20261105' / args.name
    args.core, args.helper = args.core.resolve(strict=True), args.helper.resolve(strict=True)
    receipt = json.loads((FIXTURE / 'inputs.json').read_text(encoding='utf-8')) if FIXTURE.exists() else prepare(args)
    print(json.dumps({'fixture': str(FIXTURE), 'coreSha256': receipt['coreSha256'], 'helperSha256': receipt['helperSha256'],
                      'worldsCopied': False, 'serverStarted': False}), flush=True)
    if not args.prepare_only:
        for phase in (args.phase,) if args.phase else PHASES:
            run_phase(args, phase, receipt)


if __name__ == '__main__':
    main()
