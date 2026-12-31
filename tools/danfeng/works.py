"""Small local-coordinate drawing helpers for the file-campus scene and WLG1 floor."""
from collections import Counter
from functools import lru_cache
import gzip
from io import BytesIO
import struct
import numpy as np

from estate import FACES, HALF, SEED, SIZE, turn

# Architectural names are palette indices. The RGB values are the atlas swatches.
BLOCKS = {}


def material(key, name, rgb):
    BLOCKS[key] = (name if ':' in name else 'minecraft:' + name, rgb)


for line in """
air air 000000
chalk smooth_quartz e2ddd6
cream smooth_sandstone dbcb9f
sand sandstone d9c692
shell quartz_bricks dad2c4
stone stone 7e7878
ash andesite 898886
vein diorite b9b9b6
rock stone_bricks 767474
moss mossy_stone_bricks 717658
crag tuff 626560
grey light_gray_concrete a59d95
plaza smooth_stone b2adaa
paver polished_andesite 908f8c
riser polished_diorite c5beb9
basalt polished_basalt[axis=y] 535160
graphite deepslate_tiles 313039
slate deepslate_bricks 41414a
granite polished_granite 996554
jade waxed_weathered_cut_copper 549387
copper waxed_cut_copper be6b43
ochre yellow_terracotta c58b31
clay orange_terracotta b75c31
brick red_terracotta 983c29
ebony dark_oak_planks 442e1e
cedar spruce_planks 865839
cedarEnd stripped_spruce_log[axis=y] 875735
post stripped_dark_oak_log[axis=y] 513420
lacquer stripped_mangrove_log[axis=y] 8f3b33
beam stripped_mangrove_wood 8c3529
trunk dark_oak_wood 382419
fir spruce_wood 4c3421
plum mangrove_planks 873a2c
oak stripped_oak_wood b58b50
deck oak_planks ac8349
shade blackstone 26232b
roof polished_deepslate 44414b
tile deepslate_tile_slab[type=bottom] 34313b
flat deepslate_tile_slab[type=top] 32313b
crest polished_deepslate_slab[type=bottom] 484451
step polished_andesite_slab[type=bottom] 8b8882
cap smooth_quartz_slab[type=bottom] e5e0d6
capTop smooth_quartz_slab[type=top] e5e0d6
rail dark_oak_slab[type=bottom] 482f1f
seat spruce_slab[type=bottom] 866342
soffit spruce_slab[type=top] 845734
plank dark_oak_slab[type=top] 412c20
glass orange_stained_glass d18a40
paper ochre_froglight f5d375
light shroomlight f9ac5a
poolLight sea_lantern 9cdadd
lantern lantern[hanging=false] f8ac4c
pendant lantern[hanging=true] f8ac4c
chain chain[axis=y] 463d38
water water[level=0] 386d81
spill water[level=8] 4b92aa
blue prismarine 488888
deep dark_prismarine 2b5957
lily lily_pad 71994c
lotus gtl_enhancedcore:pond_lotus ed938f
litter gtl_enhancedcore:fallen_maple_leaves d57835
cane sugar_cane 95b74d
pondweed seagrass 4a806e
wetLow tall_seagrass[half=lower] 56855b
wetTop tall_seagrass[half=upper] 7a9959
soil dirt 79573a
loam rooted_dirt 835e3c
woodland podzol 7e5236
grass grass_block 81a654
hummock moss_block 658639
sedge grass 80ac54
fern fern 578140
rush1 tall_grass[half=lower] 94b34b
rush2 tall_grass[half=upper] 96b45a
azalea azalea_leaves[persistent=true] 62872e
pink flowering_azalea_leaves[persistent=true] 9e9751
pine spruce_leaves[persistent=true] 436b4c
oakleaf oak_leaves[persistent=true] 669044
bloom cherry_leaves[persistent=true] e6958e
poppy poppy d63823
sun dandelion e2c030
daisy oxeye_daisy e7deba
red red_tulip c13520
orange orange_tulip ee932b
petal pink_petals[flower_amount=3] d3a596
""".strip().splitlines():
    key, block, color = line.split()
    material(key, block, int(color,16))

for index, color in enumerate([0xd33b24,0xe97729,0xe7b52b,0x972820,0xe7962e]):
    material('leaf'+str(index),f'gtl_enhancedcore:maple_canopy[shade={index}]',color)
for k,block,rgb in [('stair','polished_andesite',0x948d86),('edge','smooth_sandstone',0xded1ac),
                    ('tread','smooth_quartz',0xe2dfda),('eave','deepslate_tile',0x393745),
                    ('bracket','spruce',0x834e2b),('bench','dark_oak',0x543520)]:
    for i,direction in enumerate(FACES):
        material(k+str(i),f'{block}_stairs[facing={direction},half={"top" if k=="bracket" else "bottom"}]',rgb)


def state(k):
    return BLOCKS[k][0]


def swatch(k):
    return BLOCKS[k][1]


def patch(grid, x0,z0,x1,z1):
    assert -HALF <= x0 <= x1 < HALF and -HALF <= z0 <= z1 < HALF, (x0,z0,x1,z1)
    return grid[z0+HALF:z1+HALF+1,x0+HALF:x1+HALF+1]


def outline(view, value, width=1):
    view[:width,:] = value
    view[-width:,:] = value
    view[:,:width] = value
    view[:,-width:] = value


class Land:
    def __init__(self):
        self.profiles=[]
        self.profile_names=[]
        self.indices={}
        self.trees=[]
        self.grid=np.zeros((SIZE,SIZE),'u1')
        self.open=self.profile('grass',below=('soil','soil'),habitat=0)
        self.lawn=self.tile('grass')
        self.wood=self.profile('woodland',below=('soil','soil'),habitat=1)
        self.meadow=self.profile('loam',above=('fern',))
        self.pools=[]
        self.sculpted=[]
        self.features=Counter()
        self.exclusion=np.zeros_like(self.grid)
        self.templates={}
        self.instances=[]
        self.shapes=[]

    def profile(self, k, below=(), above=(), habitat=-1, color=None):
        signature=k,tuple(below),tuple(above),habitat,color
        existing=self.indices.get(signature)
        if existing is not None:return existing
        i=len(self.profiles)
        assert i<256, ('palette overflow',k,len(above),len(below))
        assert len(above)<=64 and len(below)<=8
        self.indices[signature]=i
        self.profile_names.append(signature)
        self.profiles.append(dict(surface=state(k), below=list(map(state,below)), above=list(map(state,above)),
                                  habitat=habitat,color=swatch(above[-1] if above else k) if color is None else color))
        return i

    @lru_cache(maxsize=None)
    def tile(self,k):
        return self.profile(k,below=('soil','soil') if k in ('grass','loam','hummock') else ())

    def encode(self):
        out = BytesIO()
        with gzip.GzipFile(fileobj=out,mode='wb',compresslevel=6,mtime=0) as f:
            f.write(struct.pack('>4sIII',b'WLG1',SIZE,SIZE,len(self.profiles)))
            f.write(self.grid.tobytes())
            f.write(struct.pack('>I',len(self.trees)))
            f.write(np.asarray(self.trees,dtype='>u2,>u2,u1').tobytes())
        return out.getvalue()

    def scene(self):
        used = {s['material'] for s in self.shapes}
        for template in self.templates.values():
            used.update(s['material'] for s in template)
        return dict(palette={k:state(k) for k in sorted(used)},
                    previewColors={k:swatch(k) for k in sorted(used) if k!='air'},
                    templates=self.templates,instances=self.instances,shapes=self.shapes)


class Pen:
    """Local +v points toward the back. Rotate block directions as well as geometry."""
    def __init__(self, land, x=0,z=0,n=0, shapes=None, base=0):
        self.land=land
        self.x,self.z,self.n,self.y=x,z,n%4,base
        self.shapes=land.shapes if shapes is None else shapes

    def at(self,u,v):
        x,z=turn(u,v,self.n)
        return self.x+x,self.z+z

    def rect(self,u,v,U,V):
        a,b=self.at(u,v),self.at(U,V)
        return tuple(f(x,y) for f in (min,max) for x,y in zip(a,b))

    def sub(self,u,v,n=0,y=0):
        return Pen(self.land,*self.at(u,v),self.n+n,self.shapes,self.y+y)

    def area(self,u,v,U,V,mask=None):
        assert u<=U and v<=V,(u,v,U,V)
        a=patch(self.land.grid if mask is None else mask,*self.rect(u,v,U,V))
        return np.rot90(a,self.n)

    def reserve(self,u,v,U,V):
        self.area(u,v,U,V,self.land.exclusion)[:]=1

    def floor(self,key,u,v,U=None,V=None):
        self.area(u,v,U if U is not None else u,V if V is not None else v)[:]=self.land.tile(key)

    def rim(self,key,u,v,U,V,width=1):
        outline(self.area(u,v,U,V),self.land.tile(key),width)

    def box(self,mat,u,y,v,U=None,Y=None,V=None,kind='box',**options):
        U=u if U is None else U
        V=v if V is None else V
        Y=y if Y is None else Y
        assert u<=U and y<=Y and v<=V,(mat,u,y,v,U,Y,V)
        x,z,X,Z=self.rect(u,v,U,V)
        self.shapes.append(dict(type=kind,material=mat,bounds=[x,y+self.y,z,X,Y+self.y,Z],**options))

    def bulb(self,key,u,y,v,rx,ry,rz):
        self.box(key,u-rx,y-ry,v-rz,u+rx,y+ry,v+rz,'ellipsoid')

    def edge(self,mat,u,y,v,U,V,width=1):
        self.box(mat,u,y,v,U,y,v+width-1)
        self.box(mat,u,y,V-width+1,U,y,V)
        self.box(mat,u,y,v+width,u+width-1,y,V-width)
        self.box(mat,U-width+1,y,v+width,U,y,V-width)

    def stair(self,kind,facing):
        return kind+str((facing+self.n)%4)

    def use(self,key,u,y,v,rot=0):
        x,z=self.at(u,v)
        self.land.instances.append(dict(template=key,x=x,y=self.y+y,z=z,rotation=(self.n+rot)%4*90))

    def stamp(self,key,build,u=0,y=0,v=0,rot=0,directional=False):
        # CampusScene rotates geometry but not directional block states.
        # Bake a separate orientation for templates containing stairs.
        n=(self.n+rot)%4
        if directional: key += '_'+str(n)
        if key not in self.land.templates:
            shapes=[]
            build(Pen(self.land,n=n if directional else 0,shapes=shapes))
            assert shapes,key
            self.land.templates[key]=shapes
        self.use(key,u,y,v,-self.n if directional else rot)
