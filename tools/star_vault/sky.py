"""World-space cloud relief, layered deck profiles and the raised transit network."""
from functools import lru_cache
import math
import cv2
import numpy as np

from skyplan import SEED, HALF, SIZE, RADIUS, ORBITS, FACES
from works import Land, Pen, swatch, state, material, patch, outline

for line in """
navy blue_terracotta 353558
drillContact bedrock 474255
ink black_concrete 17182c
marine cyan_terracotta 34455d
flint polished_blackstone_bricks 28263f
pearl quartz_block ebe6d9
brass gold_block ebbd54
wheat cut_sandstone e8c48a
violet amethyst_block 9464bd
ice diamond_block 5cdef3
azure lapis_block 294492
lilac purple_terracotta 784578
mist white_stained_glass ecdcf6
glassIce light_blue_stained_glass 85bfe9
opal pearlescent_froglight ead6ff
frost calcite dddce5
haze light_gray_wool c1b7cb
fluff white_wool f1e9ed
drift snow_block eff9ff
cumulus white_concrete e4e7f7
nebula light_blue_terracotta 969ac5
twilight purple_concrete 5e337d
dusk light_blue_concrete 528cbd
night blue_concrete 252b61
gleam end_stone_bricks e3da99
flute quartz_pillar[axis=y] e3e0da
whiteBrick smooth_quartz_slab[type=top] e9e2dc
silver polished_diorite_slab[type=bottom] d2d2dc
starPane light_blue_stained_glass_pane[north=true,south=true,east=false,west=false] 9bc8f6
ril dark_prismarine_slab[type=bottom] 2e434f
tileTop polished_blackstone_brick_slab[type=top] 242038
cedarBark stripped_dark_oak_wood 49313a
bluebell cornflower 677fcd
allium allium c388dd
starbud azure_bluet e4c7f6
cloudPetal spore_blossom d591ab
iris gtl_enhancedcore:vault_iris 9b8de9
starlily gtl_enhancedcore:vault_starlily 97d9ff
wisteria gtl_enhancedcore:vault_wisteria 9e74bc
pendulum gtl_enhancedcore:vault_pendant f7e9ac
dome gtl_enhancedcore:vault_armillary ebba63
lamp gtl_enhancedcore:vault_lamp fff1ca
jewels gtl_enhancedcore:vault_geode 9585dd
""".strip().splitlines():
    k,b,c=line.split()
    material(k,b,int(c,16))
for n,direction in enumerate(FACES):
    material('scope'+str(n),'gtl_enhancedcore:vault_refractor[facing='+direction+']',0xc0964d)

# The same short profile vocabulary is used by all decks. The compressible deep part
# is expanded only when serializing. No separate biome renderer or chunk callbacks.
HULL=('shell','navy','ochre','navy','flint','flint','navy','graphite')
CLOUD_BASE=40


class Vault(Land):
    def __init__(self):
        super().__init__()
        self.clouds={}
        self.ponds=set()
        self.cirrus()

    def cirrus(self):
        # A shallow spiral carries the eye between the separate orbits in the atlas.
        rng=np.random.default_rng(SEED)
        field=np.zeros((SIZE,SIZE),np.float32)
        for span,strength in [(181,4.8),(69,3.5),(30,2.3),(14,1.2),(7,.5)]:
            grid=rng.standard_normal((SIZE//span+1,)*2).astype(np.float32)*strength
            field+=cv2.resize(grid,(SIZE,SIZE),interpolation=cv2.INTER_CUBIC)
        x=np.arange(-HALF,HALF,dtype=np.float32)
        for i in range(0,SIZE,256):
            z=x[i:i+256,None]
            r=np.hypot(x,z)
            t=np.arctan2(z,x)
            field[i:i+256]+=4.2*np.cos(.024*r+4*t)+2.5*np.cos(r*.051-2*t)
        ids=[]
        for h in range(28):
            # Altitude bands. The crests break up the flat horizon under the viaduct.
            k=('nebula','nebula','haze','cumulus','frost','fluff','drift')[h//4]
            col=tuple(round(a+(b-a)*h/27) for a,b in zip((25,29,63),(100,111,164)))
            shade=(col[0]<<16)+(col[1]<<8)+col[2]
            j=self.profile('air',color=shade)
            self.clouds[j]=('air',)*(48-h)+('mist' if h%5==0 else k,k,k,'cumulus')[:h+3]
            ids.append(j)
        self.grid[:]=np.take(np.array(ids,dtype=np.uint8),
                             np.clip(field+11,0,27).astype('u1'))
        self.features['cloudBands']=len(ids)

    @lru_cache(maxsize=None)
    def pond(self,base='blue',plant=None):
        i=self.profile('water',below=('water',base),above=((plant,) if plant else ()),
                       color=swatch(plant) if plant else {'poolLight':0x83dfea,'navy':0x264475,
                            'azure':0x325495,'violet':0x6063bb}.get(base,0x367790))
        self.ponds.add(i)
        return i

    @lru_cache(maxsize=None)
    def raised(self,top,h=0):
        if h==0:return self.tile(top)
        assert h>=3
        wall=['slate']*h
        wall[0]='navy'
        if h>=5:wall[1]='flint'
        if h>=7:wall[2]='ochre'
        if h>=9:wall[-4]='navy'
        wall[-3:]=['ochre','shell',top]
        return self.profile('navy',above=wall)

    def shore(self):
        return np.array([j in self.ponds for j in range(len(self.profiles))])[self.grid]

    def cloud_mask(self):
        return np.array([j in self.clouds for j in range(len(self.profiles))])[self.grid]

    def complete(self):
        # Match the first few open columns to the level under the deck, so that
        # no high-contrast vertical wall traces the contours of the skywalks.
        opened=self.cloud_mask().astype('u1')
        dist=cv2.distanceTransform(opened,cv2.DIST_L2,3)
        z,x=np.nonzero((opened==1)&(dist<18))
        datum=min(self.clouds)+9
        self.grid[z,x]=datum+np.rint((self.grid[z,x].astype('f4')-datum)*dist[z,x]/18).astype('i2')
        for i,profile in enumerate(self.profiles):
            if i in self.clouds:
                col=self.clouds[i]
            else:
                prefix=self.profile_names[i][1]
                col=prefix+HULL[len(prefix):]+('air',)*(CLOUD_BASE-1-len(HULL))+('cumulus','frost','haze')
            assert len(col)<52
            profile['below']=list(map(state,col))
        self.features['openSkyColumns']=int(self.cloud_mask().sum())


def octagon(p,u,v,U,V,cut,keys):
    """Successive stepped inlays running around a clipped rectangular terrace."""
    a=p.area(u,v,U,V)
    z,x=np.ogrid[0:V-v+1,0:U-u+1]
    x=np.minimum(x,U-u-x)
    z=np.minimum(z,V-v-z)
    d=np.minimum(np.minimum(x,z),np.floor((x+z-cut)*.7071))
    i=0
    for k,w in keys:
        a[(d>=i)&(d<i+w)]=p.land.tile(k)
        i+=w
    return d


def disk(p,u,v,r,mats):
    a=p.area(u-r,v-r,u+r,v+r)
    z,x=np.ogrid[-r:r+1,-r:r+1]
    rad=np.hypot(x,z)
    for size,k in mats:
        a[rad<=size+.35]=p.land.tile(k) if isinstance(k,str) else k
    return a,rad


def compass(p,u,v,r,h=0,bright=True):
    a=p.area(u-r,v-r,u+r,v+r)
    z,x=np.ogrid[-r:r+1,-r:r+1]
    d=np.hypot(x,z)
    def draw(k,mask):a[mask]=p.land.raised(k,h)
    for width,k in [(1,'flint'),(.963,'brass'),(.919,'navy'),(.87,'azure'),(.85,'navy'),(.75,'flint')]:
        draw(k,d<=r*width+.25)
    t=np.arctan2(z,x)
    if r>=13:
        draw('wheat',(d<r*.90)&(d>r*.79)&(abs(np.sin(16*t))*d<9))
        draw('paper',(d<r*.92)&(d>r*.76)&(abs(np.sin(4*t))*d<4))
        draw('navy',d<r*.694)
        draw('ochre',(d<=r*.656)&(d>=r*.656-1))
    for ang,length in [(math.pi/4,.63),(0,.90)]:
        s=np.sin(4*(t-ang))
        f=(t-ang+math.pi/4)%(math.pi/2)-math.pi/4
        inside=(np.cos(f)*d/(r*length)+abs(np.sin(f))*d/(r*.152))
        draw('ochre',inside<=1.16)
        draw('wheat',inside<=1.01)
        draw('pearl' if bright else 'poolLight',(inside<=1.01)&(s<=0))
        draw('brass',(abs(d*np.sin(f))<.55)&(d<=r*length))
    for w,k in [(.185,'brass'),(.145,'flint'),(.112,'azure'),(.071,'poolLight')]:
        draw(k,d<=max(w*r,.5))
    draw('opal',d<.7)


def lines(p,r,limit):
    land=p.land
    x0=-r-13
    sub=p.area(x0,x0,-x0,-x0)
    z,x=np.ogrid[x0:-x0+1,x0:-x0+1]
    if limit:
        d=np.maximum(np.maximum(abs(x),abs(z))-r,(abs(x)+abs(z)-limit)*.7071)
    else:
        d=np.hypot(x,z)-r
    a=np.abs(d)
    for k,t in [('navy',11.55),('wheat',10.5),('chalk',9.5),('riser',7.5),
                ('brass',6.5),('marine',5.5),('navy',4.5),('plaza',3.5)]:
        sub[a<t]=land.tile(k)
    sub[(a<.46)&((x+z)%8==0)]=land.tile('paper')


def streets(p,e):
    land=p.land
    lines(p,RADIUS,None)
    for r,m in ORBITS:lines(p,r,m)
    for x,z,X,Z,h in sorted(e.paths,key=lambda a:a[-1]):
        a=p.area(x-h,z-h,X+h,Z+h)
        for j,k in enumerate(['navy','wheat','chalk','marine','riser','plaza']):
            if j>h-2:break
            a[j:-j or None,j:-j or None]=land.tile(k)
        if h>=7:
            if x==X:
                a[:,h-2:h+3]=land.tile('navy')
                a[::12,h]=land.tile('paper')
                a[::12,2]=a[::12,-3]=land.tile('poolLight')
            else:
                a[h-2:h+3,:]=land.tile('navy')
                a[h,::12]=land.tile('paper')
                a[2,::12]=a[-3,::12]=land.tile('poolLight')
    # Pinstriped, inset constellations on the four main promenades.
    for n in range(4):
        q=p.sub(0,0,n)
        q.floor('navy',-11,81,11,219)
        for s in (-1,1):
            for d,k in [(10,'wheat'),(9,'pearl'),(8,'pearl'),(7,'brass'),(6,'shell'),
                        (5,'chalk'),(4,'paper'),(3,'flint')]:
                q.floor(k,s*d,81,s*d,219)
        pts=[(-1,0),(1,5),(-1,8),(-2,11),(2,15),(1,21)]
        for step in (85,109,133,157,181):
            for (x,z),(X,Z) in zip(pts,pts[1:]):
                for j in range(z,Z):
                    q.floor('ochre',round(x+(X-x)*(j-z)/(Z-z)),step+j)
            for x,z in pts:q.floor('paper',x,z+step)
    for x in (-820,820):
        for z in (-916,-641,-420,0,332,469,676,916):
            compass(p,x,z,7)
    for n in range(4):
        for r,_ in ORBITS:compass(p.sub(0,0,n),0,r,10)


def shaft(q):
    q.box('flint',-2,-49,-2,2,-8,2)
    q.box('navy',-1,-47,-3,1,-9,3)
    q.box('navy',-3,-47,-1,3,-9,1)
    for y in [-31,-21,-12]:
        q.box('brass',-3,y,-3,3,y,3)
        q.box('slate',-3,y+1,-3,3,y+1,3)
    for i in range(4):
        t=q.sub(0,0,i)
        t.box('wheat',0,-32,3,0,-13,3)
        t.box('paper',0,-16,3,0,-14,3)
    for y,w in [(-15,4),(-13,5),(-11,7),(-9,8)]:
        q.box('navy',-w,y,-w,w,y+1,w)
    q.box('ochre',-7,-10,-7,7,-10,7)


def beams(p,e):
    # All poles and braces are below the deck. Axis crossings share one pier.
    placed=set()
    def pier(x,z):
        if max(abs(x),abs(z))<100 or (x,z) in placed:return
        placed.add((x,z))
        p.stamp('shaft',shaft,x,0,z)
    for j in range(32):
        theta=j*math.tau/32
        x=round(RADIUS*math.cos(theta))
        z=round(RADIUS*math.sin(theta))
        pier(x,z)
        for d in (-1,1):
            for k in range(1,8):
                t=theta+d*2.6*k/RADIUS
                i,l=round(RADIUS*math.cos(t)),round(RADIUS*math.sin(t))
                p.box('navy',i-3,-23+2*k,l-3,i+3,-9,l+3)
                p.box('ochre',i-2,-24+2*k,l-2,i+2,-24+2*k,l+2)
    for n in range(4):
        q=p.sub(0,0,n)
        for v in (106,150,192):
            pier(*q.at(0,v))
            for s in (-1,1):
                for i in range(1,8):
                    b=v+s*(2*i+3)
                    q.box('navy',-4,-23+2*i,b-1,4,-9,b+1)
                    q.box('wheat',-4,-24+2*i,b-1,4,-24+2*i,b+1)
        for r,m in ORBITS:
            limit=m-r
            for u in range(-limit,limit+1,68):pier(*q.at(u,r))
            for k in range(0,r-limit,51):pier(*q.at(limit+k,r-k))
    for x,z,X,Z,h in e.paths:
        extent=X-x+Z-z
        if extent<50:continue
        for i in range(0,extent,62):
            a,b=x+(i if X!=x else 0),z+(i if Z!=z else 0)
            if abs(a)+abs(b)>325:pier(a,b)
    p.land.features['piers']=len(placed)


def balustrades(p):
    land=p.land
    opened=land.cloud_mask().astype('u1')
    # Build the guard after all courts and connectors. Junctions are open by construction.
    edge=(cv2.dilate(opened,np.ones((3,3),'u1'))>opened)
    assert not (edge & land.shore()).any()
    a=land.grid
    a[edge]=land.profile('navy',above=('glassIce','cap'),color=0xb3c3dd)
    z,x=np.nonzero(edge)
    # Both diagonals get regular lamp posts, even when x+z is constant.
    chosen=(np.where((x-HALF)*(z-HALF)>0,x-z,x+z-2*HALF)%14==0)
    a[z[chosen],x[chosen]]=land.profile('navy',above=('navy','brass','lamp'),color=0xffda87)
    # Retain simple glass handrails between the larger lights.
    land.features['guardBlocks']=int(edge.sum())
    land.features['guardLights']=int(chosen.sum())

def cloud_banks(p):
    """Wind-rolled billows below the causeways. Keep the service chamber entirely clear."""
    import random
    rng=random.Random(SEED)
    def bank(t,kind):
        randomizer=random.Random(kind*5519)
        # Core shadows are cool, with white shoulders towards the top and translucent rims.
        for i in range(8):
            x=randomizer.randint(-26,26)
            z=randomizer.randint(-12,12)
            y=randomizer.randint(-3,3)-abs(x)//8
            r=randomizer.randint(7,15)
            mat=['fluff','cumulus','drift','frost'][i%4]
            if i%3==0:t.bulb('mist',x,y,z,r+2,r*2//3+1,r+1)
            t.bulb(mat,x,y,z,r,r*2//3,r-1)
            if i%2==0:
                t.bulb('mist',x+5,y+4,z-3,r//2+2,r//2+1,r//2+2)
                t.bulb('drift',x+5,y+4,z-3,r//2,r//2,r//2)
                t.box('opal',x+5,y+4+r//2,z-3)
    for z in range(-2720,2721,118):
        for x in range(-2720,2721,118):
            a,b=x+rng.randint(-35,35),z+rng.randint(-35,35)
            if max(abs(a),abs(b))<330:continue
            if int(p.land.grid[HALF+b,HALF+a]) not in p.land.clouds:continue
            kind=rng.randrange(7)
            p.stamp('bank'+str(kind),lambda t:bank(t,kind),a,rng.randint(-34,-26),b,rng.randrange(4))
            p.land.features['cloudBanks']+=1
    for n in range(4):
        q=p.sub(0,0,n)
        for a,b,h in [(88,118,-33),(130,48,-28),(138,92,-31),(139,161,-39),
                      (181,145,-35),(100,192,-29),(220,133,-33),(260,180,-28),
                      (285,99,-32),(257,255,-32),(161,277,-31),(188,29,-38)]:
            kind=rng.randrange(7)
            q.stamp('bank'+str(kind),lambda t:bank(t,kind),a,max(h,-34),b,rng.randrange(4))
            p.land.features['cloudBanks']+=1
