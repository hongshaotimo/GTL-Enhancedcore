"""Dry docks, paired galleries and offshore machine islands. All coordinates in the local berth frame."""
from berths import N,E,S,W
from coast import floor, perimeter, mosaic, post, outline, emblem
from fittings import archway, bench, garden, kiosk, lamp, palm, planter


def landing(p,r):
    # Keep the incoming path straight. Stair width and sides grow with the machine,
    # never with the width of an individual tier or the bare controller.
    u,v,U,V=r.left-r.side,r.start-r.front,r.right+r.side,r.end+r.rear
    p.reserve(u,v,U,V)
    h=r.level
    offshore=r.group=='offshore'
    big=r.group in ('offshore','island','breakwater')
    lip=12 if offshore else 9 if big else 6
    floor(p,u,v,U,V,base='shell')
    perimeter(p,u,v,U,V,['chalk','teal','cream',None,'chalk'])
    if not r.lift:
        a,b,A,B=r.left-lip,r.start-lip,r.right+lip,r.end+lip
        floor(p,a,b,A,B,h,step=16 if big else 9)
        perimeter(p,a,b,A,B,['porcelain','teal','cream','shell','shell','riser'],h)
        # A wind rose and flush brass inlay keep the bare plaza handsome.
        ru,rv=(A-a)//2-7,(B-b)//2-7
        if min(ru,rv)>5:emblem(p,ru,rv,h,0 if r.group=='breakwater' else (r.number+r.n)%4)
        if h:
            w=14 if big else 8
            for i in range(h):
                z=b-h+i
                p.box(p.stair('tread',S),-w,1+i,z,w,1+i,z)
                if i:p.box('shell',-w,1,z,w,i,z)
                for s in (-1,1):
                    x=(w+1)*s
                    p.box('teal',x,1,z,x,i+1,z)
                    p.box('goldlight' if i%4==1 else 'cap',x,i+2,z)
            for x in (a+2,A-2):
                for z in (b+2,B-2):p.stamp('post',post,x,h,z)
    else:
        # Open water inside a complete quay. Preserve the whole upgrade envelope.
        a,b,A,B=r.left-7,r.start-7,r.right+7,r.end+7
        submerged=p.area(a,b,A,B)
        t=p.land
        submerged[:]=t.profile('air',below=['air','water','water','water','water','aqua'],color=0x2199ac)
        submerged[::6,::6]=t.profile('air',below=['air','water','water','water','water','poolLight'],color=0x4dccce)
        outline(submerged,t.profile('air',below=['air','water','water','fan','blue'],color=0x48afc9),3)
        outline(submerged,t.profile('air',below=['air','water','water','poolLight'],color=0x79eded))
        for x in (a-1,A+1):p.box('cap',x,1,b,x,1,B)
        p.box('cap',a,1,B+1,A,1,B+1)
    # Front-only architecture is kept low. Tall palms frame the two sides of the view.
    k=(v+b)//2
    for sign in (-1,1):
        left=sign<0
        middle=(a+u)//2 if left else (A+U)//2
        span=7 if big else 4
        garden(p,middle-span,v+14,middle+span,V-10,26 if big else 19)
        x=max(16,min(28,(A-a)//3))*sign
        lamp(p,x,v+10)
        if (big or r.group=='oreport') and abs(middle)>=46:
            offset=max(50,(A-a)//2-24)
            if offset>abs(middle)-18:offset=abs(middle)-20
            kiosk(p,sign*offset,v+25)
            planter(p,sign*(offset-14),v+25,13,1,12)
            if r.front>60:
                bench(p,sign*offset,v+36,0)
                bench(p,sign*(offset-10),v+36,0)
        else:
            bench(p,sign*min(28,abs(middle)-11),v+16)
        for z in range(b+8,B-5,34 if big else 24):
            xx=(u+4 if left else U-4)
            p.stamp('post',post,xx,0,z)
    # Low colour along the far rim, outside the sidewalk and the bounding box.
    for x in range(u+14,U-9,33 if big else 24):
        planter(p,x,V-6,15 if big else 11,0,11 if abs(x)>18 else 0)
    if big:
        for side in (-1,1):
            x=side*((A-a)//2-9)
            if abs(x)<37:continue
            for z in range(v+48,b-h-6,20):
                planter(p,x,z,11,1,13)
            for d in range(34,abs(x)-12,26):
                planter(p,d*side,v+5,15,2,0)
    if r.group=='breakwater':
        # Ceremonial stepped forecourt of the forge. No levitation, including under modules.
        for side in (-1,1):
            for j in (34,94,146):
                mosaic(p,side*j,v+49,16,14,star=False)
                for dx in (-11,11):p.stamp('post',post,side*j+dx,0,v+31)
    if r.group=='oreport':
        mosaic(p,0,v+28,19)
        for sign in (-1,1):
            for x in range(26,70,16):
                p.stamp('post',post,sign*x,0,v+8)
                planter(p,sign*x,v+53,9,0,12)


def marina(p,x,sign,pairs):
    # The two wings straddle a palm-lined aisle. The roof is carried along
    # the *outer* promenade so there is clear sky over every machine.
    t=p.sub(x,0,N if sign>0 else S)
    t.floor('shell',-76,8,76,191)
    perimeter(t,-76,8,76,191,['chalk','teal','cream'])
    last=31+(pairs-1)*43
    for s in (-1,1):
        q=t.sub(s*62,0)
        q.floor('cream',-9,12,9,188)
        q.floor('shell',-8,12,8,188)
        q.floor('riser',-6,12,6,188)
        for z in range(18,last+10,18):
            q.stamp('bay',lambda a:archway(a,7,9),0,0,z,directional=True)
            q.box('aqua',-7,10,z,7,10,z+17)
            q.box('crystal',-6,10,z+1,6,10,z+17)
            q.box('porcelain',-1,11,z,1,11,z+17)
            q.box('brass',0,11,z,0,11,z+17)
        q.stamp('bay',lambda a:archway(a,7,9),0,0,z+18,directional=True)
        for z in range(19,178,24):
            q.stamp('post',post,s*10,0,z)
        for j in range(pairs):
            v=31+43*j
            u=s*32
            floor(t,u-18,v-19,u+18,v+19,base='plaza',step=9)
            perimeter(t,u-18,v-19,u+18,v+19,['cream','chalk','teal','shell'])
            emblem(t.sub(u,v),13,13,0,1+((abs(x)//100+j//2)%3))
            if j!=pairs-1:
                planter(t,s*33,v+21,19,0,11)
                bench(t,s*16,v+20,0)
        if last<150:
            garden(t,min(s*13,s*48),last+24,max(s*13,s*48),186,14)
        t.floor('cream',s*10,11,s*10,186)
        t.floor('teal',s*9,11,s*9,186)
        for z in range(10,last+27,43):
            lamp(t,s*10,z)
            t.floor('poolLight',s*9,z)
        planter(t,s*32,185,17,0,12)
    t.floor('riser',-8,6,8,189)
    t.floor('shell',-4,6,4,189)
    for v in range(31,181,43):
        mosaic(t,0,v,6,star=False)


def docks(p,e):
    for r in e.courts:
        if r.group in ('pier','exchange'):continue
        t=p.sub(r.x,r.z,r.n)
        landing(t,r)
    for x,side,n in e.piers:marina(p,x,side,n)
    for s in (-1,1):
        v=p.sub(260*s,278)
        floor(v,-88,-42,88,39,base='shell')
        perimeter(v,-88,-42,88,39,['chalk','teal','cream'])
        for x in (-75,-32,11,54):lamp(v,x,-32)
        for r in e.courts:
            if r.group!='exchange' or r.x*s<0:continue
            q=p.sub(r.x,r.z)
            floor(q,-18,-19,18,19)
            perimeter(q,-18,-19,18,19,['cream','chalk','teal','shell'])
            emblem(q,13,13,0,2)
            planter(q,0,27,21,0,12)
    # A quiet retreat on the unused part of the western marina.
    for a,b in ((-709,-658),(-627,-575)):
        garden(p,a,19,a+12,182)
        garden(p,b-12,19,b,182)
        floor(p,a+13,19,b-13,182,base='shell')
        for z in (72,132):planter(p,(a+b)//2,z,15,0,14)
    for x in (-674,-606):
        for z in (43,104,158):
            p.sub(x,z).floor('shell',-11,-11,11,11)
            mosaic(p,x,z,10)
            kiosk(p,x,z)
