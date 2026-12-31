"""Screens of coastal trees, tide pools and flower terraces between the engineered parts of the port."""
import math
import numpy as np
from berths import N,E,S,W
from coast import post
from fittings import bench, kiosk, palm, planter


def shade(p,u,v,h=8,rot=0,y=0,blossom=False):
    def tree(t):
        t.box('trunk',0,1,0,0,h-1,0)
        t.box('bark',-1,1,0)
        t.box('bark',0,1,1)
        for n in range(4):
            q=t.sub(0,0,n)
            k=h-3+n%3
            q.box('trunk',1,k,0,2,k,0)
            q.box('trunk',2,k+1,0,3,k+1,0)
            q.bulb('azalea' if n%2 else 'lush',4,k+2,0,3,2,3)
            q.bulb('pink' if blossom else 'azalea',4,k+3,0,3,2,3)
            q.bulb('bloom' if blossom else 'lush',3,k+3,3,2,2,2)
            q.bulb('lush',1,k+2,1,2,2,2)
            if n%2==0:q.box('azalea',4,k,2,4,k+1,2)
        t.bulb('pink' if blossom else 'azalea',0,h+2,0,4,3,4)
        t.bulb('bloom' if blossom else 'lush',1,h+4,0,2,2,2)
    p.stamp('orchard'+str(h)+str(int(blossom)),tree,u,y,v,rot)
    p.land.features['shadeTrees']+=1


def terraces(p,u,v,rx,rz,h=0,tree=True,flower=False,rot=0):
    """White retaining courses with overhanging azalea and trailing hibiscus."""
    def make(t):
        def level(k,x,y,z):
            t.box(k,-x,y,-z,x,y,z,'cylinder')
        for k,x,y,z in [('teal',rx,1,rz),('shell',rx,2,rz),('cream',rx,3,rz),
                ('grass',rx-1,3,rz-1),('azalea',rx-2,4,rz-2),('pink',rx-3,5,rz-3)]:
            level(k,x,y,z)
        for i in range(12):
            x,z=round((rx-1.7)*math.cos(math.tau*i/12)),round((rz-1.7)*math.sin(math.tau*i/12))
            t.box('hibiscus',x,5,z)
            if i%3==0:
                t.box('azalea',x,4,z)
                t.box('goldlight',round(rx*math.cos(math.tau*i/12)),4,round(rz*math.sin(math.tau*i/12)))
        if min(rx,rz)>=6:
            t.box('azalea',-2,6,-2,2,6,2)
            t.box('hibiscus',-2,7,0,2,7,0)
    p.stamp(f'tier{rx}_{rz}',make,u,h,v,rot)
    if tree:shade(p,u,v,7+(u+v)%4,rot,h+3,flower)
    p.land.features['terraces']+=1


def reef(q,x,z,r,seed):
    t=q.land
    a=q.area(x-r,z-r,x+r,z+r)
    b,f=np.ogrid[-r:r+1,-r:r+1]
    rng=np.random.default_rng(seed)
    mask=np.hypot(f,b*1.22)+1.5*np.cos(f*.5+z)+1.3*np.sin(b*.83+x)
    rock=np.sin(.6*f+x)+np.cos(.42*b+z)+.6*np.sin(.92*f-.38*b)
    choices=rng.random(a.shape)
    before=a.copy()
    wet=np.array([s[0]=='air' for s in t.profile_names])[before]
    def level(k,layers,colour,rule):
        a[wet&rule]=t.profile('air',below=['air']+layers+[k],color=colour)
    level('aqua',['water','water','water'],0x30a4b5,mask<r-1)
    level('blue',['water','water'],0x36a39d,(mask<r-2)&(rock<.9))
    level('sky',['water','water'],0x40bfca,(mask<r-2)&(rock<-.5))
    level('sand',['water','pondweed'],0x64baac,(mask<r-2)&(rock<-.7)&(choices<.6))
    level('jade',['water'],0x6ccdbd,(mask<r-3)&(rock>.3))
    level('blue',['water','fan'],0xd196a3,(mask<r-2.5)&(rock<.3)&(rock>=-.65)&(choices<.61))
    level('poolLight',['water','fan'],0x83d9e0,(mask<r-2.5)&(np.abs(rock)<.1)&(choices<.21))
    level('blue',['fan'],0xc88eb2,(mask<r-3)&(rock>.4)&(choices<.38))
    t.features['coralGardens']+=1


def botanics(p):
    q=p.sub(0,-212)
    for i,(x,z,r) in enumerate([(-64,89,21),(-30,111,14),(10,115,16),(41,93,12),(77,78,18),
                             (100,10,13),(-108,5,18),(-96,-76,17),(104,-65,15),(-41,-92,12),
                             (67,-88,13),(49,16,13),(-18,33,10)]):
        reef(q,x,z,r,824+i)
    # The arc is broken at the harbour entrance, both cross streets and the low bridges.
    v,u=np.ogrid[-168:169,-216:217]
    a=q.area(-216,-168,216,168)
    t=p.land
    radius=np.hypot(u,v)
    active=(radius>=158)&(radius<194)&(np.abs(v)>16)&(np.abs(u)>=113)&(v<0)&(v>-105)
    a[active]=t.tile('chalk')
    a[active&(radius>=161)&(radius<190)]=t.profile('shell',above=['grass'],habitat=0)
    a[active&(radius>=166)&(radius<186)]=t.profile('shell',above=['soil','grass'],habitat=1)
    for side in (-1,1):
        x=1 if side>0 else 3
        # Crescent back garden and the flanks of the two beacons.
        for i,(u,v) in enumerate([(173,-23),(169,-40),(163,-61),(154,-81),(144,-98)]):
            shade(q,side*u,v,7+(i%3)*2,x,2,blossom=i%3==1)
            palm(q,side*(u+6),v+4,15+i%3,x,2)
            if i%2==0:palm(q,side*(u-6),v-6,12,x+2,1)
        for j in (-32,-51,-72,-90):
            u=round(math.sqrt(166**2-j*j))
            planter(q,side*u,j,11,x,0,2)
        for u,v in [(77,-104),(101,-106),(106,-127)]:
            terraces(q,side*u,v,6,5,flower=(v==-127))
        # Planted overlooks at water level. Keep an open vista down the middle.
        for i,(a,b) in enumerate([(24,128),(70,135),(95,120),(119,106),(141,78),(147,59)]):
            if i in (2,3):continue
            t1=q.sub(side*a,b)
            t1.floor('chalk',-9,-7,9,7)
            terraces(t1,0,0,8,6,tree=True,flower=i%3==0)
        # Bougainvillea drapes on the ground-floor arcades of the domes.
        d=p.sub(119*side,-45)
        for n in range(4):
            s=d.sub(0,0,n)
            for j in (-14,14):
                planter(s,j,23,11)
                s.box('pink',j-2,3,23,j+2,5,23)
                s.box('hibiscus',j-1,6,23,j+1,6,23)
            for j in (-20,20):
                s.box('azalea',j,18,13,j,19,15)
                s.box('pink',j,16,14,j,17,14)
        for u in (72,161):
            for v in (-44,42):
                # The trees occupy the apron, leaving both stair entrances clear.
                if u==161:
                    p.floor('chalk',side*u-7,v-9,side*u+7,v+9)
                terraces(p,side*u,v,6,6,flower=v>0)
        for u in (25,51):
            terraces(p,side*u,82,8,5,flower=(u==51))
        for v in (28,66,92):
            shade(p,side*144,v,9,v%4,blossom=v==66)
        # Tall colour flanks the south water gardens. Break up the sky line of the piers.
        for i,v in enumerate((103,133,158)):
            shade(p,side*72,v,8+i*2,3-i,blossom=i==1)
        for cx in (242,442,642):
            for j in (-1,1):
                if j>0 and side<0 and cx==642:continue
                for v in (38,84,128,166):
                    b=p.sub(cx*side,v*j)
                    a=side*76
                    b.floor('chalk',a-7,-9,a+7,9)
                    terraces(b,a,0,6,7,flower=v in (38,128))
        # Punctuate both long blank walls of the breakwater with planted tiers.
        for u in (58,117,172):
            terraces(p,side*u,-404,10,7,flower=u==117)
            bench(p,side*u,-395,N)
        for u in (38,86):
            terraces(p,side*u,258,7,5,flower=u==86)
