"""The AE wind rose and cable vault, arched winter gardens, crescent quay and sailing basin."""
import math
import numpy as np

from berths import N,E,S,W
from coast import floor, perimeter, mosaic, post
from fittings import bench, garden, kiosk, lamp, lighthouse, palm, planter, archway


def vault(p):
    # 125-square lower service chamber, regularly lit. Four independent
    # stairways open outside the 129-square clear working field at ground level.
    p.box('shell',-63,-9,-63,63,-1,63)
    p.box('air',-62,-7,-62,62,-2,62)
    p.box('plaza',-62,-8,-62,62,-8,62)
    for i in range(-60,61,12):
        p.box('aqua',i,-8,-62,i,-8,62)
        p.box('aqua',-62,-8,i,62,-8,i)
        p.box('poolLight',i,-1,-61,i,-1,61)
        p.box('brass',i+1,-1,-61,i+1,-1,61)
        for j in range(-60,61,12):
            p.box('poolLight',i,-8,j)
            if i%24==12 and j%24==12 and abs(i)!=60 and abs(j)!=60:
                p.box('shell',i,-7,j,i,-2,j)
                p.box('teal',i,-6,j)
                p.box('teal',i,-3,j)
                p.box('chalk',i-1,-2,j-1,i+1,-2,j+1)
    for n in (E,W):
        q=p.sub(0,0,n)
        for x in (-30,30):
            q.box('chalk',x-4,-8,63,x+4,-1,74)
            q.box('air',x-3,-7,62,x+3,-2,64)
            q.box('air',x-3,-7,65,x+3,0,72)
            q.box('poolLight',x-2,-1,63,x+2,-1,63)
            for j in range(8):
                q.box(q.stair('tread',S),x-3,j-7,65+j,x+3,j-7,65+j)
                if j:q.box('teal',x-3,-7,65+j,x+3,j-8,65+j)
            for i in (x-4,x+4):
                q.box('cream',i,1,65,i,1,72)
                q.box('cap',i,2,65,i,2,72)
                q.stamp('post',post,i,0,73)
            q.box('aqua',x-3,1,65,x+3,1,65)
            q.box('hibiscus',x-3,2,65,x+3,2,65)


def observatory(t):
    """Ribbed, blue glass belvedere. Open doors in all directions."""
    def ring(material,r,h,H):
        t.box(material,-r,h,-r,r,H,r,'cylinder')
    # Arched ambulatory and a small reflecting fountain. All four entrances stay open.
    for i in range(16):
        phi=math.tau*(i+.5)/16
        x,z=round(22*math.cos(phi)),round(22*math.sin(phi))
        q=t.sub(x,z)
        for mat,h,H,w in [('deep',1,1,2),('chalk',2,3,2),('brass',4,4,1),
                        ('porcelain',5,17,1),('cream',18,18,2),('brass',19,19,2)]:
            q.box(mat,-w,h,-w,w,H,w)
        if i%2==0:
            for dx,dz in [(1,0),(-1,0),(0,1),(0,-1)]:
                q.box('paper',dx,6,dz,dx,15,dz)
    for n in range(4):
        q=t.sub(0,0,n)
        for s in (-1,1):
            x=s*4
            q.box('chalk',x,11,-22,x,19,-22)
            for j in range(3):
                a=x-s*j
                q.box('chalk',a,14+j,-23,a,20,-21)
        q.box('porcelain',-8,18,-23,8,20,-21)
        q.box('gilt',0,17,-23)
        q.box('chain',0,14,-23,0,16,-23)
        q.box('goldlight',0,13,-23)
        q.box('chalk',-1,1,-6,1,1,-6)
    for k,r,h,H in [('shell',24,20,20),('brass',25,21,21),('aqua',24,22,22),
                    ('chalk',23,23,24),('teal',24,25,25),('gilt',22,26,26)]:
        ring(k,r,h,H)
    t.box('air',-19,20,-19,19,27,19,'cylinder')
    # Latitudes of the dome, with a full glass skin on the outside and
    # gold and white meridian ribs at the silhouette.
    prev=22
    for j in range(19):
        r=round(22*math.sqrt(1-(j/19)**2))
        y=27+j
        ring('crystal' if j not in (0,10,16) else 'teal',prev,y,y)
        if j<18:t.box('air',1-r,y,1-r,r-1,y,r-1,'cylinder')
        for i in range(16):
            a=math.tau*i/16
            x,z=round(r*math.cos(a)),round(r*math.sin(a))
            X,Z=round(prev*math.cos(a)),round(prev*math.sin(a))
            t.box('chalk' if i%2==0 else 'brass',min(x,X),y,min(z,Z),max(x,X),y,max(z,Z))
        prev=r
    for k,r,h,H in [('teal',7,46,46),('brass',6,47,47),('chalk',4,48,49),('paper',3,50,51),
                    ('aqua',4,52,52),('gilt',2,53,54),('brass',1,55,58),('paper',1,59,59)]:ring(k,r,h,H)
    ring('aqua',8,1,2)
    ring('chalk',8,3,3)
    ring('water',7,3,3)
    ring('poolLight',6,2,2)
    ring('teal',2,3,6)
    ring('gilt',3,7,7)
    ring('poolLight',1,8,8)
    t.box('chain',0,24,0,0,44,0)
    ring('gilt',3,23,23)
    ring('paper',2,20,22)
    ring('brass',1,19,19)
    for n in range(4):
        t.sub(0,0,n).box('goldlight',0,24,-3)


def square(p):
    floor(p,-81,-74,81,83,base='shell')
    for side in (-1,1):
        q=p.sub(0,0,N if side==1 else S)
        # Service stairs and the long axial walkways remain unobstructed.
        for x in (17,55):
            planter(q,x,73,17,0,12)
            bench(q,x,65)
        for v in (-54,53):
            lamp(q,69,v,1)
            planter(q,73,v+8,9,1,10)
        planter(q,68,16,11,1)
        planter(q,68,-16,11,1)
    q=p.land
    floor(p,-64,-64,64,64,base='riser',step=16)
    perimeter(p,-64,-64,64,64,['chalk','deep','teal','cream','chalk','shell','brass','shell'])
    axes=np.arange(-56,57)
    x,z=np.meshgrid(axes,axes)
    grid=p.area(-56,-56,56,56)
    R=np.hypot(x,z)
    grid[R<54]=q.tile('shell')
    grid[(R<53)&(R>50)]=q.tile('teal')
    grid[(R<52)&(R>50)&(np.sin(np.arctan2(z,x)*24)>.44)]=q.tile('gilt')
    grid[(R<47)&(R>45)]=q.tile('chalk')
    grid[(np.abs(x)<8)|(np.abs(z)<8)]=q.tile('cream')
    grid[(np.abs(x)<6)|(np.abs(z)<6)]=q.tile('chalk')
    mosaic(p,0,0,43)
    for n in range(4):
        t=p.sub(0,0,n)
        mosaic(t,45,45,10)
        for x in (-8,8):
            for j in (48,56,62):t.floor('poolLight',x-1,j-1,x+1,j+1)
        t.floor('aqua',-1,44,1,64)
        t.floor('poolLight',0,44,0,64)
    p.floor('brass',-3,-3,3,3)
    p.floor('chalk',-2,-2,2,2)
    p.floor('poolLight',-1,-1,1,1)
    vault(p)


def esplanade(p):
    for sign in (-1,1):
        x=sign*119
        q=p.sub(x,0)
        floor(q,-38,-87,38,119,base='shell')
        perimeter(q,-38,-87,38,119,['chalk','teal','cream'])
        floor(q,-38,-9,38,9)
        q.floor('cream',-38,-4,38,4)
        q.floor('chalk',-38,-2,38,2)
        # Glass overlooks and two small garden courts face the AE centre.
        mosaic(q,0,-45,31)
        q.stamp('belvedere',observatory,0,0,-45)
        p.land.features['domes']+=1
        for side in (-1,1):
            for z in (-74,-16):
                planter(q,side*26,z,15,0,14)
            for z in (-12,12):lamp(q,side*13,z)
            garden(q,side*22-7,18,side*22+7,104,18)
            for z in (25,53,78,100):
                bench(q,side*12,z,W if side>0 else E)
        mosaic(q,0,62,10,star=False)
        kiosk(q,0,62)
        planter(q,0,109,15,0,11)
    floor(p,-23,82,23,210,base="shell")
    for sign in (-1,1):
        t=p.sub(53*sign,0)
        t.floor('shell',-30,82,30,180)
        garden(t,-24,92,-11,166,16)
        garden(t,11,92,24,166,16)
        # Stepped mirror gardens opening to the south.
        t.floor('teal',-8,95,8,163)
        t.area(-7,96,7,162)[:]=p.land.profile('water',below=['water','sky'],color=0x61d4cd)
        for z in range(100,161,10):
            for x in (-6,6):
                t.area(x,z,x,z)[:]=p.land.profile('water',below=['poolLight'],color=0x79e8dd)
        for z in (113,144):
            t.floor('chalk',-8,z-2,8,z+2)
            for x in (-7,7):
                t.stamp('post',post,x,0,z)
        for z in (94,118,142,166,190):
            planter(p,16*sign,z,13,E,11 if z%4==2 else 13)
            lamp(p,9*sign,z)
        p.floor('cream',sign*12,84,sign*12,202)
        p.floor('aqua',sign*10,84,sign*10,202)
    for z in (84,128,174):mosaic(p,0,z,8)
    # Glazed spans point towards the refinery while keeping the central promenade open.
    for z in (93,177):p.stamp('south_span',lambda q:archway(q,10,14),0,0,z)


def sailboat(p,u,v,rot,colour):
    def ship(t):
        for h,k,l,b in [(-2,'deep',9,2),(-1,'deck',10,2),(0,'chalk',10,3),(1,'balm',9,2)]:
            t.box(k,-b,h,-l,b,h,l,'cylinder')
        for side in (-1,1):
            t.box('chalk',side*3,1,-4,side*3,1,4)
            t.box('brass',side*2,1,-7,side*2,1,-4)
            t.box('goldlight',side*2,2,5)
        t.box('bark',0,2,0,0,18,0)
        t.box('brass',0,19,0)
        t.box(colour,0,17,-4,0,18,-1)
        t.box('timber',0,3,-7,0,3,8)
        for j in range(13):
            w=max(1,round(7*(1-j/13)))
            t.box(colour if j in (1,3) else 'chalk',0,j+4,1,0,j+4,w)
            if j<10:t.box('cream' if j==1 else 'white',0,j+4,-w,0,j+4,-1)
    p.stamp('sloop_'+colour,ship,u,0,v,rot)
    p.land.features['boats']+=1


def basin(p):
    q=p.sub(0,-212)
    t=p.land
    a=q.area(-165,-171,165,163)
    v,u=np.ogrid[-171:164,-165:166]
    R=np.hypot(u,v)
    gap=(v<-106)&(np.abs(u)<75)
    for limit,k in [(164,'deep'),(163,'chalk'),(161,'aqua'),(159,'cream'),(158,'shell'),
                    (154,'riser'),(153,'plaza'),(147,'chalk'),(145,'cream'),(143,'aqua'),(142,'shell'),(138,'chalk')]:
        a[(R>=136)&(R<=limit)&~gap]=t.tile(k)
    # An uninterrupted cap and short, low rail with viewing gaps at each jetty.
    rail=t.profile('chalk',above=['cap'])
    a[(R>=136)&(R<137.35)&~gap&(np.abs(u)>15)&(np.abs(v)>9)]=rail
    for i in range(-23,24):
        angle=i*math.tau/62
        x,z=round(math.sin(angle)*140),round(math.cos(angle)*140)
        if abs(x)<18 or abs(z)<14:continue
        q.stamp('post',post,x,0,z)
    for i in range(-22,23):
        angle=i*math.tau/60
        x,z=round(math.sin(angle)*159),round(math.cos(angle)*159)
        if abs(z)<12 or z>123 or abs(x)>153:continue
        planter(q,x,z,9,round(-angle*2/math.pi),12+(i%4))
    for s in (-1,1):
        # Two separate lighthouses frame the distant machine's front.
        x=88*s
        floor(q,x-25,-137,x+25,-98,base='shell')
        perimeter(q,x-25,-137,x+25,-98,['chalk','teal','cream'])
        lighthouse(q,x,-116)
        q.floor('shell',116*s-8,-115,116*s+8,-69)
        for j in (-129,-104,-85):lamp(q,116*s,j)
        # Slender timber jetties at two levels of the marina, with lit bollards.
        for v in (-24,33):
            jet=q.sub(s*124,v, E if s<0 else W)
            jet.floor('balm',-4,-19,4,19)
            jet.floor('deck',-3,-18,3,17)
            jet.floor('balm',-15,-20,15,-15)
            for k in (-15,0,15):
                for z in (-20,-15):
                    jet.box('bark',k,-6,z,k,1,z)
                    jet.box('goldlight',k,2,z)
            for k in (-4,4):
                for z in (-11,-1,9):
                    jet.box('bark',k,-6,z,k,1,z)
                    jet.box('goldlight',k,2,z)
            jet.floor('chalk',-5,17,5,21)
        sailboat(q,94*s,-24,N if s>0 else S,'teal')
        sailboat(q,93*s,38,S if s>0 else N,'brass')
        # Floating harbour buoys, outside the tender fairways.
        for z in (-66,-32,2,36,70):
            x=s*(54+z//13)
            q.box('deep',x,-2,z,x,-1,z)
            q.box('cream',x,0,z)
            q.box('brass' if s>0 else 'teal',x,1,z)
            q.box('goldlight',x,2,z)
        # Palm beds join the crescent to the two glass pavilions.
        garden(p,119*s-11,-124,119*s+11,-91)
    for x in (-44,44):
        p.floor('shell',x-8,-95,x+8,-68)
        kiosk(p,x,-86)
    for x in (-16,16):
        p.stamp('post',post,x,0,-78)
    t.features['lagoonRadius']=136



def haven(p):
    basin(p)
    esplanade(p)
    square(p)
    crossing(p)


def crossing(p):
    """The nine stone arches are a second public walk above the water, not a facade.
    Leave the flight line from the compass to the forge completely open."""
    q=p.sub(0,-326)
    for x in range(-72,73,16):
        q.box('deep',x-2,-7,-4,x+2,0,4)
        q.box('aqua',x-2,1,-4,x+2,1,4)
        q.box('cream',x-2,2,-4,x+2,2,4)
        q.box('chalk',x-1,3,-3,x+1,6,3)
        for z in (-4,4):
            q.box('brass',x,3,z,x,4,z)
            q.box('goldlight',x,5,z)
        q.box('shell',x-2,6,-3,x+2,7,3)
        q.box('shell',x-3,7,-3,x+3,8,3)
        q.box('chalk',x-4,8,-3,x+4,9,3)
        for s in (-1,1):
            q.box(q.stair('arch',W if s>0 else E),x+3*s,6,-3,x+3*s,6,3)
            q.box(q.stair('arch',W if s>0 else E),x+5*s,8,-3,x+5*s,8,3)
    q.box('chalk',-76,9,-3,76,9,3)
    q.box('aqua',-76,10,-4,76,10,4)
    q.box('shell',-76,11,-4,76,11,4)
    q.box('cream',-76,11,-1,76,11,1)
    for z in (-4,4):
        q.box('cap',-76,12,z,76,12,z)
        for x in range(-72,73,16):
            q.box('teal',x,12,z)
            q.box('goldlight',x,13,z)
        for x in range(-64,65,16):
            q.box('gilt',x,10,z)
            q.box('paper',x,9,z)
    for s in (-1,1):
        x=s*72
        q.box('air',x-3,12,-4,x+3,13,-4)
        for j in range(11):
            v=j-15
            q.box('shell',x-4,0,v,x+4,j,v)
            q.box('tread2',x-3,j+1,v,x+3,j+1,v)
            for a in (x-4,x+4):
                q.box('aqua',a,j+1,v)
                q.box('goldlight' if j%5==0 else 'cap',a,j+2,v)
        # End walls double as parapets either side of the mouth.
        q.box('chalk',s*76,12,-4,s*76,12,4)
        q.box('aqua',s*76,13,-4,s*76,13,4)
    p.land.features['arches']=9
