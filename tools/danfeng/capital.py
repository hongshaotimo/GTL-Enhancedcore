"""The town centre, its open ME foundation, two ponds and the main forge terrace."""
from estate import N,E,S,W
from works import Pen
from joinery import bench, bridge, canopy, flowers, grove, lamp, planter, rail
from water import pool, island, cascade, lotus, shoal
from stonework import band, lozenge, pave, paving, platform, promenade, seal, stairs


def vault(p):
    # A usable double-height service room under the AE square. The four stair
    # openings and all landscaping sit OUTSIDE the 129 x 129 clear foundation.
    p.box('rock',-62,-8,-62,62,-1,62)
    p.box('air',-61,-7,-61,61,-2,61)
    p.box('paver',-61,-8,-61,61,-8,61)
    p.edge('cream',-59,-8,-59,59,59)
    for u in range(-60,61,12):
        p.box('slate',u,-8,-60,u,-8,60)
        p.box('slate',-60,-8,u,60,-8,u)
        for v in range(-60,61,12):
            if (u%24==0 and v%24==0) or (abs(u)==60 and v%24==0):
                p.box('basalt',u,-7,v,u,-2,v)
                p.box('copper',u,-6,v)
                p.box('copper',u,-3,v)
                p.box('rock',u-1,-2,v-1,u+1,-2,v+1)
            p.box('paper',u-1,-1,v-1,u+1,-1,v+1)
            p.box('paper',u,-8,v)
        p.box('paper',u,-1,-59,u,-1,59)
    for rot in (N,S):
        for x in (-35,35):
            t=p.sub(0,0,rot)
            t.box('rock',x-4,-8,62,x+4,-1,73)
            t.box('air',x-3,-7,61,x+3,-2,64)
            t.box('air',x-3,-7,65,x+3,0,72)
            t.box('paper',x-1,-1,63,x+1,-1,63)
            t.floor('rock',x-4,65,x+4,72)
            for i in range(8):
                t.box(t.stair('stair',S),x-3,-7+i,65+i,x+3,-7+i,65+i)
                if i:t.box('rock',x-3,-7,65+i,x+3,-8+i,65+i)
            for a in (x-4,x+4):
                t.box('rock',a,1,65,a,1,72)
                t.box('rail',a,2,65,a,2,72)
                lamp(t,a,73)
            t.box('rock',x-3,1,65,x+3,1,65)
            t.box('rail',x-3,2,65,x+3,2,65)


def square(p):
    p.reserve(-91,-99,91,93)
    paving(p,-75,-76,75,76,0,'plaza','paver',16)
    p.rim('rock',-65,-65,65,65,2)
    p.rim('riser',-64,-64,64,64)
    p.rim('granite',-62,-62,62,62,2)
    p.rim('cream',-60,-60,60,60)
    p.rim('copper',-58,-58,58,58)
    p.rim('slate',-55,-55,55,55)
    for n in range(4):
        t=p.sub(0,0,n)
        t.floor('granite',-34,46,34,46)
        t.floor('cream',-34,47,34,47)
        t.floor('granite',-46,35,-35,35)
        t.floor('cream',-47,34,-34,34)
        for u in (-39,39):
            lozenge(t,u,51,4)
        lozenge(t,-46,46,7)
        lozenge(t,0,57,4)
        for i in range(-48,49,12):
            t.floor('paper',i,61)
            t.floor('paper',i,55)
    p.floor('plaza',-33,-33,33,33)
    seal(p,0,0,34)
    vault(p)
    for side in (-1,1):
        x=side*71
        for z in (-72,12):
            p.floor('cedar',x-4,z-1,x+4,z+61)
            p.floor('deck',x-2,z-1,x+2,z+61)
            canopy(p,x,z,60,half=5,beam=9,step=10)
            for v in (z+15,z+45):
                bench(p,x-4*side,v,rot=3 if side<0 else 1)
            for v in (z+5,z+25,z+35,z+55):
                flowers(p,x+4*side,v,rot=1 if side<0 else 3)
        for v in (-70,70):
            planter(p,side*56,v,0,'gold' if side*v>0 else 'ruby',rot=int(v>0))
            flowers(p,side*47,v)
            planter(p,side*23,v,0,'pine' if side<0 else 'fire',rot=2)
            flowers(p,side*13,v)
        for v in (-40,40):
            grove(p,side*94,v,kind='ruby' if v*side<0 else 'gold',rot=side)
            lamp(p,side*89,v,tall=True)
        for v,k in [(-69,'fire'),(-18,'gold'),(17,'ruby'),(69,'pine'),(116,'fire'),(142,'ruby')]:
            grove(p,side*95,v,kind=k,variant=1,rot=v%4)
        for v in (-57,-30,29,55):
            flowers(p,94*side,v,rot=side)
        for v in (-78,-56,-21,21,56,78):
            lamp(p,side*89,v)
    for n in (N,S):
        t=p.sub(0,0,n)
        t.floor('riser',-88,91,88,97)
        t.floor('paver',-88,92,88,96)
        t.floor('copper',-88,96,88,96)
        t.floor('plaza',-74,77,74,80)
        t.floor('paver',-74,81,74,90)
        for s in (-1,1):
            for u,kind in [(26,'ruby'),(56,'gold')]:
                planter(t,u*s,85,0,kind,rot=n+s)
            flowers(t,s*41,86)
            for x in (15,34,48,65):
                lamp(t,s*x,90)


def lower_lake(p):
    # A quiet crossing towards ore processing, with an unobstructed middle arch.
    p.reserve(-92,94,92,158)
    p.floor('paver',-80,98,80,157)
    pool(p,-77,99,77,154)
    bridge(p,0,97,60,covered=True,half=6)
    for s in (-1,1):
        rail(p.sub(0,98),min(8*s,71*s),max(8*s,71*s))
        rail(p.sub(0,155),min(8*s,65*s),max(8*s,65*s))
        for x,z,kind in [(54,114,'ruby'),(23,147,'gold'),(68,139,'pine')]:
            island(p,s*x,z,kind,s)
        for x,z in [(15,107),(32,120),(54,145),(63,120),(15,133),(36,150)]:
            lotus(p,x*s,z,7,s if x%2 else 0)
        for x,z in [(40,104),(48,141),(15,127)]:
            shoal(p,x*s,z,0 if x>20 else s,lit=x==40)
        grove(p,74*s,158,kind='gold',rot=s)
        for z in (102,121,139,152):
            lamp(p,s*79,z)
    promenade(p,0,157,0,166,7)


def forge(p,r):
    # All coordinates below are distances north from the spawn. A 10-high,
    # full-depth platform carries the physical feet and all 16 outlying modules.
    a,lip,c,d=platform(p.sub(0,-313,S),r,(40,26,25),main='roof')
    assert 313+lip==177 and r.level==10 and not r.lift
    h=r.level
    t=p.sub(0,0,S)
    t.reserve(-218,170,218,461)
    t.reserve(-132,98,132,172)
    for sign in (-1,1):
        for n in (192,257,322,387):
            canopy(t,sign*191,n,54,y=h,half=7,beam=10,step=9)
        for v in (183,250,315,380,442):
            kind=('gold','pine','ruby','fire','pine')[(v//31+sign)%5]
            planter(t,sign*176,v,h,kind,rot=sign)
            planter(t,sign*199,v,h,'ruby' if v%2 else 'pine',rot=2)
        for n in (205,271,336,401):
            flowers(t,sign*179,n,h,1)
            flowers(t,sign*179,n+23,h,1)
        for z in (183,437):
            for u in (39,72,104,136,158):
                if z==183 and 49<=u<=107:continue
                lamp(t,u*sign,z,h,True)
            if z>400:
                for u in (19,56,94,127,162):
                    planter(t,u*sign,z,h,'ruby' if u%2 else 'gold')
        # A lower lateral approach meets the upper ambulatory.
        stair_t=t.sub(sign*154,177)
        stairs(stair_t,0,10,13,landing=5)
        promenade(t,154*sign,132,154*sign,164,14)
        for x in (122,188,210):
            planter(t,x*sign,155,0,'ruby' if x<180 else 'gold',rot=sign)
        for x in (130,174,203):
            flowers(t,x*sign,145,rot=2)
            lamp(t,x*sign,134,tall=True)
        t.reserve(min(120*sign,220*sign),128,max(120*sign,220*sign),176)
    # The long pool is crossed at the sides so the view down its axis is clear.
    t.floor('paver',-107,98,107,174)
    pool(t,-100,101,100,165,deep=True)
    pave(t,0,'paver',-100,157,100,164)
    pave(t,0,'cream',-100,157,100,157)
    pave(t,0,'copper',-100,158,100,158)
    pave(t,0,'paver',-26,165,26,165)
    for sign in (-1,1):
        bridge(t,sign*77,99,58,covered=False,half=5)
        for u,v,kind in [(91,112,'gold'),(86,148,'ruby'),(47,110,'pine'),(95,133,'pine')]:
            island(t,sign*u,v,kind,sign)
        for u,v in ((28,107),(63,149),(65,125),(90,124),(16,151)):
            shoal(t,sign*u,v,sign if u==65 else 0,lit=u in (28,63))
        for u,v,rad in [(6,107,7),(40,128,10),(54,147,7),(15,137,6),(57,106,8),(24,111,6),(62,132,7),(88,138,7)]:
            lotus(t,u*sign,v,rad,sign if u>60 else 0)
        rail(t.sub(0,99),min(85*sign,99*sign),max(85*sign,99*sign))
        for v,k in ((108,'fire'),(128,'ruby'),(145,'pine'),(164,'gold')):
            planter(t,sign*112,v,0,k,1,sign)
        promenade(t,sign*106,99,sign*106,164,5)
        promenade(t,sign*106,133,sign*154,133,5)
        for z in (104,122,144,161):
            lamp(t,sign*101,z)
    rail(t.sub(0,99),-69,69)
    # Broad dais. The two spillways at each shoulder are backed and contained,
    # with a planted ledge and a warm-lit slit in each riser.
    for n,y in ((165,4),(169,7),(173,10)):
        for s in (-1,1):
            a,c=sorted((s*26,s*70))
            pave(t,y,'rock',a,n,c,176)
            for j in range(a+2,c-1,6):
                t.box('paper',j,y-1,n)
            t.box('riser',a,y,n,c,y,n)
            for u,U in ((27,32),(44,53),(65,69)):
                x,X=sorted((s*u,s*U))
                t.box('grass',x,y,n+1,X,y,n+2)
                t.box('azalea',x,y+1,n+1,X,y+1,n+1)
                t.box('pink',x+1,y+1,n+1)
                t.box('sun',x,y+1,n+2)
                t.box('orange',X-1,y+1,n+2)
    for s in (-1,1):
        for x in (38,59):
            cascade(t,x*s,165)
        stairs(t.sub(s*86,177),0,10,13,landing=5)
        for u in (120,198):
            canopy(t,u*s,160,10,half=6,beam=8,step=10)
        rail(t.sub(0,178,y=10),*sorted((109*s,137*s)))
        # Trees rise from the shoulders while the full front of the forge stays clear.
        for u,k in [(45,'gold'),(63,'ruby'),(96,'pine'),(114,'fire'),(147,'ruby')]:
            planter(t,u*s,193,h,k,rot=u+s)
        canopy(t,s*78-27,183,54,W,y=10,half=5,beam=8,step=9)
        for u in (32,79,132):
            flowers(t,s*u,196,h,rot=2)
    pave(t,0,'plaza',-26,157,26,164)
    stairs(t,177,10,24,landing=3)
    for s in (-1,1):
        pave(t,h,'cream',s*24,177,s*24,199)
        pave(t,h,'copper',s*23,177,s*23,199)
        lozenge(t,s*24,192,5,h)
        for v in (-134,-115):
            flowers(p,s*128,v,rot=1)
    # The sight line remains open between the two lit bands on the pond bed.
    for u in (-23,23):
        t.box('blue',u,-5,105,u,-5,155)
        for v in range(107,154,7):t.box('poolLight',u,-5,v)
    for s in (-1,1):
        lotus(t,18*s,119,6)
        lotus(t,33*s,148,7)


def refinery(p,r):
    t=p.sub(r.x,r.z,r.n)
    a,b,c,d=platform(t,r,(26,17,19),main='paver',outer='jade')
    # Turn the ore court's southern-facing vista into a pair of stepped jade pools.
    t.reserve(-100,-145,100,98)
    t.floor('plaza',-92,-143,92,-96)
    pool(t,-89,-138,-18,-95)
    pool(t,18,-138,89,-95)
    stairs(t,b,6,14,landing=3)
    for s in (-1,1):
        for x,z,k in [(76,-108,'pine'),(54,-132,'gold'),(30,-118,'ruby')]:
            island(t,s*x,z,k,s)
        for x,z in [(61,-112),(38,-130)]:
            shoal(t,s*x,z,0,lit=x==61)
        for x,z in [(30,-106),(84,-124),(57,-101),(70,-133),(44,-122)]:
            lotus(t,s*x,z,7,s if x>70 else 0)
        for u in (38,70):
            t.box('rock',u*s-6,1,-94,u*s+6,5,b-1)
            t.box('riser',u*s-6,6,-87,u*s+6,6,b-1)
            cascade(t,u*s,-95,(3,6))
        for u in (23,54,83):
            t.box('rock',u*s-4,1,-88,u*s+4,2,b-1)
            t.box('riser',u*s-4,3,-88,u*s+4,3,b-1)
            t.box('paper',u*s,2,-88)
            t.box('grass',u*s-3,3,-87,u*s+3,3,-86)
            t.box('azalea',u*s-3,4,-86,u*s+3,4,-86)
            t.box('pink',u*s-2,4,-86,u*s-1,4,-86)
            for dx,k in ((-2,'orange'),(-1,'sun'),(0,'daisy'),(2,'poppy')):
                t.box(k,u*s+dx,4,-87)
        rail(t.sub(0,-139),*sorted((s*19,s*88)))
        for v in (-75,-16,43):
            canopy(t,s*81,v,47,y=6,half=5,beam=8)
        for v in (-78,-23,37,79):
            planter(t,s*72,v,6,'gold' if v<0 else 'fire',rot=s)
        for z in (-132,-111,-97):
            lamp(t,s*15,z)
        for q in (19,48,85):
            grove(t,s*q,92,kind='pine' if q%2 else 'ruby',rot=q)
    band(t,0,'jade',-13,-136,13,-101)
    seal(t,0,-117,11)
    promenade(p,0,353,0,393,8)


def capital(p,e):
    square(p)
    lower_lake(p)
    forge(p,e.courts[0])
    refinery(p,e.courts[1])
