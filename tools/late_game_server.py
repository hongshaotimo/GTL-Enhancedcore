"""使用增强版服务端归档提供的 Forge 库和模组清单，在本机隔离新档运行大后期联合压测。"""
import argparse
from datetime import date, datetime
import json
import os
from pathlib import Path, PureWindowsPath
import re
import shutil
import socket
import subprocess
import time
from zipfile import ZipFile

from frame_pacing_client import runtime_failure_signals
from late_game_pressure import configure, profile
from memory_client import DEFAULT_JAVA, ROOT, mod_ids, sha256


def ensure(condition, message):
    if not condition:
        raise ValueError(message)


def check_root(target):
    ensure(target.resolve() == target and target.name == 'dedicated' and target.parents[1] == ROOT / '_work',
           '仅允许在工程的独立专服测试目录运行')


def prepare(args, target):
    check_root(target)
    ensure(not target.exists(), '该测试目录已存在')
    fixture = ROOT / 'tools/fixtures/audit'
    ensure('eula=true' in (fixture / 'eula.txt').read_text('utf-8-sig').splitlines(), '缺少已同意的本地测试许可')
    ensure('gtl_enhancedcore' in mod_ids(args.core) and 'enhancedcore_audit' in mod_ids(args.helper), '待测模组标识错误')
    prefix = 'com/gtl/enhancedcore/audit/'
    classes = {prefix + name for name in profile()['classes']}
    with ZipFile(args.helper) as archive:
        ensure(all(name + '.class' in archive.namelist() for name in classes), '缺少压测类')
    names = subprocess.check_output([args.unrar, 'lb', '-c-', args.archive],
                                    creationflags=subprocess.CREATE_NO_WINDOW).decode('mbcs').splitlines()
    source = args.source.resolve(strict=True)
    current = {i: p for p in (source / 'mods').glob('*.jar') for i in mod_ids(p)}
    target.mkdir(parents=True)
    for directory in ['mods', 'tmp', 'config/ae2', 'config/GTL-Enhancedcore']:
        (target / directory).mkdir(parents=True)
    libraries, inputs = [], []
    for name in names:
        entry = PureWindowsPath(name)
        if entry.is_absolute() or entry.drive or '..' in entry.parts or len(entry.parts) < 3:
            continue
        sub = Path(*entry.parts[1:])
        if sub.parts[0] == 'libraries' and (entry.suffix == '.jar' or entry.name == 'win_args.txt'):
            dest = target / sub
            ensure(dest.resolve().is_relative_to(target / 'libraries') and not dest.exists(), '服务端库路径异常')
            dest.parent.mkdir(parents=True, exist_ok=True)
            origin = source.parents[1] / sub
            if origin.is_file():
                os.link(origin, dest)
            else:
                raw = subprocess.check_output([args.unrar, 'p', '-inul', args.archive, name],
                                              creationflags=subprocess.CREATE_NO_WINDOW)
                ensure(entry.name == 'win_args.txt' or raw.startswith(b'PK'), '服务端运行库异常')
                dest.write_bytes(raw)
            if entry.name == 'win_args.txt':
                text = dest.read_text('utf-8')
                ensure('--launchTarget forgeserver' in text and '--fml.forgeVersion 47.4.16' in text
                       and '--gameDir' not in text and '--world' not in text, '需要 Forge 47.4.16 服务端启动参数')
                (target / 'forge.args').write_text(text, 'utf-8')
            libraries.append(str(sub))
        elif len(sub.parts) == 2 and sub.parts[0] == 'mods' and entry.suffix == '.jar':
            if entry.name.startswith(('GTL-Enhancedcore-', 'spark-')):
                continue
            jar = current['gtlcore'] if entry.name.startswith('gtlcore-') else source / sub
            ensure(jar.is_file() and jar.resolve() == jar and (jar.parent == source / 'mods'), '找不到实例依赖 ' + str(jar))
            os.link(jar, target / 'mods' / jar.name)
            inputs.append({'source': str(jar), 'sha256': sha256(jar)})
    ensure(libraries and inputs and (target / 'forge.args').exists(), '缺少服务端启动库或模组')
    os.link(args.core, target / 'mods' / args.core.name)
    # A full auditRuntimeJar also contains unrelated entry points and development Mixins.
    with ZipFile(args.helper) as src, ZipFile(target / 'mods/lategame-audit.jar', 'x') as selected:
        for name in src.namelist():
            if name == 'META-INF/mods.toml' or (name.endswith('.class') and name[:-6].split('$')[0] in classes):
                selected.writestr(src.getinfo(name), src.read(name))
    for name in ('gtceu.yaml', 'gtlcore.yaml', 'gtladditions.yaml', 'gtmthings.yaml', 'ftbbackups2.json', 'ae2/common.json'):
        original = source / 'config' / name
        if original.is_file():
            shutil.copyfile(original, target / 'config' / name)
    (target / 'config/GTL-Enhancedcore/startup.properties').write_text(
        'replaceOriginalStructures=true\nenhanceOriginalMachines=true\nautoThreads=true\n'
        'backgroundThreads=0\nbuilderThreads=0\nmapRasterThreads=2\n', 'utf-8')
    for name in ('kubejs/startup_scripts', 'kubejs/server_scripts', 'kubejs/data', 'defaultconfigs'):
        original = source / name
        if original.is_dir():
            shutil.copytree(original, target / name, ignore=shutil.ignore_patterns('.cache', 'logs'))
    shutil.copyfile(fixture / 'eula.txt', target / 'eula.txt')
    (target / 'lategame.marker').write_text('isolated dedicated load test\n', 'ascii')
    configure(target)
    inputs.sort(key=lambda item: item['source'])
    receipt = dict(target=str(target), inputs=inputs, libraries=len(libraries), sourceWorldRead=False,
                   sourceHelperSha256=sha256(args.helper),
                   launchArgsSha256=sha256(target / 'forge.args'), helperSha256=sha256(target / 'mods/lategame-audit.jar'))
    (target / 'runtime.json').write_text(json.dumps(receipt, indent=2), 'utf-8')
    return receipt


def run_server(args, target, result_path, receipt):
    check_root(target)
    ensure((target / 'lategame.marker').is_file() and receipt['target'] == str(target), '不是隔离测试目录')
    ensure(not result_path.exists() and result_path.resolve() == result_path and result_path.parent == target.parent,
           '运行结果目录必须独立且未使用')
    result_path.mkdir()
    mods = target / 'mods'
    active = list(mods.glob('GTL-Enhancedcore-*.jar'))
    ensure(len(active) == 1 and active[0].samefile(args.core), '待测增强核心不一致')
    ensure(sha256(mods / 'lategame-audit.jar') == receipt['helperSha256']
           and sha256(args.helper) == receipt.get('sourceHelperSha256', receipt['helperSha256'])
           and sha256(target / 'forge.args') == receipt['launchArgsSha256'], '测试工具或启动参数已变化')
    for entry in receipt['inputs']:
        ensure(sha256(mods / Path(entry['source']).name) == entry['sha256'], '压测依赖已变化')
    ensure(len(list(mods.glob('*.jar'))) == len(receipt['inputs']) + 2, '出现额外模组')
    configure(target)
    with socket.socket() as sock:
        sock.bind(('127.0.0.1', 0))
        port = sock.getsockname()[1]
    world = 'load-' + str(time.time_ns() // 1_000_000)
    ensure(not (target / world).exists(), '拒绝读取已有世界')
    props = (ROOT / 'tools/fixtures/audit/server.properties').read_text('utf-8').splitlines()
    props = [s for s in props if s.split('=', 1)[0] not in
             ('server-port', 'level-name', 'level-seed', 'max-players', 'white-list', 'enforce-whitelist')]
    for line in ['server-ip=127.0.0.1', 'enable-rcon=false', 'enable-query=false', 'level-type=minecraft:flat']:
        ensure(line in props, '专服测试配置不符')
    props.extend([f'server-port={port}', f'level-name={world}', 'level-seed=20261231', 'max-players=1',
                  'white-list=true', 'enforce-whitelist=true'])
    (target / 'server.properties').write_text('\n'.join(props) + '\n', 'ascii')
    master = 'soundCategory_master:0.0'
    (target / 'options.txt').write_text(master + '\n', 'ascii')
    record = dict(receipt, label=result_path.name, name=args.core.name, large=True, options={'soundCategory_master': '0.0'},
                  coreSha256=sha256(args.core), began=datetime.now().isoformat(), world=world, dedicated=True)
    inputs = result_path / 'inputs.json'
    inputs.write_text(json.dumps(record, indent=2), 'utf-8')
    config = profile(True)
    command = [args.java, '-Xms512M', '-Xmx' + config['heap'], '-Dfile.encoding=UTF-8', '-Djava.io.tmpdir=' + str(target / 'tmp'),
               '-Dgtl.enhancedcore.skipHardwareReport=true', config['property'], *config['jvm_args'],
               '-Dgtl.lategame.world=' + world, '-Djava.net.preferIPv4Stack=true', '-Dhttps.proxyHost=127.0.0.1',
               '-Dhttps.proxyPort=9', '-Dhttp.proxyHost=127.0.0.1', '-Dhttp.proxyPort=9', '@forge.args', 'nogui']
    env = dict(os.environ, TEMP=str(target / 'tmp'), TMP=str(target / 'tmp'))
    for name in ['JAVA_TOOL_OPTIONS', '_JAVA_OPTIONS', 'JDK_JAVA_OPTIONS']:
        env.pop(name, None)
    log = result_path / 'server.log'
    with log.open('w', encoding='utf-8') as output:
        ensure((target / 'options.txt').read_text('ascii').splitlines() == [master], '未静音')
        process = subprocess.Popen(command, cwd=target, env=env, stdin=subprocess.DEVNULL, stdout=output,
                                   stderr=subprocess.STDOUT, creationflags=subprocess.CREATE_NO_WINDOW)
        print('dedicated muted', process.pid, world, record['coreSha256'], record['helperSha256'], flush=True)
        record['exit'] = process.wait()
    record['ended'] = datetime.now().isoformat()
    record['endVolume'] = [s for s in (target / 'options.txt').read_text('utf-8').splitlines() if s.startswith('soundCategory_master:')]
    record['worldOpened'] = (target / world / 'level.dat').is_file()
    record['runtimeErrors'] = runtime_failure_signals(log)[:10]
    for name in ['late-results.json', 'late-series.json']:
        path = target / name
        if path.is_file() and path.stat().st_mtime >= inputs.stat().st_mtime:
            shutil.copyfile(path, result_path / name)
    inputs.write_text(json.dumps(record, indent=2), 'utf-8')
    report = result_path / 'late-results.json'
    checks = json.loads(report.read_bytes()) if report.exists() else {}
    passed = (record['exit'] == 0 and record['worldOpened'] and record['endVolume'] == [master]
              and not record['runtimeErrors'] and checks.get('status') == 'PASS' and checks.get('passed'))
    print('passed', bool(passed), 'exit', record['exit'], record['endVolume'], str(checks.get('errors', []))[:450])
    return 0 if passed else 1


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--name', required=True)
    parser.add_argument('--source', type=Path, required=True)
    parser.add_argument('--java', type=Path, default=DEFAULT_JAVA)
    parser.add_argument('--core', type=Path, required=True)
    parser.add_argument('--helper', type=Path, required=True)
    parser.add_argument('--archive', type=Path, required=True, help='增强版 4.3 服务端 RAR')
    parser.add_argument('--unrar', type=Path, default=Path('C:/Program Files/WinRAR/UnRAR.exe'))
    args = parser.parse_args()
    if not re.fullmatch(r'[A-Za-z0-9_-]{1,60}', args.name):
        parser.error('请提供未使用的测试名称')
    for name in ['core', 'helper', 'java', 'archive', 'unrar']:
        setattr(args, name, getattr(args, name).resolve(strict=True))
    root = ROOT / '_work' / (date.today().strftime('%Y%m%d') + '-lategame-' + args.name)
    ensure(not root.exists(), '请换一个测试名称')
    receipt = prepare(args, root / 'dedicated')
    return run_server(args, root / 'dedicated', root / 'measurement', receipt)


if __name__ == '__main__':
    raise SystemExit(main())
