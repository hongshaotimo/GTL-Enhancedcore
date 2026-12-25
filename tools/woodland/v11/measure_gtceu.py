"""Extract stock controller grids without loading the mod or executing Java initializers."""
import hashlib
import re
import subprocess


def decode(method):
    code = method.split('Predicates.controller:')[0]
    marker = chr(int(re.findall(r'bipush\s+(\d+)', code)[-1]))
    axes = re.findall(r'RelativeDirection\.(\w+):', code) or ['LEFT', 'UP', 'FRONT']
    aisles, rows = [], []
    lines = code.splitlines()
    for index, line in enumerate(lines):
        if '// String' in line:
            rows.append(line.partition('// String')[2][1:])
        if 'FactoryBlockPattern.aisle:' in line:
            aisles.append(rows)
            rows = []
        if 'FactoryBlockPattern.setRepeatable:' in line:
            maximum = int(re.search(r'(?:iconst_|[bs]ipush\s+)(\d+)', lines[index-1])[1])
            aisles.extend([aisles[-1]] * (maximum - 1))
    width = max(len(r) for a in aisles for r in a)
    height, = {len(a) for a in aisles}
    anchor, = [(r.index(marker), y, z) for z, a in enumerate(aisles) for y, r in enumerate(a) if marker in r]
    positive = {'RIGHT', 'UP', 'BACK'}
    bounds = {}
    for axis, length, origin in zip(axes, (width, height, len(aisles)), anchor):
        a, b = -origin, length - 1 - origin
        index = {'LEFT': 0, 'RIGHT': 0, 'UP': 1, 'DOWN': 1, 'FRONT': 2, 'BACK': 2}[axis]
        bounds[index] = (a, b) if axis in positive else (-b, -a)
    return [bounds[i][k] for k in (0, 1) for i in range(3)]


def stock(jar):
    if hashlib.sha256(jar.read_bytes()).hexdigest() != 'e7b5239e1fedd1096f55e9408cf673b01ddbed14c806f0368f02386137289f12':
        raise ValueError('Review GTCEu registration helpers and pattern bytecode before changing versions')
    groups = {
        'static$166': ['luv_fusion_reactor', 'zpm_fusion_reactor', 'uv_fusion_reactor'],
        'static$171': ['mv_fluid_drilling_rig', 'hv_fluid_drilling_rig', 'ev_fluid_drilling_rig'],
        'static$175': ['ev_large_miner', 'iv_large_miner', 'luv_large_miner'],
        'registerLargeBoiler': ['bronze_large_boiler', 'steel_large_boiler', 'titanium_large_boiler',
                                'tungstensteel_large_boiler'],
        'registerLargeTurbine': ['steam_large_turbine', 'gas_large_turbine', 'plasma_large_turbine'],
        'registerLargeCombustionEngine': ['large_combustion_engine', 'extreme_combustion_engine'],
        'registerMultiblockTank': ['wooden_multiblock_tank', 'steel_multiblock_tank'],
    }
    results = {}
    for owner in ('GTMachines', 'machines.GCyMMachines', 'machines.GTResearchMachines'):
        output = subprocess.run(['javap', '-p', '-v', '-c', '-classpath', str(jar),
                                 'com.gregtechceu.gtceu.common.data.' + owner],
                                stdout=subprocess.PIPE, check=True).stdout.decode('utf8', 'replace')
        code = output.replace('\r', '')
        # Follow the bootstrap method reference at the actual .pattern invocation.
        main, bootstraps = code.rsplit('BootstrapMethods:', 1)
        targets = {}
        for block in re.split(r'\n  (?=\d+:)', bootstraps):
            method = re.search(r'REF_invokeStatic .*\.lambda\$static\$(\d+):.*api/pattern/BlockPattern;', block)
            if method:
                targets[block.split(':', 1)[0]] = 'static$' + method[1]
        registrations = {}
        for part in main.rsplit('  static {};', 1)[1].split('putstatic'):
            if 'MultiblockMachineBuilder.pattern:' not in part:
                continue
            factory, = [targets[n] for n in re.findall(r'InvokeDynamic #(\d+):apply:', part) if n in targets]
            registrations[factory] = [re.findall(r'// String ([a-z_]+)', part)[0]]
        for method in re.split(r'\n  (?=(?:private|public|static) )', main):
            if 'BlockPattern lambda$' not in method[:185]:
                continue
            key = method.split('lambda$')[1].split('(')[0]
            names = registrations.get(key, groups.get(key, groups.get(key.split('$')[0], [])))
            for name in names:
                results['gtceu:' + name] = {'bounds': decode(method), 'source': owner + '#lambda$' + key}
    if len(results) != 67:
        raise ValueError('Missing GTCEu machine registrations')
    return {'jar': jar.name, 'sha256': hashlib.sha256(jar.read_bytes()).hexdigest(), 'machines': results}
