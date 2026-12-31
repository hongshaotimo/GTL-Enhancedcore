"""Wind rose over the cable vault, planetary orrery and the facing moon garden."""
import math
from math import cos,sin,sqrt,tau,pi
import numpy as np

from skyplan import N,E,S,W,RADIUS
from sky import octagon, compass, disk
from gardens import (branch,herb,tree,lamp,grove,planter,standard,seat,pool,
                     fountain,finial,telescope,stool,pergola)


def lower_level(p):
    # Fully enclosed service chamber. Four 7-wide stairs are all outside the open AE pad.
    p.box('flint',-64,-13,-64,64,-1,64)
    p.box('navy',-63,-12,-63,63,-1,63)
    p.box('shell',-63,-11,-63,63,-1,63)
    p.box('air',-62,-9,-62,62,-2,62)
    p.box('plaza',-62,-10,-62,62,-10,62)
    for x in range(-60,61,12):
        p.box('navy',x,-10,-62,x,-10,62)
        p.box('navy',-62,-10,x,62,-10,x)
        p.box('poolLight',x,-1,-62,x,-1,62)
        p.box('flint',x-1,-1,-62,x-1,-1,62)
        for z in range(-60,61,12):
            p.box('paper',x,-10,z)
            if abs(x)%24==12 and abs(z)%24==12 and max(abs(x),abs(z))<60:
                p.box('flute',x,-9,z,x,-2,z)
                for y in (-9,-3):p.box('brass',x,y,z)
                p.box('navy',x-1,-2,z-1,x+1,-2,z+1)
                p.box('lamp',x,-2,z+2)
    for n in (E,W):
        q=p.sub(0,0,n)
        for x in (-30,30):
            q.box('chalk',x-4,-10,63,x+4,-1,76)
            q.box('air',x-3,-9,62,x+3,-2,64)
            q.box('air',x-3,-9,65,x+3,0,74)
            q.box('poolLight',x-2,-1,63,x+2,-1,63)
            for j in range(10):
                if j:q.box('navy',x-3,-9,65+j,x+3,j-10,65+j)
                q.box(q.stair('tread',S),x-3,j-9,65+j,x+3,j-9,65+j)
            for i in (x-4,x+4):
                q.box('wheat',i,1,65,i,1,74)
                q.box('cap',i,2,65,i,2,74)
                q.stamp('lamp',lamp,i,0,75)
            q.box('navy',x-3,1,65,x+3,1,65)
            q.box('iris',x-3,2,65,x+3,2,65)


def plaza(p):
    octagon(p,-106,-106,106,106,61,[('navy',2),('brass',1),('shell',3),('flint',1),
                                 ('wheat',1),('riser',3),('chalk',3),('plaza',160)])
    for n in range(4):
        q=p.sub(0,0,n)
        for r,w,k in [(105,11,'navy'),(105,10,'wheat'),(106,9,'chalk'),(106,7,'brass'),
                      (106,6,'shell'),(106,4,'paper'),(106,3,'navy')]:
            q.floor(k,-w,42,w,r)
        for j in range(52,106,12):
            q.floor('paper',0,j)
            q.floor('brass',0,j-1)
            q.floor('brass',0,j+1)
        for sign in (-1,1):
            # Alternating strips of water and flowers frame each causeway.
            a,b=sorted((14*sign,23*sign))
            pool(q,a,67,b,99,True)
            c,d=sorted((27*sign,49*sign))
            herb(q,c,80,d,94,True)
            for j in range(3):
                tree(q,sign*(30+8*j),86+(j%2)*3,(j+1+n)%3)
            q.stamp('vaultBench',seat,sign*39,0,78,N,True)
            q.stamp('dome',stool,sign*38,0,71)
            for v in (66,82,98,119,147,175,202):
                q.stamp('standard',standard,sign*(12 if v<100 else 8),0,v)
            if n in (0,2):
                q.stamp('vaultBench',seat,sign*30,0,70,N,True)
                q.stamp('scope',telescope,sign*23,0,102,S,True)
            q.stamp('finial',finial,sign*16,0,102)
        # Diagonal arboretum terminating the large compass points.
        grove(q,54,75,0)
        grove(q,76,54,2)
        q.stamp('scope',telescope,73,0,73,S,True)
        q.stamp('lamp',lamp,76,0,70)
        q.stamp('lamp',lamp,70,0,76)
        for i in range(9):
            x,z=55-i*3,55+i*3
            for j in range(3):q.floor('wheat' if j<2 else 'navy',x-j,z-3,x-j,z)
    a,rad=disk(p,0,0,66,[(66,'navy'),(65,'brass'),(64,'chalk'),(61,'riser'),(60,'plaza'),
                              (54,'shell'),(53,'wheat'),(52,'flint'),(51,'wheat'),(50,'chalk')])
    z,x=np.ogrid[-66:67,-66:67]
    angle=np.arctan2(z,x)
    a[(rad>53)&(rad<64)&(abs(np.sin(8*angle))*rad<7)]=p.land.tile('brass')
    a[(rad>55)&(rad<60)&(abs(np.sin(8*angle))*rad<7)]=p.land.tile('paper')
    compass(p,0,0,47)
    for n in range(4):
        q=p.sub(0,0,n)
        # Cantilevered beds framing the view from the axis. The roadway stays clear.
        for d in (-1,1):
            a,b=sorted((d*12,d*16))
            q.floor('navy',a,105,b,144)
            q.floor('wheat',a+1,106,b-1,143)
            herb(q,a+1,108,b-1,142,True)
            for j in range(109,143,6):
                q.box('azalea',14*d,1,j,14*d,1,j+2)
                q.box('iris',14*d,2,j+1)
                q.stamp('lamp',lamp,12*d,0,j)
            q.stamp('dome',stool,14*d,0,105)
            if n in (N,S):
                grove(q,d*16,162,1)
                q.floor('navy',min(11*d,21*d),156,max(11*d,21*d),168)
                q.floor('shell',min(11*d,20*d),157,max(11*d,20*d),167)
        # A curving strip of lily beds tucked into the four outside corners.
        for j in range(9):
            x=47+3*j
            z=91-3*j
            herb(q,x-1,z-2,x+1,z+3,True)
            if j%3==1:q.stamp('lamp',lamp,x,0,z-2)
    lower_level(p)


def salon(t):
    # Airy eight-sided cupola with radial ribs and crystal finial.
    for i in range(8):
        a=tau*i/8+pi/8
        u,v=round(11*cos(a)),round(11*sin(a))
        t.box('navy',u-1,1,v-1,u+1,1,v+1)
        t.box('brass',u,2,v)
        t.box('flute',u,3,v,u,9,v)
        t.box('wheat',u-1,10,v-1,u+1,10,v+1)
        t.box('lamp',u+round(2*cos(a)),11,v+round(2*sin(a)))
    for r,y,k in [(13,11,'navy'),(12,12,'brass'),(11,13,'navy'),(10,14,'glassIce'),
                  (9,15,'glassIce'),(8,16,'glassIce'),(6,17,'navy'),(4,18,'brass'),(2,19,'opal')]:
        t.box(k,-r,y,-r,r,y,r,'cylinder')
        if r>2:t.box('air',1-r,y,1-r,r-1,y,r-1,'cylinder')
    for i in range(8):
        a=tau*i/8+pi/8
        branch(t,'chalk',(round(11*cos(a)),12,round(11*sin(a)),1),(0,19,0,1))
    t.box('brass',0,20,0,0,24,0)
    t.box('pendulum',0,25,0)
    t.box('chain',0,12,0,0,18,0)
    t.bulb('opal',0,11,0,2,2,2)
    t.box('pendulum',0,8,0)
    t.box('navy',-1,1,-1,1,1,1)
    t.box('brass',0,2,0)
    t.box('dome',0,3,0)


def pavilions(p):
    for n in range(4):
        q=p.sub(0,0,n).sub(151,151)
        octagon(q,-41,-41,41,41,24,[('navy',1),('wheat',1),('shell',3),('marine',1),('plaza',100)])
        compass(q,0,0,16)
        q.stamp('salon',salon)
        for d in range(4):
            t=q.sub(0,0,d)
            t.floor('navy',-5,16,5,37)
            t.floor('wheat',-4,17,4,37)
            t.floor('chalk',-3,17,3,37)
            t.stamp('scope',telescope,0,0,38,S,True)
            t.stamp('vaultBench',seat,-8,0,29,W,True)
            t.stamp('lamp',lamp,7,0,29)
            herb(t,-24,17,-12,31,True)
            tree(t,-18,24,(n+d)%3)
            pool(t,11,18,23,31)
            t.stamp('standard',standard,8,0,20)


def spark(p,x,y,z,size):
    # A faceted four-point star. Wide tips are capped with warm light.
    for h in range(-size,size+1):
        width=round((1-abs(h)/size)**3*size)
        p.box('wheat',x-width,y+h,z-1,x+width,y+h,z+1)
        p.box('paper',x-width,y+h,z-1,x+width,y+h,z-1)
    p.bulb('opal',x,y,z,2,2,2)


def track(q,point,mat,radius,start=0,stop=tau,period=0):
    # The samples follow a real tilted orbit. Short overlapping rods form a closed,
    # constant-thickness ring in world coordinates even on a diagonal.
    steps=math.ceil(28*(stop-start)/pi)
    last=None
    for j in range(steps+1):
        angle=start+(stop-start)*j/steps
        pt=tuple(round(c) for c in point(angle))
        if last is not None and pt!=last:
            branch(q,'paper' if period and j%period==0 else mat,(*last,radius),(*pt,radius))
        last=pt


def planet(q):
    # Strata on an oblate spheroid. Thin bright belts continue around the far side.
    def shade(h):
        for edge,k in [(-19,'ochre'),(-15,'clay'),(-13,'wheat'),(-10,'cream'),(-8,'paper'),
                       (-5,'ochre'),(-3,'clay'),(1,'sand'),(5,'cream'),(7,'wheat'),(8,'paper'),
                       (10,'ochre'),(12,'clay'),(15,'wheat'),(19,'cream'),(21,'wheat'),(24,'paper')]:
            if h<=edge:return k
    for h in range(-22,23):
        r=round(25*sqrt(1-(h/22.5)**2))
        q.box(shade(h),-r,58+h,-r,r,58+h,r,'cylinder')
    # Two gaps separate the inner amber band, the pearl band and its fine outer trace.
    def path(a,r):
        x,z=r*cos(a),r*sin(a)
        return .903*x+.156*z,58+.43*x-.328*z,.932*z
    for r,k,style in [(32,'ochre',1),(36,'brass',1),(38,'wheat',1),(40,'chalk',1),
                      (45,'brass',1)]:
        track(q,lambda a:path(a,r),k,style,period=(7 if r==45 else 5 if r==36 else 0))
    for x,y,z,r,k in [(-39,72,13,5,'ice'),(-31,83,7,2,'opal'),(38,37,-8,4,'violet'),(47,45,-3,2,'paper')]:
        q.bulb(k,x,y,z,r,r,r)
    # The long cyan thread crosses the Saturn-like bands on the far side.
    track(q,lambda a:(50*cos(a),58+29*sin(a)-11*cos(a),41*sin(a)),'ice',1,period=6)
    for x,y,z,r in [(34,86,0,5),(-48,45,8,3),(26,28,1,3),(-15,92,6,4)]:
        spark(q,x,y,z,r)


def luna(q):
    # A hollowed crescent with stepped faces, a golden limb and a suspended star.
    for z in range(-6,7):
        r=round(26-abs(z)**2*.11)
        k='brass' if abs(z)==6 else ('frost' if abs(z)==5 else 'chalk')
        # The aperture is a second, slightly smaller displaced circle.
        for h in range(-r,r+1):
            span=round(sqrt(r*r-h*h))
            cut=round(sqrt(max(0,24**2-(h-6)**2)))
            lo=-span
            hi=span if abs(h-6)>24 else min(span,10-cut)
            if lo<=hi:
                q.box(k,lo,50+h,z,hi,50+h,z)
                if abs(z)==6:
                    q.box('pearl',lo,50+h,z,hi,50+h,z)
                    q.box('brass',lo,50+h,z)
                    q.box('opal',hi,50+h,z)
    spark(q,13,56,0,10)
    spark(q,26,68,2,4)
    spark(q,-33,60,1,4)
    spark(q,31,41,3,5)
    track(q,lambda a:(40*cos(a),50+40*sin(a),8),'brass',1,period=4)
    track(q,lambda a:(45*cos(a),50-10*sin(a)-13*cos(a),38*sin(a)),'ice',1,period=7)
    for j in range(12):
        x=round(34*cos(tau*j/12))
        z=round(34*sin(tau*j/12))
        h=50+round(-.26*z-.29*x)
        q.box('chain',x,h-6,z,x,h,z)
        q.box('pendulum',x,h-7,z)


def basin(q,solar):
    octagon(q,-67,-67,67,67,39,[('navy',2),('brass',1),('chalk',3),('flint',1),('riser',3),('plaza',160)])
    # An annular walk passes on either side of the instrument without crossing the pool.
    land=q.land
    a,rad=disk(q,0,0,56,[(56,'navy'),(55,'wheat'),(54,'shell'),(51,'navy'),(46,'chalk'),
                          (44,'brass'),(43,'marine'),(42,'plaza'),(39,'shell'),(38,'brass'),
                          (37,'navy'),(36,land.pond('navy')),(31,land.pond('azure')),
                          (23,land.pond('violet')),(21,land.pond('poolLight')),(20,land.pond('navy')),
                          (14,'flint'),(13,'brass'),(12,'chalk')])
    z,x=np.ogrid[-56:57,-56:57]
    ang=np.arctan2(z,x)
    a[(rad<36)&(rad>24)&(np.abs(np.sin(8*ang))<.10)]=land.pond('poolLight')
    a[(rad<53)&(rad>48)&(np.abs(np.cos(12*ang))<.20)]=land.tile('paper')
    a[(rad<36)&(rad>32)&((x*7+z)%41==0)]=land.pond('blue','lotus')
    for n in range(4):
        t=q.sub(0,0,n)
        for d in (-1,1):
            t.stamp('standard',standard,12*d,0,58)
            t.stamp('scope',telescope,7*d,0,44,N,True)
            t.stamp('lamp',lamp,16*d,0,41)
        t.stamp('vaultBench',seat,23,0,43,N,True)
        t.stamp('dome',stool,26,0,52)
        herb(t,-42,40,-30,51,True)
        tree(t,-37,46,n%3)
        for side in (-1,1):
            a,b=sorted((side*16,side*32))
            herb(t,a,50,b,60,True)
            t.stamp('lamp',lamp,side*31,0,56)
            t.stamp('standard',standard,side*20,0,54)
            tree(t,side*26,54,(n*3+side+(2 if solar else 0))%9)
            t.stamp('vaultBench',seat,side*15,0,49,N,True)
        t.stamp('jet',fountain,0,0,24)
        t.stamp('jet',fountain,-12,0,21)
        t.stamp('jet',fountain,12,0,21)
    for r,y,Y,k in [(14,1,1,'shell'),(12,2,2,'navy'),(11,3,3,'brass'),(10,4,4,'flint'),
                    (9,5,5,'poolLight'),(7,6,6,'navy'),(6,7,7,'brass'),(4,8,8,'opal')]:
        q.box(k,-r,y,-r,r,Y,r,'cylinder')
    # Paired trusses carry the gilded bearing rims over the reflecting basin.
    for d in (-1,1):
        t=q.sub(29*d,0)
        for r,y,Y,k in [(5,0,1,'navy'),(4,2,2,'brass'),(3,3,4,'flint'),(2,5,5,'pearl'),
                        (2,6,11,'flute'),(3,12,12,'brass'),(4,13,14,'navy')]:
            t.box(k,-r,y,-r,r,Y,r)
        for s in (-1,1):
            branch(t,'navy',(0,9,2*s,2),(10*d,22,2*s,1))
            branch(t,'wheat',(0,9,4*s,1),(10*d,22,4*s,1))
            branch(t,'navy',(0,10,2*s,2),(-20*d,18,1*s,1))
            branch(t,'brass',(0,10,4*s,1),(-20*d,18,3*s,1))
        t.box('poolLight',0,5,-2,0,10,-2)
        t.bulb('brass',0,14,0,4,4,4)
        for s in (-1,1):t.bulb('opal',0,14,4*s,2,2,1)
        t.box('pendulum',0,19,0)
    track(q,lambda a:(40*cos(a),22,33*sin(a)),'navy',2)
    track(q,lambda a:(41*cos(a),23,34*sin(a)),'brass',1,period=5)
    track(q,lambda a:(26*cos(a),17,24*sin(a)),'ice',1,period=5)
    for j in range(16):
        dx,dz=round(40*cos(tau*j/16)),round(33*sin(tau*j/16))
        q.box('wheat',dx,24,dz,dx,26,dz)
        q.box('lamp',dx,27,dz)
        q.box('chain',dx,17,dz,dx,20,dz)
        q.box('pendulum',dx,16,dz)
    if solar:planet(q)
    else:luna(q)


def zenith(p):
    plaza(p)
    pavilions(p)
    basin(p.sub(RADIUS,0,W),True)
    basin(p.sub(-RADIUS,0,E),False)
