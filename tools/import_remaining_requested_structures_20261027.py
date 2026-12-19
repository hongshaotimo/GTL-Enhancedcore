"""Import all four remaining explicitly requested current schematic revisions."""
from collections import Counter
import copy,gzip,hashlib,json,re,shutil
from pathlib import Path
from import_megastructures import ROOT,pattern_position
WORK=ROOT/'_work/request-fixes-20261027/structures'
OUT=ROOT/'src/main/resources/data/gtl_enhancedcore/structures'
SOURCES={
 'dragon_field_proliferation_core':('dragon_field_proliferation_core_工作','dragonfieldproliferationcorestructure'),
 'high_flux_breeder_reactor':('high_flux_breeder_reactor_工作','high_flux_breeder_reactor'),
 'skeleton_shift_rift_engine':('骸变速隙机_工作','gtl/skeleton_shift_rift_engine')}
manifest=json.loads((OUT/'gtl/upgrades_20261013.json').read_text())
hollow=json.loads((OUT/'hollow/manifest.json').read_text())
for name,(directory,resource) in SOURCES.items():
 source=Path('C:/IDEA/结构数据库/管理')/directory/(name+'.schem')
 snapshot=json.loads((WORK/(name+'.latest.snapshot.json')).read_text())
 sha=hashlib.sha256(source.read_bytes()).hexdigest()
 assert sha==snapshot['sourceSha256']
 shutil.copy2(source,ROOT/'SchemTool/input'/(name+'.schem'))
 generated=WORK/'latest-generated'/name/'Generated'
 raw=gzip.decompress((generated/'generated.pattern.gz').read_bytes())
 rows=raw.decode('ascii').splitlines();w,h,d=[snapshot[k] for k in ('width','height','length')]
 assert rows[0]==f'{w} {h} {d}' and len(rows)==h*d+1 and all(len(r)==w for r in rows[1:])
 pairs=re.findall(r"\.where\('(.)', requiredBlock\(\"([^\"]+)\"\)\)",(generated/'WhereConditions.txt').read_text(encoding='utf-8'))
 symbols={block:char for char,block in pairs if block!='minecraft:diamond_ore'}
 symbols.update({'minecraft:air':' ','minecraft:diamond_block':'C','minecraft:diamond_ore':'X'})
 palette={v:k for k,v in snapshot['palette'].items()};states={};core=[];ports=[]
 for i,value in enumerate(snapshot['blockData']):
  point=[i%w,i//(w*d),i//w%d];state=palette[value];block=state.split('[',1)[0]
  x,y,z=pattern_position(point,[w,h,d],(0,0,-1))
  assert rows[1+z*h+y][x]==symbols[block],(name,point)
  states.setdefault(block,set()).add(state)
  if block=='minecraft:diamond_block':core.append(point)
  if block=='minecraft:diamond_ore':ports.append(point)
 assert len(core)==1 and len(ports)>0
 # Ports may face different sides; record adjacent access without assuming all face MIN_Z.
 access=[]
 for x,y,z in core+ports:
  directions=[]
  for dx,dy,dz in ((-1,0,0),(1,0,0),(0,-1,0),(0,1,0),(0,0,-1),(0,0,1)):
   a,b,c=x+dx,y+dy,z+dz
   if not (0<=a<w and 0<=b<h and 0<=c<d) or palette[snapshot['blockData'][b*w*d+c*w+a]].split('[',1)[0]=='minecraft:air':directions.append([dx,dy,dz])
  access.append({'sourcePosition':[x,y,z],'airDirections':directions})
 old=copy.deepcopy(manifest[name]) if name=='skeleton_shift_rift_engine' else None
 bindings={key:copy.deepcopy(old['bindings'][key]) for key in (' ','@','#')} if old else {' ':{'mode':'any'},'C':{'mode':'controller'}}
 if not old and ports:bindings['X']={'mode':'hatch'}
 by_block={b['block']:b for k,b in old['bindings'].items() if k not in (' ','@','#') and 'block' in b} if old else {}
 for block,char in symbols.items():
  if block.startswith('minecraft:') or block not in states:continue
  assert len(states[block])==1
  state=next(iter(states[block]));properties=dict(p.split('=',1) for p in state.split('[',1)[1][:-1].split(',')) if '[' in state else {}
  assert properties.keys()<={'active','bloom','inverted','lit','powered'}
  binding=copy.deepcopy(by_block[block]) if block in by_block else {'mode':'literal','block':block,'properties':properties}
  if block.endswith('_lamp'):binding={'mode':'literal','block':block,'properties':properties}
  bindings[char]=binding
 payload=raw.decode('ascii').translate(str.maketrans({'C':'@','X':'#'})).encode('ascii') if old else raw
 spec=old or {}
 spec.update(sourceSize=[w,h,d],size=[w,h,d],sourceController=core[0],sourceNormal=[0,0,-1],
  controllerPosition=list(pattern_position(core[0],[w,h,d],(0,0,-1))),bindings=bindings,
  counts=dict(Counter(payload.decode().split('\n',1)[1].replace('\n',''))),diamondOreMarkers=len(ports),
  sourceSha256=sha,sha256=hashlib.sha256(payload).hexdigest(),sourceSchematic='SchemTool/input/'+name+'.schem',sourceRevision='user-request-20261027',markerAccess=access)
 (OUT/(resource+'.pattern.gz')).write_bytes(gzip.compress(payload,mtime=0))
 if old:manifest[name]=spec
 else:(OUT/(name+'.json')).write_text(json.dumps(spec,indent=2)+'\n',encoding='utf-8')
 path='/data/gtl_enhancedcore/structures/'+resource+'.pattern.gz'
 if path in hollow['resources']:hollow['resources'][path]={'resource':path,'size':[w,h,d],'sourceSha256':spec['sha256'],'removed':0,'removedBySymbol':{},'opaqueSymbols':'','remaining':sum(v for k,v in spec['counts'].items() if k!=' '),'review':'2026-10-27 replacement; no old deletion mask'}
 print(name,[w,h,d],len(ports),sha,spec['sha256'])
(OUT/'gtl/upgrades_20261013.json').write_text(json.dumps(manifest,indent=2)+'\n',encoding='utf-8')
(OUT/'hollow/manifest.json').write_text(json.dumps(hollow,indent=2)+'\n',encoding='utf-8')
