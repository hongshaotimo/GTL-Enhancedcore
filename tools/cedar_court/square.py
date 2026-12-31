"""Cedar Court's first walk. The library of templates is deliberately small;
paths, inlays, islands, sight lines and the arrangement of houses are local."""
import numpy as np
from winter import flagstone, edging, snowflake, outline, material
from plan import N,E,S,W
from cabins import fir, lamp, seat, bollard, garland, cottage
from precinct import garden
from landmarks import clock, lantern_tree, greenhouse
material('nose','orange_concrete',0xf3831b)


def cellar(p):
    # All four stair entrances lie outside the buildable square.
    p.box('shell',-63,-9,-63,63,-1,63)
    p.box('air',-62,-7,-62,62,-2,62)
    p.box('plaza',-62,-8,-62,62,-8,62)
    for j in range(-60,61,12):
        p.box('cyan',j,-8,-62,j,-8,62)
        p.box('cyan',-62,-8,j,62,-8,j)
        p.box('paper',j,-1,-61,j,-1,61)
        p.box('timber',j+1,-1,-61,j+1,-1,61)
        for i in range(-60,61,12):
            p.box('poolLight',i,-8,j)
            if abs(i)%24==12 and abs(j)%24==12 and max(abs(j),abs(i))<60:
                p.box('timber',i,-7,j,i,-2,j)
                p.box('copper',i,-6,j)
                p.box('copper',i,-3,j)
                p.box('slate',i-1,-2,j-1,i+1,-2,j+1)
    for n in (E,W):
        a=p.sub(0,0,n)
        for x in (-30,30):
            q=a.sub(x,0)
            q.box('rock',-4,-8,63,4,-1,74)
            q.box('air',-3,-7,62,3,-2,64)
            q.box('air',-3,-7,65,3,0,72)
            q.box('paper',-2,-1,63,2,-1,63)
            for j in range(8):
                q.box(q.stair('tread',S),-3,j-7,65+j,3,j-7,65+j)
                if j:q.box('rock',-3,-7,65+j,3,j-8,65+j)
            for i in (-4,4):
                q.box('slate',i,1,65,i,1,72)
                q.box('cap',i,2,65,i,2,72)
                q.stamp('post',bollard,i,0,73)
            q.box('cedar',-3,1,65,3,1,65)
            q.box('berries',-3,2,65,3,2,65)


def core(p):
    p.reserve(-83,-79,83,79)
    flagstone(p,-82,-79,82,79,period=12)
    edging(p,-66,-66,66,66,['slate','copper','cyan','chalk',None,'plaza'])
    snowflake(p,59,59)
    for n in range(4):
        a=p.sub(0,0,n)
        for s in (-1,1):
            a.floor('timber',s*10,-79,s*10,-65)
            a.floor('paper',s*10,-65)
            a.floor('paper',s*10,-74)
            for j in (14,46):
                lamp(a,s*j,-68)
            a.stamp('seat',seat,s*55,0,-70,S,True)
            if n%2==0:
                garden(a,s*30-10,-76,s*30+10,-68,3,14,True)
                a.box('cedar',s*30-6,1,-67,s*30+6,1,-67)
                a.box('berries',s*30-6,2,-67,s*30+6,2,-67)
        garden(a,64,-81,79,-70,5,18,True)
        a.floor('slate',66,-69,74,-69)
        a.floor('cedar',66,-68,74,-68)
        a.box('berries',66,1,-68,74,1,-68)
    cellar(p)


def snowman(q):
    q.bulb('snow',0,2,0,2,2,2)
    q.bulb('snow',0,5,0,1,2,1)
    q.box('wine',-1,4,-1,1,4,1)
    q.box('wine',1,3,-2,1,4,-2)
    q.box('nose',0,5,-2)
    for s in (-1,1):
        q.box('shade',s,6,-1)
        q.box('fence',s*2,4,0)
    q.box('graphite',-2,7,-2,2,7,2)
    q.box('claret',-1,8,-1,1,8,1)
    q.box('graphite',-1,9,-1,1,9,1)
    q.box('drift',-1,10,-1,1,10,1)


def bridge(q,r,length):
    # All junctions are flush with the deck. Ledge lamps alternate with
    # small roofed mooring posts; no transverse beam blocks the view.
    t=q.land
    deck=q.area(-r,-length,r,length)
    deck[:]=t.tile('cedar')
    deck[::6,:]=t.tile('timber')
    deck[:,[0,-1]]=t.tile('slate')
    deck[:,[2,-3]]=t.tile('ebony')
    deck[3::6,[2,-3]]=t.tile('paper')
    for s in (-1,1):
        x=s*r
        for side in (-1,1):
            n=max(1,(length-9)//14)
            for j in range(n):
                z=(15+j*14)*side
                q.box('cedar',x,1,z-7,x,1,z+7)
                q.box('rail',x,2,z-7,x,2,z+7)
                q.box('frost',x,2,z-3,x,2,z+3)
                for k in (-7,7):
                    q.box('fir',x,-3,z+k,x,2,z+k)
                    q.box('warm',x,3,z+k)
                    q.box('amber',x,4,z+k)
                if r>=9:
                    a=q.sub(x,z,E if s==1 else W)
                    a.box('post',0,-3,0,0,9,0)
                    a.box('copper',0,3,0)
                    a.box('copper',0,9,0)
                    a.box('post',0,8,-2,0,8,2)
                    a.box('drift',0,9,-2,0,9,2)
                    a.box('star',0,10,0)
                    for d in (-2,2):
                        a.box('chain',0,7,d)
                        a.box('amber',0,6,d)
                    if j+1<n:
                        a=q.sub(x,z+7*side,E if s==1 else W)
                        garland(a,7,8,2,True)


def lake(q):
    # Every cove receives a shallow ice lip. Break the white edge up into
    # snowfields, slate shelves and colder channels. Underlit water stays open.
    t=q.land
    q.reserve(-141,-67,141,67)
    bed=q.area(-141,-67,141,67)
    z,x=np.ogrid[-67:68,-141:142]
    v=np.hypot(x/143,z/65)+.021*np.cos(x*.37+z*.22)+.027*np.sin(z*.21-x*.20)
    rng=np.random.default_rng(230537)
    bed[:]=t.tile('snow')
    for g,val in [(1.02,t.tile('silt')),(.999,t.tile('snow')),(.966,t.icefield),(.94,t.shelf),
                  (.918,t.icefield),(.86,t.ripple),(.801,t.pond),(.68,t.deep)]:
        bed[v<g]=val
    flakes=rng.integers(0,92,v.shape)
    bed[(v>.97)&(flakes<7)]=t.profile('snow',above=['drift'])
    bed[(v>1.02)&(flakes==7)]=t.profile('hummock',above=['berries'])
    bed[(v>.45)&(v<.83)&(flakes==4)]=t.glow
    for i in range(65):
        a=int(rng.integers(-130,130))
        b=int(rng.integers(-61,61))
        if abs(a)<17 or abs(b)<12 or v[b+67,a+141]>.88: continue
        d=np.hypot((x-a),1.6*(z-b))
        edge=(d<rng.uniform(1.5,6)) & (v<=.9)
        bed[edge]=t.icefield
        bed[edge & (d<2.5)]=t.shelf
    for side in (-1,1):
        island=np.hypot(x-side*75,z)
        for r,j in [(38,t.ripple),(36,t.icefield),(35,t.tile('slate')),(34,t.tile('quarry')),
                    (33,t.tile('snow')),(28,t.tile('cedar')),(27,t.tile('timber')),
                    (22,t.tile('paver')),(21,t.tile('plaza'))]:
            bed[island<=r]=j
        bed[(island>=28.9)&(island<=32)&(flakes<30)]=t.profile('snow',above=['berries'])
        for i in range(20):
            if i%5==0:continue
            a=round(32*np.cos(i*np.pi/10))+side*75
            b=round(32*np.sin(i*np.pi/10))
            if abs(b)<8:continue
            if i%5==2:
                fir(q,a,b,4 if i%2 else 3,True)
            elif i%2:
                q.stamp('post',bollard,a,0,b)
            else:
                q.box('frost',a-1,1,b-1,a+1,1,b+1)
                q.box('berries',a-1,2,b,a+1,2,b)
        a=q.sub(side*75,0)
        if side<0:
            a.stamp('winter_clock',clock,directional=True)
        else:
            snowflake(a,22,22)
            a.stamp('solstice',lantern_tree)
        for d in (N,E,S,W):
            b=a.sub(0,0,d)
            for s in (-1,1):
                b.stamp('seat',seat,s*11,0,-21,S,True)
                b.stamp('post',bollard,s*11,0,-23)
        # Stepping boulders scattered at the edge of the ice.
        for dx,dz in [(122,-28),(135,-11),(118,31),(55,54),(68,-46),(36,-53)]:
            b=q.sub(side*dx,dz)
            b.box('quarry',-3,-2,-3,3,1,3,'cylinder')
            b.bulb('boulder',1,1,1,2,2,2)
            b.bulb('snow',1,3,1,2,1,2)
            b.box('pine',-2,2,-1,-1,2,0)
            b.box('berries',-2,3,0)
        q.floor('rock',min(side*100,side*152),-5,max(side*100,side*152),5)
        q.floor('cedar',min(side*100,side*152),-4,max(side*100,side*152),4)
        for j in (109,121,133):
            for k in (-5,5):q.stamp('post',bollard,j*side,0,k)
        for a,b in ((-128*side,-47),(119*side,52),(94*side,55),(87*side,-55)):
            fir(q,a,b,6)
    bridge(q,10,71)
    bridge(q.sub(0,0,E),7,52)
    for sign in (-1,1):
        q.floor('rock',-10,sign*71,10,sign*71)
        lamp(q,sign*12,-65)
        lamp(q,sign*12,65)
        for z in (-68,68):
            a=q.sub(sign*24,z)
            a.floor('slate',-9,-3,9,3)
            a.floor('cedar',-8,-2,8,2)
            for i in (-8,8):
                a.stamp('post',bollard,i,0,0)
            a.stamp('seat',seat,0,0,0,S if z<0 else N,True)
            a.stamp('snowman',snowman,6,0,0,S if z<0 else N)
    t.features['iceLakeLamps']=int((bed==t.glow).sum())


def orchard(p):
    t=p.land
    p.reserve(-146,80,146,225)
    p.floor('snow',-146,80,146,225)
    flagstone(p,-15,80,15,227,key='rock',period=8)
    for j in (-12,12,-8,8):
        p.floor('timber',j,80,j,227)
        p.area(j,80,j,227)[::8]=t.tile('paper')
    for z in (101,153,205):
        flagstone(p,-145,z-6,145,z+6,key='riser',period=10)
        snowflake(p.sub(0,z),12,12)
    for sign in (-1,1):
        for a,b in [(80,94),(108,146),(160,198),(212,225)]:
            x,X=sorted((18*sign,36*sign))
            pond=p.area(x,a,X,b)
            pond[:]=t.pond
            pond[2::7,2::7]=t.glow
            outline(pond,t.icefield,3)
            outline(pond,t.tile('slate'),2)
            outline(pond,t.tile('timber'))
            for j in range(a+4,b-2,12):
                p.stamp('post',bollard,x,0,j)
                p.stamp('post',bollard,X,0,j)
                p.box('snow',x,1,j+2,x,1,j+4)
            for d in (-1,1):
                y=int((a+b)/2)+d*2
                p.box('ice',sign*27-2,-1,y,sign*27+2,0,y)
                p.box('drift',sign*27-1,1,y,sign*27+1,1,y)
            if b-a>16:
                garden(p,*((40,a,51,b) if sign>0 else (-51,a,-40,b)),4,16,True)
                garden(p,*((95,a,111,b) if sign>0 else (-111,a,-95,b)),5,16)
                garden(p,*((118,a,133,b) if sign>0 else (-133,a,-118,b)),4,23,True)
        for j in (87,101,127,153,179,205,220):
            lamp(p,14*sign,j,E)
        for j in (94,212,147,159):
            p.stamp('seat',seat,44*sign,0,j,S if j in (94,147) else N,True)
            p.stamp('post',bollard,55*sign,0,j)
            p.stamp('post',bollard,83*sign,0,j)
        p.floor('paver',sign*70-8,81,sign*70+8,225)
        for j in (126,180):
            q=p.sub(sign*70,j)
            flagstone(q,-13,-23,13,23,key='timber')
            q.floor('rock',-4,-23,4,23)
            q.stamp('conservatory',greenhouse,directional=True)
            for x in (-8,8):
                for z in (-11,0,11):
                    fir(q,x,z,2,True,1)
            for x in (-13,13):
                for z in (-20,-7,7,20):
                    q.box('frost',x,1,z-3,x,1,z+3)
                    q.box('berries',x,2,z-1,x,2,z+1)
        for j in (89,217):
            for x in (44,56,84,97,111,125,136):
                fir(p,x*sign,j,3+x%4,x%2==0)
    # Two low colonnades of lights leave the view up the mineral road unobstructed.
    for z in (114,140,166,192):
        a=p.sub(0,z)
        for x in (-14,14):
            a.box('post',x,1,0,x,13,0)
            a.box('slate',x,1,0,x,2,0)
            a.box('gold',x,12,0)
            a.box('amber',x,14,0)
        garland(a,14,12,3)


def village(p):
    t=p.land
    core(p)
    lake(p.sub(0,-155))
    orchard(p)
    for n in (E,W):
        a=p.sub(0,0,n)
        a.reserve(-214,-218,214,-83)
        # Face the old streets. White powder on the edges, dark wood at the doors.
        for i,z in enumerate((-110,-150,-190)):
            for s in (-1,1):
                j=(n+i+s)%3
                cottage(a,39*s,z,E if s<0 else W,j)
                x,X=sorted((10*s,24*s))
                flagstone(a,x,z-6,X,z+6,key='timber',period=6)
                for d in (-1,1):
                    lamp(a,14*s,z+6*d)
                    a.stamp('seat',seat,18*s,0,z+10*d,S if d<0 else N,True)
                    fir(a,21*s,z+15*d,4,j==1)
                    a.box('cedar',12*s,1,z+d*16)
                    a.box('berries',12*s,2,z+d*16)
                if j==0:
                    a.stamp('snowman',snowman,20*s,0,z-10,E if s<0 else W)
                else:
                    a.box('cedar',16*s,1,z-14,16*s,1,z-8)
                    a.box('berries',16*s,2,z-14,16*s,2,z-8)
                    a.box('amber',16*s,2,z-14)
                    a.box('amber',16*s,2,z-8)
        for z in (-98,-138,-178):
            for x in (-14,14):
                a.box('post',x,1,z,x,13,z)
                a.box('copper',x,4,z)
                a.box('gold',x,13,z)
                a.box('star',x,14,z)
            garland(a.sub(0,z),14,12,3,False)
            a.box('star',0,8,z)
        for x in (-62,62):
            flagstone(a,x-5,-217,x+5,-77,key='cedar')
            for d in (-206,-171,-130,-90):
                lamp(a,x+6,d,E)
        for z in (-90,-130,-170,-210):
            for s in (-1,1):
                x,X=sorted((14*s,75*s))
                a.floor('rock',x,z-2,X,z+2)
                a.floor('timber',x,z-1,X,z+1)
                fir(a,s*49,z-6,3)
        for s in (-1,1):
            x,X=sorted((71*s,85*s))
            garden(a,x,-213,X,-90,5,17)
            for z in (-213,-150,-88):
                a.stamp('post',bollard,s*89,0,z)
        # A clear promenade with side paths to the lake and south garden.
        for s in (-1,1):
            x,X=sorted((85*s,223*s))
            flagstone(a,x,-161,X,-149,period=7)
            for xx in (107,135,163,191):
                lamp(a,xx*s,-149)
                lamp(a,xx*s,-161)
                if xx in (107,163):
                    cottage(a,xx*s,-190,S,(xx+s)%3)
                    a.floor('timber',xx*s-4,-176,xx*s+4,-162)
            for x1,x2 in ((91,138),(173,214)):
                g,G=sorted((x1*s,x2*s))
                garden(a,g,-216,G,-207,4,18,True)
            for xx in (132,142,185,201,210):
                for z in (-172,-191):
                    fir(a,xx*s,z,4+(xx//2)%3,xx%5==0)
        a.floor('rock',-225,-217,225,-215)
    t.features['clockFaces']=4
    t.features['winterGardens']=4
