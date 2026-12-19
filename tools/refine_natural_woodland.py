"""Refine the existing woodland with inward-facing machines and individually fitted grounds."""
import argparse
import gzip
import json
import math
from collections import deque

from revise_natural_woodland import WORLDGEN, STATION, contains, encode, footprint, overlaps, read, walk, walk_bounds

PRESET = 'natural_woodland_v6'
BOUNDS = (-1408, -1408, 1407, 1407)
FACES = ('north', 'east', 'south', 'west')
HEART = 'gtladditions:heart_of_the_cosmos'
GRAPH = 'gtladditions:arcanic_astrograph'
# Move the crowded silhouettes, retaining the avenues, lakes and progression around the centre.
CENTRES = {
    (HEART, 0): (-195, -1130),
    (STATION, 0): (1215, 550), (STATION, 1): (1215, 750),
    (GRAPH, 0): (610, 1180),
    ('gtceu:nano_core', 0): (1170, 100),
    ('gtl_enhancedcore:causality_terminal', 0): (-1240, -270),
    ('gtceu:advanced_neutron_activator', 0): (690, -1110),
    ('gtceu:mage_assembler', 0): (255, 1110),
    ('gtl_enhancedcore:infinity_singularity_compressor', 0): (-1080, -700),
    ('gtceu:a_mass_fabricator', 0): (-1140, 650),
    ('gtceu:qft', 0): (-1000, -180),
    ('gtceu:star_ultimate_material_forge_factory', 0): (1140, -650),
    ('gtl_enhancedcore:stellar_vortex_space_station', 0): (160, -1120),
    ('gtl_enhancedcore:dragon_field_proliferation_core', 0): (600, 575),
    ('gtladditions:space_infinity_integrated_ore_processor', 0): (1110, 1050),
    ('gtl_enhancedcore:star_core_stripper', 0): (-510, 810),
    ('gtceu:holy_separator', 0): (-660, 280),
    ('gtladditions:quantum_syphon_matrix', 0): (-950, 280),
    ('gtladditions:macro_atomic_resonant_fragment_stripper', 0): (-1150, 200),
    ('gtl_enhancedcore:hydrothermal_leaching_complex', 0): (-500, 285),
    ('gtl_enhancedcore:stellar_confinement_fusion_reactor', 0): (1140, -180),
    ('gtladditions:forge_of_the_antichrist', 0): (-610, -1120),
    ('gtladditions:lucid_etchdreamer', 0): (1140, -1090),
    ('gtceu:dimensionally_transcendent_mixer', 0): (-550, -830),
    ('gtceu:field_extruder_factory', 0): (-750, -300),
    ('gtceu:mega_extractor', 0): (935, -1120),
    ('gtceu:neutron_activator', 0): (-335, -175),
    ('gtceu:neutron_activator', 1): (-335, -270),
}
# Suspension is real clearance beneath the native structure, never a thick artificial podium.
FLOAT = {HEART: 20, STATION: 16, GRAPH: 6, 'gtceu:nano_core': 12,
         'gtladditions:quantum_syphon_matrix': 8, 'gtladditions:lucid_etchdreamer': 10}


def rotated(v, turns):
    x, y, z = v
    return ((x, y, z), (-z, y, x), (-x, y, -z), (z, y, -x))[turns % 4]


def turn_face(face, turns):
    return FACES[(FACES.index(face) + turns) % 4] if face in FACES else face


def turn_bounds(bounds, turns):
    pts = [rotated((x, y, z), turns) for x in (bounds[0], bounds[3])
           for y in (bounds[1], bounds[4]) for z in (bounds[2], bounds[5])]
    return [min(p[i] for p in pts) for i in range(3)] + [max(p[i] for p in pts) for i in range(3)]


def box_object(b):
    return dict(zip(('minX', 'minZ', 'maxX', 'maxZ'), b))


def expand(b, n):
    return (b[0]-n, b[1]-n, b[2]+n, b[3]+n)


def facing(cx, cz):
    return ('west' if cx > 0 else 'east') if abs(cx) > abs(cz) else ('north' if cz > 0 else 'south')


def machine_at(old, m, cx, cz):
    front = facing(cx, cz)
    turns = (FACES.index(front) - FACES.index(m.get('frontFacing', 'north'))) % 4
    w, h, d = m['size']
    gx, gy, gz = m['groundOffset']
    relative = turn_bounds([-gx, -gy, -gz, w-1-gx, h-1-gy, d-1-gz], turns)
    offset = [-v for v in relative[:3]]
    size = [relative[i+3]-relative[i]+1 for i in range(3)]
    up = 'up'
    if old['id'].endswith(':taixu_turbid_array'):
        # Its controller natively faces down. Roll its vertical column toward the same inward axis.
        size, offset, up, front = [13, 36, 13], [6, 0, 6], front, 'down'
    x, z = round(cx-(size[0]-1)/2), round(cz-(size[2]-1)/2)
    elevation = FLOAT.get(old['id'], 0)
    controller = [x+offset[0], 1+elevation+offset[1], z+offset[2]]
    p = dict(id=old['id'], stage=old['stage'], slotIndex=old['slotIndex'], x=x, z=z,
             size=size, groundOffset=offset, controller=controller, frontFacing=front, upwardsFacing=up,
             elevation=elevation)
    margin = 26 if max(size[0], size[2]) >= 180 else 19 if max(size[0], size[2]) >= 90 else 12 if max(size) >= 55 else 6
    p['courtBounds'] = expand(footprint(x,z,size[0],size[2]), margin)
    # Give every machine one explicit arrival on the inward edge, including east/south facing yards.
    edge = front if front != 'down' else up
    c = p['courtBounds']
    p['forecourt'] = {'north':[controller[0],c[1]+2], 'south':[controller[0],c[3]-2],
                      'west':[c[0]+2,controller[2]], 'east':[c[2]-2,controller[2]]}[edge]
    # Explicit markers are the complete host-relative module contract. No build-tool guessed additions.
    markers = []
    for i, part in enumerate(m.get('modules', [])):
        vector = rotated(part['controller'], turns)
        at = [a+b for a,b in zip(controller,vector)]
        bounds = turn_bounds(part['bounds'], turns)
        markers.append(dict(id=part['id'], host=f'{p["id"]}#{p["slotIndex"]+1}', slot=i+1,
                            controller=at, bounds=[bounds[j]+at[j%3] for j in range(6)],
                            size=[bounds[j+3]-bounds[j]+1 for j in range(3)],
                            frontFacing=turn_face(part['front'],turns), upwardsFacing=turn_face(part['up'],turns)))
    if markers:
        p['controllerMarkers'] = markers
    return p


def original_plan():
    with gzip.open(WORLDGEN/'campus_woodland_layout.json.gz','rt',encoding='utf-8') as f:
        return json.load(f)['plan']


def layout_sites(old, machines, original):
    lakes = sorted({tuple(l['bounds'][k] for k in ('minX','minZ','maxX','maxZ'))
                    for local in original['index'].values() for l in local['landscapes']
                    if l['variant']%3 == 0 and min(l['bounds']['maxX']-l['bounds']['minX'],l['bounds']['maxZ']-l['bounds']['minZ']) >= 64})
    wide = [r for r in original['streets'] if r['halfWidth']>4 and abs(r['axis']) != 988]
    lo, _, hi, _ = BOUNDS
    roads = [dict(r,start=lo,end=hi) for r in wide]
    roads += [dict(vertical=v,axis=a,start=lo,end=hi,halfWidth=12) for v in (True,False) for a in (lo+12,hi-11)]
    occupied = [expand(tuple(old['aeBounds']),14), *[expand(footprint(w['x'],w['z'],w['width'],w['depth']),14) for w in original['workshops']],
                *[expand(b,14) for b in lakes], *[walk_bounds(r) for r in roads]]
    placed = {}
    originals = {(p['id'],p['slotIndex']):p for p in old['plots']}
    # The moved giants get their deliberately selected views; small established districts retain their positions.
    keys = list(CENTRES)
    keys += sorted((k for k in originals if k not in CENTRES),
                   key=lambda k:(0 if originals[k]['stage']=='early' else 1 if originals[k]['stage']=='mid' else 2,
                                 -machines[k[0]]['size'][0]*machines[k[0]]['size'][2]))
    offsets = sorted(((dx,dz) for dx in range(-640,641,8) for dz in range(-640,641,8)), key=lambda v:(v[0]*v[0]+v[1]*v[1],abs(v[0])+abs(v[1]),v))
    for key in keys:
        prior, m = originals[key], machines[key[0]]
        w, _, d = m['size']
        origin = CENTRES.get(key,(prior['x']+(w-1)/2,prior['z']+(d-1)/2))
        for dx,dz in offsets:
            cx,cz = origin[0]+dx,origin[1]+dz
            # Keep the existing stage on its side of the centre.
            if cx*origin[0]<0 or cz*origin[1]<0: continue
            p = machine_at(prior,m,cx,cz)
            court = p['courtBounds']
            if not contains(expand(BOUNDS,-26),court) or any(overlaps(court,b) for b in occupied): continue
            placed[key] = p
            occupied.append(expand(court,12))
            break
        else:
            raise ValueError(f'No fitted location for {key}')
    plots = [placed[(p['id'],p['slotIndex'])] for p in old['plots']]
    layout = dict(schemaVersion=1,bounds=BOUNDS,aeBounds=old['aeBounds'],halls=[],plots=plots,
                  maxStructureHeight=max(p['size'][1]+p['elevation']+1 for p in plots))
    return layout, roads, lakes


class Grounds:
    def __init__(self):
        self.palette = dict(grass='minecraft:grass_block', air='minecraft:air', water='minecraft:water[level=0]',
            pale='minecraft:smooth_stone', stone='minecraft:stone_bricks', dark='minecraft:deepslate_tiles',
            gravel='minecraft:polished_andesite', shadow='minecraft:polished_blackstone_bricks',
            sand='minecraft:smooth_sandstone', copper='minecraft:waxed_weathered_cut_copper',
            copper_fresh='minecraft:waxed_exposed_cut_copper', wood='minecraft:spruce_planks',
            moss='minecraft:moss_block', soil='minecraft:rooted_dirt', iron='minecraft:iron_block',
            amber='minecraft:ochre_froglight[axis=y]', pearl='minecraft:pearlescent_froglight[axis=y]',
            sea='minecraft:sea_lantern', warm='minecraft:shroomlight',
            hedge='minecraft:azalea_leaves[persistent=true]', bloom='minecraft:flowering_azalea_leaves[persistent=true]',
            oak='minecraft:oak_leaves[persistent=true]', birch='minecraft:birch_leaves[persistent=true]',
            cherry='minecraft:cherry_leaves[persistent=true]',
            trunk='minecraft:stripped_spruce_log[axis=y]', glass='minecraft:light_blue_stained_glass',
            tinted='minecraft:tinted_glass', wall='minecraft:polished_deepslate_wall[up=true]',
            lantern='minecraft:lantern', soul='minecraft:soul_lantern',
            slab='minecraft:smooth_stone_slab[type=bottom]', wood_slab='minecraft:spruce_slab[type=bottom]',
            dark_slab='minecraft:deepslate_tile_slab[type=bottom]', iron_bars='minecraft:iron_bars[east=true,west=true]',
            fence='minecraft:spruce_fence[east=true,west=true]')
        self.templates, self.instances = {}, []
        self.shapes = []
        self.target = self.shapes
        self.rotation = 0
        self.material_names = {v:k for k,v in self.palette.items()}

    def material(self, block):
        if block in self.palette: block=self.palette[block]
        if not block.startswith('minecraft:'): block='minecraft:'+block
        if '[' in block and self.rotation:
            name, states=block[:-1].split('[')
            properties=[]
            for prop in states.split(','):
                key,value=prop.split('=')
                if key in FACES: key=turn_face(key,self.rotation)
                if key=='facing': value=turn_face(value,self.rotation)
                if key=='axis' and self.rotation%2 and value in ('x','z'): value='z' if value=='x' else 'x'
                properties.append(key+'='+value)
            block=name+'['+','.join(properties)+']'
        if block in self.material_names: return self.material_names[block]
        name = 'm'+str(len(self.palette))
        self.palette[name] = block
        self.material_names[block]=name
        return name

    def shape(self, kind, bounds, material, **extra):
        self.target.append(dict(type=kind,bounds=list(map(int,bounds)),material=self.material(material),**extra))

    def box(self,x0,y0,z0,x1,y1,z1,m):
        if x0>x1 or y0>y1 or z0>z1: return
        self.shape('box',(x0,y0,z0,x1,y1,z1),m)

    def disc(self,cx,cz,r,y,m,thickness=0,rz=None):
        rz = r if rz is None else rz
        if not thickness:
            self.shape('cylinder',(math.ceil(cx-r),y,math.ceil(cz-rz),math.floor(cx+r),y,math.floor(cz+rz)),m,axis='y')
            return
        # Planar annulus: cylinder.inner also shrinks its height, so it cannot hollow a one-block disc.
        for i in range(96):
            angles=(2*math.pi*i/96,2*math.pi*(i+1)/96)
            pts=[(cx+rx*math.cos(a),cz+dz*math.sin(a)) for rx,dz,a in
                 ((r,rz,angles[0]),(r,rz,angles[1]),(r-thickness,rz-thickness,angles[1]),(r-thickness,rz-thickness,angles[0]))]
            self.shape('polygon',(math.floor(min(x for x,z in pts)),y,math.floor(min(z for x,z in pts)),math.ceil(max(x for x,z in pts)),y,math.ceil(max(z for x,z in pts))),m,axis='y',points=pts)

    def bevel(self,b,y,m,cut=3):
        x0,z0,x1,z1=b
        cut=min(cut,(x1-x0)//3,(z1-z0)//3)
        self.shape('polygon',(x0,y,z0,x1,y,z1),m,axis='y',points=[(x0+cut,z0),(x1-cut,z0),(x1,z0+cut),(x1,z1-cut),(x1-cut,z1),(x0+cut,z1),(x0,z1-cut),(x0,z0+cut)])

    def rail(self,x0,z0,x1,z1,y=1):
        material='spruce_fence[east=true,west=true]' if z0==z1 else 'spruce_fence[north=true,south=true]'
        self.box(x0,y,z0,x1,y,z1,material)

    def planter(self,x,z,length=7,axis='x',theme='bloom'):
        r=length//2; a,b=(r,1) if axis=='x' else (1,r)
        self.box(x-a,0,z-b,x+a,0,z+b,'gravel')
        self.box(x-a,1,z-b,x+a,1,z+b,'stone')
        self.box(x-a+1,1,z-b+1,x+a-1,1,z+b-1,'soil')
        self.box(x-a+1,2,z-b+1,x+a-1,2,z+b-1,'hedge')
        self.box(x,2,z,x,2,z,theme)
        # Oak shutters are fitted to the solid planter sides, rather than suspended around it.
        if axis=='x':
            self.box(x-a,1,z-b,x-a,1,z+b,'spruce_trapdoor[open=true,facing=west]')
            self.box(x+a,1,z-b,x+a,1,z+b,'spruce_trapdoor[open=true,facing=east]')

    def seat(self,x,z,face='north',length=5):
        half=length//2
        self.box(x-half,0,z,x+half,0,z,'gravel')
        self.box(x-half,1,z,x+half,1,z,'spruce_stairs[facing='+face+']')

    def bollard(self,x,z,style='lantern'):
        self.box(x,0,z,x,0,z,'gravel'); self.box(x,1,z,x,2,z,'wall'); self.box(x,3,z,x,3,z,style)

    def tree(self,x,z,seed):
        self.box(x-2,0,z-2,x+2,0,z+2,'gravel')
        self.box(x-1,0,z-1,x+1,0,z+1,'soil')
        h=5+seed%3
        self.box(x,1,z,x,h,z,'trunk')
        leaf=('birch','oak','cherry')[seed%3]
        self.shape('ellipsoid',(x-3,h-2,z-3,x+3,h+3,z+3),leaf)
        self.box(x,h-1,z,x,h+1,z,'trunk')

    def floor_material(self,x,z):
        for s in reversed(self.target):
            a,y0,b,c,y1,d=s['bounds']
            if not (a<=x<=c and b<=z<=d and y0<=0<=y1):continue
            if s['type']=='cylinder' and ((2*x-a-c)/(c-a+1))**2+((2*z-b-d)/(d-b+1))**2>1:continue
            if s['type']=='polygon':
                inside=False;px,pz=s['points'][-1]
                for qx,qz in s['points']:
                    if abs((x-px)*(qz-pz)-(z-pz)*(qx-px))<1.e-9 and min(px,qx)<=x<=max(px,qx) and min(pz,qz)<=z<=max(pz,qz):
                        inside=True;break
                    if (qz>z)!=(pz>z) and x<(px-qx)*(z-qz)/(pz-qz)+qx:inside=not inside
                    px,pz=qx,qz
                if not inside:continue
            return self.palette[s['material']]
        return None

    def yard(self,p,m,ordinal):
        w,h,d=p['size']; front=p['frontFacing'] if p['frontFacing']!='down' else p['upwardsFacing']
        # Author in north-facing local yard coordinates and rotate the entire fitted facility as one piece.
        turns=FACES.index(front)
        self.rotation=turns
        nw,nd=(d,w) if turns%2 else (w,d)
        x,z=p['x'],p['z']; margin=(p['x']-p['courtBounds'][0])
        if turns==0: tx,tz=x,z
        elif turns==1: tx,tz=x+w-1,z
        elif turns==2: tx,tz=x+w-1,z+d-1
        else: tx,tz=x,z+d-1
        name='site_'+str(ordinal)
        self.target=[]
        theme=m['theme']; seed=sum(map(ord,p['id']))+p['slotIndex']*17
        base,edge,light = {
            'chemistry':('stone','copper','amber'), 'biology':('wood','moss','warm'),
            'metallurgy':('gravel','copper_fresh','amber'), 'energy':('dark','copper','sea'),
            'cosmic':('dark','shadow','pearl'), 'computation':('pale','dark','sea'),
            'logistics':('stone','shadow','sea'), 'assembly':('gravel','shadow','pearl')
        }.get(theme,('stone','copper','pearl'))
        suspended=p['elevation']>0
        self.bevel((-margin,-margin,nw-1+margin,nd-1+margin),0,'grass',max(2,margin//2))
        mid=(nw-1)/2
        if max(nw,nd)>=90 and theme in ('cosmic','energy'):
            # Radial machines get radial grounds, with open grass corners rather than a square parking grid.
            cx,cz=mid,(nd-1)/2
            self.disc(cx,cz,nw/2+3,0,edge,rz=nd/2+3)
            self.disc(cx,cz,nw/2,0,base,rz=nd/2)
            self.disc(cx,cz,max(4,nw/2-9),0,'copper' if theme=='energy' else 'pale',thickness=2,rz=max(4,nd/2-9))
            self.box(round(cx)-2,0,-3,round(cx)+2,0,nd+2,edge)
            self.box(-3,0,round(cz)-2,nw+2,0,round(cz)+2,edge)
            # Four discrete surface panels keep an industrial rhythm without covering the court in stripes.
            for a,b in ((nw//4,nd//4),(3*nw//4,nd//4),(nw//4,3*nd//4),(3*nw//4,3*nd//4)):
                self.disc(a,b,3+seed%3,0,'shadow' if theme=='cosmic' else 'copper')
        else:
            cut=max(3,min(nw,nd)//7) if max(nw,nd)>=70 else 2
            self.bevel((-3,-3,nw+2,nd+2),0,edge,cut)
            self.bevel((-1,-1,nw,nd),0,base,cut)
            # Two service aisles and short inset panels follow the machinery, not an endless grid.
            for a in (max(2,nw//5),min(nw-3,4*nw//5)):
                self.box(a,0,2,min(a+1,nw-1),0,nd-3,edge)
            if max(nw,nd)>=70:
                for b in range(9,nd-5,32+seed%11):
                    self.box(2,0,b,min(nw//4,18),0,b+2,'pale')
                    self.box(max(3*nw//4,nw-19),0,b,nw-3,0,b+2,'pale')
        # Keep generated grass out of every native envelope, including its mandatory air cells.
        self.box(0,1,0,nw-1,2,nd-1,'air')
        # Arrival path follows the real controller's horizontal projection, not an unrelated plot centre.
        rel=rotated((p['controller'][0]-tx,0,p['controller'][2]-tz),-turns)
        arrival_x=rel[0]
        self.box(arrival_x-2,0,-margin,arrival_x+2,0,-1,'pale')
        if max(nw,nd)>=70:
            # Planted side bays and segmented service walls wrap the machine but leave its face open.
            for side in (-1,1):
                sx=-margin+4 if side<0 else nw+margin-5
                for b in range(8,nd-4,38+seed%11):
                    self.planter(sx,b,7,'z')
                    self.bollard(sx+side*3,b+8,light)
                self.box(sx-1,0,2,sx+1,0,nd-3,'wood' if theme=='biology' else 'pale')
                if not suspended:
                    for b in range(4,nd-6,30+seed%9):
                        self.box(sx,1,b,sx,3,b+9,edge)
                        self.box(sx,4,b,sx,4,b+9,'dark_slab')
                        self.rail(sx,b+10,sx,b+17)
            for a in range(10,nw-8,40+seed%13):
                self.planter(a,nd+margin-4,9)
                self.box(a-5,0,nd+5,a+5,0,nd+7,'pale')
                if max(nw,nd)<240: self.tree(a,nd+margin-6,seed+a)
            for a in (max(3,round(mid)-nw//4),min(nw-4,round(mid)+nw//4)):
                self.planter(a,-margin+3,7)
                self.seat(a,-margin+6,'south',5+2*(seed%2))
            # Two short, asymmetrical equipment bays create a purpose-built industrial setting.
            if not suspended and margin>=12:
                for a,b,width,height in [(-margin+5,nd//3,3,5+seed%3),(nw+margin-6,2*nd//3,2,4+seed%2)]:
                    self.box(a-width,0,b-4,a+width,0,b+4,'shadow')
                    self.box(a-1,1,b-3,a+1,height,b+3,edge)
                    self.box(a-2,height+1,b-4,a+2,height+1,b+4,'dark_slab')
                    self.box(a,2,b-4,a,3,b-4,'tinted')
                    self.box(a,height-1,b,a,height-1,b,light)
                    self.rail(a-width,b-5,a+width,b-5)
        else:
            # Compact yards use small service porches rather than oversized fake buildings.
            for sx in (-4,nw+3):
                self.box(sx,0,1,sx,0,nd-2,edge)
                self.box(sx,1,1,sx,3,1,'wall')
                self.box(sx,4,1,sx,4,1,light)
            if nw>=7 and nd>=7:
                self.planter(nw//2,nd+3,min(7,nw-2)|1)
            if p['stage']!='late' and nw>=5:
                # A supported narrow front canopy gives even early machines an entrance.
                for a in (0,nw-1): self.box(a,1,-4,a,5,-4,'trunk' if theme=='biology' else 'wall')
                self.box(0,6,-4,nw-1,6,-3,'wood_slab' if theme=='biology' else 'slab')
        if p['id']==HEART:
            # One shared centre for every ring and cross-axis, aligned to the full tier-three envelope.
            cx,cz=(nw-1)/2,(nd-1)/2
            r=max(nw,nd)//2-8
            self.disc(cx,cz,r+6,0,'shadow')
            self.disc(cx,cz,r+3,0,'water')
            self.disc(cx,cz,r-7,0,'dark',thickness=3)
            self.disc(cx,cz,r-23,0,'pale',thickness=2)
            self.disc(cx,cz,22,0,'pale')
            self.disc(cx,cz,17,0,'water')
            self.box(math.ceil(cx-2.5),0,math.ceil(cz-r-3),math.floor(cx+2.5),0,math.floor(cz+r+3),'pale')
            self.box(math.ceil(cx-r-3),0,math.ceil(cz-2.5),math.floor(cx+r+3),0,math.floor(cz+2.5),'pale')
            for a,b in [(cx-r,cz),(cx+r,cz),(cx,cz-r),(cx,cz+r)]:
                self.box(round(a)-2,1,round(b)-2,round(a)+2,2,round(b)+2,'shadow')
                self.box(round(a),3,round(b),round(a),4,round(b),'pearl')
            # The controller remains accessible from a slim service jetty, without lifting the whole landscape.
            self.box(arrival_x-3,0,-margin+1,arrival_x+3,0,rel[2]+2,'pale')
        elif p['id']==STATION:
            # A reflective berth under each suspended hull, with low side docks and mooring pylons.
            self.bevel((4,4,nw-5,nd-5),0,'shadow',6)
            self.bevel((7,7,nw-8,nd-8),0,'water',6)
            for b in range(10,nd-6,30):
                for a in (-6,nw+5):
                    self.box(a-1,0,b-3,a+1,2,b+3,'shadow')
                    self.box(a,3,b-2,a,8,b+2,'iron')
                    self.box(a,9,b-2,a,9,b+2,'pearl')
            # These small local supports sit outside the native structure's full module envelope.
            self.box(arrival_x-4,0,-10,arrival_x+4,0,4,'wood')
            self.rail(arrival_x-4,-10,arrival_x-4,3)
            self.rail(arrival_x+4,-10,arrival_x+4,3)
        elif p['id']==GRAPH:
            # Open observatory lawn, a thin ellipse walk and a central instrument disc.
            self.bevel((-3,-3,nw+2,nd+2),0,'grass',8)
            self.disc(mid,(nd-1)/2,nw/2+1,0,'pale',thickness=3,rz=nd/2+1)
            self.disc(mid,(nd-1)/2,min(nw,nd)//4,0,'shadow')
            self.disc(mid,(nd-1)/2,min(nw,nd)//4-4,0,'dark')
            self.box(round(mid)-2,0,-margin,round(mid)+2,0,nd+4,'pale')
            for a in (nw//4,3*nw//4):
                self.box(a-3,0,nd+5,a+3,0,nd+9,'wood')
                self.bollard(a,nd+7,'soul')
        elif p['id']=='gtceu:advanced_neutron_activator':
            # Broad planted forecourt and a shallow shielding apron; no artificial tall platform.
            self.box(0,0,-12,nw-1,0,-4,'dark')
            for a in range(6,nw-5,18):
                self.box(a,0,-10,a+2,0,-6,'sea')
            for a in (6,nw-7):
                self.box(a,1,-11,a,5,-11,'stone')
                self.box(a,6,-11,a,6,-11,'pearl')
        if suspended:
            # Low meadow plants fit below the native hull; no bare carpet inside a suspended reservation.
            plants=('minecraft:grass','minecraft:fern','minecraft:azure_bluet','minecraft:oxeye_daisy','minecraft:allium','minecraft:grass')
            for a in range(2,nw-1,5):
                for b in range(2,nd-1,5):
                    n=(a*137+b*73+seed*17)&0x7fffffff
                    for dx,dz in ((n%3-1,(n>>3)%3-1),((n>>7)%3-1,(n>>11)%3-1)):
                        px,pz=a+dx,b+dz
                        if self.floor_material(px,pz)=='minecraft:grass_block':self.box(px,1,pz,px,1,pz,plants[n%len(plants)])
        self.templates[name]=self.target
        self.instances.append(dict(template=name,x=tx,y=0,z=tz,rotation=turns*90))
        self.target=self.shapes
        self.rotation=0

    def export(self):
        return dict(groundCoverSeed=617,palette=self.palette,templates=self.templates,instances=self.instances,shapes=self.shapes)


def connect_arrivals(layout, roads, retained, lakes, original):
    """Route modest-width pedestrian approaches around complete courts, not through a neighbour."""
    step=4
    limits=range(BOUNDS[0]+8,BOUNDS[2]-8,step)
    low,high=limits.start,limits[-1]
    obstacles=[p['courtBounds'] for p in layout['plots']]+lakes+[tuple(layout['aeBounds'])]
    obstacles += [footprint(w['x'],w['z'],w['width'],w['depth']) for w in original['workshops']]
    blocked=set()
    for b in obstacles:
        b=expand(b,3)
        for x in range(max(low,math.ceil(b[0]/step)*step),min(high,math.floor(b[2]/step)*step)+1,step):
            for z in range(max(low,math.ceil(b[1]/step)*step),min(high,math.floor(b[3]/step)*step)+1,step): blocked.add((x,z))
    def snap(p): return tuple(round(n/step)*step for n in p)
    parent={}
    for r in [*roads,*retained]:
        for n in range(math.ceil(r['start']/step)*step,r['end']+1,step):
            pt=snap((r['axis'],n) if r['vertical'] else (n,r['axis']))
            if pt not in blocked: parent[pt]=None
    queue=deque(parent)
    while queue:
        x,z=queue.popleft()
        for v in ((x-step,z),(x+step,z),(x,z-step),(x,z+step)):
            if v in parent or v in blocked or not (low<=v[0]<=high and low<=v[1]<=high): continue
            parent[v]=(x,z);queue.append(v)
    result=[]
    for p in layout['plots']:
        x,z=p['forecourt'];b=p['courtBounds']
        front=p['frontFacing'] if p['frontFacing']!='down' else p['upwardsFacing']
        gate={'north':(x,b[1]-7),'south':(x,b[3]+7),'west':(b[0]-7,z),'east':(b[2]+7,z)}[front]
        start=snap(gate)
        if start not in parent: raise ValueError(f'Blocked arrival at {p["id"]}: {start}')
        path=[(x,z),gate,(start[0],gate[1]),start]
        at=start
        while parent[at] is not None: at=parent[at];path.append(at)
        # Coalesce grid steps into straight walks; no little staircase-shaped paving edges.
        clean=[]
        for pt in path:
            if clean and pt==clean[-1]: continue
            if len(clean)>1 and ((clean[-2][0]==clean[-1][0]==pt[0]) or (clean[-2][1]==clean[-1][1]==pt[1])):clean[-1]=pt
            else:clean.append(pt)
        for a,b in zip(clean,clean[1:]):
            vertical=a[0]==b[0]
            result.append(walk(vertical,a[0] if vertical else a[1],min(a[1],b[1]) if vertical else min(a[0],b[0]),max(a[1],b[1]) if vertical else max(a[0],b[0])))
    return list({tuple(s.values()):s for s in result}.values())


def landscape(layout, roads, lakes, original):
    courts=[p['courtBounds'] for p in layout['plots']]
    major=[walk_bounds(w) for w in roads]
    protected=[*courts,*major,*lakes,tuple(layout['aeBounds']),*[footprint(w['x'],w['z'],w['width'],w['depth']) for w in original['workshops']]]
    # Long new lake basins, where their full waterline and park planting fit clear of machines.
    candidates=[(-1335,-1290,-1010,-1040),(-1330,-540,-1070,-450),(-1320,880,-1050,1210),
                (-900,1050,-470,1320),(40,1240,390,1340),(1010,860,1340,930),
                (1000,210,1330,350),(130,1010,390,1190)]
    parks=[]
    for b in candidates:
        if not any(overlaps(b,c) for c in protected):
            parks.append(dict(bounds=box_object(b),variant=6)); protected.append(b)
    # Fill outer land with connected groves and individual clearings, not an empty enlarged border.
    # 80-block candidate tiles merge into broad strips before assigning a different pavilion style.
    runs=[]
    for z in range(-1340,1320,80):
        current=None
        for x in range(-1340,1320,80):
            b=(x,z,x+71,z+71)
            good=not any(overlaps(b,c) for c in protected) and (abs(x)>950 or abs(z)>950)
            if good:
                if current is None: current=list(b)
                else: current[2]=b[2]
            elif current:
                runs.append(tuple(current)); current=None
        if current: runs.append(tuple(current))
    for i,b in enumerate(runs):
        if b[2]-b[0]<64: continue
        parks.append(dict(bounds=box_object(b),variant=(1,2,4,5,7,8)[i%6]))
    return parks


def build():
    original=original_plan()
    old=read(WORLDGEN/'natural_woodland_v5_layout.json')
    catalog=read(WORLDGEN/'natural_woodland_v5_machines.json')
    machines={m['id']:m for m in catalog['reservations']}
    layout,roads,lakes=layout_sites(old,machines,original)
    scene=Grounds()
    for i,p in enumerate(layout['plots']): scene.yard(p,machines[p['id']],i)
    # Retain the old lakeside paths and bridges. Only paths now underneath an authored facility retire.
    courts=[p['courtBounds'] for p in layout['plots']]
    retained=[s for s in original['streets'] if s['halfWidth']<=4 and not any(overlaps(walk_bounds(s),c) for c in courts)]
    retired=[s for s in original['streets'] if s not in retained]
    additions=roads.copy()
    additions += connect_arrivals(layout,roads,retained,lakes,original)
    parks=landscape(layout,[*retained,*additions],lakes,original)
    architecture=dict(schemaVersion=1,physicalSigns=False,detailedLandscape=True,polishedLandscape=True,
                      authoredCourts=True,streetLighting=dict(spacing=64,height=14,arm=4),
                      removeWalks=retired,addWalks=additions,addParks=parks,quietLawns=[],scene=scene.export())
    # Every explicit module and controller is unique; all surfaces use the same actual oriented envelope.
    points=[tuple(s['controller']) for p in layout['plots'] for s in [p,*p.get('controllerMarkers',[])]]
    assert len(layout['plots'])==216 and len(points)==len(set(points))==354
    assert all(p['frontFacing']==facing(p['x']+(p['size'][0]-1)/2,p['z']+(p['size'][2]-1)/2) for p in layout['plots'] if p['frontFacing']!='down')
    for p,instance in zip(layout['plots'],scene.instances):
        x,z=p['x'],p['z'];w,h,d=p['size'];floor=1+p['elevation']
        for marker in p.get('controllerMarkers',[]):
            b=marker['bounds']
            assert x<=b[0]<=b[3]<x+w and z<=b[2]<=b[5]<z+d and floor<=b[1]<=b[4]<floor+h,(p['id'],'module outside reservation')
        for shape in scene.templates[instance['template']]:
            if scene.palette[shape['material']]=='minecraft:air':continue
            b=turn_bounds(shape['bounds'],instance['rotation']//90)
            b=[n+(instance['x'],instance['y'],instance['z'])[j%3] for j,n in enumerate(b)]
            assert not (b[0]<x+w and b[3]>=x and b[2]<z+d and b[5]>=z and b[1]<floor+h and b[4]>=floor),(p['id'],'scenery inside machine',shape)
    return dict(machines=catalog,layout=layout,architecture=architecture)


def main():
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--check',action='store_true')
    args=parser.parse_args()
    data=build()
    for kind,value in data.items():
        path=WORLDGEN/f'{PRESET}_{kind}.json'; content=encode(value)+'\n'
        if args.check:
            if path.read_text(encoding='utf-8')!=content: raise SystemExit(f'Resource differs: {path.name}')
        else: path.write_text(content,encoding='utf-8',newline='\n')
    print(f'{PRESET}: {BOUNDS[2]-BOUNDS[0]+1} square; {len(data["layout"]["plots"])} fitted sites')


if __name__=='__main__':
    main()
