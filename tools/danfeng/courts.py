"""The six commercial streets, independent guild courts and ridge sanctuaries."""
from estate import N,E,S,W
from joinery import lamp, planter, flowers, rail, bench, grove, canopy, bridge
from stonework import band, platform, paving, stairs, lozenge, promenade, seal, pave
from water import pool, island, lotus, shoal, mirror


def workshop_row(p,e):
    for axis,z0,z1,h in e.halls:
        p.reserve(axis-46,z0-2,axis+46,z1+2)
        paving(p,axis-43,z0,axis+43,z1,main='paver',accent='ash',bay=8)
        p.rim('rock',axis-43,z0,axis+43,z1)
        promenade(p,axis,z0,axis,z1,9)
        for sign in (-1,1):
            x=axis+sign*26
            row=sorted([r for r in e.courts if r.group=='hall' and r.x==x and z0<=r.z<=z1],
                       key=lambda r:r.z)
            # Keep the roofs over the smaller machines low. A high machine
            # interrupts a run with its own taller gable instead of empty air.
            runs=[]
            for r in row:
                h=max(8,r.h)
                if not runs or abs(runs[-1][2]-h)>8:
                    runs.append([r.z-15,r.z+15,h])
                else:
                    runs[-1][1]=r.z+15
                    runs[-1][2]=max(runs[-1][2],h)
            for start,end,height in runs:
                level=height+6
                canopy(p,x,start,end-start,half=16,beam=level,step=32,posts=14)
                # Glowing lintel and a timber screen across the rear apron.
                a=x+14*sign
                p.box('ebony',a,level-3,start,a,level-2,end)
                p.box('cream',a,level-2,start,a,level-2,end)
                p.box('plum',a,2,start,a,2,end)
                for i in range(start+4,end-1,6):
                    p.box('post',a,3,i,a,level-4,i)
                    p.box('paper',a,level-4,i-1,a,level-4,i+1)
                    p.box('post',a,level-5,i-1,a,level-5,i+1)
                p.box('cedar',x-sign*14,level-1,start,x-sign*14,level-1,end)
                for i in range(start+3,end-1,8):
                    p.box('paper',x-sign*14,level-2,i)
                    p.box('pendant',x-sign*14,level-3,i)
            for i,r in enumerate(row):
                t=p.sub(r.x,r.z,r.n)
                a,b,c,d=r.left-2,r.start-2,r.right+2,r.end+2
                t.floor('roof',a,b,c,d)
                t.rim('cream',a,b,c,d)
                t.rim('copper',a+1,b+1,c-1,d-1)
                for u in (a,c):
                    for v in (b,d):t.floor('paper',u,v)
                t.floor('granite',-13,-15,-13,13)
                t.floor('granite',13,-15,13,13)
                t.floor('riser',-3,-16,3,b-1)
                t.floor('paver',-2,-16,2,b-1)
                t.floor('paper',-2,-15)
                t.floor('paper',2,-15)
                t.floor('copper',0,b-1)
                # These are wholly between bays, not in the side build envelope.
                if i:
                    lamp(p,axis+8*sign,r.z-16)
                    flowers(p,axis+15*sign,r.z-16,rot=2 if sign>0 else 0)
                    flowers(p,x,r.z-16,rot=int(i%2)*2)
                    bench(p,x+9*sign,r.z-16,rot=2)
                else:lamp(p,axis+8*sign,r.z-14)
                if i==len(row)-1:lamp(p,axis+8*sign,r.z+14)
            for z in range(z0+12,z1-2,31):
                u=axis+45*sign
                p.floor('grass',u-2,z-4,u+2,z+4)
                p.box('azalea',u,1,z-4,u,1,z+4)
                p.box('pink',u,1,z-2,u,1,z-1)
        p.land.features['workshopWings']+=1

    for r in e.courts:
        if r.group!='studio':continue
        t=p.sub(r.x,r.z)
        t.reserve(-18,-31,18,20)
        paving(t,-17,-26,17,18)
        t.rim('cream',-17,-26,17,18)
        t.rim('copper',-16,-25,16,17)
        t.floor('roof',r.left-2,r.start-2,r.right+2,r.end+2)
        t.rim('cream',r.left-2,r.start-2,r.right+2,r.end+2)
        t.rim('copper',r.left-1,r.start-1,r.right+1,r.end+1)
        promenade(t,0,-32,0,-13,6)
        for sign in (-1,1):
            planter(t,sign*12,-18,0,'ruby' if sign<0 else 'gold',rot=sign)
            lamp(t,sign*16,15,0,True)
            flowers(t,sign*9,14)
        canopy(t,0,12,4,half=15,beam=8,step=4)
    gardens(p)


def gardens(p):
    # Linear gardens break up the streets, but gaps along the two main
    # cross streets are left open. The unoccupied northwest wing is a teahouse.
    for axis in (-382,382,-222,222):
        for start,end in [(-125,-20),(21,147)]:
            if abs(axis)==222 and start<0:start=-101
            if abs(axis)==222:
                # The street along x=248 and its junction lie east of the garden.
                w=18
            else:w=21
            t=p.sub(axis,start)
            d=end-start
            t.reserve(-w-2,-2,w+2,d+2)
            t.floor('grass',-w,0,w,d)
            pool(t,-w+6,5,w-6,d-5)
            for side in (-1,1):
                promenade(t,w*side,0,w*side,d,3)
                for i,z in enumerate(range(7,d-2,24)):
                    grove(t,side*(w-5),z,kind=['gold','ruby','pine','fire'][(i+side)%4],rot=side+i)
                    lamp(t,w*side,z+3)
                bench(t,side*w,d//2-8,rot=side)
            island(t,0,17,'pine')
            island(t,1,d-21,'fire')
            for z in (29,d-33):
                if abs(z-d//2)>8:lotus(t,-3,z,6)
            bridge(t,-w+5,d//2,2*w-10,W,covered=(w==21),half=3)
    p.reserve(-521,-152,-400,-13)
    p.floor('grass',-521,-149,-400,-15)
    pool(p,-515,-144,-405,-20)
    for x,z,k in [(-497,-118,'fire'),(-421,-49,'pine'),(-443,-118,'gold'),(-476,-63,'ruby'),(-502,-38,'pine')]:
        island(p,x,z,k)
    for x,z in [(-422,-120),(-502,-57),(-480,-134),(-437,-31)]:
        shoal(p,x,z,lit=True)
    for x,z in [(-508,-106),(-435,-128),(-419,-57),(-476,-41),(-480,-114),(-432,-48),(-488,-56),(-503,-130)]:
        lotus(p,x,z,7)
    bridge(p,-460,-146,127,half=5)
    for s in (-1,1):
        u=-460+27*s
        p.floor('post',u-14,-99,u+14,-71)
        p.floor('cedar',u-13,-98,u+13,-72)
        p.rim('deck',u-11,-96,u+11,-74)
        p.box('rock',u-14,-5,-99,u+14,-1,-71)
        canopy(p,u,-94,18,half=13,beam=10,step=9)
        for z in (-96,-74):
            bench(p,u,z,rot=2 if z<-80 else 0)
            for x in (u-11,u+11):lamp(p,x,z)
        x,X=sorted((u,-460))
        p.floor('deck',x,-89,X,-81)
        p.box('post',x,-1,-89,X,-1,-81)
        # Open the rail only at this crossing.
        p.box('air',-460+5*s,1,-88,-460+5*s,4,-82)
    promenade(p,-460,-20,-460,-1,5)
    promenade(p,-460,-166,-460,-146,5)


def garden(p,r):
    """Small freestanding studios in the first ring have side gardens or twin pools."""
    t=p.sub(r.x,r.z,r.n)
    h=r.level
    a,b,c,d=platform(t,r,(9,10,8))
    first=stairs(t,b,h,6)
    entry=r.start-r.front
    paving(t,a,entry+1,c,first-1,main='paver',accent='plaza',bay=10)
    promenade(t,0,entry,0,first-1,7)
    lozenge(t,0,entry+9,5)
    for sign,x in [(-1,a),(1,c)]:
        u=x+sign*11
        if r.number%3!=2:
            m,M=sorted((sign*11,x))
            pool(t,m,entry+6,M,first-6)
            if M-m>=20:
                island(t,(m+M)//2,(entry+first)//2,'pine' if sign>0 else 'gold',sign)
            if h:
                rail(t.sub(0,first-4),m,M)
        else:
            planter(t,sign*17,entry+14,0,'fire' if sign>0 else 'pine',rot=sign)
            if abs(x)>27:flowers(t,x-5*sign,first-8)
        lamp(t,sign*8,first-1)
        lamp(t,sign*9,entry+6,0,True)
        # One sheltered walk in every three courtyards. The other side is
        # kept open to distant roofs, light and the changing colours of the grove.
        if r.number%3==1 and sign==1:
            t.floor('deck',u-4,b,u+4,d)
            canopy(t,u,b,d-b,half=5,beam=8,step=11)
        else:
            for i,v in enumerate(range(b+1,d+2,23)):
                k=['pine','fire','ruby','gold','green'][(r.number+i+sign)%5]
                grove(t,u,v,0,k,i%2,sign+i)
                if v+10<d:lamp(t,u,v+10)
        planter(t,u,first-15,0,'gold' if sign<0 else 'ruby',rot=r.n)
        flowers(t,sign*min(14,r.right),d+6)
    t.land.features['gardenCourts']+=1


def terrace(p,r):
    """Break every long approach with a seal, enclosed sightline and two different gardens."""
    t=p.sub(r.x,r.z,r.n)
    giant=r.group=='summit'
    side,front,rear=(37,39,24) if giant else (19,19,14)
    h=r.level
    entry=r.start-r.front
    wide=16 if giant else min(12,max(7,r.w//8))
    if r.lift:
        # Free orbit above the reflecting pool. No rigid frame, lamp, bridge
        # or planted island under any part of the machine.
        a,b,c,d=r.left-side,r.start-front,r.right+side,r.end+rear
        t.floor('paver',a,b,c,d)
        t.rim('riser',a,b,c,d)
        t.rim('copper',a+2,b+2,c-2,d-2)
        pool(t,r.left-6,r.start-7,r.right+6,r.end+6,deep=True)
        mirror(t,r)
        t.rim('cream',r.left-7,r.start-8,r.right+7,r.end+7)
        for x in (r.left-8,r.right+8):
            for z in range(r.start-7,r.end+8,19):
                lamp(t,x,z,0,True)
        for u in range(r.left,r.right,18):
            t.floor('paper',u,r.start-9,u+1,r.start-9)
        t.land.features['levitationLakes']+=1
        first=b
    else:
        a,b,c,d=platform(t,r,(side,front,rear),main='paver',outer='slate')
        first=stairs(t,b,h,wide,landing=4)
    paving(t,a,entry+2,c,first-1,main='plaza',accent='paver',bay=12)
    promenade(t,0,entry,0,first-1,wide+2)
    if giant:
        seal(t,0,(entry+first)//2,17)
    else:lozenge(t,0,(entry+first)//2,7)
    for sign,x in [(-1,a),(1,c)]:
        outside=x+sign*(24 if giant else 16)
        for j,v in enumerate(range(entry+6,first-1,15)):
            lamp(t,sign*(wide+2),v,0,j%3==1)
        if abs(x)>wide+23:
            m,M=sorted((sign*(wide+7),x-sign*3))
            if giant or r.number%4!=0:
                pool(t,m,entry+10,M,first-7)
                k=0
                for u in range(m+12,M-7,47):
                    if giant and M-m>78 and abs(u-(m+M)//2)<14:continue
                    island(t,u,entry+23+12*(k%2),['pine','ruby','gold'][k%3],k)
                    k+=1
                if giant and M-m>78:
                    bridge(t,(m+M)//2,entry+8,first-entry-13,half=4)
                if M-m>55:
                    for u in range(m+11,M-8,35):
                        if abs(u-(m+M)//2)<15:continue
                        shoal(t,u,first-15,lit=giant)
                        lotus(t,u+6,entry+16,6)
                if M-m>25:
                    for u in (m+6,M-6):
                        lamp(t,u,entry+7)
                        flowers(t,u,first-4,rot=2)
            else:
                t.floor('grass',m,entry+8,M,first-6)
                for i,u in enumerate(range(m+7,M-1,21)):
                    grove(t,u,entry+21+i%2*13,kind=['fire','green','gold'][i%3],rot=i)
                    flowers(t,u,first-10)
        # Gate wings frame a clear straight view from the teleport pad.
        if abs(x)>wide+28:
            centre=(abs(x)+wide)//2
            run=min(46 if giant else 30,abs(x)-wide-14)
            u=sign*centre-run//2
            if r.number%2==0 or giant:
                t.floor('cedar',u,entry+1,u+run,entry+7)
                canopy(t,u,entry+4,run,W,half=4,beam=8,step=10,ornate=False)
            else:
                planter(t,u+run//2,entry+5,0,'fire' if sign<0 else 'gold',rot=sign)
        if giant or (r.number%3==0 and sign<0):
            # Shorter open-sided runs, never a single unbroken wall.
            for v in range(b+4,d-20,79):
                span=min(53,d-v-3)
                u=x-9*sign
                canopy(t,u,v,span,y=h,half=5,beam=8,step=10)
                if v+span+12<=d-4:planter(t,u,v+span+12,h,'pine',rot=sign)
        if giant:
            for i,v in enumerate(range(b+6,d-8,46)):
                planter(t,x-22*sign,v,h,['gold','ruby','pine'][i%3],rot=i)
                if v+21<d:flowers(t,x-22*sign,v+16,h,1)
        # A long wooded walk, set lower than the dais. Let the first row of
        # trees mark the edge without concealing the floating machine or its frame.
        promenade(t,outside,entry+4,outside,d+9,4)
        for i,v in enumerate(range(entry+11,d,28)):
            x0=outside-sign*8
            lamp(t,outside+4*sign,v,0,i%3==1)
            if i%3==0:
                grove(t,x0,v,0,['gold','ruby','pine','fire'][(r.number+i)%4],i%2,i+sign)
            elif i%3==1:
                bench(t,outside+5*sign,v-8,rot=-sign)
        for u in range(x if sign<0 else 14,(-14 if sign<0 else x),36):
            lamp(t,u,d-3,h,True)
        promenade(t,x,entry+4,outside,entry+4,4)
    promenade(t,a-(24 if giant else 16),d+9,c+(24 if giant else 16),d+9,4)
    t.land.features[r.group+'Courts']+=1


def precincts(p,e):
    workshop_row(p,e)
    for r in e.courts:
        if r.group=='garden':garden(p,r)
        if r.group in ('ridge','summit'):terrace(p,r)
