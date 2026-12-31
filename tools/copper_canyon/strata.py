"""Banded desert rock, braided tributaries, wooded gallery forest and inlaid paving."""
import cv2
import numpy as np

from wards import FACES, SIZE, SEED
from works import Land, Pen, patch, material, outline, state

for line in """
rust smooth_red_sandstone c56d38
redrock red_sandstone b75a29
brickwork cut_red_sandstone ca7136
talus terracotta a35c46
carmine red_terracotta 9f4031
darkred brown_terracotta 6f4230
wine black_terracotta 462c29
dust white_terracotta d5ad94
buff cut_sandstone e4d2a5
deco chiseled_sandstone e1c188
flank chiseled_red_sandstone b65c29
dune orange_terracotta c26334
saffron yellow_terracotta c98931
patina waxed_oxidized_cut_copper 40958a
oxide waxed_oxidized_copper 439482
malachite dark_prismarine 265656
band waxed_copper_block c37952
metal waxed_exposed_cut_copper a37c61
bronze raw_gold_block d29834
gold gold_block f8be47
gunmetal polished_blackstone_bricks 392f39
stud chiseled_polished_blackstone 382e37
iron polished_blackstone 352e37
mantle smooth_basalt 494952
railcap polished_blackstone_brick_slab[type=bottom] 40363a
waxcap waxed_cut_copper_slab[type=bottom] c5784f
jadecap waxed_oxidized_cut_copper_slab[type=bottom] 54a490
sandcap smooth_sandstone_slab[type=bottom] e2cd99
brickcap smooth_red_sandstone_slab[type=bottom] c46932
rib chain[axis=x] 3d3e48
pole chain[axis=z] 3d3e48
azure cyan_concrete 238a9c
tileblue cyan_terracotta 436a68
glassblue cyan_stained_glass 4598a5
lazuli blue_terracotta 545b76
ochreglass yellow_stained_glass ffb33d
ruby red_stained_glass 963e22
mahogany mangrove_planks 834131
redcloth red_wool a02d25
linen white_wool e9dfc7
ocean cyan_wool 297779
yellow yellow_wool e8b234
twig acacia_wood 695445
leafy acacia_leaves[persistent=true] 7e973f
leafgold gtl_enhancedcore:maple_canopy[shade=2] d4a739
leaflime azalea_leaves[persistent=true] 779244
legstone dripstone_block 8a6f61
dry coarse_dirt 947057
blueflower cornflower 5670c0
sage gtl_enhancedcore:canyon_agave 48a897
fig gtl_enhancedcore:canyon_pear 869d35
torchflower gtl_enhancedcore:canyon_ocotillo b34524
globe gtl_enhancedcore:canyon_lantern f7bf57
henna gtl_enhancedcore:hibiscus d94735
coralroot gtl_enhancedcore:coral_spray[waterlogged=true] d66354
gravel gravel 817665
azuretile prismarine_bricks 69b5a6
""".strip().splitlines():
    k,b,c=line.split()
    material(k,b,int(c,16))

for n,f in enumerate(FACES):
    for k,name,color in [('gear','gear',0xc27d39),('dial','dial',0xf9db94),('seal','sun',0xe0a531)]:
        material(k+str(n),'gtl_enhancedcore:canyon_'+name+'[facing='+f+']',color)
    for k,name,kind in [('tread','smooth_sandstone','bottom'),('archstone','smooth_sandstone','top'),
                        ('railstep','polished_blackstone_brick','top'),('roofstep','waxed_cut_copper','bottom')]:
        material(k+str(n),name+'_stairs[facing='+f+',half='+kind+']',0xd59c61)


class Canyon(Land):
    def __init__(self):
        super().__init__()
        self.rng=np.random.default_rng(SEED)
        self.grid[:]=self.tile('talus')
        self.deck={}
        cv2.setNumThreads(1)

    def raised(self,k,h):
        if not h:return self.tile(k)
        if (k,h) not in self.deck:
            above=['brickwork']*h
            for j,name in [(0,'gunmetal'),(1,'copper'),(h-4,'rust'),(h-3,'cream'),(h-2,'slate'),(h-1,k)]:
                if 0<=j<h:above[j]=name
            self.deck[k,h]=self.profile('redrock',above=above)
        return self.deck[k,h]

    def shore(self):
        return np.array([k=='water' or 'water' in b for k,b,*_ in self.profile_names])[self.grid]

    def pool(self,depth,floor='azuretile',drop=2,plant='water',color=0x349d96):
        cells=['air']*drop+[plant]+['water']*(depth-1)+[floor]
        return self.profile(cells[0],below=cells[1:],color=color)


def pave(p,u,v,U,V,base='buff',stripe='cream',step=13,h=0):
    t=p.land
    a=p.area(u,v,U,V)
    a[:]=t.raised(base,h)
    if step:
        a[(step//2-v)%step::step,:]=t.raised(stripe,h)
        a[:,(step//2-u)%step::step]=t.raised(stripe,h)


def rim(p,u,v,U,V,inks,h=0):
    for i,k in enumerate(inks):
        a=p.area(u+i,v+i,U-i,V-i)
        outline(a,p.land.raised(k,h))


def sun(p,x,z,ru,rv,h=0,style=0):
    """A flush, scaled gear or lozenge with an eight-point oxidised copper compass."""
    t=p.land
    a=p.area(x-ru,z-rv,x+ru,z+rv)
    v,u=np.mgrid[-rv:rv+1,-ru:ru+1]
    u=u/ru
    v=v/rv
    phi=np.arctan2(v,u)
    d=np.hypot(u,v)
    def ink(q,k):a[q]=t.raised(k,h)
    if style==2:
        d=np.maximum(np.abs(u),np.abs(v))*.68+np.hypot(u,v)*.32
    ink(d<.88+.11*(np.cos(phi*16)>.24),'slate')
    ink(d<.84+.11*(np.cos(phi*16)>.48),'copper')
    ink(d<.75,'cream')
    ink((d<.7)&(d>.65),'metal')
    tip=.26+.45*np.abs(np.cos(4*phi))**3
    ink(d<tip,'patina')
    ink((d<tip*.88)&(np.sin(8*phi)<0),'slate' if style!=1 else 'copper')
    ink(d<.27,'copper')
    ink(d<.19,'cream')
    ink(d<.13,'paper')


def approaches(p,city):
    t=p.land
    lane=np.zeros_like(t.grid)
    for x,z,X,Z,w in city.paths:
        patch(lane,x-w,z-w,X+w,Z+w)[:]=1
    depth=cv2.distanceTransform(lane,cv2.DIST_C,3)
    for i,k in enumerate(['gunmetal','copper','cream','buff','dust','granite','cream','buff'],1):
        t.grid[depth>=i]=t.tile(k)
    for x,z,X,Z,w in city.paths:
        if X-x+Z-z<28:continue
        if x==X:
            slab=patch(t.grid,x-w+3,z,x+w-3,Z)
            slab[(-z)%18::18]=t.tile('cream')
            for u in (x-w+1,x+w-1):patch(t.grid,u,z,u,Z)[(-z)%18::18]=t.tile('paper')
        else:
            slab=patch(t.grid,x,z-w+3,X,z+w-3)
            slab[:,(-x)%18::18]=t.tile('cream')
            for v in (z-w+1,z+w-1):patch(t.grid,x,v,X,v)[:,(-x)%18::18]=t.tile('paper')
    for v in (944,1460,2060):
        for n in range(4):
            q=p.sub(0,0,n)
            for x in range(-v+20,v-20,72):
                q.floor('copper',x-1,-v-8,x+1,-v+8)
                q.floor('slate',x,-v-7,x,-v+7)
                for j in (-5,0,5):q.floor('paper',x,j-v)
            # Inlaid copper roundels mark the way to the next tier.
            q.floor('buff',v-18,-v-18,v+18,-v+18)
            sun(q,v,-v,16,16)
            q.reserve(v-18,-v-18,v+18,-v+18)
    t.exclusion|=lane
    for r in city.courts:p.reserve(*r.box)
    p.reserve(-192,-232,192,179)
    p.reserve(-157,178,157,455)


def escarpment(t,x,z,rx,rz,height,phase):
    """Carve individual buttresses with nearly level banding but deeply stepped sides."""
    a=patch(t.grid,x-rx,z-rz,x+rx,z+rz)
    b,c=np.mgrid[-rz:rz+1,-rx:rx+1]
    d=np.hypot(c/rx,b/rz)
    angle=np.arctan2(b/rz,c/rx)
    outline=d+.056*np.sin(5*angle+phase)+.04*np.cos(8*angle)+.017*np.sin(.62*c+.2*b)
    h=np.clip((.87-outline)*3.4,0,1)*height
    h=(h*.65+np.floor(h/9)*3+.015*height*np.sin(c*.51)).astype('i')
    h=np.clip(h,0,64)
    sel=h>0
    a[sel]=t.banks[h[sel]]
    t.features['buttresses']+=1


def strata(t):
    stacks=['redrock','rust','rust','dune','talus','brick','brick','dune','saffron','brickwork','rust',
            'talus','talus','carmine','carmine','darkred','brick','brick','rust','dune','dust','dune',
            'brick','carmine','talus','redrock','dune','saffron','rust','brickwork','brickwork','rust',
            'brick','brick','carmine','darkred','darkred','redrock','brick','dune','carmine','talus',
            'dust','brick','rust','rust','rust','brickwork','saffron','dune','carmine','brick','carmine',
            'talus','talus','dune','rust','brick','carmine','brick','rust','dune','brickwork','saffron','rust']
    t.banks=np.array([t.profile(stacks[0],below=['rust','redrock','carmine','talus'],above=stacks[1:h+1],
                      color=0x813727+(h//2)*0x020201) for h in range(65)],dtype='u1')


def desert(t):
    """Use a river valley noise field and sheltered slopes outside the survey lines."""
    grid=t.grid
    rng=t.rng
    def field(period):
        v=rng.standard_normal((SIZE//period+2,)*2,dtype='f')
        return cv2.resize(v,(SIZE,SIZE),interpolation=cv2.INTER_CUBIC)
    virgin=t.exclusion==0
    room=cv2.distanceTransform(virgin.astype('u1'),cv2.DIST_L2,5)
    plateau=field(184)*.56+field(79)*.28+field(39)*.18+field(12)*.07+field(5)*.026
    vein=np.abs(field(297)*.65+field(120)*.31+field(45)*.09)
    rock=np.clip((plateau+.24)*71,0,64)
    rock=np.minimum(rock,np.clip((vein-.17)*214,0,64))
    rock=np.minimum(rock,np.clip((room-10+field(32)*3.8)*1.12,0,64))
    rock=(rock*.45+np.floor(rock/5)*2.75).astype('u1')
    rock[~virgin]=0
    openland=virgin&(rock==0)
    # Pack the mineral colours in large continuous veins. A narrow riparian strip
    # breaks the red stone at the foot of the cliffs and carries a gallery forest.
    grit=field(17)+field(6)*.27
    grid[openland]=t.tile('dune')
    grid[openland&(grit>.17)]=t.tile('rust')
    grid[openland&(grit>1.04)]=t.tile('saffron')
    grid[openland&(grit<-.67)]=t.tile('talus')
    grid[openland&(grit<-1.35)]=t.tile('redrock')
    grid[rock>0]=t.banks[rock[rock>0]]
    t.features['cliffColumns']=int((rock>0).sum())
    del plateau,rock
    green=openland&((vein<.23+.029*grit)|(grit<-1.5))
    grass0=t.profile('grass',below=('soil','soil'),habitat=2)
    grid[green]=grass0
    grid[green&(grit>.21)]=t.open
    grid[green&(grit<-.7)]=t.wood
    wet=virgin&(vein<.105)&(room>2)
    for limit,d in [(.105,1),(.08,2),(.04,3)]:
        grid[wet&(vein<limit)]=t.pool(d,drop=1,color={1:0x50a49b,2:0x338988,3:0x1f6779}[d])
    pattern=rng.integers(0,160,size=grid.shape,dtype='u1')
    grid[wet&(pattern<3)&(grit<.7)]=t.profile('lily',below=['water','water','azuretile'],color=0x438880)
    grid[wet&(pattern==3)]=t.profile('lotus',below=['water','water','azuretile'],color=0x8f7871)
    grid[wet&(pattern>151)]=t.pool(2,'blue',1,'pondweed',0x398c83)
    del vein,grit,wet
    dry=openland&~green&(room>2)
    for lo,hi,plant in [(0,2,'sage'),(2,3,'fig'),(3,4,'torchflower')]:
        grid[dry&(pattern>=lo)&(pattern<hi)]=t.profile('rust',above=[plant],color=0xac6b41)
    del pattern,dry
    # Tree roots only on suitable slopes, away from structures including
    # their outermost foliage blocks. Clear the banks and all court borders.
    candidates=(green&(room>15)&np.isin(grid,[grass0,t.open,t.wood]))
    trees=0
    for i in range(18,SIZE-19,17):
        x=np.arange(18,SIZE-19,17)
        x+=rng.integers(-6,7,size=x.size)
        z=i+rng.integers(-6,7,size=x.size)
        for a,b in zip(x[candidates[z,x]],z[candidates[z,x]]):
            t.trees.append((int(a),int(b),int(rng.choice([0,0,1,2,2,3,4,5]))))
            trees+=1
    t.features['woodlandTrees']=trees
    for w,k in [(11,'slate'),(10,'brickwork'),(8,'cream'),(3,'copper'),(2,'darkred'),(1,'gunmetal')]:
        outline(grid,t.tile(k),w)
