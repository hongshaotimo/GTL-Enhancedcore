"""Stairways, stalls and garden terraces in each machine's local approach frame."""
from wards import N,E,S,W
from mines import headworks
from strata import pave, rim, sun, outline
from gardens import bench, bollard, cypress, garden, lamppost, pipe, shadehouse, trough, urn
import numpy as np


def arcade(q):
    """One half of a colonnade. The open crown never crosses the sight line to a controller."""
    for x in (-6,6):
        for k,r,h,H in [('iron',2,1,1),('brickwork',1,2,3),('cream',1,4,9),('copper',1,10,10),
                        ('slate',2,11,11),('buff',1,12,13),('patina',1,14,14)]:
            q.box(k,x-r,h,-r,x+r,H,r)
        q.box('copper',x,4,-1,x,9,-1)
        q.box(q.stair('gear',N),x,6,-2)
        q.box('globe',x,15,0)
    q.box('copper',-5,11,-1,5,12,1)
    q.box('iron',-6,13,-2,6,13,2)
    q.box('jadecap',-4,14,-2,4,14,2)
    for i in (-1,1):
        for x,y in [(4,8),(3,9),(2,10)]:
            q.box('buff',x*i,y,-1,x*i,11,1)
            q.box(q.stair('archstone',W if i==1 else E),x*i,y-1,0)
            q.box('copper',x*i,y,-1)
        q.box('globe',i*3,10,-2)
    q.box('flank',-1,10,-1,1,12,0)
    q.box(q.stair('seal',N),0,11,-2)
    q.box('chain',0,8,0,0,9,0)
    q.box('globe',0,7,0)


def windtrap(q):
    """A tall slotted roof vent with an oxidised cap and backlit fins."""
    for y,Y,r,k in [(1,3,4,'iron'),(4,4,4,'copper'),(5,6,3,'cream'),(7,15,3,'brickwork'),
                    (16,16,4,'malachite'),(17,17,4,'patina'),(18,23,2,'gunmetal'),
                    (24,25,3,'copper'),(26,26,2,'jade'),(27,28,1,'patina'),(29,30,0,'gold')]:
        q.box(k,-r,y,-r,r,Y,r)
    for n in range(4):
        a=q.sub(0,0,n)
        a.box('iron',-1,6,-3,1,14,-3)
        a.box('paper',0,7,-3,0,13,-3)
        a.box('gunmetal',-3,7,-3,-3,15,-3)
        a.box('copper',-3,12,-3,-3,13,-3)
        for i in (18,20,22):a.box('copper',-1,i,-3,1,i,-3)
        a.box('globe',0,25,-4)
    q.box('globe',0,31,0)


def pillar(q):
    for k,r,y,Y in [('iron',2,1,2),('copper',2,3,3),('patina',1,4,6),('gunmetal',1,7,16),
                    ('copper',2,17,17),('paper',1,18,20),('iron',2,21,21),('jade',1,22,22)]:
        q.box(k,-r,y,-r,r,Y,r)
    for n in range(4):
        a=q.sub(0,0,n)
        a.box('gold',0,8,-1,0,15,-1)
        a.box('copper',1,18,-1,1,20,-1)
        a.box('globe',0,18,-2)
    q.box('globe',0,23,0)


def basin(p,a,b,A,B):
    t=p.land
    water=p.area(a,b,A,B)
    water[:]=t.pool(4,drop=2,color=0x20677d)
    h,w=water.shape
    v,u=np.ogrid[-1:1:h*1j,-1:1:w*1j]
    r=np.hypot(u,v)
    phi=np.arctan2(v,u)
    water[((r>.75)&(r<.84))|(r<.21)]=t.pool(4,'patina',color=0x2d7b77)
    water[(np.abs(np.cos(phi*8))>.97)&(r<.84)&(r>.21)]=t.pool(3,'blue')
    water[(np.abs(np.cos(phi*8))>.993)&(r<.76)&(r>.68)]=t.pool(3,'poolLight',color=0x67c5cc)
    water[::11,::11]=t.pool(4,'poolLight',color=0x4dbbbe)
    outline(water,t.pool(3,'blue',plant='coralroot'),2)
    outline(water,t.pool(3,'poolLight',color=0x56c3c4))
    for u in (a-1,A+1):
        p.box('waxcap',u,1,b,u,1,B)
        for v in range(b+5,B-2,17):p.stamp('marker',bollard,u,0,v)
    p.box('waxcap',a,1,B+1,A,1,B+1)


def foundation(p,r,a,b,A,B):
    t=p.land
    h=r.level
    if r.lift:
        basin(p,a,b,A,B)
        return
    pave(p,a,b,A,B,'cream','buff',step=15 if r.w>=80 else 9,h=h)
    rim(p,a,b,A,B,['slate','copper','cream','patina'],h)
    ru,rv=(A-a)//2-4,(B-b)//2-4
    if min(ru,rv)>2:sun(p,0,0,ru,rv,h,style=r.number%3)
    else:p.area(0,0,0,0)[:]=t.raised('paper',h)
    # Floors are solid columns all the way down, including underneath the treads.
    if h:
        w=17 if r.group in ('crucible','quarry','summit') else 12 if r.side>=40 else 7
        for j in range(h):
            v=b-h+j
            if j:p.box('brickwork',-w,1,v,w,j,v)
            p.box(p.stair('tread',S),-w,j+1,v,w,j+1,v)
            for s in (-1,1):
                x=s*(w+1)
                p.box('iron',x,1,v,x,j+1,v)
                p.box('globe' if j%4==0 else 'waxcap',x,j+2,v)
        for u in (a+2,A-2):
            for v in (b+2,B-2):
                p.stamp('marker',bollard,u,h,v)
            for v in range(b+12,B-6,18):p.stamp('marker',bollard,u,h,v)


def workshops(p,r):
    # Each machine has a clear view through the open centre, flanked by two arches.
    # The truss returns along the sides. It never spans an upgradable footprint.
    for s in (-1,1):
        p.stamp('arcade',arcade,s*19,0,-24,directional=True)
        p.stamp('marker',bollard,s*8,0,-25)
        p.stamp('bench',bench,s*19,0,-20,directional=True)
        garden(p,s*23,-6,4,7,r.number+(s+1)//2)
        trough(p,s*22,7,1 if s==-1 else 3,r.number)
        p.stamp('spire',cypress,s*23,0,15)
        p.stamp('marker',bollard,s*18,0,16)
    # A copper pipe running behind the small machine, on its own visible supports.
    def duct(q):
        pipe(q,7,-15,15,7)
        for x in (-14,-2,14):
            q.box('iron',x-1,1,-1,x+1,2,1)
            q.box('gunmetal',x,3,0,x,6,0)
            q.box('gold',x,4,0)
        for x in (-13,13):q.box('globe',x,10,0)
    p.stamp('shopDuct',duct,0,0,17,directional=True)
    p.land.features['arcades']+=2


def gardens_at_mill(p,r,u,v,U,V):
    for s in (-1,1):
        x=s*(U-10)
        garden(p,x,v+13,6,7,r.number+s)
        p.stamp('arcade',arcade,x,0,v+24,directional=True)
        p.stamp('marker',bollard,s*10,0,v+9)
        p.stamp('spire',cypress,x,0,0)
        p.stamp('stall',shadehouse,x,0,V-9)
        trough(p,s*13,v+15,variant=r.number)
        p.stamp('lamp',lamppost,s*18,0,V-7)


def promenade(p,r,u,v,U,V,a,b,A,B):
    """Stepped promenades: narrow factory walks give way to canyons and oases."""
    big=r.group!='step'
    hero=r.group in ('crucible','quarry')
    wide=r.group=='summit' or hero
    inner=24 if wide else 17 if big else 10
    # Flush threshold marker. The placement search lands on its hub.
    sun(p,0,v+9,8,7,style=2)
    for s in (-1,1):
        end=U if s==1 else -u
        wall=A if s==1 else -a
        mid=(end+wall)//2
        g=mid*s
        if big:
            # Side acequias catch the light next to the copper platforms.
            line=s*(wall+7)
            water=p.area(line-2,b+1,line+2,B-1)
            water[:]=p.land.pool(2,drop=1,color=0x46a9a8)
            water[::7,1:4]=p.land.pool(2,'poolLight',1,color=0x72c8ca)
            water[::4,0]=p.land.profile('lotus',below=['water','water','azuretile'],color=0x8f7871)
            g=s*(mid+4)
            for z in range(b+14,B-6,31):
                p.floor('copper',line-4,z-2,line+4,z+2)
                p.floor('cream',line-4,z-1,line+4,z+1)
            # Service kiosks at the lower entry. Alternate planting and brass lamps.
            p.stamp('stall',shadehouse,g,0,v+15)
            p.stamp('lamp',lamppost,s*inner,0,v+10)
            p.stamp('bench',bench,g,0,v+25,directional=True)
            trough(p,g,v+29,variant=r.number)
            if not hero:p.stamp('windtrap',windtrap,g,0,b-8)
            for x in range(inner+16,mid-14,29):
                garden(p,s*x,v+16,9,9,(x+r.number+s)%5)
                p.stamp('bench',bench,s*x,0,v+28,2,directional=True)
                p.stamp('lamp',lamppost,s*(x+13),0,v+17)
                if wide:
                    p.stamp('arcade',arcade,s*x,0,b-r.level-14,directional=True)
                    p.land.features['arcades']+=1
                else:
                    trough(p,s*x,b-r.level-11,variant=x+s)
            if wide:
                for x in range(inner+12,mid-10,26):
                    p.stamp('urn',urn,s*x,0,v+39)
                    p.stamp('spire',cypress,s*(x+10),0,v+39)
        else:
            p.stamp('lamp',lamppost,s*inner,0,v+11)
            p.stamp('arcade',arcade,g,0,v+14,directional=True)
            p.land.features['arcades']+=1
            p.stamp('bench',bench,g,0,v+19,directional=True)
            if end>43:trough(p,s*(inner+11),v+15,variant=r.number)
        for j,z in enumerate(range(b+7,B-4,27 if big else 23)):
            if j%3==2 and big:
                p.stamp('windtrap' if not r.lift else 'pillar',windtrap if not r.lift else pillar,g,0,z)
                continue
            garden(p,g,z,9 if wide else 7 if big else 5,8,(r.number+j+s)%5)
            p.stamp('lamp',lamppost,g,0,z+11)
            if wide and not hero:trough(p,g+s*14,z,1 if s<0 else 3,j+s)
        # Stairs meet the foot of the deck, even on the highest 22-block course.
        cap='pillar' if big else 'lamp'
        arch=pillar if big else lamppost
        p.stamp(cap,arch,s*(inner+2),0,b-r.level-4)
        if hero:continue
        p.stamp('windtrap' if big else 'spire',windtrap if big else cypress,g,0,V-10)
        for x in range(12,end-20,24):
            garden(p,s*x,V-10,7,6,(r.number+x+s)%5)
            p.stamp('marker',bollard,s*(x+10),0,V-10)
        if big:
            for x in range(18,wall,30):
                p.stamp('urn',urn,s*x,0,B+8)
                if r.rear>=48:p.stamp('bench',bench,s*x,0,B+14,directional=True)

    if hero:headworks(p,r,U,b,B,V)


def yards(p,e):
    for r in e.courts:
        q=p.sub(r.x,r.z,r.n)
        u,v,U,V=r.left-r.side,r.start-r.front,r.right+r.side,r.end+r.rear
        pave(q,u,v,U,V,'buff','cream',step=11 if r.group in ('market','mill') else 17)
        rim(q,u,v,U,V,['gunmetal','copper','cream','buff'])
        lip=7 if r.lift else dict(market=4,mill=5,step=7,summit=14).get(r.group,10)
        a,b,A,B=r.left-lip,r.start-lip,r.right+lip,r.end+lip
        foundation(q,r,a,b,A,B)
        if r.group=='market':workshops(q,r)
        elif r.group=='mill':gardens_at_mill(q,r,u,v,U,V)
        else:promenade(q,r,u,v,U,V,a,b,A,B)
