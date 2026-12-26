"""Real Forge title-screen transform check in an isolated hidden client; no player worlds."""
import argparse
from contextlib import ExitStack
import json
import os
from pathlib import Path
import shutil
import subprocess
import time
import uuid
import zipfile

from memory_client import ROOT, DEFAULT_SOURCE, DEFAULT_JAVA, allowed, compile_agent, mod_ids, read_lease, sha256

AUDIT = ROOT / '_audit/framepacing-opt-20261020'
STRUCTURE_AUDIT = ROOT / '_audit/structure-inventory-20261021'


def runtime_failure_signals(path):
    """A helper PASS cannot hide errors raised while the world or client is shutting down."""
    signatures = ('Exception caught during firing event:', 'Error executing task on Client',
                  'Exception in server tick loop', 'Encountered an unexpected exception',
                  'net.minecraft.ReportedException:', 'java.lang.ClassCastException:')
    return [{'line': number, 'text': line.strip()[:1000]}
            for number, line in enumerate(path.read_text(encoding='utf-8', errors='replace').splitlines(), 1)
            if any(signature in line for signature in signatures)]


def stage_core(core, target, *, independent=False):
    """Share project-built test inputs only. Keep player files and mutable fixtures separate."""
    origin = core.resolve(strict=True)
    destination = target / 'mods' / core.name
    scratch = (ROOT / '_work').resolve()
    libs = (ROOT / 'build/libs').resolve()
    if (not independent and destination.parent.resolve().is_relative_to(scratch)
            and (origin.parent == libs or origin.is_relative_to(scratch))
            and 'mods' not in (part.lower() for part in origin.parts)
            and origin.suffix.lower() == '.jar' and not core.is_symlink()):
        try:
            os.link(origin, destination)
        except FileExistsError:
            raise
        except OSError:
            pass  # Separate volumes or a filesystem without hard links.
        else:
            return 'temporary-link'
    if destination.exists() or destination.is_symlink():
        raise FileExistsError(destination)
    shutil.copy2(origin, destination)
    return 'private-copy'


def lease_core(leases, core, target, receipt):
    path = target / 'mods' / core.name
    leases.enter_context(read_lease(path))
    if sha256(path) != receipt['coreSha256']:
        raise ValueError('Core changed since prepare')
    if receipt.get('coreStorage') == 'temporary-link':
        if not path.samefile(core):
            raise ValueError('Staged core link replaced since prepare')
        return path.stat()
    return None


def release_core_link(core, target, identity):
    """Drop just the temporary directory entry after this exact child exited."""
    if identity is None:
        return False
    alias = target / 'mods' / core.name
    try:
        if (alias.is_symlink() or not alias.resolve().is_relative_to((ROOT / '_work').resolve())
                or not os.path.samestat(alias.stat(), identity) or not alias.samefile(core)
                or alias.resolve() == core.resolve()):
            return False
        alias.unlink()
        return True
    except OSError:
        # Leave a busy link or an orphaned snapshot for later inspection.
        return False


def prepare(args, target):
    if target.exists():
        raise ValueError('Use a fresh name; existing evidence is never overwritten')
    source = args.source.resolve()
    target.mkdir(parents=True)
    # Never copy saves/backups or runtime caches. All configuration copies are independent.
    copied = []
    for directory in ('config', 'defaultconfigs', 'kubejs', 'packmenu', 'patchouli_books', 'quests_structures'):
        if (source / directory).is_dir():
            shutil.copytree(source / directory, target / directory,
                            ignore=shutil.ignore_patterns('logs', '.cache', 'schematics', 'schematics_raw'))
            copied.append(directory)
    for filename in ('rhino.local.properties', 'patchouli_data.json'):
        if (source / filename).is_file():
            shutil.copy2(source / filename, target / filename)
    startup = target / 'config' / 'GTL-Enhancedcore' / 'startup.properties'
    startup.parent.mkdir(parents=True, exist_ok=True)
    startup.write_text('replaceOriginalStructures=true\nenhanceOriginalMachines=true\nautoThreads=true\n'
                       'backgroundThreads=0\nbuilderThreads=0\nmapRasterThreads=2\n', encoding='utf-8')
    (target / 'mods').mkdir()
    profile = getattr(args, 'audit_profile', None)
    inputs = []
    for jar in (source / 'mods').glob('*.jar'):
        if mod_ids(jar) & {'gtl_enhancedcore', 'enhancedcore_audit', 'gtl_frameprobe'}:
            continue
        destination = target / 'mods' / jar.name
        if profile and profile.get('copy_mods'):
            # Woodland inspection can run on a different volume from the read-only pack.
            shutil.copy2(jar, destination)
        else:
            os.link(jar, destination)
        inputs.append({'source': str(jar), 'sha256': sha256(jar)})
    storage = stage_core(args.core, target, independent=bool(
        getattr(args, 'prepare_only', False) or profile and (profile.get('copy_mods') or profile.get('keep_core'))))
    if args.probe:
        shutil.copy2(args.probe, target / 'mods' / args.probe.name)
    audit_class = profile['class'] if profile else ('StructureInventoryClientChecks' if args.structure_inventory else 'FramePacingClientChecks')
    audit_classes = profile.get('classes', [audit_class]) if profile else [audit_class]
    helper_name = profile['helper'] if profile else ('structure-inventory-audit.jar' if args.structure_inventory else 'frame-pacing-audit.jar')
    with zipfile.ZipFile(args.helper) as src, zipfile.ZipFile(target / 'mods' / helper_name, 'x', zipfile.ZIP_DEFLATED) as dst:
        selected = [n for n in src.namelist() if n == 'META-INF/mods.toml'
                    or any(n.startswith('com/gtl/enhancedcore/audit/' + name) and n.endswith('.class')
                           for name in audit_classes)]
        if 'com/gtl/enhancedcore/audit/' + audit_class + '.class' not in selected:
            raise ValueError('Build and reobfuscate auditRuntimeJar first')
        for name in selected:
            # Preserve the frozen input entry metadata so identical helper selections have identical JAR hashes.
            dst.writestr(src.getinfo(name), src.read(name))
    options = {'lang': 'en_us', 'onboardAccessibility': 'false', 'pauseOnLostFocus': 'false',
               'fullscreen': 'false', 'maxFps': '60', 'enableVsync': 'false', 'renderDistance': '4',
               'simulationDistance': '5', 'resourcePacks': '[]'}
    if profile:
        options.update(profile.get('options', {}))
    options['soundCategory_master'] = '0.0'
    (target / 'options.txt').write_text(''.join(k + ':' + v + '\n' for k, v in options.items()), encoding='utf-8')
    natives = target / 'natives'
    shutil.copytree(source / (source.name + '-natives'), natives)
    version = json.loads((source / (source.name + '.json')).read_text(encoding='utf-8'))
    minecraft = source.parents[1]
    libraries = minecraft / 'libraries'
    classpath = []
    for library in version['libraries']:
        artifact = library.get('downloads', {}).get('artifact')
        if artifact and allowed(library.get('rules')):
            path = libraries / artifact['path']
            if not path.is_file():
                raise ValueError('Missing local runtime dependency: ' + str(path))
            classpath.append(str(path))
    classpath.append(str(source / (source.name + '.jar')))
    substitutions = {'auth_player_name': profile.get('username', 'FrameAudit') if profile else 'FrameAudit', 'version_name': source.name, 'game_directory': str(target),
                     'assets_root': str(minecraft / 'assets'), 'assets_index_name': version['assetIndex']['id'],
                     'auth_uuid': uuid.uuid4().hex, 'auth_access_token': '0', 'clientid': '', 'auth_xuid': '',
                     'user_type': 'legacy', 'version_type': 'release', 'natives_directory': str(natives),
                     'launcher_name': 'frame-pacing-audit', 'launcher_version': '1',
                     'classpath': os.pathsep.join(classpath), 'library_directory': str(libraries), 'classpath_separator': os.pathsep}

    def expand(value):
        for key, replacement in substitutions.items():
            value = value.replace('${' + key + '}', replacement)
        if '${' in value:
            raise ValueError('Unresolved launch token')
        return value

    def arguments(items):
        result = []
        for item in items:
            if isinstance(item, str):
                result.append(expand(item))
            elif allowed(item.get('rules')):
                values = item['value'] if isinstance(item['value'], list) else [item['value']]
                result.extend(expand(v) for v in values)
        return result

    jvm = [value for value in arguments(version['arguments']['jvm'])
           if not value.startswith(('-Xmx', '-Xms', '-XX:StartFlightRecording', '-XX:HeapDumpPath'))]
    heap = profile.get('heap', '6G') if profile else '6G'
    command = [*compile_agent(args.java, target), '-Xms256M', f'-Xmx{heap}', '-XX:+UseG1GC',
               '-Dfile.encoding=UTF-8', '-Dfml.earlyprogresswindow=false', '-Dgtl.enhancedcore.memoryAudit=true',
               profile['property'] if profile else '-Dgtl.enhancedcore.structureInventoryAudit=true' if args.structure_inventory
               else '-Dgtl.enhancedcore.framePacingAudit=true',
               *(profile.get('jvm_args', []) if profile else []),
               '-Dhttps.proxyHost=127.0.0.1', '-Dhttps.proxyPort=9', '-Dhttp.proxyHost=127.0.0.1', '-Dhttp.proxyPort=9',
               *jvm, version['mainClass'], *arguments(version['arguments']['game']), '--width', '960', '--height', '600']
    (target / 'launch.args').write_text('\n'.join('"' + v.replace('\\', '/').replace('"', '\\"') + '"' for v in command), encoding='utf-8')
    marker = profile['marker'] if profile else ('structure-inventory.marker' if args.structure_inventory else 'frame-pacing.marker')
    marker_text = 'isolated title-screen interaction transform audit\n' if profile else 'isolated title-screen structure inventory\n' if args.structure_inventory \
        else 'isolated title-screen frame-pacing transform audit\n'
    (target / marker).write_text(marker_text, encoding='utf-8')
    receipt = {'source': str(source), 'target': str(target), 'sourceWorldRead': False, 'worldOpened': False,
               'coreStorage': storage, 'coreSha256': sha256(args.core), 'helperSha256': sha256(target / 'mods' / helper_name),
               'inputs': inputs, 'copiedDirectories': copied, 'launchArgsSha256': sha256(target / 'launch.args')}
    (target / 'inputs.json').write_text(json.dumps(receipt, indent=2), encoding='utf-8')
    return receipt


def run(args, target, receipt):
    environment = dict(os.environ)
    for key in ('_JAVA_OPTIONS', 'JAVA_TOOL_OPTIONS', 'JDK_JAVA_OPTIONS'):
        environment.pop(key, None)
    temp = target / 'temp'
    temp.mkdir(exist_ok=True)
    environment.update(TEMP=str(temp), TMP=str(temp))
    started = time.monotonic()
    profile = getattr(args, 'audit_profile', None) or {}
    client_log = target / profile.get('client_log', 'client.log')
    with ExitStack() as leases, client_log.open('w', encoding='utf-8') as log:
        identity = lease_core(leases, args.core, target, receipt)
        for item in receipt['inputs']:
            dependency = Path(item['source'])
            if profile.get('copy_mods'):
                dependency = target / 'mods' / dependency.name
            if sha256(dependency) != item['sha256']:
                raise ValueError('Dependency changed since prepare')
            leases.enter_context(read_lease(dependency))
        master = [line for line in (target / 'options.txt').read_text(encoding='utf-8').splitlines()
                  if line.startswith('soundCategory_master:')]
        if master != ['soundCategory_master:0.0']:
            raise RuntimeError('Isolated client must be muted before launching')
        process = subprocess.Popen([str(args.java), '@' + str(target / profile.get('launch_args', 'launch.args'))], cwd=target,
                                   env=environment, stdout=log, stderr=subprocess.STDOUT,
                                   creationflags=subprocess.CREATE_NO_WINDOW)
        print(json.dumps({'stage': 'running', 'pid': process.pid, 'target': str(target)}), flush=True)
        try:
            code = process.wait(timeout=args.timeout)
        except subprocess.TimeoutExpired:
            process.terminate()  # This exact child only; never target the player's process.
            try:
                code = process.wait(timeout=15)
            except subprocess.TimeoutExpired:
                process.kill()
                code = process.wait(timeout=15)
    released = release_core_link(args.core, target, identity)
    profile = getattr(args, 'audit_profile', None)
    path = target / (profile['output'] if profile else ('structure-inventory.json' if args.structure_inventory else 'frame-pacing-checks.json'))
    checks = json.loads(path.read_text(encoding='utf-8')) if path.exists() else {}
    runtime_errors = runtime_failure_signals(client_log)
    complete = code == 0 and checks.get('status') == 'PASS' and not runtime_errors
    result = {'complete': complete, 'pid': process.pid, 'exitCode': code, 'seconds': time.monotonic() - started,
              'coreSha256': receipt['coreSha256'], 'coreLinkReleased': released, 'checks': checks,
              'runtimeErrorCount': len(runtime_errors), 'runtimeErrors': runtime_errors[:20]}
    (target / (profile.get('run_output', 'run.json') if profile else 'run.json')).write_text(json.dumps(result, ensure_ascii=False, indent=2), encoding='utf-8')
    print(json.dumps(result, ensure_ascii=False), flush=True)
    return 0 if complete else 1


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--name', required=True)
    parser.add_argument('--source', type=Path, default=DEFAULT_SOURCE)
    parser.add_argument('--core', type=Path, required=True)
    parser.add_argument('--helper', type=Path, required=True)
    parser.add_argument('--probe', type=Path, help='Candidate FrameProbe JAR for real Forge JFR lifecycle check')
    parser.add_argument('--structure-inventory', action='store_true',
                        help='Export every registered multiblock pattern at an isolated title screen')
    parser.add_argument('--java', type=Path, default=DEFAULT_JAVA)
    parser.add_argument('--timeout', type=int, default=480)
    parser.add_argument('--prepare-only', action='store_true')
    args = parser.parse_args()
    audit_root = STRUCTURE_AUDIT if args.structure_inventory else AUDIT
    target = (audit_root / args.name).resolve()
    if not target.is_relative_to(audit_root.resolve()) or target == audit_root.resolve():
        parser.error('Run directory must stay in the task audit root')
    receipt = prepare(args, target)
    print(json.dumps({'stage': 'prepared', 'target': str(target)}), flush=True)
    return 0 if args.prepare_only else run(args, target, receipt)


if __name__ == '__main__':
    raise SystemExit(main())
