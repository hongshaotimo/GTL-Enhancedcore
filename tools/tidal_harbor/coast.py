"""Bathymetry, coral shelves, causeways, plazas and paved foundations at real block resolution."""
import math

import cv2
import numpy as np

from berths import FACES, HALF, SEED, SIZE
from works import Land, Pen, material, outline, patch, state, swatch

for line in """
white white_concrete e5edf0
porcelain quartz_block f4efe5
foam white_terracotta dcc3b4
reed bamboo_planks dec06c
limestone end_stone_bricks e3dea8
aqua prismarine_bricks 60ac9d
teal waxed_oxidized_cut_copper 369286
marine cyan_concrete 288a98
cyan cyan_terracotta 3f7072
indigo blue_terracotta 364669
navy blue_concrete 254893
gilt yellow_concrete f4c653
brass yellow_terracotta cc913e
sky light_blue_concrete 45b7cc
tide cyan_stained_glass 4bb9cc
crystal light_blue_stained_glass 73d5e9
clear glass bde6ed
shellcap smooth_sandstone_slab[type=bottom] e7d9ac
ledge waxed_weathered_cut_copper_slab[type=bottom] 51aa97
brim dark_prismarine_slab[type=bottom] 1d5453
balm birch_planks cebb90
timber stripped_jungle_log 997248
bark jungle_wood 805835
lush jungle_leaves[persistent=true] 519544
fringe moss_carpet 68a344
orchid blue_orchid 55c4cd
allium allium b169d4
fan gtl_enhancedcore:coral_spray[waterlogged=true] ff7d7e
goldlight gtl_enhancedcore:quay_lantern f3c452
shoots gtl_enhancedcore:palm_shoots 7cab31
hibiscus gtl_enhancedcore:hibiscus db456e
""".strip().splitlines():
    k,block,rgb=line.split()
    material(k,block,int(rgb,16))
for n,f in enumerate(FACES):
    for k,name in [('blade','palm_frond'),('end','palm_tip'),('plume','palm_fan'),('bend','palm_bend')]:
        material(k+str(n),'gtl_enhancedcore:'+name+'[facing='+f+']',0x69a038)
    material('benchwood'+str(n),f'birch_stairs[facing={f}]',0xd8c89c)
    material('arch'+str(n),f'smooth_quartz_stairs[facing={f},half=top]',0xeadecf)


def noise(rng,wavelength):
    v=rng.random((SIZE//wavelength+1,)*2,dtype=np.float32)
    return cv2.resize(v,(SIZE,SIZE),interpolation=cv2.INTER_CUBIC)


class Chart(Land):
    def __init__(self):
        super().__init__()
        self.rng=np.random.default_rng(SEED)
        self.runs=np.zeros_like(self.grid)
        self.seabed()
        self.sea_count=len(self.profiles)

    def seabed(self):
        # All open water is at -2. The two-block freeboard makes the seawalls
        # and landings read clearly from the water. Stay above the bedrock.
        bars=noise(self.rng,76)*.62+noise(self.rng,19)*.29+noise(self.rng,5)*.09
        reef=noise(self.rng,13)*.76+noise(self.rng,3)*.24
        off=np.arange(-HALF,HALF,dtype='f')
        R=np.hypot(off[:,None]+212,off[None,:])
        # Contour the sheltered lagoon, with curved fingers of live coral and
        # a deeper navigation channel through the gap in the breakwater.
        angle=np.arctan2(off[None,:],off[:,None]+212)
        bed=R+10*np.sin(angle*5)+7*np.sin(angle*9+1.4)+3*np.sin(angle*21)
        bay=R<175
        shoals=((bed>87)&(bed<133))|((bed>31)&(bed<46))
        bars[bay]=(.23+.37*(np.exp(-((bed[bay]-109)/23)**2)+np.exp(-((bed[bay]-39)/14)**2))+.38*(bars[bay]-.26))
        reef[bay&shoals]=np.maximum(.40,reef[bay&shoals]+.16)
        channel=(np.abs(off[None,:])<30)&(off[:,None]<-214)&(off[:,None]>-420)
        bars[channel]*=.38
        del off,angle,R,bay,bed,shoals,channel
        levels=np.digitize(bars,[.22,.41,.62,.77]).astype('u1')
        del bars
        k=self.rng.integers(0,100,size=self.grid.shape,dtype='u1')
        for zone,water in enumerate([5,4,3,2,1]):
            hue=(0x155776,0x177d99,0x229dae,0x3bbdc0,0x68d7ca)[zone]
            region=levels==zone
            def marine(base,colour,mask,plant='water'):
                below=['air']+['water']*(water-1)+[plant,base]
                self.grid[region&mask]=self.profile('air',below=below,color=colour)
            marine(('marine','marine','sky','aqua','chalk')[zone],hue,True)
            marine(('deep','blue','aqua','sky','cream')[zone],hue+0x030404,reef<.36)
            marine(('blue','aqua','sky','cream','sand')[zone],hue+0x0e0e0c,reef>.64)
            if water>1:
                live=(reef>.77)|(reef<.16)
                marine('sand',hue-0x040800,live&(k<38),'pondweed')
                marine('blue',0x668da3 if water>3 else 0x9bc8c1,live&(k<10),'fan')
                marine('poolLight',0x71cfce,live&(k<1),'fan')
            else:
                marine('poolLight',0x9dded3,(reef>.69)&(k<2))
        # Contain source water on every border even when adjacent void chunks load.
        for edge,k in [(11,'blue'),(9,'deep'),(8,'jade'),(7,'shell'),(3,'aqua'),(2,'chalk'),(1,'deep')]:
            outline(self.grid,self.tile(k),edge)

    def raised(self,top,h):
        if not h:return self.tile(top)
        # Full masonry, no air gap under any foot or module. Coloured
        # stringcourses continue along the sides beneath the deck.
        middle=['shell']*h
        middle[-1]=top
        if h>=3:middle[-2]='aqua'
        if h>=5:middle[0]='deep'
        if h>=7:middle[-3]='cream'
        return self.profile('rock',above=middle)

    def shore(self):
        return np.array([s[0]=='air' and 'water' in s[1] or s[0]=='water' for s in self.profile_names])[self.grid]


def mosaic(p,u,v,rx,rz=None,height=0,star=True):
    """Eight-point wind rose with a pale centre, inlaid on the floor, never raised."""
    rz=rx if rz is None else rz
    view=p.area(u-rx,v-rz,u+rx,v+rz)
    z,x=np.ogrid[-rz:rz+1,-rx:rx+1]
    x,z=x/rx,z/rz
    r=np.hypot(x,z)
    X,Z=np.abs(x),np.abs(z)
    a,b=np.maximum(X,Z),np.minimum(X,Z)
    t=min(rx,rz)
    def paint(key,mask):
        view[mask]=p.land.raised(key,height)
    paint('teal', (r<=1)&(r>1-1.35/t))
    paint('cream',(r<=.91)&(r>.91-1.9/t))
    if t>18:
        paint('porcelain',(r<=.83)&(r>.83-1.5/t))
        paint('brass', (r<=.87)&(r>.73)&(b<1.3/t))
    if star:
        paint('teal',((a+b)+4*(a-b))<1.09)
        paint('cream',((a+b)+4*(a-b)<.92) & (x*z>=0))
        paint('deep',a+3.8*b<=1)
        paint('aqua',(a+4.1*b<=.9)&((x+z)*(x-z)*x*z>=0))
        paint('porcelain',(a+4.1*b<=.9)&((x+z)*(x-z)*x*z<0))
    paint('brass',r<=.21)
    paint('porcelain',r<=.15)
    paint('poolLight',r<max(.07,1.2/t))


def floor(p,u,v,U,V,h=0,base='plaza',step=12):
    grid=p.area(u,v,U,V)
    z,x=np.ogrid[v:V+1,u:U+1]
    grid[:]=p.land.raised(base,h)
    lines=(x%step==0)|(z%step==0)
    grid[lines]=p.land.raised('riser' if base!='riser' else 'shell',h)
    grid[(x%step==0)&(z%step==0)]=p.land.raised('cream',h)
    grid[(x%(step*2)==0)&(z%(step*2)==0)]=p.land.raised('poolLight',h)


def perimeter(p,u,v,U,V,keys,h=0):
    a=p.area(u,v,U,V)
    for i,key in enumerate(keys):
        if key is not None:outline(a if i==0 else a[i:-i,i:-i],p.land.raised(key,h))


def roads(p,e):
    land=p.land
    canvas=land.runs
    for x,z,X,Z,h in e.paths:patch(canvas,x-h,z-h,X+h,Z+h)[:]=1
    axis=np.arange(-HALF,HALF,dtype='f')
    r=np.hypot(axis[:,None],axis[None,:])
    from berths import RINGS
    for step in RINGS:
        canvas[np.abs(r-step)<=12]=1
    del r
    distance=cv2.distanceTransform(canvas,cv2.DIST_L2,5)
    # A quartz parapet course, a celadon ribbon, sandstone border and continuous clear centre.
    for n,key in [(1,'chalk'),(1.8,'teal'),(2.7,'cream'),(3.5,'shell'),(4.5,'plaza')]:
        land.grid[distance>=n]=land.tile(key)
    # Thin illuminated lozenges and occasional islands on long straights.
    z,x=np.ogrid[-HALF:HALF,-HALF:HALF]
    cross=(x+z)%24
    land.grid[(distance>1)&(distance<3.3)&(cross<2)]=land.tile('poolLight')
    land.grid[(distance>=5)&(cross==0)]=land.tile('riser')
    del cross,distance
    for r in RINGS:
        # Small sheltered lookouts on the outside of each arc.
        for i in range(144):
            q=math.tau*i/144
            a,b=round(math.cos(q)*(r+9)),round(math.sin(q)*(r+9))
            if abs(a)<20 or abs(b)<20 or np.any(p.area(a-3,b-3,a+3,b+3,canvas)==0):
                continue
            # Do not obstruct where a spur actually joins the causeway.
            if p.area(a-9,b-9,a+9,b+9,canvas).all(): continue
            p.stamp('post',post,a,0,b)
            if i%2==0:p.stamp('post',post,round(math.cos(q)*(r-9)),0,round(math.sin(q)*(r-9)))
    for x,z,X,Z,h in e.paths:
        if max(X-x,Z-z)<130:continue
        for i in range(24,max(X-x,Z-z)-9,32):
            a,b=(x+i,z) if x!=X else (x,z+i)
            if max(abs(a),abs(b))<951:continue
            for s in (-1,1):
                dx,dz=(s,0) if x==X else (0,s)
                if canvas[b+HALF+dz*(h+2),a+HALF+dx*(h+2)]:continue
                p.stamp('post',post,a+dx*(h-1),0,b+dz*(h-1))


def post(p):
    p.box('deep',0,1,0)
    p.box('cream',0,2,0)
    p.box('goldlight',0,3,0)


def cays(p):
    """Break the outer sea with small unoccupied islands wherever the shipping lanes allow it."""
    land=p.land
    rng=land.rng
    clear=cv2.distanceTransform((land.shore() & (land.exclusion==0)).astype('u1'),cv2.DIST_L2,5)
    clear[HALF-986:HALF+986,HALF-986:HALF+986]=0
    from fittings import palm
    for z,x in rng.integers(95,SIZE-95,size=(1800,2)):
        if clear[z,x]<78:continue
        radius=int(min(clear[z,x]-30,rng.integers(26,63)))
        clear[z-100:z+100,x-100:x+100]=0
        t=p.sub(int(x)-HALF,int(z)-HALF)
        n=radius+12
        v,u=np.ogrid[-n:n+1,-n:n+1]
        angle=math.pi*rng.random()
        U=u*math.cos(angle)-v*math.sin(angle)
        V=u*math.sin(angle)+v*math.cos(angle)
        a=np.arctan2(V,U)
        r=np.hypot(U,V*1.42)+3*np.sin(a*5)+4*np.sin(a*3+angle)+2*np.cos(a*8)
        area=t.area(-n,-n,n,n)
        area[r<=radius]=land.tile('sand')
        area[r<=radius-4]=land.profile('sand',above=['cream'])
        area[r<=radius-9]=land.profile('soil',above=['grass'],habitat=0)
        area[r<=radius-15]=land.profile('soil',above=['soil','grass'],habitat=1)
        for u,v in [(0,0),(-9,4),(6,10),(4,-10),(11,0),(-11,-8)]:
            if r[v+n,u+n]<=radius-10:
                height=2 if r[v+n,u+n]<=radius-15 else 1
                palm(t,u,v,int(rng.integers(8,15)),int(rng.integers(4)),height)
        land.features['cays']+=1


def emblem(p,ru,rv,h,variant):
    """A fan shell, an anchor or a tide dial. Normalised to the actual dock."""
    if variant==0 or min(ru,rv)<10:
        mosaic(p,0,0,ru,rv,h)
        return
    a=p.area(-ru,-rv,ru,rv)
    v,u=np.ogrid[-rv:rv+1,-ru:ru+1]
    x,z=u/ru,v/rv
    r=np.hypot(x,z)
    angle=np.arctan2(x,-z)
    t=min(ru,rv)
    w=max(.034,1.2/t)
    def paint(k,mask):a[mask]=p.land.raised(k,h)
    paint('teal',(r<1)&(r>1-w))
    paint('shell',(r<1-w)&(r>.88-w))
    paint('cream',(r<.91)&(r>.91-w))
    paint('poolLight',(r>.91-w)&(r<1)&(np.abs(np.sin(4*angle))<w*1.8))
    if variant==1:
        radius=np.hypot(x,z-.55)
        tang=np.arctan2(x,.55-z)
        shell=(r<.81)&(np.abs(tang)<.95)&(radius<1.21+.08*np.cos(tang*20))
        paint('teal',shell)
        paint('aqua',shell&(np.cos(tang*20)>.2))
        paint('cream',shell&(np.abs(np.sin(tang*10))<.22))
        paint('brass',(np.abs(x)+np.abs(z-.57))<.2)
    elif variant==2:
        rho=np.hypot(x,z+.48)
        u=np.abs(x)
        paint('teal',(rho>.09)&(rho<.23) | ((u<.075)&(z>=-.36)&(z<.64)))
        paint('teal',(z>-.22)&(z<-.1)&(u<.34))
        paint('teal',(r>.535)&(r<.67)&(z>.145))
        paint('teal',(np.abs(u-.58)<.135)&(z>.07+np.abs(u-.58)*1.3)&(z<.33))
        paint('brass',(u+np.abs(z-.58))<.13)
    else:
        paint('aqua',(r>.26)&(r<.78)&(np.cos(angle*4-r*6)>.01))
        paint('cream',(r>.23)&(r<.75)&(np.cos(angle*4-r*6)>.78))
        paint('brass',r<.21)
        paint('poolLight',r<.13)
