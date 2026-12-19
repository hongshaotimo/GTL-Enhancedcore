import argparse
import importlib.util
import json
import socket
import sys
from pathlib import Path
import zipfile


ROOT = Path(__file__).resolve().parents[1]
FIXTURE_ID = 'functional-placement-20260930'
FIXTURE = ROOT / '_audit' / FIXTURE_ID
SCRIPT = 'zzz_placement_safety.js'
RESULT = 'placement_result.json'
REQUEST = 'placement_request.json'
PORT = 25584


def load_runtime():
    spec = importlib.util.spec_from_file_location('placement_fixture_runtime', ROOT / 'tools' / 'functional_native_runtime.py')
    runtime = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(runtime)
    runtime.FIXTURE_ID = FIXTURE_ID
    runtime.FIXTURE = FIXTURE
    runtime.SCRIPT = SCRIPT
    runtime.RESULT = RESULT
    runtime.CHECKPOINT = 'placement_unused_checkpoint.json'
    runtime.PORT = PORT
    runtime.MARKER = '[PLACEMENT_SAFETY]'

    def install_script(archive):
        runtime.copy_file(ROOT / 'tools' / 'functional_placement_probe.js',
                          FIXTURE / 'kubejs' / 'server_scripts' / SCRIPT, archive)

    runtime.install_script = install_script
    return runtime


def validate_result(runtime, outcome, request):
    runtime.require(outcome['returncode'] == 0 and not outcome['timedOut'] and not outcome['logFailure'],
                    'Placement JVM did not finish successfully and gracefully')
    runtime.require(outcome['complete'], 'Placement completion marker is missing')
    payload = outcome['result']
    runtime.require(isinstance(payload, dict) and payload.get('schema') == 1 and payload.get('status') == 'PASS',
                    'Placement result is not a passing receipt')
    for name in ('nonce', 'phase', 'candidateSha256', 'auditSha256', 'includeClaim'):
        runtime.require(payload.get(name) == request[name], f'Placement receipt identity differs: {name}')
    runtime.require(payload.get('playerInstanceModified') is False, 'Player isolation receipt is missing')
    runtime.require(payload.get('fixtureEntityTicking') is True, 'Placement fixture entity visibility was not verified')
    runtime.require(payload.get('forcedChunkStateRestored') is True, 'Owned placement chunk force state was not restored')
    for name in ('replacementChecks', 'resonatorChecks'):
        runtime.require(isinstance(payload.get(name), int) and payload[name] > 0, f'Missing functional checks: {name}')
    runtime.require(payload.get('checks') == sum(payload.get(name, 0) for name in
                    ('replacementChecks', 'resonatorChecks', 'claimChecks')), 'Placement assertion accounting differs')
    runtime.require((payload.get('claimChecks', 0) > 0) == request['includeClaim'], 'Actual terminal coverage differs')


def freeze(runtime):
    inputs = {'mods/' + item.name: runtime.digest(item) for item in sorted((FIXTURE / 'mods').glob('*.jar'))}
    for relative in (runtime.FORGE_ARGS, Path('kubejs/server_scripts') / SCRIPT, Path('eula.txt')):
        inputs[str(relative)] = runtime.digest(FIXTURE / relative)
    properties = runtime.read_properties()
    inputs['server-settings'] = json.dumps({name: properties.get(name) for name in (
        'server-ip', 'server-port', 'level-name', 'level-type', 'online-mode', 'enable-rcon', 'enable-query',
        'max-players', 'view-distance', 'simulation-distance', 'spawn-protection')}, sort_keys=True)
    return inputs


def run(runtime, args):
    with socket.socket() as probe:
        try:
            probe.bind(('127.0.0.1', PORT))
        except OSError as failure:
            raise runtime.ValidationError('Placement port is busy; no process was stopped') from failure
    core = runtime.external_source(args.jar)
    helper = runtime.external_source(args.audit_jar)
    runtime.validate_candidates(core, helper, args.expected_sha256)
    core_sha = runtime.digest(core)
    helper_sha = runtime.digest(helper)
    if args.expected_helper_sha256:
        runtime.require(helper_sha == args.expected_helper_sha256.lower(), 'Audit helper SHA256 differs')
    with zipfile.ZipFile(core) as archive:
        runtime.require('com/gtl/enhancedcore/common/util/BlockReplacementTransaction.class' in archive.namelist(),
                        'Candidate predates the protected replacement transaction')
    with zipfile.ZipFile(helper) as archive:
        for name in ('BlockReplacementSafetyChecks', 'ResonatorPlacementSafetyChecks', 'ClaimReplacementChecks'):
            runtime.require(f'com/gtl/enhancedcore/audit/{name}.class' in archive.namelist(), 'Missing placement helper: ' + name)
    run_id = runtime.stamp()
    run_dir = runtime.owned(FIXTURE / 'runs' / run_id)
    run_dir.mkdir(parents=True)
    archive = FIXTURE / 'preserved' / run_id
    for previous in list((FIXTURE / 'mods').glob('*.jar')):
        if runtime.module_ids(previous).intersection({'gtl_enhancedcore', 'enhancedcore_audit'}):
            runtime.preserve(previous, archive)
    runtime.copy_file(core, FIXTURE / 'mods' / core.name, archive)
    runtime.copy_file(helper, FIXTURE / 'mods' / 'enhancedcore-audit-runtime.jar', archive)
    runtime.require(runtime.digest(FIXTURE / 'mods' / core.name) == core_sha
                    and runtime.digest(FIXTURE / 'mods' / 'enhancedcore-audit-runtime.jar') == helper_sha,
                    'Placement candidate changed while it was being installed')
    runtime.install_script(archive)
    summary = {'status': 'RUNNING', 'candidateSha256': core_sha, 'auditSha256': helper_sha,
               'fixture': str(FIXTURE), 'roundsRequested': args.rounds, 'maxHeap': '4G', 'host': '127.0.0.1', 'port': PORT,
               'playerInstanceModified': False, 'phases': []}
    runtime.write_json(run_dir / 'summary.json', summary)
    command = [args.java, '-Dfile.encoding=UTF-8', '-Dhttps.proxyHost=127.0.0.1', '-Dhttps.proxyPort=9',
               '-Dhttp.proxyHost=127.0.0.1', '-Dhttp.proxyPort=9', '-Djava.net.useSystemProxies=false',
               '-Dgtl.enhancedcore.placementSafety=true', '-Xms512M', '-Xmx4G',
               '@' + runtime.FORGE_ARGS.as_posix(), 'nogui']
    try:
        for round_number in range(1, args.rounds + 1):
            world = 'placement-' + run_id + '-round-' + str(round_number)
            runtime.require(not (FIXTURE / world).exists(), 'Fresh placement world already exists')
            runtime.preserve(FIXTURE / 'server.properties', archive / ('round-' + str(round_number)))
            runtime.write_properties(world)
            frozen = freeze(runtime)
            for phase_number in (0, 1):
                phase = run_dir / ('round-' + str(round_number)) / ('fresh' if phase_number == 0 else 'real-restart')
                runtime.preserve(FIXTURE / 'kubejs' / RESULT, phase / 'preserved')
                runtime.preserve(FIXTURE / 'kubejs' / REQUEST, phase / 'preserved')
                request = {'schema': 1, 'nonce': runtime.stamp(), 'phase': phase_number,
                           'candidateSha256': core_sha, 'auditSha256': helper_sha,
                           'includeClaim': phase_number == 0, 'world': world}
                runtime.write_json(FIXTURE / 'kubejs' / REQUEST, request)
                runtime.write_json(phase / 'inputs.json', {'request': request, 'frozenInputs': frozen, 'command': command})
                outcome = runtime.supervise(FIXTURE, phase, command, args.timeout)
                validate_result(runtime, outcome, request)
                runtime.require(freeze(runtime) == frozen, 'Placement jars, script, EULA or settings changed during the phase')
                runtime.require((FIXTURE / world / 'level.dat').is_file(), 'Placement world was not saved before the actual restart')
                summary['phases'].append({'round': round_number, 'phase': phase_number, 'world': world,
                                          'processId': outcome['processId'], 'returncode': outcome['returncode'],
                                          'seconds': outcome['seconds'], 'result': outcome['result']})
                runtime.write_json(run_dir / 'summary.json', summary)
        summary['checks'] = sum(phase['result']['checks'] for phase in summary['phases'])
        summary['completedRounds'] = args.rounds
        summary['realServerRestart'] = True
        summary['status'] = 'PASS'
        runtime.write_json(run_dir / 'summary.json', summary)
        runtime.write_json(FIXTURE / 'latest.json', {'run': run_id, **summary})
        print('Placement PASS: ' + str(summary['checks']) + ' checks across '
              + str(len(summary['phases'])) + ' actual JVMs; ' + str(run_dir), flush=True)
    except Exception as failure:
        summary['status'] = 'FAIL'
        summary['error'] = str(failure)
        runtime.write_json(run_dir / 'summary.json', summary)
        raise


def main():
    runtime = load_runtime()
    parser = argparse.ArgumentParser(description='Isolated real Forge replacement and resonator audit; never modifies the player instance')
    parser.add_argument('mode', choices=('prepare', 'run'))
    parser.add_argument('--server-source', type=Path, default=runtime.SERVER)
    parser.add_argument('--game-source', type=Path, default=runtime.GAME)
    parser.add_argument('--eula-source', type=Path, default=runtime.EULA)
    parser.add_argument('--jar', type=Path, default=ROOT / 'build' / 'libs' / 'GTL-Enhancedcore-2.8.8.jar')
    parser.add_argument('--audit-jar', type=Path, default=ROOT / 'build' / 'libs' / 'GTL-Enhancedcore-2.8.8-audit-runtime.jar')
    parser.add_argument('--expected-sha256')
    parser.add_argument('--expected-helper-sha256')
    parser.add_argument('--rounds', type=int, choices=(1, 2, 3), default=2)
    parser.add_argument('--java', default='java')
    parser.add_argument('--timeout', type=float, default=1200)
    args = parser.parse_args()
    runtime.ensure_fixture()
    with runtime.FixtureLock(args.mode):
        if args.mode == 'prepare':
            runtime.prepare(args)
        else:
            run(runtime, args)


if __name__ == '__main__':
    try:
        main()
    except Exception as failure:
        print('Placement FAIL: ' + str(failure), file=sys.stderr, flush=True)
        raise SystemExit(1)
