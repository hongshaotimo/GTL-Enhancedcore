"""Import the nineteen reviewed November 2 schematics with conservative interior removal.

The original inputs remain untouched. Independent SchemTool output is compared at
every position before the deletion-only visibility pass and production writes.
"""
from collections import Counter
import argparse, copy, gzip, hashlib, json, re, shutil, subprocess
from pathlib import Path
import numpy as np
from hidden_structure_geometry import hidden_mask
from hollow_structures import Assets, DEFAULT_ASSETS, payload_for
from import_megastructures import ROOT, pattern_position

OUT=ROOT/'src/main/resources/data/gtl_enhancedcore/structures'
CASINGS = {
 'antientropy_condensation_center': 'gtlcore:antifreeze_heatproof_machine_casing',
 'stellar_confinement_fusion_reactor': 'gtlcore:iridium_casing',
 'dimensionally_transcendent_chemical_plant': 'gtceu:inert_machine_casing',
 'lucid_etchdreamer': 'gtlcore:iridium_casing',
 'advanced_sps_crafting': 'gtceu:fusion_casing_mk2',
 'super_particle_collider': 'gtlcore:lafium_mechanical_casing',
 'macro_atomic_resonant_fragment_stripper': 'gtlcore:hyper_mechanical_casing',
 'quantum_syphon_matrix': 'gtceu:high_power_casing',
 'huge_incubator': 'gtceu:inert_machine_casing',
 'titan_crip_earthbore': 'gtlcore:echo_casing',
 'eye_of_harmony': 'gtlcore:dimensionally_transcendent_casing',
 'heart_of_the_universe': 'gtceu:high_power_casing',
 'fuxi_bagua_heaven_forging_furnace': 'gtlcore:dimension_injection_casing',
 'apocalyptic_torsion_quantum_matrix': 'gtlcore:dimensionally_transcendent_casing',
 'stellar_vortex_space_station': 'gtlcore:dimensionally_transcendent_casing',
 'lanthanide_refining_hub': 'gtceu:computer_casing',
}
OWN={'stellar_confinement_fusion_reactor':'stellarconfinementfusionreactorstructure','stellar_vortex_space_station':'stellar_vortex_space_station','lanthanide_refining_hub':'lanthanide_refining_hub'}
HATCH_SYMBOLS = {
 'macro_atomic_resonant_fragment_stripper': 'Y',
 'quantum_syphon_matrix': 'F',
 'huge_incubator': 'C',
 'titan_crip_earthbore': 'E',
 'eye_of_harmony': 'B',
 'heart_of_the_universe': 'S',
 'fuxi_bagua_heaven_forging_furnace': 'C',
 'apocalyptic_torsion_quantum_matrix': 'F',
}

def digest(data):return hashlib.sha256(data).hexdigest()
def json_bytes(value):return (json.dumps(value,indent=2,ensure_ascii=False)+'\n').encode('utf-8')
def symbol_counts(grid):return {chr(c):int(n) for c,n in enumerate(np.bincount(grid.ravel(),minlength=256)) if n}
class ImportAssets(Assets):
 def opaque(self,block):
  if block in {'kubejs:dimensional_stability_casing','kubejs:spacetime_compression_field_generator'}:
   script=(self.kubejs/'startup_scripts/block_registration.js').read_bytes();text=script.decode('utf-8');self.used['startup_scripts/block_registration.js']=digest(script)
   assert 'const basicMetal = (name) => event.create(name, "basic")' in text and '"'+block.split(':')[1]+'"' in text
   result=self.texture_opaque('kubejs:block/'+block.split(':')[1]);self.cache[block]=result;self.evidence[block]={'opaque':result,'evidence':'2026-11-02 current startup_scripts/block_registration.js exact basicMetal array registration + full opaque PNG; script and PNG SHA256 recorded'};return result
  return super().opaque(block)
def original_spec(name,source):
 """Read dependency-extracted original coordinates; never infer a port from its material."""
 native=source.parent
 while not (native/'native_geometry.npz').is_file():native=native.parent
 archive=np.load(native/'native_geometry.npz');grid=archive['factory_aisle_row_char']
 rules=json.loads((native/('macro_bindings.json' if name.startswith('macro_') else 'native_bindings.json')).read_text(encoding='utf-8-sig'));rules=rules.get('bindings',rules)
 samples={chr(int(code)):list(map(int,np.argwhere(grid==code)[0])) for code in np.unique(grid)}
 core=next(c for c,r in rules.items() if 'controller' in str(r.get('predicate','')))
 hatch=HATCH_SYMBOLS[name]; base=rules[hatch]['block']
 bindings={' ':{'mode':'any'},'@':{'mode':'original','sample':samples[core]},'#':{'mode':'hatch','sample':samples[hatch],'block':base,'fallback':CASINGS[name]}}
 for c,r in rules.items():
  if c in (' ',core,hatch) or c not in samples:continue
  block=r.get('block'); desc=str(r.get('predicate',''))
  if name=='macro_atomic_resonant_fragment_stripper' and c=='D':block='kubejs:starmetal_coil_block'
  if name=='fuxi_bagua_heaven_forging_furnace' and c=='X':block='kubejs:eternity_coil_block'
  if not block:continue
  # Retain contextual coil suppliers rather than replacing them with their preview material.
  key=next(k for k in 'ABDEFGHIJKLMNOPQRSTUVWYZabcdefgijklmnopqrstuvwxyz0123456789' if k not in bindings)
  if (name=='macro_atomic_resonant_fragment_stripper' and c=='D') or (name=='fuxi_bagua_heaven_forging_furnace' and c=='X'):
   bindings[key]={'mode':'original','sample':samples[c],'block':block}
  else:
   bindings[key]={'mode':'literal','block':block,'properties':{}}
 return {'originalSize':list(reversed(grid.shape)),'namespace':'gtceu' if name in ('huge_incubator','eye_of_harmony') else 'gtladditions','bindings':bindings,'controller':'@','hatches':['#']}

def main():
 ap=argparse.ArgumentParser(description=__doc__);ap.add_argument('--work',type=Path,required=True);ap.add_argument('--write',action='store_true');ap.add_argument('--kubejs',type=Path,default=DEFAULT_ASSETS);args=ap.parse_args()
 inventory=json.loads((args.work/'inventory.json').read_text(encoding='utf-8'));assets=ImportAssets(args.kubejs)
 manifests={p:json.loads(p.read_text(encoding='utf-8')) for p in (OUT/'gtl').glob('*.json')}
 location={name:path for path,m in manifests.items() for name in m if name in CASINGS}
 new_path=OUT/'gtl/upgrades_20261102.json';manifests.setdefault(new_path,{})
 hollow_path=OUT/'hollow/manifest.json';hollow=json.loads(hollow_path.read_text(encoding='utf-8'));pending={};reviews={}
 before_hollow=args.work/'before'/hollow_path.relative_to(ROOT)
 reviewed_paths=set(json.loads(before_hollow.read_text(encoding='utf-8'))['resources'] if before_hollow.exists() else hollow['resources'])
 hollow['resources']={k:v for k,v in hollow['resources'].items() if k in reviewed_paths}
 for name,casing in CASINGS.items():
  if name=='stellar_vortex_space_station':continue  # superseded by import_stellar_shores.py
  info=inventory[name];source=Path(info['source']);snapshot=json.loads((args.work/'snapshots'/f'{name}.json').read_text(encoding='utf-8'))
  assert digest(source.read_bytes())==snapshot['sourceSha256']==info['sha256'],name
  size=info['size'];w,h,d=size;normal=tuple(info['normal']);core=info['controller']
  generated=args.work/'generated'/name/'Generated';raw_path=generated/'generated.pattern.gz'
  if not raw_path.is_file():
   out=args.work/'generated'/name;out.mkdir(parents=True,exist_ok=True)
   run=subprocess.run(['java','-Xmx1G','-jar',str(ROOT/'SchemTool/SchemTool.jar'),'resource',str(source),'generated','Generated',str(out)],capture_output=True,text=True,encoding='utf-8');(args.work/f'{name}.resource.log').write_text(run.stdout+run.stderr,encoding='utf-8');assert run.returncode==0,(name,run.stderr)
  raw=gzip.decompress(raw_path.read_bytes());header,body=raw.split(b'\n',1);pw,ph,pd=map(int,header.split());assert ph==h
  generated_grid=np.frombuffer(body.replace(b'\n',b''),dtype=np.uint8).reshape(pd,ph,pw)
  conditions=(generated/'WhereConditions.txt').read_text(encoding='utf-8');pairs=re.findall(r"\.where\('(.)', requiredBlock\(\"([^\"]+)\"\)\)",conditions);generated_symbols={block:char for char,block in pairs};generated_symbols.update({'minecraft:air':' ','minecraft:diamond_block':'C','minecraft:diamond_ore':'X'})
  palette={v:k for k,v in snapshot['palette'].items()};source_grid=np.asarray(snapshot['blockData'],dtype=np.uint8).reshape(h,d,w).transpose(1,0,2)
  if normal==(0,0,-1):source_grid=source_grid[::-1,:,::-1]
  elif normal!= (0,0,1):raise ValueError('Review X-facing import '+name)
  check=np.zeros(256,dtype=np.uint8)
  for code,state in palette.items():check[code]=ord(generated_symbols[state.split('[',1)[0]])
  assert np.array_equal(generated_grid,check[source_grid]),name+' independent voxel mismatch'
  if name in OWN:
   path=OUT/(name+'.json');spec=json.loads(path.read_text(encoding='utf-8')) if path.exists() else {};filename=None;resource=OWN[name]
   controller,hatch='C','X'
  else:
   filename=location.get(name,new_path);spec=copy.deepcopy(manifests[filename].get(name) or original_spec(name,source));resource='gtl/'+name;controller=spec.get('controller','@');hatch=spec.get('hatches',['#'])[0]
  old=spec.get('bindings',{});bindings={' ':{'mode':'any'},controller:copy.deepcopy(old.get(controller,{'mode':'controller'})),hatch:copy.deepcopy(old.get(hatch,{'mode':'hatch'}))};bindings[hatch]['fallback']=casing;bindings[hatch].pop('retainCasing',None)
  by_block={b.get('block',b.get('preview')):(c,b) for c,b in old.items() if c not in (' ',controller,hatch) and ('block'in b or 'preview'in b)}
  reserved={' ',controller,hatch}
  states={state.split('[',1)[0]:state for state in palette.values()};retained={b:c for b,(c,_) in by_block.items() if b in states};used=reserved|set(retained.values());pool=iter(c for c in 'ABDEFGHIJKLMNOPQRSTUVWYZabcdefgijklmnopqrstuvwxyz0123456789!$%&*+-=' if c not in used)
  symbols={'minecraft:air':' ','minecraft:diamond_block':controller,'minecraft:diamond_ore':hatch}
  for block,state in states.items():
   if block in symbols:continue
   props=dict(p.split('=',1) for p in state.split('[',1)[1][:-1].split(',')) if '['in state else {};assert props.keys()<={'active','bloom','inverted','lit','powered'},(name,state)
   char=retained.get(block)
   if char is None:char=next(pool)
   used.add(char);symbols[block]=char
   if block==casing and filename and casing==bindings[hatch].get('block'):binding={'mode':'casing','sample':bindings[hatch]['sample'],'block':casing}
   elif block in by_block:
    binding=copy.deepcopy(by_block[block][1])
    if binding['mode']=='literal':binding['properties']=props
   else:binding={'mode':'literal','block':block,'properties':props}
   if block.endswith('_lamp'):binding={'mode':'literal','block':block,'properties':props}
   bindings[char]=binding
  translate=np.zeros(256,dtype=np.uint8)
  for block,char in symbols.items():translate[ord(generated_symbols[block])]=ord(char)
  grid=translate[generated_grid];original_payload=payload_for(grid);source_counts=symbol_counts(grid)
  opaque=[];removable=[]
  for char,b in bindings.items():
   block=b.get('block');props=b.get('properties',{})
   if b['mode']=='literal' and block and 'coil' not in block and not props and assets.opaque(block):opaque.append(ord(char));removable.append(ord(char))
  hidden=hidden_mask(grid,opaque);remove=hidden&np.isin(grid,removable);removed_counts=symbol_counts(grid[remove]);grid[remove]=32
  assert not remove.any() or hidden_mask(grid,opaque)[remove].all(),name+' shell opened'
  payload=payload_for(grid);counts=symbol_counts(grid);bindings={c:b for c,b in bindings.items() if counts.get(c,0)}
  assert counts[controller]==1 and counts[hatch]==info['hatches'] and set(counts)==set(bindings),name
  spec.update(sourceSize=size,size=[pw,ph,pd],sourceController=core,sourceNormal=list(normal),controllerPosition=list(pattern_position(core,size,normal)),controller=controller,hatches=[hatch],bindings=bindings,counts=dict(counts),sourceCounts=dict(source_counts),diamondOreMarkers=info['hatches'],hatchFallback=casing,sourceSha256=info['sha256'],sha256=digest(payload),rawPatternSha256=digest(original_payload),sourceRevision='user-request-20261102',sourceSchematic='SchemTool/input/'+name+'.schem',hiddenRemoval={'algorithm':'exterior-26-once; opaque-model-and-texture-evidence; removed-to-any','removed':int(remove.sum()),'removedBySymbol':dict(removed_counts),'opaqueSymbols':''.join(map(chr,opaque)),'protectedModes':['controller','hatch','original','casing','heating_coils','distorter_coils'],'protectedLiteralCoilsAndStates':True})
  if name=='advanced_sps_crafting':assert spec['minimumCasing']==162
  if name=='lucid_etchdreamer':
   p=spec['previewPanel'];lo=p['origin'];sz=p['size'];panel_grid=np.full((3,sz[1],sz[0]),32,dtype=np.uint8)
   for layer,z in enumerate(range(lo[2]-1,lo[2]+2)):
    if 0<=z<pd:panel_grid[layer]=grid[z,lo[1]:lo[1]+sz[1],lo[0]:lo[0]+sz[0]]
   panel=payload_for(panel_grid);p['sha256']=digest(panel);pending[OUT/'gtl/lucid_etchdreamer_preview_panel.pattern.gz']=gzip.compress(panel,mtime=0)
   panel_resource='/data/gtl_enhancedcore/structures/gtl/lucid_etchdreamer_preview_panel.pattern.gz';hollow['resources'][panel_resource]={'resource':panel_resource,'size':list(reversed(panel_grid.shape)),'sourceSha256':digest(panel),'removed':0,'removedBySymbol':{},'opaqueSymbols':'','remaining':int((panel_grid!=32).sum()),'review':'2026-11-02 panel from cleaned blueprint'}
  pending[OUT/(resource+'.pattern.gz')]=gzip.compress(payload,mtime=0)
  if filename:manifests[filename][name]=spec
  else:pending[OUT/(name+'.json')]=json_bytes(spec)
  pending[ROOT/'SchemTool/input'/(name+'.schem')]=source.read_bytes()
  full='/data/gtl_enhancedcore/structures/'+resource+'.pattern.gz'
  if full in reviewed_paths:hollow['resources'][full]={'resource':full,'size':[pw,ph,pd],'sourceSha256':digest(payload),'removed':0,'removedBySymbol':{},'opaqueSymbols':'','remaining':int((grid!=32).sum()),'review':'2026-11-02 import already removes '+str(int(remove.sum()))+' certified hidden fixed blocks; no secondary deletion mask'}
  reviews[name]=spec;print(name,[pw,ph,pd],'ports',info['hatches'],'removed',int(remove.sum()),flush=True)
 for path,m in manifests.items():
  if path==new_path or path in location.values():pending[path]=json_bytes(m)
 pending[hollow_path]=json_bytes(hollow)
 (args.work/'reviewed.json').write_bytes(json_bytes(reviews));(args.work/'opacity-evidence.json').write_bytes(json_bytes({'opacity':assets.evidence,'assetHashes':assets.used}))
 if args.write:
  before=args.work/'before'
  for path,data in pending.items():
   target=before/path.relative_to(ROOT)
   if path.exists() and not target.exists():target.parent.mkdir(parents=True,exist_ok=True);shutil.copy2(path,target)
   path.parent.mkdir(parents=True,exist_ok=True);path.write_bytes(data)

if __name__=='__main__':main()
