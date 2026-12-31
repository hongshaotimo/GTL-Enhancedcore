"""Parallel admission diagnostics. These checks never launch the game or deploy a JAR.

  python -B tools/parallel_check_audit.py --logic
  python -B tools/parallel_check_audit.py --jar <release.jar> [--baseline <previous.jar>]
  python -B tools/parallel_check_audit.py --calculator <gtlcore.jar> --asm-classpath <asm+tree+analysis>
  python -B tools/parallel_check_audit.py --prepare [--probe]

Use the two generated order fixture files in place of their namesakes, together with
the other OrderTrace*Checks, ParallelCheck*Checks and IvNativeFixture. Use a fresh,
muted, isolated audit client and set gtl.trace.check to fieldparallelui<N> or
fieldparallelfuelcomplete<N>. For timing runs only, compile the generated
perf-src files in place of the corresponding main classes, and launch
fieldparallelperf0<N>, fieldparallelperf1<N> and fieldparallelperf2<N> on that same
build. The test log reports server nanoseconds, frame intervals and payload bytes
inside the existing LDLib envelope. Never deploy these diagnostic overlays.
Only for a disposable process, add -Dgtl.parallel.disposableChance=true for
the final, synthetic 50% output test. It seeds GT's RNG on the audit process
after all measurements and checks of the actual orders have finished.
ParallelDedicatedTest is a separate test mod for a physical Forge server. The
same explicit disposable flag enables a second trial on an empty test server
using GTL's uncached 37% roll and comparing all 256 outcomes and the next RNG
value. Shut down that server immediately after the audit. Never seed a live game.
"""
import argparse
from datetime import datetime
from hashlib import file_digest
import json
from pathlib import Path
import re
import subprocess
from zipfile import ZipFile


ROOT = Path(__file__).resolve().parents[1]
BASE = 'com/gtl/enhancedcore/'
JAVA = ROOT / 'src/main/java' / BASE
AUDIT = ROOT / 'src/audit/java' / BASE
FIXTURE = AUDIT / 'audit'
PC = JAVA / 'common/parallelcheck'
IV = JAVA / 'common/recipe/iv'
KEY = 'gtl_enhancedcore.parallel_check.'
MIXINS = 'gtl_enhancedcore.mixins.json'


def output(label):
    now = datetime.now()
    place = ROOT / '_work' / (now.strftime('%Y%m%d') + '-生产诊断-02') / (label + now.strftime('-%H%M%S-%f'))
    if place.resolve() != place:
        raise RuntimeError('Unsafe working directory')
    place.mkdir(parents=True, exist_ok=False)
    return place


def logic():
    files = [PC / (s + '.java') for s in ('ParallelWindow', 'ParallelDirectory', 'ParallelDecision', 'MaterialBound')]
    files += [IV / (s + '.java') for s in ('LongAllocation', 'IvPatternAdmission', 'FairBudget')]
    files.append(AUDIT / 'common/parallelcheck/ParallelExperiment.java')
    dest = output('experiment')
    subprocess.run(['javac', '-encoding', 'UTF-8', '-proc:none', '-d', dest, *files], check=True)
    subprocess.run(['java', '-Xmx256m', '-cp', dest, 'com.gtl.enhancedcore.common.parallelcheck.ParallelExperiment'],
                   check=True)


def unique(pairs):
    data = {}
    for key, value in pairs:
        if key.startswith(KEY) and key in data:
            raise ValueError('Duplicate translation ' + key)
        data[key] = value
    return data


def calculator(jar, classpath):
    import os
    dest = output('calculator')
    files = [PC / 'OrdinaryStockBinding.java', AUDIT / 'common/parallelcheck/ParallelStockProof.java']
    subprocess.run(['javac', '-encoding', 'UTF-8', '-proc:none', '-cp', classpath, '-d', dest, *files], check=True)
    subprocess.run(['java', '-cp', str(dest) + os.pathsep + classpath,
                    'com.gtl.enhancedcore.common.parallelcheck.ParallelStockProof', jar], check=True)


def check_baseline(before, after):
    """Prevent an incomplete checkout from dropping pre-existing compatibility gates.
    The incremental builder uses PreserveProductionPlugin.java for the exact method comparison.
    """
    plugin = BASE + 'common/performance/PerformanceMixinPlugin.class'
    old = before.read(plugin)
    new = after.read(plugin)
    for marker in (b'SubspacePreviewGate', b'SubspacePreviewCanceller', b'SubspaceFix1'):
        if marker in old:
            assert marker in new, ('Compatibility gate removed', marker)
    old_mixins = json.loads(before.read(MIXINS))
    new_mixins = json.loads(after.read(MIXINS))
    for side in ('mixins', 'client'):
        preserved = set(old_mixins[side])
        assert old_mixins[side] == [name for name in new_mixins[side] if name in preserved], side
        assert len(new_mixins[side]) == len(set(new_mixins[side])), ('Repeated mixin', side)
    for lang in ('zh_cn', 'en_us'):
        name = f'assets/gtl_enhancedcore/lang/{lang}.json'
        missing = json.loads(before.read(name)).keys() - json.loads(after.read(name)).keys()
        assert not missing, (lang, 'Baseline translations missing', sorted(missing)[:10])
    print('Baseline compatibility markers, mixin order and language keys preserved')


def verify(file, probe, baseline=None):
    def resource(name):
        return json.loads(z.read(name), object_pairs_hook=unique)

    with ZipFile(file) as z:
        if baseline is not None:
            with ZipFile(baseline) as prior:
                check_baseline(prior, z)
        names = set(z.namelist())
        assert len(names) == len(z.namelist()), 'Duplicate entries'
        assert not any(name.startswith(BASE + 'audit/') for name in names), 'Audit code in main JAR'
        assert (BASE + 'common/parallelcheck/ParallelTiming.class' in names) == probe, 'Unexpected timing probe'
        count = 0
        for side in ('common', 'client', 'mixin'):
            for source in (JAVA / side / 'parallelcheck').glob('*.java'):
                cls = BASE + side + '/parallelcheck/' + source.stem + '.class'
                assert cls in names, cls
                count += 1
                if side == 'common':
                    code = z.read(cls)
                    for reference in (b'net/minecraft/client/Minecraft', b'net/minecraft/client/gui/screens/Screen', b'mezz/jei/'):
                        assert reference not in code, (cls, reference)
        for name in ('common/ordertrace/ParallelTrace', 'common/productiondiag/DiagnosticQuery',
                     'common/materialtrace/MaterialTraceAccess', 'common/faulthistory/FaultHistoryAccess'):
            assert BASE + name + '.class' in names, name
        for name, symbol in {
            'common/performance/PerformanceMixinPlugin': b'OrdinaryStockBinding',
            'common/recipe/iv/IvNativeEngine': b'ParallelSignals',
            'common/recipe/iv/IvRecipeLogic': b'ParallelSignals',
            'common/recipe/iv/IvBuffers': b'ParallelSignals',
            'common/recipe/iv/IvMachineDisplay': b'ParallelTab',
            'common/ordertrace/DispatchBook': b'acceptingGoal',
            'common/ordertrace/TraceSessions': b'viewingTask',
            'common/production/OrdinaryEvents': b'measuredWork',
            'mixin/production/BatchMeterMixin': b'OrdinaryParallel',
        }.items():
            assert symbol in z.read(BASE + name + '.class'), (name, symbol)
        charge = b'(Ljava/lang/Object;Lcom/gtl/enhancedcore/common/recipe/iv/IvJob;Ljava/util/Map;)V'
        for name in ('production/ProductionMeter', 'recipe/iv/IvRecipeLogic', 'recipe/iv/IvNativeEngine'):
            assert charge in z.read(BASE + 'common/' + name + '.class'), ('Missing ticket overload', name)
        config = resource(MIXINS)
        for side, expected in {
            'mixins': {'OrdinaryInputsMixin', 'OrdinaryStockMixin', 'OrdinaryStartMixin', 'ParallelTabsMixin'},
            'client': {'TabAction', 'ParallelEntryMixin'},
        }.items():
            found = [s.split('.')[-1] for s in config[side] if s.startswith('parallelcheck.')]
            assert len(found) == len(expected) and set(found) == expected, (side, found)
        translations = []
        for lang in ('zh_cn', 'en_us'):
            name = f'assets/gtl_enhancedcore/lang/{lang}.json'
            def own(data):
                return {k[len(KEY):]: v for k, v in data.items() if k.startswith(KEY)}
            found = own(resource(name))
            assert found == own(json.loads((ROOT / 'src/main/resources' / name).read_bytes(), object_pairs_hook=unique))
            translations.append(found)
        zh, en = translations
        assert zh and zh.keys() == en.keys()
        for key in zh:
            assert zh[key] and en[key] and zh[key].count('%s') == en[key].count('%s'), key
        source = '\n'.join(f.read_text('utf8') for f in [*PC.glob('*.java'), *(JAVA / 'client/parallelcheck').glob('*.java')]
                           if f.name != 'FaultShortage.java')
        used = set(re.findall(r'\btr\("(\w+(?:\.\w+)*)"', source))
        for enum, prefix in [('Reason', 'reason.'), ('Supply', 'supply.'), ('Mode', 'mode.')]:
            names = re.search('enum ' + enum + r' \{([^;}]+)', source).group(1)
            used.update(prefix + n.lower() for n in re.findall('[A-Z][A-Z_]*', names))
        assert used <= zh.keys(), used - zh.keys()
    with file.open('rb') as src:
        print('PASS', file_digest(src, 'sha256').hexdigest(), count, 'sources, 6 mixins,', len(zh), 'language pairs')


def swap(source, old, new):
    if source.count(old) != 1:
        raise RuntimeError('Review the changed audit hook ' + old)
    return source.replace(old, new)


def prepare(probe):
    dest = output('fixtures')
    original = (FIXTURE / 'OrderTraceChecks.java').read_text('utf8')
    for before, after in (
        ('OrderTraceMachineChecks.server(player, service, source);', 'ParallelCheckClientChecks.server(player, service, source);'),
        ('OrderTraceMachineChecks.client(mc);', 'ParallelCheckClientChecks.client(mc);'),
        ('if (!RUN.isEmpty()) {', 'if (!RUN.isEmpty()) {\n            ParallelCheckClientChecks.init();'),
        ('if (MACHINES) OrderTraceMachineChecks.build(player);',
         'if (MACHINES) { OrderTraceMachineChecks.build(player); ParallelCheckFuelChecks.build(player); ParallelCheckOrdinaryChecks.build(player); }'),
    ):
        original = swap(original, before, after)
    original, n = re.subn(r'NET(?:\s*\|\|\s*RUN\.startsWith\("fieldlong"\))?\s*\?\s*3500\s*:\s*1200', 'NET?3500:16000', original)
    assert n == 1, 'Check the server-side fixture timeout'
    (dest / 'OrderTraceChecks.java').write_text(original, 'utf8')
    machines = (FIXTURE / 'OrderTraceMachineChecks.java').read_text('utf8')
    machines = machines.replace('gtceu:iv_energy_input_hatch', 'gtceu:luv_energy_input_hatch')
    machines = swap(machines,
                    'var def=(MultiblockMachineDefinition)GTRegistries.MACHINES.get(GTLEnhancedcore.id("plasma_machine_tool"));',
                    'if (ParallelCheckFuelChecks.RUNNING && i>0) break; var def=(MultiblockMachineDefinition)GTRegistries.MACHINES.get(GTLEnhancedcore.id(ParallelCheckFuelChecks.RUNNING?"hadron_catalytic_refinery":"plasma_machine_tool"));')
    (dest / 'OrderTraceMachineChecks.java').write_text(machines, 'utf8')
    if probe:
        instrument(dest / 'perf-src')
    print(dest)


def timed(source, marker, channel):
    begin = source.index('{', source.index(marker)) + 1
    level, end = 1, begin
    while level:
        level += int(source[end] == '{') - int(source[end] == '}')
        end += 1
    return (source[:begin] + '\n        long testClock=System.nanoTime(); try {\n' + source[begin:end-1]
            + ' } finally { com.gtl.enhancedcore.common.parallelcheck.ParallelTiming.record('
            + str(channel) + ',System.nanoTime()-testClock); }\n    ' + source[end-1:])


def instrument(dest):
    dest.mkdir()
    (dest / 'ParallelTiming.java').write_text(TIMING, 'utf8')
    signals = (PC / 'ParallelSignals.java').read_text('utf8')
    for fn in ('begin accepted track occupied limits candidate filter capacity matching matched allocation furnace '
               'preparing modified clipped research paidInputs started rejected special supply sharedPower guard '
               'checked eligible workingDenied advanced complete delivered retired publishing publish published').split():
        match = re.search(r'public (?:static )?[\w<>.]+ ' + fn + r'\(', signals)
        assert match, fn
        signals = timed(signals, match.group(), 0)
    (dest / 'ParallelSignals.java').write_text(timed(signals, 'public static void end(', 1), 'utf8')
    for path, regions in {
        IV / 'IvRecipeLogic.java': [('public void serverTick()', 2)],
        PC / 'ParallelPanel.java': [('void refresh()', 3), ('private void update(Frame data)', 21)],
        PC / 'ParallelSheets.java': [('Frame make(', 20), ('private void links(', 22)],
        JAVA / 'common/ordertrace/ParallelTrace.java': [('public static boolean valid(', 23)],
        PC / 'ParallelText.java': [('static EvidencePage evidence(', 24)],
    }.items():
        source = path.read_text('utf8')
        for region, index in regions:
            source = timed(source, region, index)
        if path.name == 'IvRecipeLogic.java':
            commit = 'checks.started(job);'
            source = swap(source, commit, commit + '\n            com.gtl.enhancedcore.common.parallelcheck.ParallelTiming.commit(job.slot, job.parallel);')
            for target in ('GTRecipe outputs = IParallelLogic.getRecipeOutputChance(machine, scaled);',
                           'var rolledInputs = IParallelLogic.getRecipeOutputChance(machine, inputRoll).outputs;'):
                source = swap(source, target, target + '\n            com.gtl.enhancedcore.common.parallelcheck.ParallelTiming.rolls++;')
        if path.name == 'ParallelPanel.java':
            send = 'writeUpdateInfo(DATA, b -> b.writeBytes(payload));'
            source = swap(source, send, 'ParallelTiming.packet(payload.length); ' + send)
        (dest / path.name).write_text(source, 'utf8')
    meter = (JAVA / 'common/production/ProductionMeter.java').read_text('utf8')
    for name, code in [('consumed', 'operation(7,amounts);'), ('completed', 'operation(9,amounts);'),
                       ('delivered', 'transfer(amount);'), ('advanced', 'work(parallel,eu);')]:
        methods = list(re.finditer(r'public static void ' + name + r'\s*\(([^)]*)\)\s*\{', meter))
        if name == 'consumed':
            methods = [m for m in methods if 'IvJob' in m.group(1)]
        assert len(methods) == 1, ('Please review the production meter counter', name)
        start = methods[0].end()
        meter = meter[:start] + '\n        com.gtl.enhancedcore.common.parallelcheck.ParallelTiming.' + code + '\n' + meter[start:]
    (dest / 'ProductionMeter.java').write_text(meter, 'utf8')


TIMING = """package com.gtl.enhancedcore.common.parallelcheck;
import java.math.BigInteger;
import java.util.*;
import java.lang.reflect.*;
import appeng.api.stacks.AEKey;
public final class ParallelTiming {
    private static final long[] v = new long[25];
    public static int rolls;
    private static final StringBuilder order = new StringBuilder(2048);
    public static void commit(int slot,long count) {
        if(order.length()<2048) order.append(slot+1).append('x').append(count).append(',');
    }
    public static String commits() {return rolls+" "+order;}
    private static final Field cache;
    private static final Field watching;
    private static final Field enabled;
    static {
        try {
            cache=ParallelSignals.class.getDeclaredField("HOST");
            watching=ParallelSignals.class.getDeclaredField("watching");
            enabled=ParallelSignals.class.getDeclaredField("enabled");
            for(var f:List.of(cache,watching,enabled)) f.setAccessible(true);
        } catch(Exception e) {throw new RuntimeException(e);}
    }
    public static void mode(boolean on) throws Exception {enabled.setBoolean(null,on);}
    public static UUID[] demand(Object m, int index) {
        var host=ParallelSignals.find(m);
        return host.directory().page(index,host.tick).tasks.clone();
    }
    public static void record(int k,long n) {v[k]+=n;}
    public static void packet(int n) {v[4]++;v[5]+=n;v[6]=Math.max(v[6],n);}
    public static void operation(int k,Map<? extends AEKey,Long> entries) {
        v[k]++;
        for(long n:entries.values())v[k+1]+=n;
    }
    public static void work(long n,BigInteger eu) {v[11]+=n;v[12]+=eu.longValue();}
    public static void transfer(long n) {v[13]+=n;}
    public static long[] read(Object machine) throws Exception {
        var host=ParallelSignals.find(machine);
        v[14]=((com.google.common.cache.Cache<?,?>)cache.get(null)).size();
        v[15]=((List<?>)watching.get(null)).size();
        v[16]=host==null?0:host.jobs.size();
        v[17]=host==null?0:host.history.size();
        v[18]=ParallelSignals.errors;
        v[19]=host==null||host.window==null?0:host.window.observed();
        var result=v.clone();
        Arrays.fill(v,0);
        return result;
    }
}
"""


if __name__ == '__main__':
    cli = argparse.ArgumentParser(description=__doc__)
    task = cli.add_mutually_exclusive_group(required=True)
    task.add_argument('--logic', action='store_true')
    task.add_argument('--jar', type=Path)
    cli.add_argument('--baseline', type=Path, help='Compare an incremental candidate with the original runtime JAR')
    task.add_argument('--calculator', type=Path)
    cli.add_argument('--asm-classpath', help='Local ASM, asm-tree and asm-analysis classpath for --calculator')
    task.add_argument('--prepare', action='store_true')
    cli.add_argument('--probe', action='store_true', help='Only for the isolated timing overlay')
    options = cli.parse_args()
    if options.baseline and not options.jar:
        cli.error('--baseline needs --jar')
    if options.logic:
        logic()
    elif options.jar:
        verify(options.jar, options.probe, options.baseline)
    elif options.calculator:
        if not options.asm_classpath:
            cli.error('--calculator needs --asm-classpath')
        calculator(options.calculator, options.asm_classpath)
    else:
        prepare(options.probe)
