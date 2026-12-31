"""Offline validation for the GTL machine history. Does not start Minecraft or deploy.

  python -B tools/fault_history_audit.py --logic
  python -B tools/fault_history_audit.py --jar <candidate.jar>
  python -B tools/fault_history_audit.py --prepare [--probe]
  python -B tools/fault_history_audit.py --samples <off.txt> <idle.txt> <detail.txt>

Compile both generated fixtures instead of their namesakes, together with the other
OrderTrace*Checks, FaultHistory*Checks, ParallelCheck*Checks and IvNativeFixture.
Use only a fresh, isolated, muted audit client under _work with trace.marker. Check
soundCategory_master:0.0 after regenerating options and immediately before launch.
-Dgtl.trace.check=fieldfaultlinked<N>, fieldfaultreject<N>, fieldfaultfixed<N> (mold),
fieldfaultfixedcircuit<N> (programmed circuit),
fieldfaultfluid<N>, fieldfaultdelivery<N>, fieldfaultreserve<N>. Use fieldfaultreloadlinked<N> only to
reopen that numbered test world. The delivery run uses ordinary AE energy cells.
For the two-player permission check, use the OrderTrace loopback fixture with
fieldnet03<N>, two muted non-OP clients (OrderCheck and TraceGuest), and a fresh
server world. Clients must be in client/ and observer/, server in dedicated/,
under the same scratch directory. Use a private port in <run>.port, 127.0.0.1 only.
For timing only, substitute the files in perf-src for the matching main sources,
adding FaultTiming.java. Run fieldfaultperf0<N>, fieldfaultperf1<N>, fieldfaultperf2<N>
on the same instrumented candidate, with -Dgtl.enhancedcore.memoryAuditProductionTicks=true.
Keep test classes and timing hooks out of release artifacts.
"""
import argparse
from collections import Counter
import csv
from datetime import datetime
import json
import math
from pathlib import Path
import re
import statistics
import subprocess
from zipfile import ZipFile

ROOT = Path(__file__).resolve().parents[1]
PKG = 'com/gtl/enhancedcore/'
JAVA = ROOT / 'src/main/java' / PKG
AUDIT = ROOT / 'src/audit/java' / PKG
FIXTURE = AUDIT / 'audit'
HISTORY = 'common/faulthistory/'
PREFIX = 'gtl_enhancedcore.fault_history.'


def output(kind):
    now = datetime.now()
    dest = ROOT / '_work' / f'{now:%Y%m%d}-生产诊断-03' / f'{kind}-{now:%H%M%S-%f}'
    if dest.resolve() != dest or dest.exists():
        raise ValueError(dest)
    dest.mkdir(parents=True)
    return dest


def logic():
    dest = output('logic')
    files = [JAVA / HISTORY / f'{name}.java' for name in ('FaultClock', 'FaultLedger')]
    files.append(AUDIT / HISTORY / 'FaultLedgerChecks.java')
    subprocess.run(['javac', '-proc:none', '-encoding', 'UTF-8', '-d', dest, *files], check=True)
    subprocess.run(['java', '-cp', dest, 'com.gtl.enhancedcore.common.faulthistory.FaultLedgerChecks'], check=True)


def jar(path):
    with ZipFile(path) as z:
        names = set(z.namelist())
        if len(names) != len(z.namelist()) or any('FaultTiming' in n or '/audit/' in n for n in names):
            raise ValueError('Duplicate entries or developer-only instrumentation')
        mix = json.loads(z.read('gtl_enhancedcore.mixins.json'))
        entries = mix['mixins'] + mix['client']
        if len(entries) != len(set(entries)):
            raise ValueError('More than one registration for a Mixin')
        for p in (JAVA / 'mixin/faulthistory').glob('*.java'):
            key = 'faulthistory.' + p.stem
            if key not in mix['mixins'] or entries.count(key) != 1:
                raise ValueError(key)
        for key in entries:
            if PKG + 'mixin/' + key.replace('.', '/') + '.class' not in names:
                raise ValueError(key)
        shared = tuple(PKG + path for path in (HISTORY, 'mixin/faulthistory/', 'common/grid/FaultGrid',
                                              'common/ordertrace/FaultTargets', 'common/parallelcheck/FaultShortage'))
        for name in names:
            if not name.startswith(shared) or not name.endswith('.class'):
                continue
            bytecode = z.read(name)
            # The two LDLib widgets use client-only drawing methods. No observer,
            # network query, ledger or mixin is allowed to resolve a client class.
            if any(symbol in bytecode for symbol in (b'/client/', b'mezz/jei', b'/Minecraft;')):
                if name.split('/')[-1] not in ('FaultPanel.class', 'FaultTab.class') or b'OnlyIn;' not in bytecode:
                    raise ValueError('Physical client dependency in ' + name)
        paths = ['common/faulthistory', 'client/faulthistory']
        for directory in paths:
            for p in (JAVA / directory).glob('*.java'):
                z.getinfo(PKG + directory + '/' + p.stem + '.class')
        for name, symbol in (
            ('common/production/ProductionNetwork', b'FaultSession'),
            ('common/production/ProductionNetwork', b'DistExecutor'),
            ('common/production/ProductionNetwork$Op', b'HISTORY'),
            ('client/production/ProductionScreen', b'FaultView'),
            ('common/production/ProductionMeter$Sample', b'FaultSignals'),
            ('common/parallelcheck/ParallelEvents', b'FaultSignals'),
            (HISTORY + 'FaultPeers', b'snapshotForJob'),
            (HISTORY + 'FaultSignals', b'FaultLedger$JobRef'),
            (HISTORY + 'FaultLedger$Device', b'loseLive'),
            ('common/ordertrace/FaultTargets', b'retained'),
            ('common/parallelcheck/FaultShortage', b'ParallelRecord'),
            ('common/grid/GridGuard', b'FaultSignals'),
            ('common/grid/GridFlow', b'FaultSignals'),
            ('common/grid/HatchHooks', b'FaultSignals'),
            ('mixin/gtlcore/NativeBatchSettlementMixin', b'FaultSignals'),
            ('common/recipe/iv/IvCancellation', b'FaultSignals'),
            ('common/recipe/iv/IvBufferState', b'FaultSignals'),
            ('common/recipe/iv/IvBufferTransfer', b'FaultSignals'),
        ):
            if symbol not in z.read(PKG + name + '.class'):
                raise ValueError(name)
        for name in ('common/production/ProductionMeter$Sample', HISTORY + 'FaultSignals',
                     HISTORY + 'FaultPeers', 'common/parallelcheck/ParallelCheckAccess'):
            if b'(Ljava/lang/Object;Ljava/lang/String;)V' not in z.read(PKG + name + '.class'):
                raise ValueError('Missing shared meter state in ' + name)
        languages = []
        for lang in ('zh_cn', 'en_us'):
            name = 'assets/gtl_enhancedcore/lang/' + lang + '.json'
            pairs = json.loads(z.read(name), object_pairs_hook=list)
            rows = {k: v for k, v in pairs if k.startswith(PREFIX)}
            source = json.loads((ROOT / 'src/main/resources' / name).read_bytes())
            if len(rows) != sum(k.startswith(PREFIX) for k, _ in pairs) or not rows or rows != {
                    k: v for k, v in source.items() if k.startswith(PREFIX)}:
                raise ValueError(name)
            languages.append({k: Counter(re.findall(r'%[\d$]*s', v)) for k, v in rows.items()})
        if languages[0] != languages[1]:
            raise ValueError('Missing labels or placeholder mismatch')
        print('PASS history hooks, mixins and', len(languages[0]), 'paired labels')


def swap(s, old, new, count=1):
    if s.count(old) != count:
        raise ValueError('Review this hook in the current source: ' + old)
    return s.replace(old, new)


def fixtures():
    logical = 'FaultHistoryDeliveryChecks.RUNNING'
    energy = '(' + logical + '?AEBlocks.ENERGY_CELL:AEBlocks.CREATIVE_ENERGY_CELL).block()'
    original = (FIXTURE / 'OrderTraceChecks.java').read_text('utf8')
    for before, after in (
        ('OrderTraceMachineChecks.server(player, service, source)', 'FaultHistoryChecks.server(player, service, source)'),
        ('OrderTraceMachineChecks.client(mc)', 'FaultHistoryChecks.client(mc)'),
        ('if (!RUN.isEmpty()) {', 'if (!RUN.isEmpty()) {\n            if (!NET) FaultHistoryChecks.init();'),
        ('OrderTraceLinkChecks.client(mc);', 'FaultHistoryNetClientChecks.client(mc);'),
        ('if (NET && phase==1 &&',
         'if (NET && phase==2 && mc.level==null) { mc.stop(); return; }\n            if (NET && phase==1 &&'),
        ('OrderTraceMachineChecks.reject(key)', 'OrderTraceMachineChecks.reject(key) || FaultHistoryOutputChecks.hold(key)'),
        ('if (MACHINES) OrderTraceMachineChecks.build(player);',
         'if (MACHINES) { OrderTraceMachineChecks.build(player); FaultHistoryFluidChecks.build(player); }'),
        ('if (mode == Actionable.MODULATE) stock.merge(key, amount, Long::sum);',
         'amount=FaultHistoryFluidChecks.limit(key,amount,mode); if (mode == Actionable.MODULATE) stock.merge(key, amount, Long::sum);'),
        ('AEBlocks.CREATIVE_ENERGY_CELL.block()', energy),
        ('RUN.startsWith("fieldreload")', 'FaultHistoryReloadChecks.RELOAD_TEST'),
        ('RUN.replaceFirst("fieldreload", "fieldpersist")', 'RUN.replaceFirst("fieldfaultreload", "fieldfault")'),
        ('fresh.matches("fieldpersist[0-9]+")', 'fresh.matches("fieldfaultlinked[0-9]+")'),
        ('OrderTraceMachineChecks.reload(player);', 'FaultHistoryReloadChecks.server(player);'),
    ):
        original = swap(original, before, after)
    original, n = re.subn(r'require\(\+\+ticks < .*?, "timeout step=', 'require(++ticks < 21600, "timeout step=', original)
    if n != 1:
        raise ValueError('Review the order fixture timeout')
    start = original.index('                    var old = Files.readAllLines')
    stop = original.index('                    phase=1;', start)
    original = original[:start] + '''                    var old = Files.readAllLines(dir.resolve(fresh+".txt")).stream().filter(l -> l.contains("cut 0 task="))
                            .findFirst().orElseThrow();
                    OrderTraceMachineChecks.persisted=UUID.fromString(old.split("task=")[1].split(" ")[0]);
                    require(Files.isRegularFile(save.resolve("data/gtl_enhancedcore_fault_history.dat")), "own history only");
                    record("restarting our isolated world " + fresh);
''' + original[stop:]
    machines = (FIXTURE / 'OrderTraceMachineChecks.java').read_text('utf8')
    for before, after in (
        ('var a=rec.inputs.get(ItemRecipeCapability.CAP);',
         'var a=rec.inputs.get(ItemRecipeCapability.CAP); '
         'if(FIXED && a!=null && a.size()==2 && a.getFirst().chance==0)a=List.of(a.get(1),a.getFirst());'),
        ('rec.duration<60||', 'rec.duration<(FIXED?1:60)||'),
        ('rec.id.toString().length()>60', 'rec.id.toString().length()>(FIXED?128:60)'),
        ('rec.inputs.get(ItemRecipeCapability.CAP).getFirst().content',
         'rec.inputs.get(ItemRecipeCapability.CAP).get(FaultHistoryOutputChecks.consumed(rec)).content'),
        ('rec.inputs.get(ItemRecipeCapability.CAP).get(1).content',
         'rec.inputs.get(ItemRecipeCapability.CAP).get(1-FaultHistoryOutputChecks.consumed(rec)).content'),
        ('if(FIXED && (!rec.id.getPath().startsWith("extruder/") || a.get(1).chance!=0))continue;',
         'if(FIXED && a.get(1).chance!=0)continue;'),
        ('for(var rec:opts){', 'FaultHistoryOutputChecks.preferMold(opts); for(var rec:opts){'),
        ('"gtceu:iv_energy_input_hatch"', '(FaultHistoryGridChecks.RUNNING&&i==0?'
         '"gtladditions:wireless_energy_network_input_terminal":'
         'FaultHistoryFluidChecks.RUNNING?"gtceu:luv_energy_input_hatch":"gtceu:iv_energy_input_hatch")'),
        ('var def=(MultiblockMachineDefinition)GTRegistries.MACHINES.get(GTLEnhancedcore.id("plasma_machine_tool"));',
         'boolean cryo=FaultHistoryFluidChecks.RUNNING||FaultHistoryDeliveryChecks.RUNNING;if(cryo && i>0)break; '
         'var def=(MultiblockMachineDefinition)GTRegistries.MACHINES.get(GTLEnhancedcore.id(cryo?"hadron_catalytic_refinery":"plasma_machine_tool"));'),
    ):
        machines = swap(machines, before, after)
    machines = swap(machines, 'AEBlocks.CREATIVE_ENERGY_CELL.block()', energy, 2)
    return {'OrderTraceChecks.java': original, 'OrderTraceMachineChecks.java': machines}


def timed(s, method, index, skip=False):
    start = s.index('{', s.index(method)) + 1
    end, depth = start, 1
    while depth:
        depth += int(s[end] == '{') - int(s[end] == '}')
        end += 1
    skip_disabled = 'if(!FaultRuntime.enabled)return; ' if skip else ''
    return (s[:start] + '\n        ' + skip_disabled + 'long probe03=System.nanoTime(); try{' + s[start:end-1] +
            '} finally {FaultTiming.add(' + str(index) + ', System.nanoTime()-probe03);}\n    ' + s[end-1:])


def probes():
    result = {'FaultTiming.java': (AUDIT / HISTORY / 'FaultTiming.java').read_text('utf8')}
    for name in ('FaultRuntime', 'FaultQueue', 'FaultSignals', 'ProductionNetwork', 'ProductionScreen'):
        directory = HISTORY if name.startswith('Fault') else ('common' if name == 'ProductionNetwork' else 'client') + '/production'
        s = (JAVA / directory / (name + '.java')).read_text('utf8')
        if name == 'FaultRuntime':
            s = swap(s, 'server = event.getServer();',
                     'enabled = !System.getProperty("gtl.trace.check", "").contains("perf0"); if(!enabled)return;\n        server = event.getServer();')
            s = timed(s, 'void tick(TickEvent.ServerTickEvent event)', 4, True)
        elif name == 'FaultQueue':
            s = swap(s, 'if (render) {', 'FaultTiming.step(); if (render) {')
            s = timed(s, 'static void service(', 3)
        elif name == 'FaultSignals':
            for method in re.findall(r'public static void (\w+)\(', s):
                if method != 'meter':
                    failures = method in ('waiting', 'transfer', 'refund', 'reserve')
                    s = timed(s, 'void ' + method + '(', int(failures), True)
        elif name == 'ProductionNetwork':
            hook = 'com.gtl.enhancedcore.common.faulthistory.FaultTiming'
            s = swap(s, 'b.writeUUID(v.id);', 'int byte0=b.writerIndex();b.writeUUID(v.id);', 2)
            s = swap(s, 'b.writeInt(v.priority);', 'b.writeInt(v.priority);' + hook + '.packet(v.op==Op.HISTORY?0:2,b.writerIndex()-byte0);')
            s = swap(s, 'b.writeNbt(v.data);', 'b.writeNbt(v.data);' + hook + '.packet(v.kind.equals("history")?1:3,b.writerIndex()-byte0);')
            s = timed(s, 'private static void handle(ServerPlayer p,Request r)', 2)
            s = swap(s, 'FaultTiming.add(2,', 'if(r.op==Op.HISTORY)' + hook + '.add(2,')
        else:
            at = s.index('{', s.index('void tick()')) + 1
            s = s[:at] + 'if(Boolean.getBoolean("gtl.fault.silentClient"))return;' + s[at:]
        result[name + '.java'] = s
    return result


def prepare(probe):
    values = fixtures()
    perf = probes() if probe else {}
    dest = output('fixtures')
    for name, text in values.items():
        (dest / name).write_text(text, 'utf8')
    if perf:
        directory = dest / 'perf-src'
        directory.mkdir()
        for name, text in perf.items():
            (directory / name).write_text(text, 'utf8')
    print(dest)


def stats(points, divisor=1000):
    ordered = sorted(points)
    if not ordered:
        return None
    return [round(v / divisor, 3) for v in
            (statistics.fmean(ordered), ordered[math.ceil(.95 * len(ordered)) - 1], ordered[-1])]


def results(path, mode):
    text = path.read_text('utf8')
    if 'PASS performance sample' not in text or 'FAIL' in text or f'perf mode={mode} ' not in text:
        raise ValueError('Incomplete or wrong mode ' + str(path))

    def load(suffix):
        with path.with_name(path.stem + suffix + '.csv').open(encoding='utf8', newline='') as f:
            return [{k: int(v) for k, v in row.items()} for row in csv.DictReader(f)]

    ticks = [r for r in load('-ticks') if 0 <= r['n'] < 1600]
    frames = load('-frames')
    seconds = sum(t['elapsed'] for t in ticks) / 1e9
    if ([t['n'] for t in ticks] != list(range(1600)) or seconds < 60
            or any(t['exceptions'] or t['hReplyMax'] > 16384 or t['hReqMax'] > 61
                   or not 0 <= t['queueSteps'] <= 24 for t in ticks)):
        raise ValueError('Sampling window, callback or history packet limit failed')
    if 'after close queue=0 ranks=0 sessions=0 caughtFailures=0' not in text:
        raise ValueError('Session release failed')
    if mode == 2:
        first = re.search(r'first page clickToVisibleNs=(\d+) frameNs=(\d+)', text)
        if not first or not all(int(t) > 0 for t in first.groups()):
            raise ValueError('Missing first visible page')
        print('opening ms (click to visible, frame)', [round(int(t) / 1e6, 3) for t in first.groups()])
        if ('PASS old order ended' not in text or not re.search(r'expired \d+ queue=0 rank=0 sessions=0', text)
                or not any(t['hReply'] for t in ticks)):
            raise ValueError('CPU reuse, expiry or detail traffic missing')
    elif any(t['hReply'] or t['hReq'] for t in ticks):
        raise ValueError('Unexpected history traffic')
    print(path.name, round(seconds, 2), 'seconds, mean / P95 / max')
    for label, keys in (('events', ('advance', 'failures')),
                        ('total', ('advance', 'failures', 'runtime', 'network', 'queue')),
                        ('queue', ('queue',))):
        print(label, 'us/tick', stats(sum(t[k] for k in keys) for t in ticks))
    print('active detail queue us/tick', stats(t['queue'] for t in ticks if t['queueSteps'] and t['n'] < 1240))
    for label, start, end in [('normal', 120, 300), ('retry', 320, 450), ('rank', 1240, 1550)]:
        print(label, 'event us/tick', stats(t['advance'] + t['failures'] for t in ticks if start <= t['n'] < end))
    print('queue ticks over 300 us', sum(t['queue'] > 300000 for t in ticks))
    for name in ('hReq', 'hReply'):
        print(name, 'packets/s', round(sum(t[name] for t in ticks) / seconds, 3),
              'bytes/s', round(sum(t[name + 'B'] for t in ticks) / seconds, 3),
              'largest', max(t[name + 'Max'] for t in ticks))
    for label, begin, end in (('still', 0, 620), ('scroll', 620, 1240)):
        times = [f['frame'] for f in frames if begin <= f['n'] < end]
        if not times:
            raise ValueError('No frames in ' + label)
        print(label, len(times), 'frames, ms', stats(times, 1e6))
    print('peaks', {k: max(t[k] for t in ticks) for k in
                    ('devices', 'active', 'archived', 'spans', 'cost', 'waiting', 'ranking', 'productionSessions')})
    for line in text.splitlines():
        if any(key in line for key in ('steady elapsedMs=', 'cancel operations=', 'after close queue=', 'expired ', 'PASS ')):
            print(line)
    item = re.search(r'jobs=.*?EU=\[[^]]*\]', text)[0]
    returned = re.search(r'cancel operations=.*', text)[0]
    stock = tuple(sorted(re.search(r' stock=\{([^}]+)\} scrolls=', text)[1].split(', ')))
    return item, returned, stock


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--logic', action='store_true')
    parser.add_argument('--jar', type=Path)
    parser.add_argument('--prepare', action='store_true')
    parser.add_argument('--probe', action='store_true')
    parser.add_argument('--samples', type=Path, nargs=3)
    opt = parser.parse_args()
    if opt.probe and not opt.prepare:
        parser.error('--probe requires --prepare')
    if not any((opt.logic, opt.jar, opt.prepare, opt.samples)):
        parser.print_help()
    if opt.logic:
        logic()
    if opt.jar:
        jar(opt.jar)
    if opt.prepare:
        prepare(opt.probe)
    if opt.samples and len({results(p, mode) for mode, p in enumerate(opt.samples)}) != 1:
        raise ValueError('Different delivery, EU, refund or final storage')
