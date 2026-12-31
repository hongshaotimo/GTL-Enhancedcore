"""Civic heart of Copper Canyon. Local ground is y=0, the bridge crosses a lower lake."""
import math
import numpy as np

from wards import E,S,W
from strata import pave, rim, sun, outline, escarpment
from workshops import arcade, pillar, windtrap
from gardens import bench, bollard, cypress, garden, lamppost, shade, shadehouse, trough, urn
from foundry import cableway, pumping_house, tower, viaduct, wheel, spring


def switchyard(p):
    """Walkable copper service floor with four entrances away from the AE build volume."""
    p.box('iron',-63,-9,-63,63,-1,63)
    p.box('air',-62,-7,-62,62,-2,62)
    p.box('buff',-62,-8,-62,62,-8,62)
    for x in range(-60,61,12):
        p.box('iron',x,-8,-62,x,-8,62)
        p.box('copper',-62,-8,x,62,-8,x)
        p.box('paper',x,-1,-61,x,-1,61)
        p.box('band',x+1,-1,-61,x+1,-1,61)
        for z in range(-60,61,12):
            p.box('paper',x,-8,z)
            if x%24==12 and z%24==12 and max(abs(x),abs(z))<60:
                p.box('gunmetal',x,-7,z,x,-2,z)
                p.box('copper',x,-6,z)
                p.box('copper',x,-3,z)
                p.box('patina',x-1,-2,z-1,x+1,-2,z+1)
    for n in (E,W):
        q=p.sub(0,0,n)
        for x in (-30,30):
            q.box('buff',x-4,-8,63,x+4,-1,74)
            q.box('air',x-3,-7,62,x+3,-2,64)
            q.box('air',x-3,-7,65,x+3,0,72)
            q.box('paper',x-2,-1,63,x+2,-1,63)
            for j in range(8):
                q.box(q.stair('tread',S),x-3,j-7,65+j,x+3,j-7,65+j)
                if j:q.box('patina',x-3,-7,65+j,x+3,j-8,65+j)
            for i in (x-4,x+4):
                q.box('iron',i,1,65,i,1,72)
                q.box('waxcap',i,2,65,i,2,72)
                q.stamp('marker',bollard,i,0,73)
            q.box('leaflime',x-3,1,65,x+3,1,65)
            q.box('henna',x-3,2,65,x+3,2,65)


def plaza(p):
    # Inlaid sun dial. Every cell of the 129-square work area is full and flush.
    pave(p,-66,-66,66,66,step=13)
    a=p.area(-66,-66,66,66)
    z,x=np.mgrid[-66:67,-66:67]
    d=np.hypot(x,z)
    theta=np.arctan2(z,x)
    def ink(mask,k):a[mask]=p.land.tile(k)
    for r,k in [(65,'gunmetal'),(64,'copper'),(62,'buff'),(61,'cream')]:ink(d<=r,k)
    ink((d<61)&(d>52)&(np.cos(theta*48)>.22),'metal')
    ink((d<61)&(d>52)&(np.cos(theta*48)>.79),'paper')
    ink((d<65)&(d>12)&(np.minimum(abs(x),abs(z))<=9),'slate')
    ink((d<65)&(d>12)&(np.minimum(abs(x),abs(z))<=7),'copper')
    ink((d<65)&(d>12)&(np.minimum(abs(x),abs(z))<=6),'cream')
    ink(d<=52,'patina')
    ink(d<=50,'malachite')
    ink(d<=48,'cream')
    rays=30+15*(.5+.5*np.cos(theta*16))**2
    ink(d<=rays+1,'iron')
    ink(d<=rays,'copper')
    ink((d<=rays)&(np.sin(theta*16)>0),'metal')
    ink(d<=27,'darkred')
    ink(d<=25,'buff')
    sun(p,0,0,24,24)
    for n in range(4):
        q=p.sub(0,0,n)
        sun(q,55,55,9,9,style=2)
        for x0 in (19,42,59):
            q.stamp('marker',bollard,x0,0,-67)
            q.stamp('marker',bollard,-x0,0,-67)
    switchyard(p)


def boulevards(p):
    # Walk out from the dial to an avenue between the towers. The floor centreline
    # from x=66 to x=195 is open at all heights and continues into the markets.
    for s in (-1,1):
        q=p.sub(0,0,0 if s==1 else 2)
        pave(q,67,-72,178,72)
        pave(q,67,-11,193,11,'cream','buff',12)
        for j in (-1,1):
            for z,k in [(7,'copper'),(8,'buff'),(9,'slate'),(10,'brickwork')]:
                q.floor(k,67,z*j,193,z*j)
            for x in range(70,176,17):
                q.floor('paper',x,9*j)
                q.stamp('marker',bollard,x,0,j*11)
            q.stamp('clock' if j==1 else 'works',lambda r:tower(r,j==1),114,0,j*28)
            q.stamp('hall',pumping_house,150,0,j*30,0 if j==1 else 2,directional=True)
            garden(q,88,j*26,8,9,2 if s*j==1 else 1)
            q.stamp('bench',bench,87,0,j*15,0 if j==1 else 2,directional=True)
            q.stamp('lamp',lamppost,99,0,j*14)
            q.stamp('lamp',lamppost,132,0,j*14)
            q.stamp('spire',cypress,132,0,j*26)
            q.stamp('spire',cypress,132,0,j*36)
            for x in (83,98,113,128,143,158):
                q.stamp('arcade',arcade,x,0,j*49,0 if j==1 else 2,directional=True)
            for x in (87,113,139,162):
                garden(q,x,61*j,7,6,(x+j*s)%5)
                trough(q,x,70*j,0 if j<0 else 2,x)
            for z in (19,40,62):
                q.stamp('lamp',lamppost,172,0,j*z)
        sun(q,148,0,10,10)
        p.land.features['clockTowers']+=1
        p.land.features['gearTowers']+=1
        p.land.features['arcades']+=12
        p.land.features['pumpHouses']+=2


def lily(p,x,z,w,d,deep=False):
    t=p.land
    a=p.area(x-w,z-d,x+w,z+d)
    j,i=np.ogrid[-1:1:a.shape[0]*1j,-1:1:a.shape[1]*1j]
    k=np.hypot(i,j)
    a[:]=t.pool(3,drop=1,color=0x398889)
    a[k<.92]=t.pool(4,'blue',1,color=0x29828b)
    a[::8,::8]=t.pool(3,'poolLight',1,color=0x61c3c3)
    specks=t.rng.random(a.shape)
    a[(k>.82)&(specks<.14)]=t.profile('lily',below=['water','water','azuretile'],color=0x438880)
    a[(k>.8)&(specks<.06)]=t.profile('lotus',below=['water','water','azuretile'],color=0x8f7871)
    a[(k>.55)&(specks>.92)]=t.pool(3,'blue',1,'pondweed',0x398c83)
    if deep:
        a[(k>.88)&(specks>.65)]=t.pool(3,'blue',1,'coralroot',0x467d81)


def cascade(q):
    """Cut stone fountain in the middle of a shallow garden pool."""
    for k,r,y,Y in [('slate',6,-5,0),('rust',5,1,2),('copper',6,3,3),('gunmetal',4,4,4),
                    ('cream',2,5,9),('patina',4,10,10),('copper',4,11,11),('water',3,11,11),
                    ('copper',1,12,14),('paper',1,15,16),('gold',0,17,17)]:
        q.box(k,-r,y,-r,r,Y,r,'cylinder')
    for n in range(4):
        a=q.sub(0,0,n)
        a.box('water',-1,11,3,1,11,4)
        a.box('spill',-1,4,5,1,11,5)
        a.box('water',-1,4,6,1,4,6)
        a.box('spill',-1,-1,7,1,4,7)
        a.box('globe',3,4,3)
        a.box('paper',0,6,2,0,8,2)


def orchard(p):
    """Shaded southern walk and the flanking courtyards around the ore works."""
    pave(p,-177,73,177,179)
    pave(p,-66,67,66,72)
    pave(p,-13,67,13,179,'cream','buff',13)
    for s in (-1,1):
        for x,k in [(8,'copper'),(10,'gunmetal'),(11,'brickwork')]:
            p.floor(k,s*x,67,s*x,179)
        for z in (78,96,118,140,161,175):
            p.stamp('marker',bollard,13*s,0,z)
            p.floor('paper',s*10,z)
        for z in (84,157):
            p.stamp('pillar',pillar,s*20,0,z)
            trough(p,s*31,z,variant=z+s)
        x=s*41
        rim(p,x-24,91,x+24,149,['iron','brickwork','buff','patina'])
        lily(p,x,120,20,25,True)
        p.stamp('cascade',cascade,x,0,120)
        for j in (-1,1):
            for z in (95,105,135,145):
                p.stamp('marker',bollard,x+22*j,0,z)
            for z in (87,153):p.stamp('urn',urn,x+12*j,0,z)
        for z in (108,132):
            p.stamp('bench',bench,16*s,0,z,3 if s==1 else 1,directional=True)
        for z in (86,112,138,164):
            garden(p,s*79,z,9,9,(z//20+s)%4)
            p.stamp('bench',bench,67*s,0,z,3 if s==1 else 1,directional=True)
            p.stamp('lamp',lamppost,s*92,0,z)
        # The orchard becomes a small copper farmers' market on the east and west.
        for i,z in enumerate((88,113,138,163)):
            p.stamp('stall',shadehouse,s*110,0,z,1 if s==1 else 3)
            p.stamp('lamp',lamppost,s*122,0,z)
            garden(p,s*137,z,8,8,(i+1)%4)
            if i<3:
                p.stamp('arcade',arcade,s*157,0,z,3 if s==1 else 1,directional=True)
                p.land.features['arcades']+=1
        p.stamp('windtrap',windtrap,s*151,0,167)
        for x in (34,53,119):trough(p,s*x,172,variant=x+s)
        # Complete both outer wings of the reserved southern square.
        x=s*141
        pave(p,x-16,180,x+16,455)
        for z in (201,246,291,336,381,426):
            garden(p,x,z,10,13,(z//45+s)%5)
            p.stamp('lamp',lamppost,x,0,z-18)
            p.stamp('bench',bench,x,0,z+16,2,directional=True)
        p.stamp('spire',cypress,x,0,448)
    pave(p,-124,441,124,455)
    for x in range(-116,121,18):
        trough(p,x,448,variant=x)
        p.stamp('lamp',lamppost,x+7,0,448)
    sun(p,0,120,10,14,style=2)


def pier(q):
    q.box('iron',-2,-6,-2,2,-3,2)
    q.box('brickwork',-2,-2,-2,2,2,2)
    q.box('copper',-2,3,-2,2,3,2)
    q.box('iron',-1,4,-1,1,9,1)
    q.box('gold',-1,10,-1,1,10,1)
    q.box('paper',-1,11,-1,1,13,1)
    q.box('copper',-2,14,-2,2,14,2)
    q.box('patina',-1,15,-1,1,15,1)
    q.box('jadecap',0,16,0)
    for n in range(4):
        a=q.sub(0,0,n)
        a.box('copper',0,5,1,0,8,1)
        a.box('gunmetal',1,11,1,1,13,1)


def causeway(p):
    pave(p,-14,-232,14,-72,'cream','buff',11)
    for x in (-12,-7,7,12):
        p.floor('slate' if abs(x)==12 else 'copper',x,-232,x,-72)
    for s in (-1,1):
        x=14*s
        p.box('gunmetal',x,-5,-214,x,0,-92)
        p.box('copper',x,1,-214,x,1,-92)
        p.box('railcap',x,2,-214,x,2,-92)
        for i,z in enumerate(range(-210,-91,19)):
            p.stamp('piers',pier,x,0,z)
            p.floor('paper',s*7,z)
            p.floor('copper',s*8,z-1,s*8,z+1)
            if i<6:
                # Low cross-bracing keeps both the front and rear wheels visible.
                for v in range(3,17):
                    h=3+abs(9-v)//2
                    p.box('iron',x,h,z+v)
                p.box('copper',x,2,z+9,x,3,z+9)
        for z in (-224,-80):p.stamp('lamp',lamppost,x,0,z)
    for z in (-222,-151,-80):sun(p,0,z,8,8,style=2)


def cliffs(p,s):
    """Extend the rock shelf into two hoodoos above each spring."""
    t=p.land
    for j,(x,z,u,v,h) in enumerate([(150,-157,26,63,64),(137,-186,35,36,62),
                                (162,-114,14,27,34),(116,-204,30,16,38)]):
        escarpment(t,x*s,z,u,v,h,j*2+s)
    # Stepped columns are darker below overhanging caprock; a green terrace crowns each spire.
    for x,z,r,h in [(151,-167,13,85),(131,-190,10,73),(161,-139,7,68),(146,-129,8,59),
                    (125,-177,8,66),(113,-203,7,49)]:
        y=h+round(6*math.sin(x*s))
        q=p.sub(s*x,z)
        for k,m,b,B in [('redrock',r+3,-6,y-28),('rust',r+1,y-27,y-21),
                        ('talus',r,y-20,y-17),('carmine',r-2,y-16,y-11),
                        ('dune',r-2,y-10,y-9),('dust',r-3,y-8,y-8),
                        ('brickwork',r-3,y-7,y-5),('darkred',r-2,y-4,y-3),
                        ('rust',r+1,y-2,y-1),('brickwork',r,y,y)]:
            q.box(k,-m,b,-m,m,B,m,'cylinder')
        for i in (-1,1):
            q.box('fig',i*(r-3),y+1,1)
            q.box('sage',i*(r-4),y+1,0)
            q.box('torchflower',0,y+1,i*4)
        q.box('hummock',-2,y,-2,2,y,2,'cylinder')
        q.box('twig',0,y+1,0,0,y+6,0)
        q.bulb('leaflime',1,y+6,0,4,2,3)
        q.bulb('leafy',-2,y+5,2,3,1,3)
    # A pair of accessible low banks encloses each spill pool.
    for x,z,u,v in [(32,-104,8,6),(49,-198,9,7),(102,-107,11,8),(126,-128,9,7),(64,-97,6,4)]:
        q=p.sub(s*x,z)
        q.box('rust',-u,-6,-v,u,-2,v,'cylinder')
        q.box('redrock',1-u,-1,1-v,u-1,0,v-1,'cylinder')
        q.box('hummock',3-u,0,2-v,u-3,0,v-2,'cylinder')
        for a,b,k in [(u-4,0,'fig'),(u-5,1,'sage'),(4-u,-1,'henna'),(3-u,0,'torchflower')]:
            q.box(k,a,1,b)
        q.box('twig',0,1,0,0,5,0)
        q.bulb('leaflime' if x%2 else 'pink',-1,5,1,3,2,3)
        q.bulb('leafgold' if s*x%3 else 'leafy',2,7,-1,4,1,3)


def river(p):
    t=p.land
    pave(p,-177,-232,177,-73)
    pave(p,-66,-72,66,-67)
    for s,r,z in [(-1,26,-161),(1,20,-148)]:
        x=77*s
        a=p.area(*([15,-213,168,-92] if s>0 else [-168,-213,-15,-92]))
        a[:]=t.pool(4,'azuretile',3,color=0x2c7c81)
        wave=t.rng.random(a.shape)
        a[wave<.13]=t.pool(4,'blue',3,color=0x2c797d)
        a[wave<.04]=t.pool(4,'gravel',3,color=0x2a7779)
        a[wave<.021]=t.pool(4,'blue',3,'pondweed',0x398c83)
        a[::16,::18]=t.pool(4,'poolLight',3,color=0x4bacaa)
        outline(a,t.pool(3,'blue',3,'coralroot',0x407875),3)
        outline(a,t.pool(3,'poolLight',3,color=0x63c1bf))
        cliffs(p,s)
        spring(p,s)
        viaduct(p,x,z,r,s)
        wheel(p,x,z,r,s)
        cableway(p,s*160,-208,-80,92 if s<0 else 80,54 if s<0 else 62)
        for i in range(28,152,24):
            q=p.sub(i*s,-83)
            q.stamp('bench',bench,0,0,-4,directional=True)
            q.stamp('lamp',lamppost,9,0,-4)
            trough(q,0,1,variant=i)
            if i>40:q.stamp('spire',cypress,10,0,2)
            q=p.sub(i*s,-222)
            q.stamp('urn',urn,0,0,-4)
            q.stamp('lamp',lamppost,10,0,-1)
            if i>45:shade(q,0,0,(i//12+s)%4)
        for u in range(20,145,8):
            p.box('brickwork',s*u,-5,-91,s*u,1,-91)
            p.box('globe',s*u,2,-91)
        p.box('waxcap',min(s*16,s*144),1,-91,max(s*16,s*144),1,-91)
        for u in (29,69,98):
            # Stone ledges, rushes and lotus rafts at water level.
            q=p.sub(s*u,-95 if u!=69 else -201)
            for i,j in [(-3,0),(-2,1),(0,0),(1,1),(3,0)]:q.box('lotus' if i%3 else 'lily',i,-2,j)
    causeway(p)


def heart(p):
    plaza(p)
    boulevards(p)
    orchard(p)
    river(p)
