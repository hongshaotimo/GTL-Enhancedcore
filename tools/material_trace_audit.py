"""Offline material diagnostics checks. Never opens a world, deploys a jar, or changes the game.

python -B tools/material_trace_audit.py --logic
python -B tools/material_trace_audit.py --jar <candidate>
python -B tools/material_trace_audit.py --prepare [--probe]
python -B tools/material_trace_audit.py --samples <disabled.txt> <idle.txt> <detail.txt>

For a real run build the generated *Checks.java instead of the two matching order fixtures,
alongside the remaining OrderTrace*Checks.java and Material*Checks.java except for the unrelated
MaterialSharingChecks and MaterialTransferChecks (shader resource tests). For profiling only,
overlay generated probe sources when compiling the isolated core. Do not ship this overlay.
"""
import argparse
from datetime import date
from hashlib import sha256
import json
from pathlib import Path
import re
import subprocess
import tempfile
import zipfile


ROOT = Path(__file__).resolve().parents[1]
MAIN = ROOT / 'src/main'
BASE = 'com/gtl/enhancedcore/'
JAVA = MAIN / 'java' / BASE
MATERIAL = JAVA / 'common/materialtrace'
AUDIT = ROOT / 'src/audit/java' / BASE / 'audit'
MIXINS = 'gtl_enhancedcore.mixins.json'
KEY = 'gtl_enhancedcore.material_trace.'


def strings(load):
    def translation(lang):
        data = json.loads(load(f'assets/gtl_enhancedcore/lang/{lang}.json'))
        return {k[len(KEY):]: v for k, v in data.items() if k.startswith(KEY)}
    zh, en = translation('zh_cn'), translation('en_us')
    assert zh.keys() == en.keys(), zh.keys() ^ en.keys()
    for k, value in zh.items():
        assert en[k] and value and en[k].count('%s') == value.count('%s'), k
    return zh, en


def verify(path=None, probe=False):
    load = lambda f: (MAIN / 'resources' / f).read_bytes()
    labels = strings(load)
    entries = json.loads(load(MIXINS))
    mixins = {}
    for side in ('mixins', 'client'):
        mixins[side] = [name for name in entries[side] if name.startswith('materialtrace.')]
        assert len(set(mixins[side])) == len(mixins[side]) == 3
        for name in mixins[side]:
            assert name.startswith('materialtrace.client.') == (side == 'client')
    refs = set()
    for source in (MATERIAL, JAVA / 'client/materialtrace', JAVA / 'mixin/materialtrace'):
        for f in source.rglob('*.java'):
            text = f.read_text('utf-8')
            refs.update(re.findall(r'\btr\("(\w+)"', text))
            if source == MATERIAL or 'client' not in f.relative_to(JAVA).parts:
                assert not re.search(r'\b(net\.minecraft\.client|mezz\.jei)\.', text), f
    missing = refs - labels[0].keys()
    assert not missing, missing
    print(f'{len(labels[0])} bilingual keys, {len(refs)} literal references, client/common split, 6 mixins')
    if path is None:
        return
    with zipfile.ZipFile(path) as jar:
        values = strings(jar.read)
        assert labels == values, 'packaged translation mismatch'
        packaged = json.loads(jar.read(MIXINS))
        members = set(jar.namelist())
        for side, names in mixins.items():
            for name in names:
                assert packaged[side].count(name) == 1, name
                assert BASE + 'mixin/' + name.replace('.', '/') + '.class' in members, name
        for package in ('common/materialtrace', 'client/materialtrace', 'common/productiondiag'):
            for f in (JAVA / package).glob('*.java'):
                assert BASE + package + '/' + f.stem + '.class' in members, f
        for k in members:
            if k.startswith(BASE + 'common/materialtrace/') and k.endswith('.class'):
                raw = jar.read(k)
                assert b'net/minecraft/client/' not in raw and b'mezz/jei/' not in raw, k
        assert (BASE + 'common/materialtrace/MaterialProbe.class' in members) == probe
        assert not any(k.startswith(BASE + 'audit/') for k in members), 'audit code in core'
        # A mixed build with only the UUID overload cannot separate equal task IDs from two buffers.
        actual_job = f'(Ljava/lang/Object;L{BASE}common/recipe/iv/IvJob;Ljava/util/Map;)V'.encode()
        for owner in ('common/production/ProductionMeter', 'common/recipe/iv/IvNativeEngine',
                      'common/recipe/iv/IvRecipeLogic'):
            body = jar.read(BASE + owner + '.class')
            assert b'consumed' in body and actual_job in body, (owner, 'IvJob consumption callback')
        for owner, target in [('common/ordertrace/DispatchBook','MaterialEvents'),
                              ('common/recipe/iv/IvJob','MaterialEvents'),
                              ('common/recipe/iv/IvCancellation','MaterialEvents'),
                              ('common/recipe/iv/IvBufferState','MaterialEvents'),
                              ('common/production/StockControl$Context','MaterialEvents'),
                              ('common/production/OrdinaryEvents$Rolled','MaterialEvents'),
                              ('mixin/materialtrace/CpuSubmitMixin','MaterialEvents'),
                              ('mixin/materialtrace/RootStorageMixin','MaterialEvents'),
                              ('common/production/OrdinaryEvents','MaterialEvents'),
                              ('mixin/production/OutputMeterMixin','MaterialEvents'),
                              ('common/ordertrace/TraceCpu','canReadMaterialPending'),
                              ('common/ordertrace/MaterialOrders','selectOrder'),
                              ('client/ordertrace/TraceClient','MaterialClient'),
                              ('common/production/ProductionMeter','MaterialEvents'),
                              ('common/ordertrace/TraceSessions','MaterialSessions'),
                              ('client/ordertrace/TracePanel','MaterialClient'),
                              ('common/materialtrace/MaterialDetails','ParallelCheckAccess'),
                              ('common/materialtrace/MaterialDetails','FaultHistoryAccess')]:
            assert target.encode() in jar.read(BASE + owner + '.class'), (owner, target)
    digest = sha256()
    with path.open('rb') as f:
        for chunk in iter(lambda: f.read(1024 * 1024), b''):
            digest.update(chunk)
    print(f'Checked class hooks in {path.name} {digest.hexdigest()} probe={probe}')


def replace_once(text, old, new):
    if text.count(old) != 1:
        raise ValueError(f'Fixture changed at {old!r}')
    return text.replace(old, new)


def instrument(code, method):
    # Timers around event boundaries only. The IO loop has its own two aggregate timers.
    start = code.index('public static void ' + method + '(')
    begin = code.index('{', start) + 1
    end = code.index('\n    }', begin)
    original = code[begin:end]
    gate = '\n        if (MaterialProbe.OFF) return;\n'
    if method != 'transferred':
        counter = 'deferred' if method == 'tick' else 'direct'
        original = ('        long measured = System.nanoTime();\n        try {' + original +
                    '\n        } finally { MaterialProbe.' + counter +
                    ' += System.nanoTime() - measured; MaterialProbe.callbacks++; }')
    return code[:begin] + gate + original + code[end:]


def prepare(probe):
    dest = output('material-fixture-')
    print(dest)
    for name in ('OrderTraceChecks', 'OrderTraceMachineChecks'):
        text = (AUDIT / (name + '.java')).read_text('utf-8')
        if name == 'OrderTraceChecks':
            text = replace_once(text, 'OrderTraceMachineChecks.client(', 'MaterialGameChecks.client(')
            text = replace_once(text, 'if (NET && !OrderTraceLinkChecks.ready(player))',
                                'if (NET && ticks==0 && !OrderTraceLinkChecks.ready(player))')
            text = replace_once(text, 'OrderTraceLinkChecks.client(mc);', 'MaterialNetChecks.client(mc);')
            text = replace_once(text, 'OrderTraceMachineChecks.server(player, service, source);',
                                'if (NET) MaterialNetChecks.server(player, service, source); '
                                'else MaterialGameChecks.server(player, service, source);')
            text = replace_once(text, '? 3500 : 1200', '? 17000 : 17000')
        else:
            text = replace_once(text, 'String part=pos.equals(ctrl.east(2))?',
                                'String part=RUN.contains("passive") && i==1 && pos.equals(ctrl.east())?'
                                '"gtl_enhancedcore:me_passive_production_hatch":pos.equals(ctrl.east(2))?')
            text = replace_once(text, 'var edge=buffers[i].getPos().relative(facing);',
                                'var edge=buffers[i].getPos().relative(facing); '
                                'if(i==1 && RUN.contains("passive")) cable(level,edge.west());')
            text = replace_once(text, 'outputs.add(product);amounts.add(quantity);',
                                'outputs.add(product);amounts.add(quantity); '
                                'if(RUN.contains("passive") && outputs.size()==1) MaterialPassiveChecks.recipe=rec;')
        (dest / (name + '.java')).write_text(text, 'utf-8')
    if not probe:
        return
    dest = dest / 'probe'
    dest.mkdir()
    methods = {'MaterialEvents': ['accepted', 'retired', 'consumed', 'completed', 'delivered', 'transferred'],
               'MaterialSessions': ['tick']}
    for cls, names in methods.items():
        text = (MATERIAL / (cls + '.java')).read_text('utf-8')
        for method in names:
            text = instrument(text, method)
        (dest / (cls + '.java')).write_text(text, 'utf-8')
    text = (MATERIAL / 'MaterialNetwork.java').read_text('utf-8')
    text = replace_once(text, 'static long packets, bytes;',
                        'static long packets, bytes, peak, uplink, requestBytes, requestPeak;')
    text = replace_once(text, 'var rate = rates.computeIfAbsent',
                        'uplink++; requestBytes+=data.length; requestPeak=Math.max(requestPeak,data.length); '
                        'var rate = rates.computeIfAbsent')
    text = replace_once(text, 'bytes += packet.length;',
                        'bytes += packet.length; peak = Math.max(peak, packet.length);')
    (dest / 'MaterialNetwork.java').write_text(text, 'utf-8')
    mixins = JAVA / 'mixin/materialtrace/client'
    off = 'com.gtl.enhancedcore.common.materialtrace.MaterialProbe.OFF'
    for name, old, guard in [('TerminalEntryMixin', 'addToLeftToolbar(', f'if (!{off}) '),
                             ('StorageHintMixin', 'var lines = new ArrayList<>(original);', f'if ({off}) return original; ')]:
        source = (mixins / (name + '.java')).read_text('utf-8')
        (dest / (name + '.java')).write_text(replace_once(source, old, guard + old), 'utf-8')
    template = ROOT / 'src/audit/fixtures/materialtrace/MaterialProbe.java.in'
    (dest / 'MaterialProbe.java').write_bytes(template.read_bytes())


def output(prefix):
    base = ROOT / '_work'
    assert base.resolve() == base
    base = base / (date.today().strftime('%Y%m%d') + '-生产诊断-01')
    assert base.resolve() == base
    base.mkdir(parents=True, exist_ok=True)
    return Path(tempfile.mkdtemp(prefix=prefix, dir=base))


def sample(path, mode):
    """Break out measurement intervals. Compare energy at fixed operation counts only."""
    text = path.read_text('utf-8')
    assert f'PASS performance mode={mode}' in text and 'FAIL' not in text, path
    measurement = re.search(
        r'elapsed_ns=(\d+) packets=(\d+) bytes=(\d+) requests=(\d+) request_bytes=(\d+) high=(\[.*?\])', text)
    seconds = int(measurement[1]) / 1e9
    assert seconds >= 60, path
    packets = [int(measurement[i]) for i in range(2, 6)]
    peak = json.loads(measurement[6])
    end = json.loads(re.search(r'released=(\[.*?\])', text)[1])
    assert peak[10] <= 16384 and peak[13] <= 4096 and end[5:10] == [0] * 5
    assert end[3:5] == peak[3:5] and end[14] == 0 and end[16] <= 128, path
    if mode == 2:
        assert peak[5:7] == [1, 1] and peak[8:10] == [10, 9] and packets[0] >= 60
    else:
        assert peak[5:10] == [0] * 5 and not any(packets)
    metrics = {name: [int(n) for n in (count, avg, p95, maximum)]
               for name, count, avg, p95, maximum in re.findall(
                   r'^\d+ (.+?) ns N=(\d+) avg=(\d+) p95=(\d+) max=(\d+)', text, re.M)}
    for metric in ('job callbacks', '1024 non-target', '128 target', 'service', 'tick spacing'):
        assert metrics[metric][0] == 1240, (path, metric)
    for metric in ('JEI frames', 'scroll frames', 'stay frames'):
        assert metrics[metric][0] > 0, (path, metric)
    machines = sorted(re.findall(r'^\d+ ((?:settled|landmark)=.+)$', text, re.M))
    assert len(machines) == 4
    return dict(run=path.stem, seconds=seconds, packets=packets,
                per_second=[round(n / seconds, 3) for n in packets],
                first_ns=int(re.search(r'first fully drawn page frame ns=(\d+)', text)[1]),
                high=peak, release=end, metrics_ns=metrics, machine=machines)


def compare(samples):
    rows = [sample(path, index) for index, path in enumerate(samples)]
    for row in rows[1:]:
        assert row['machine'] == rows[0]['machine'], row['run']
    return dict(packets='s2c_count s2c_bytes c2s_count c2s_bytes',
                metrics_ns='N mean p95 max',
                high_and_release='callbacks_ns service_ns callbacks s2c_all s2c_bytes_all targets watches '
                                 'history_entries users waiting max_s2c_bytes c2s_all c2s_bytes_all '
                                 'max_c2s_bytes source_budget_bytes jvm_heap_used_bytes archived_hits',
                samples=rows)


def run_logic():
    dest = output('logic-check-')
    subprocess.run(['javac', '-encoding', 'UTF-8', '-proc:none', '--release', '21', '-d', dest,
                    MATERIAL / 'MaterialHistory.java', MATERIAL / 'StockTrend.java',
                    AUDIT / 'MaterialTraceChecks.java'], check=True)
    subprocess.run(['java', '-cp', dest, BASE.replace('/', '.') + 'audit.MaterialTraceChecks'], check=True)


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--logic', action='store_true')
    parser.add_argument('--prepare', action='store_true')
    parser.add_argument('--jar', type=Path)
    parser.add_argument('--probe', action='store_true', help='expected audit-only instrumentation')
    parser.add_argument('--samples', nargs=3, type=Path, metavar=('OFF', 'IDLE', 'DETAIL'))
    args = parser.parse_args()
    verify(args.jar, args.probe)
    if args.prepare:
        prepare(args.probe)
    if args.logic:
        run_logic()
    if args.samples:
        print(json.dumps(compare(args.samples), indent=2))
