"""Run the orbital retest in a fresh muted client; never use a player's world."""
import argparse
from copy import deepcopy
from concurrent.futures import ThreadPoolExecutor
import json
from pathlib import Path
import re
import shutil
from frame_pacing_client import prepare, run
from memory_client import DEFAULT_JAVA, ROOT

def verify_muted(target):
    matches = [line for line in (target/'options.txt').read_text(encoding='utf8').splitlines()
               if line.startswith('soundCategory_master:')]
    if matches != ['soundCategory_master:0.0']:
        raise RuntimeError('Refusing to start unmuted Minecraft')


p = argparse.ArgumentParser(description=__doc__)
p.add_argument('scope', choices=['wings', 'machines', 'preview', 'fusion-production', 'followup', 'production', 'wings-remote', 'hud'])
p.add_argument('--name', required=True)
p.add_argument('--source', type=Path, default=Path('C:/Minecraft/.minecraft/versions/GregTech Leisure-Enhanced'))
p.add_argument('--core', type=Path, required=True)
p.add_argument('--helper', type=Path, required=True)
p.add_argument('--timeout', type=int, default=750)
p.add_argument('--drain-click', action='store_true', help='Simulate losing the second perspective press')
p.add_argument('--sc2', action='store_true', help='Only the SC-2 controller in a fresh isolated world')
p.add_argument('--df3', action='store_true', help='Only the DF-3 controller in a fresh isolated world')
p.add_argument('--original-recipe', action='store_true', help='Run DF-3 with its registered UEV recipe, not the one-tick fixture')
p.add_argument('--normal-pattern', action='store_true')
modes=p.add_mutually_exclusive_group()
modes.add_argument('--factory-only', action='store_true')
modes.add_argument('--orientation-grid', action='store_true')
p.add_argument('--start-machine', type=int, choices=range(4), default=0)
p.add_argument('--followup-save', help='Prior four-machine run name whose isolated world will be copied')
p.add_argument('--restart-from', help='Completed SF-5 isolation run to reopen in a fresh JVM')
p.add_argument('--shader-pack', help='Name of an installed Oculus shader ZIP')
a=p.parse_args()
if not re.fullmatch('[A-Za-z0-9_-]+', a.name): p.error('Use a fresh simple name')
if a.drain_click and a.scope!='hud': p.error('--drain-click requires hud')
if a.sc2 and (a.start_machine or a.factory_only or a.scope not in ('machines','preview','production','followup')):
    p.error('--sc2 requires machines, preview, production or followup at index 0')
if a.original_recipe and not (a.df3 and a.scope=='production'): p.error('--original-recipe requires --df3 production')
if a.df3:
    if a.sc2 or a.start_machine or a.factory_only or a.scope not in ('machines','preview','production'):
        p.error('--df3 requires machines, preview or production with no other machine selection')
    a.start_machine = 1
if a.normal_pattern and not (a.sc2 or a.df3 or a.factory_only or a.start_machine == 3):
    p.error('--normal-pattern requires SC-2, DF-3 or UJ-2')
if a.restart_from:
    if a.scope != 'fusion-production' or not re.fullmatch('[A-Za-z0-9_-]+', a.restart_from):
        p.error('--restart-from requires an SF-5 run name')
    previous = ROOT / '_work/orbital-20261214' / a.restart_from
    recorded_run = previous / 'run.json'
    if (not (previous / 'orbital.marker').is_file()
            or not (previous / 'saves/orbital-fixture/level.dat').is_file()
            or not recorded_run.is_file()):
        p.error('--restart-from must identify an existing isolated SF-5 save')
    report = json.loads(recorded_run.read_text(encoding='utf8'))
    if not report.get('complete') or not report.get('checks', {}).get('scope', '').endswith('paid progress save'):
        p.error('--restart-from requires a completed paid-progress save')
if a.followup_save:
    if a.scope != 'followup' or not re.fullmatch('[A-Za-z0-9_-]+', a.followup_save):
        p.error('--followup-save requires a four-machine followup run name')
    previous_four = ROOT / ('_work/sc2-20261214' if a.sc2 else '_work/orbital-20261214') / a.followup_save
    if (not (previous_four / 'orbital.marker').is_file() or not (previous_four / 'frame-times.json').is_file()
            or not (previous_four / 'run.json').is_file() or not (previous_four / 'saves/orbital-fixture/level.dat').is_file()):
        p.error('--followup-save requires an exited, previously sampled isolated run')
a.java, a.probe, a.structure_inventory = DEFAULT_JAVA, None, False
wing = a.scope=='wings'
a.audit_profile = {
    'class': 'AstralWingsClientChecks' if wing else 'OrbitalClientChecks',
    'classes': ['AstralWingsClientChecks'] if wing else ['OrbitalClientChecks','PreviewJeiAudit','GiantRecipeChecks'],
    'helper':'orbital-audit.jar', 'marker':'astral-wings.marker' if wing else 'orbital.marker',
    'property':'-Dgtl.enhancedcore.astralWingsCheck=true' if wing else '-Dgtl.orbital.audit=true',
    'jvm_args': [f'-Dgtl.orbital.first={3 if a.factory_only else a.start_machine}']
                + (['-Dgtl.orbital.hud=true'] if a.scope=='hud' else [])
                + (['-Dgtl.hud.drain=true'] if a.drain_click else [])
                + (['-Dgtl.orbital.originalRecipe=true'] if a.original_recipe else [])
                + (['-Dgtl.orbital.df3=true'] if a.df3 else [])
                + (['-Dgtl.orbital.sc2=true'] if a.sc2 else [])
                + (['-Dgtl.orbital.preview=true'] if a.scope=='preview' else [])
                + (['-Dgtl.orbital.orientations=true'] if a.orientation_grid else [])
                + (['-Dgtl.orbital.fusionProduction=true', '-Dgtl.enhancedcore.memoryAuditProductionTicks=true']
                   if a.scope=='fusion-production' else [])
                + (['-Dgtl.orbital.production=true', '-Dgtl.enhancedcore.memoryAuditProductionTicks=true']
                   if a.scope=='production' else [])
                + (['-Dgtl.orbital.followup=true'] if a.scope=='followup' else [])
                + (['-Dgtl.orbital.followupReopen=true'] if a.followup_save else [])
                + (['-Dgtl.orbital.fusionRestart=true'] if a.restart_from else []),
    'output':'checks.json', 'heap':'10G',
    'options':{'soundCategory_master':'0.0','renderDistance':'12' if wing else '26' if a.scope=='followup' else '16','simulationDistance':'8',
               'maxFps':'260' if a.scope=='followup' else '120','renderClouds':'false','guiScale':'2','lang':'zh_cn'},
}
if a.scope == 'wings-remote':
    a.audit_profile.update({'class':'AstralWingsRemoteChecks', 'classes':['AstralWingsRemoteChecks'],
                            'marker':'astral-remote.marker', 'heap':'8G'})
    a.audit_profile['options'].update(renderDistance='7', maxFps='90')
    root = ROOT / '_work/orbital-20261214'
    shared = root / (a.name + '-link')
    shared.mkdir(exist_ok=False)
    runs = []
    for role, username, suffix in [('host', 'OrbitalFlyer', ''), ('observer', 'OrbitalObserver', '-observer')]:
        flags = deepcopy(a)
        flags.audit_profile.update(username=username, jvm_args=[f'-Dgtl.orbital.wingsRole={role}'])
        target = root / (a.name + suffix)
        receipt = prepare(flags, target)
        (target/'config/oculus.properties').write_text('enableShaders=false\n', encoding='ascii')
        verify_muted(target)
        runs.append((flags, target, receipt))
    with ThreadPoolExecutor(max_workers=2) as pool:
        statuses = list(pool.map(lambda entry: run(*entry), runs))
    raise SystemExit(max(statuses))
path=ROOT/('_work/df3-20261214' if a.df3 or a.scope=='hud' else '_work/sc2-20261214' if a.sc2 else '_work/orbital-20261214')/a.name
if a.sc2 or a.df3: a.audit_profile['options']['maxFps']='260'
if a.df3 and a.scope=='machines' and not a.orientation_grid: a.audit_profile['options']['renderDistance']='22'
if a.scope=='hud':
    # Include the data version so modern key names aren't parsed as legacy LWJGL indices.
    for line in (a.source/'options.txt').read_text(encoding='utf8').splitlines():
        if line.startswith(('version:', 'key_', 'resourcePacks:', 'incompatibleResourcePacks:')):
            key, value = line.split(':', 1)
            a.audit_profile['options'][key] = value
    a.audit_profile['options']['renderDistance']='6'
receipt=prepare(a,path)
if a.scope=='hud' and (a.source/'resourcepacks').is_dir():
    shutil.copytree(a.source/'resourcepacks',path/'resourcepacks')
if a.normal_pattern:
    config=path/'config/GTL-Enhancedcore/startup.properties'
    content=config.read_text(encoding='utf8')
    if content.count('replaceOriginalStructures=true') != 1: raise RuntimeError('Unexpected test configuration')
    config.write_text(content.replace('replaceOriginalStructures=true','replaceOriginalStructures=false'),encoding='utf8')
if a.followup_save:
    shutil.copytree(previous_four / 'saves/orbital-fixture', path / 'saves/orbital-fixture',
                    ignore=shutil.ignore_patterns('session.lock'))
if a.scope == 'fusion-production':
    if a.restart_from:
        shutil.copytree(previous / 'saves/orbital-fixture', path / 'saves/orbital-fixture',
                        ignore=shutil.ignore_patterns('session.lock'))
    # The existing GiantRecipeChecks fixture expects a simple fluid recipe with known accounting.
    # Register it only in this launcher-created copy, before the integrated server loads recipes.
    (path/'kubejs/server_scripts/zzz_orbital_fusion_fixture.js').write_text(
        'ServerEvents.recipes(event => {\n'
        '    event.recipes.gtceu.fusion_reactor("orbital_audit_fusion")\n'
        '        .inputFluids("minecraft:water 1").outputFluids("minecraft:lava 7").EUt(32768).duration(20);\n'
        '});\n', encoding='utf8')
shaders = 'enableShaders=false\n'
if a.shader_pack:
    source_pack = a.source / 'shaderpacks' / a.shader_pack
    if Path(a.shader_pack).name != a.shader_pack or not source_pack.is_file():
        p.error('Shader pack must be an installed ZIP name')
    (path/'shaderpacks').mkdir(exist_ok=True)
    shutil.copy2(source_pack,path/'shaderpacks'/a.shader_pack)
    pack = ''.join(c if ord(c) < 128 else f'\\u{ord(c):04x}' for c in a.shader_pack)
    shaders = f'enableShaders=true\nshaderPack={pack}\n'
(path/'config/oculus.properties').write_text(shaders,encoding='ascii')
verify_muted(path)
raise SystemExit(run(a,path,receipt))
