"""The autumn and winter maps share the placement pen and the binary column format."""
import cv2
import numpy as np
from plan import SEED, SIZE, HALF, FACES
from works import Pen, Land, material, outline, patch, state
from generate import shapes

for line in """
snow snow_block ecf4f9
frost gtl_enhancedcore:cedar_bough 447067
drift gtl_enhancedcore:cedar_drift f5f8fc
berries gtl_enhancedcore:cedar_berries 9a4834
amber gtl_enhancedcore:cedar_lantern ffc854
chime gtl_enhancedcore:cedar_chime ecaa46
star gtl_enhancedcore:cedar_star ffd76e
icicles gtl_enhancedcore:cedar_icicles b5d4ef
ice packed_ice a4cede
azure blue_ice 73b0d4
cyan cyan_terracotta 586165
ivory calcite e8e7df
smoke light_gray_stained_glass b8c3cf
crystal light_blue_stained_glass 91b8cb
patina waxed_oxidized_cut_copper 448178
warm waxed_exposed_cut_copper b17a61
gold gold_block eec35a
honey honeycomb_block e8a427
snowbrick white_concrete e2e6eb
wine red_wool 933937
timber stripped_spruce_wood 966644
charcoal deepslate 44454c
mulch mud_bricks 896a58
trim polished_blackstone_bricks 39303a
quarry cobbled_deepslate 544f53
boulder cobblestone 83858a
silt clay a9b2c2
""".strip().splitlines():
    k, b, c = line.split()
    material(k,b,int(c,16))
for key, name, color in [('wreath','cedar_wreath',0x397750),('woodpile','cedar_log_pile',0x865536)]:
    for i, face in enumerate(FACES):
        material(key+str(i),'gtl_enhancedcore:'+name+'[facing='+face+']', color)


class Vale(Land):
    def __init__(self):
        super().__init__()
        self.grid.fill(self.tile('snow'))
        self.icefield = self.profile('air',below=('ice','azure','silt'),color=0x94bfd4)
        self.pond = self.profile('air',below=('water','water','water','azure','silt'),color=0x40768a)
        self.deep = self.profile('air',below=('water','water','water','water','blue'),color=0x366579)
        self.ripple = self.profile('air',below=('water','water','ice','silt'),color=0x659ba9)
        self.glow = self.profile('air',below=('water','water','water','poolLight'),color=0xc1e7ec)
        self.shelf = self.profile('air',below=('snow','ice','silt'),color=0xe0edf4)
        self.rocky = self.profile('air',below=('boulder','stone','silt'),color=0x898f96)
        self.inlay = self.profile('crystal',below=('poolLight','slate'),color=0xafdeeb)

    def raised(self, surface, h):
        if not h: return self.tile(surface)
        deck = ['rock']*h
        deck[-1] = surface
        if h>=2: deck[0] = 'slate'
        if h>=4: deck[-2] = 'timber'
        if h>=6: deck[-3] = 'basalt'
        return self.profile('quarry',above=deck)

    def shore(self):
        return np.array([k in ('water','air') for k,*_ in self.profile_names])[self.grid]


def flagstone(p,x,z,X,Z,h=0,key='paver',period=10):
    t=p.land
    tile=p.area(x,z,X,Z)
    tile[:]=t.raised(key,h)
    tile[period//2::period,:]=t.raised('plaza',h)
    tile[:,period//2::period]=t.raised('plaza',h)
    tile[period//2::period,period//2::period]=t.raised('cyan',h)


def edging(p,x,z,X,Z,lines,h=0):
    for i,k in enumerate(lines):
        if k: p.rim(k,x+i,z+i,X-i,Z-i) if not h else outline(
                p.area(x+i,z+i,X-i,Z-i),p.land.raised(k,h))


def snowflake(p,ru,rv,h=0,spokes=8):
    """Flush metal ribs and crystal branches. No raised part in a building envelope."""
    t=p.land
    a=p.area(-ru,-rv,ru,rv)
    Z,X=np.ogrid[-rv:rv+1,-ru:ru+1]
    radius=min(ru,rv)
    x,z=X*(radius/ru),Z*(radius/rv)
    r=np.hypot(x,z)
    phi=np.pi/spokes
    theta=(np.arctan2(x,z)+phi)%(2*phi)-phi
    u,v=r*np.cos(theta)/radius,np.abs(r*np.sin(theta))/radius
    def paint(k,mask): a[mask]=t.raised(k,h)
    paint('cyan',r<=radius)
    paint('plaza',r<radius-1)
    paint('riser',r<radius-2)
    paint('cyan',(r<.87*radius)&(r>=.84*radius))
    paint('copper', (v<.047)&(u<.93))
    paint('slate',(v<.029)&(u<.97))
    paint('chalk',(v<.012)&(u<.93))
    for start,stop in ((.32,.50),(.53,.72),(.69,.83)):
        d=np.abs(v-(u-start)*.86)
        paint('cyan',(d<.044)&(u<stop))
        paint('chalk',(d<.016)&(u<stop))
    paint('paper',(v+np.abs(u-.92))<.048)
    paint('slate',r<.205*radius)
    paint('copper',r<.159*radius)
    paint('paper',r<.115*radius)
    paint('warm',r<.074*radius)


def streets(p,town):
    t=p.land
    # Four canals rise through the forest diagonally. The two banks meet on
    # broad, level bridges wherever the radial approaches cross them.
    for sx in (-1,1):
        for sz in (-1,1):
            for j in range(838,2700):
                a,b=j*sx,j*sz
                ice=t.grid[b+HALF,a+HALF-42:a+HALF+43]
                ice[:]=t.tile('snow')
                ice[3:-3]=t.tile('slate')
                ice[5:-5]=t.tile('cedar')
                ice[6:-6]=t.tile('rock')
                ice[16:-16]=t.tile('cream')
                ice[17:-17]=t.tile('slate')
                ice[19:-19]=t.icefield
                ice[27:-27]=t.pond
                if j%16==0: ice[[8,76]]=t.tile('paper')
                if j%9==0: ice[[24,60]]=t.glow
                t.exclusion[b+HALF,a+HALF-42:a+HALF+43]=1
    # Short paths first, so large avenue junctions stay continuous.
    for x,z,X,Z,r in sorted(town.paths,key=lambda s:s[4]):
        p.reserve(x-r-2,z-r-2,X+r+2,Z+r+2)
        view=p.area(x-r,z-r,X+r,Z+r)
        if x!=X: view=view.T
        view[:]=t.tile('paver')
        view[:,[0,-1]]=t.tile('slate')
        view[::12,[0,-1]]=t.tile('paper')
        if r>=5:
            view[:,[1,-2]]=t.tile('cedar')
            view[:,[2,-3]]=t.tile('plaza')
            view[::9,3:-3]=t.tile('plaza')
        if r>=7:
            view[:,[3,-4]]=t.tile('timber')
            view[:,4:-4]=t.tile('rock')
            view[::12,3:-3]=t.tile('paver')
            view[::12,[3,-4]]=t.tile('paper')
            view[::12,r]=t.tile('copper')
    t.features['iceWalks']=4


def hills(t):
    """Start the ridges gently outside the built area. A column holds the whole
    soil section; only the fir crowns use the compact WLG1 planting records."""
    rng=np.random.default_rng(SEED)
    def noise(n):
        return cv2.resize(rng.random((n,n),dtype=np.float32),(SIZE,SIZE),interpolation=cv2.INTER_CUBIC)
    for (x,y,z,X,Y,Z),k,_ in shapes(t):
        if Y>=0:patch(t.exclusion,x,z,X,Z)[:]=1
    empty=(t.exclusion==0) & (t.grid==t.tile('snow'))
    distance=cv2.distanceTransform(empty.astype('u1'),cv2.DIST_L2,3)
    weight=noise(39)
    weight*=.61
    weight+=.27*noise(87)
    weight+=.12*noise(255)
    levels=np.clip((weight-.32)*67,0,39)
    levels=np.minimum(levels,np.maximum(0,(distance-5)*.31))
    H=levels.astype('u1')
    del levels
    # Shadows on the plate map come from terrain altitude; steps in the game
    # world are made from stable snow blocks, not meltable snow layers.
    height_ids=[]
    tree_ids=[]
    for h in range(40):
        above=['stone']*h
        if h: above[-1]='snow'
        if h>1: above[-2]='silt'
        base='stone' if h else 'snow'
        height_ids.append(t.profile(base,above=above,color=(0xc4d2df+(h//2)*0x020201)))
        tree_ids.append(t.profile(base,above=above,color=0x325b5c,habitat=1))
    t.grid[empty]=np.array(height_ids,'u1')[H[empty]]
    flat=empty & (H==0)
    detail=noise(520)
    # Winding ponds and low exfoliated rock ribs, confined to garden margins.
    shore=flat & (distance>10) & (weight<.242)
    t.grid[shore]=t.tile('ice')
    t.grid[shore & (weight<.222)]=t.icefield
    t.grid[shore & (weight<.203)]=t.ripple
    t.grid[shore & (weight<.187)]=t.pond
    t.grid[shore & (weight<.14)]=t.deep
    t.grid[flat & (weight>.267)&(detail>.84)]=t.tile('silt')
    t.grid[flat & (weight>.256)&(detail<.15)]=t.tile('ivory')
    cover=flat & ~shore & (distance>3)
    accents=rng.integers(0,256,cover.shape,dtype='u1')
    t.grid[cover & (detail>.615) & (accents<28)]=t.profile('snow',above=['drift'])
    t.grid[cover & (weight>.25) & (detail>.643)&(accents<3)]=t.profile('hummock',above=['berries'])
    # A jittered lattice keeps stems separated. The whole 9x9 crown has to
    # remain inside the free area, including when the root is high on a bank.
    z,x=np.mgrid[9:SIZE-9:10,9:SIZE-9:10]
    x+=rng.integers(-3,4,x.shape)
    z+=rng.integers(-3,4,z.shape)
    shelter=noise(113)[z,x]
    plant=(distance[z,x]>7.3)&(~shore[z,x]) & (rng.random(x.shape)<.035+.46*shelter**2)
    x,z=x[plant],z[plant]
    t.grid[z,x]=np.array(tree_ids,'u1')[H[z,x]]
    t.trees=list(zip(x.tolist(),z.tolist(),[3]*len(x)))
    t.features['forestTrees']=len(t.trees)
    t.features['ridgeHeight']=int(H.max())
    t.features['naturalPondArea']=int(shore.sum())
    t.features['sprigs']=int((cover & (weight>.25) & (detail>.643)&(accents<3)).sum())
