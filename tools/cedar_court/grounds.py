"""Winter borders, long-distance trail markers and the great machine gardens."""
import numpy as np
from plan import HALF,S
from cabins import spruce, fir, bollard, seat
from winter import patch
from landmarks import spire


def beacon(q):
    # Carved stone foot, timber lantern room, open belfry, and copper spire.
    for k,h,H,r in [('slate',1,2,4),('riser',3,3,4),('quarry',4,6,3),('timber',7,7,3),
                     ('copper',8,8,3),('cedar',9,17,3),('deep',18,18,4),('snow',19,19,4)]:
        q.box(k,-r,h,-r,r,H,r)
    for n in range(4):
        a=q.sub(0,0,n)
        for x in (-3,3):
            a.box('post',x,4,-3,x,17,-3)
            a.box('copper',x,5,-3)
            a.box('post',x,20,-3,x,25,-3)
        a.box('paper',-2,10,-3,2,15,-3)
        a.box('glass',-2,10,-4,2,15,-4)
        for x in (-3,0,3):a.box('timber',x,10,-4,x,16,-4)
        a.box('ebony',-3,13,-4,3,13,-4)
        a.box('timber',-4,16,-4,4,17,-4)
        a.box('timber',-4,8,-4,4,9,-4)
        a.box('frost',-2,10,-5,2,10,-5)
        a.box('berries',-2,11,-5,2,11,-5)
        a.box('post',-3,24,-3,3,25,-3)
        a.box('chime',0,23,-3)
        a.box('star',0,20,-3)
    q.box('light',-1,20,-1,1,22,1,'cylinder')
    spire(q,26,5,1.9,'deep')


def snow_isle(q,lit,r):
    for radius,k,y,Y in [(r+2,'boulder',-4,-1),(r+1,'ice',-1,0),(r,'rock',0,1),(r-1,'snow',1,2)]:
        q.box(k,-radius,y,-radius,radius,Y,radius,'cylinder')
    spruce(q.sub(0,0,y=2),r,lit)
    for n in range(4):
        a=q.sub(0,0,n)
        a.box('berries',1,3,2-r,r-3,3,2-r)
        a.box('drift',-1,2,-r)
        a.box('amber',0,3,1-r)


def meltpool(p,x,z,X,Z,big):
    t=p.land
    pool=p.area(x,z,X,Z)
    h,w=pool.shape
    u,v=np.meshgrid(np.arange(w),np.arange(h))
    d=np.minimum(np.minimum(u,w-1-u),np.minimum(v,h-1-v))
    corner=np.minimum(u,w-1-u)+np.minimum(v,h-1-v)
    wave=d+1.5*np.sin(.49*v+u*.23)+1.2*np.cos(.5*u-.3*v)
    pool[:]=t.pond
    pool[wave<10]=t.ripple
    pool[wave<6.2]=t.icefield
    pool[(wave<4.4) & (d>=3)]=t.shelf
    pool[corner<=12]=t.tile('snow')
    pool[(d<=1)|(corner==10)]=t.tile('slate')
    pool[(d==0)|(corner==9)]=t.tile('timber')
    pool[(corner<9)&(d>0)]=t.tile('snow')
    shells=(np.abs(u-w//2)+np.abs(v-h//2))
    pool[((shells==w//3)|(shells==w//3+1))&(d>4)]=t.glow
    for a in (x+3,X-3):
        for b in (z+3,Z-3):
            p.stamp('post',bollard,a,0,b)
            p.box('berries',a-1,1,b-1,a+1,1,b+1)
            p.box('slate',a,1,b)
    if min(w,h)>26:
        size=6 if min(w,h)>39 else 4
        p.stamp('snow_island'+str(size),lambda q:snow_isle(q,True,size),(x+X)//2,0,(z+Z)//2)
        for b in (z,Z):
            a=(x+X)//2
            p.box('timber',a-4,-2,b-1,a+4,0,b+1)
            p.box('frost',a-3,1,b,a+3,1,b)
            p.box('berries',a-3,2,b,a+3,2,b)
            for j in (-4,4):p.stamp('post',bollard,a+j,0,b)
        t.features['rockIslands']+=1
    if big and min(w,h)>=36:
        for a,b,r in [(x+11,Z-10,2),(X-9,z+10,3)]:
            p.bulb('quarry',a,0,b,r,2,r)
            p.bulb('snow',a,2,b,r-1,1,r-1)
            p.box('amber',a,4,b)


def thicket(q,seed):
    rng=np.random.default_rng(seed)
    q.box('silt',-11,0,-9,11,0,9,'cylinder')
    q.box('snow',-10,0,-8,10,1,8,'cylinder')
    for j,(x,z,r) in enumerate([(-3,-3,5),(2,3,4),(5,-4,3),(-7,3,2)]):
        spruce(q.sub(x,z,y=1),r,j==1)
    for j in range(24):
        x=int(rng.integers(-7,8))
        z=int(rng.integers(-4,5))
        q.box('drift' if j%3 else 'berries',x,2,z)
    for x in (-8,8):
        q.box('quarry',x,1,-2,x,2,3)
        q.box('frost',x,3,-2,x,3,3)
        q.box('berries',x,4,1,x,4,3)
        q.box('amber',x,4,-1)


def great_garden(p,r,a,b,A,B,u,v,U,V):
    """Plant level frost gardens outside the service apron, on all four arms."""
    major=r.group in ('forge','ore','peak')
    mid=(A+U)//2
    if r.group=='forge' or r.group=='peak':
        for s in (-1,1):
            v1=v+15
            for x in range(133,mid-19,34):
                if x>=mid-30:break
                for z in (v+24,b-36):
                    if z-v<20:continue
                    p.stamp('copse',lambda q:thicket(q,535),x*s,0,z)
                    p.floor('snow',s*x-11,z-10,s*x+11,z+10)
            if mid>158:
                p.stamp('winter_light',beacon,s*(mid-19),0,v1+4)
                p.floor('slate',s*(mid-19)-6,v1-2,s*(mid-19)+6,v1+10)
                p.rim('warm',s*(mid-19)-5,v1-1,s*(mid-19)+5,v1+9)
                p.stamp('seat',seat,s*(mid-19),0,v1+10,S,True)
            if r.group=='forge' or mid>135:
                a1=95 if mid>=125 else mid-30
                x=s*a1
                p.floor('timber',x-4,v+6,x+4,v+28)
                p.floor('paver',x-3,v+7,x+3,v+29)
                for j in (-5,5):
                    p.stamp('post',bollard,x+j,0,v+8)
    # The central pair has beacons offset from the sight line to the controller.
    if r.group in ('ore','forge'):
        for s in (-1,1):
            x=s*(77 if r.group=='ore' else 80)
            p.stamp('winter_light',beacon,x,0,v+13)
            for j in (-8,8):
                fir(p,x+j,v+15,3)
            p.stamp('seat',seat,x,0,v+21,S,True)
    # Pine shoulder behind the raised plinth and buttresses at the corners.
    for x in range(a+14,A-9,30):
        z=B+12
        if z+10>=V:continue
        p.stamp('copse',lambda q:thicket(q,535),x,0,z)
        p.floor('snow',x-11,z-10,x+11,z+10)
    if r.lift or not major:return
    for x in (a-1,A+1):
        for z in (b-1,B+1):
            p.box('slate',x-3,1,z-3,x+3,r.level+1,z+3)
            p.box('timber',x-2,r.level+2,z-2,x+2,r.level+3,z+2)
            p.box('frost',x-2,r.level+4,z-2,x+2,r.level+4,z+2)
            p.box('berries',x-2,r.level+5,z-2,x+2,r.level+5,z+2)
            p.box('post',x,r.level+4,z,x,r.level+7,z)
            p.box('copper',x,r.level+8,z)
            p.box('amber',x,r.level+9,z)


def borders(t,e):
    """Warm waypoints across longer distances. Only plant in blank snow
    verges outside of plots, avenues and the downhill edge of a waterway."""
    from generate import shapes
    for (x,y,z,X,Y,Z),k,_ in shapes(t):
        if Y>=0: patch(t.exclusion,x,z,X,Z)[:]=1
    eligible=((t.grid==t.tile('snow'))&(t.exclusion==0)).astype('u1')
    interior=cv_distance(eligible)
    post=t.profile('quarry',above=('slate','timber','copper','amber'))
    snow=t.profile('snow',above=('berries',))
    edge=t.profile('snow',above=('frost','drift'))
    for x,z,X,Z,w in e.paths:
        if max(X-x,Z-z)<200 or w<6:continue
        vertical=x==X
        for i in range(21,max(X-x,Z-z)-8,29):
            for s in (-1,1):
                a,b=(x+s*(w+4),z+i) if vertical else (x+i,z+s*(w+4))
                if max(abs(a),abs(b))<202:continue
                if interior[b+HALF,a+HALF]<1.7:continue
                sl=patch(t.grid,a-1,b-1,a+1,b+1)
                if not (sl==t.tile('snow')).all(): continue
                sl[:]=snow
                sl[1 if vertical else 0,0 if vertical else 1]=edge
                sl[1 if vertical else 2,2 if vertical else 1]=edge
                sl[1,1]=post
                t.features['trailLights']+=1


def cv_distance(eligible):
    import cv2
    return cv2.distanceTransform(eligible,cv2.DIST_L2,3)
