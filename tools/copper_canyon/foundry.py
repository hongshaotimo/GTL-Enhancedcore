"""Mechanical landmarks of the two mill races. Curves are solid game blocks."""
from math import cos, sin, pi, sqrt
import numpy as np

from wards import S
from gardens import pipe


def relief(q,plane,x0,y0,z,Z):
    """Run-length encode a coloured XY silhouette at constant depth."""
    for j,line in enumerate(plane):
        edges=np.flatnonzero(line[1:]!=line[:-1])+1
        for a,b in zip([0,*edges],[*edges,len(line)]):
            if line[a]:
                q.box(str(line[a]),int(x0+a),y0+j,z,int(x0+b-1),y0+j,Z)


def rosette(q,r,clock=False):
    """Front faces south. The outline and detail have different physical depths."""
    v,u=np.mgrid[-r:r+1,-r:r+1]
    d=np.hypot(u,v)
    a=np.arctan2(v,u)
    layer=np.full(d.shape,'',dtype='U12')
    def paint(test,k):layer[test]=k
    if clock:
        paint(d<=r+.25,'iron')
        paint(d<r-.6,'copper')
        paint(d<r-1.6,'cream')
        paint((d<r-1.6)&(d>r-3.4)&(np.cos(a*12)>.61),'gunmetal')
        paint(d<r-3.6,'paper')
        relief(q,layer,-r,-r,-1,0)
        layer[:]=''
        for angle,length in [(pi*.18,.64),(pi*.79,.49)]:
            along=u*cos(angle)+v*sin(angle)
            cross=u*sin(angle)-v*cos(angle)
            paint((along>=-.9)&(along<=length*r)&(np.abs(cross)<.72),'gunmetal')
        paint(d<1.2,'gold')
    else:
        teeth=12 if r<13 else 16
        paint(d<=r+.45-2.25*(np.cos(a*teeth)<0),'iron')
        paint(d<=r-.25-2.45*(np.cos(a*teeth)<.12),'band')
        x=np.abs(np.sin(a*4))*d/4
        paint((d<r-4.6)&(x>1.5),'')
        paint((d<r-4.6)&(x<=1.5),'copper')
        paint((d<r-5)&(x<.48),'gold')
        paint(d<=r*.31,'iron')
        paint(d<=r*.19,'patina')
        relief(q,layer,-r,-r,-1,0)
        layer[:]=''
        paint(d<=r*.2,'gold')
        paint(d<=r*.11,'paper')
    relief(q,layer,-r,-r,1,1)


def wheel(p,x,z,r,direction):
    """An overshot mill, bucket drum between two built-up oak and copper wheels."""
    y=r-5
    q=p.sub(x,z,y=y)
    h=5 if r>20 else 4
    n=16 if r>20 else 12
    v,u=np.mgrid[-r:r+1,-r:r+1]
    d=np.hypot(u,v)
    a=np.arctan2(v,u)
    layer=np.full(d.shape,'',dtype='U12')
    def paint(test,k):layer[test]=k
    pitch=(a*n/(2*pi)+.5)%1-.5
    paint((d>r-4.65)&(d<=r+.42)&(np.abs(pitch+(r-d)*.045*direction)<.133),'cedar')
    paint((d>r-1.15)&(d<=r+.42)&(np.abs(pitch)<.15),'band')
    paint((d>r-4)&(d<=r-2.95),'ebony')
    relief(q,layer,-r,-r,-h+1,h-1)
    layer[:]=''
    rib=np.abs(np.sin(a*n/4))*d/(n/4)
    for j in (-1,1):
        paint((d<=r+.25)&(d>r-4.85),'trunk')
        paint((d<=r-3)&(rib<1.85),'trunk')
        paint((d<=r-1.2)&(d>=r-3.35),'copper')
        paint((d>r-3.6)&(d<r-1)&(np.abs(pitch)<.15),'gold')
        paint((d<r-4.5)&(rib<.9),'band')
        paint((d<.58*r+.7)&(d>.58*r-.8),'metal')
        paint(d<=r*.3,'iron')
        paint(d<=r*.245,'copper')
        paint(d<=r*.17,'gold')
        relief(q,layer,-r,-r,min(j*h,j*(h+1)),max(j*h,j*(h+1)))
        layer[:]=''
        paint((d<=r-2)&(d>=r-3)&(np.abs(pitch)>.19),'cedar')
        paint((d<=r-1)&(d>=r-3)&(np.abs(pitch)<.085),'paper')
        paint((d<=r-4)&(d>=r-6)&(rib<2),'patina')
        paint((d<=r*.28)&(d>r*.18)&(rib<.68),'iron')
        relief(q,layer,-r,-r,j*(h+2),j*(h+2))
        layer[:]=''
        # Splayed bearing frames land on plinths beneath the water line.
        frame=q.sub(0,j*(h+5))
        for s in (-1,1):
            foot=round((y+4)*.54)*s
            frame.box('slate',foot-4,-y-6,-3,foot+4,1-y,3)
            frame.box('brickwork',foot-3,-y,-2,foot+3,2-y,2)
            frame.box('copper',foot-3,3-y,-2,foot+3,3-y,2)
            for m in range(y-2):
                i=round((y-m)*.54)*s
                frame.box('gunmetal',i-2,m+2-y,-1,i+2,m+2-y,1)
                frame.box('copper' if m%6 else 'gold',i,m+2-y,j)
        frame.box('gunmetal',-4,-3,-2,4,3,2)
        frame.box('copper',-3,-2,-3,3,2,3)
        frame.box('patina',-2,-3,-3,2,3,3)
        frame.box('gold',-1,-1,-4,1,1,4)
        for u0 in (-4,4):frame.box('globe',u0,4,0)
    q.box('iron',-1,-1,-h-11,1,1,h+11)
    q.box('gold',-1,-1,h+12,1,1,h+12)
    q.box(q.stair('seal',S),0,0,h+13)
    p.land.features['waterwheels']+=1


def viaduct(p,x,z,r,direction):
    """An elevated, open stone race, with a side spill directed onto the wheel."""
    v=z-26
    h=2*r+1
    k=x+direction*(r-3)
    ax,az=sorted([x-38*direction, x+68*direction])
    q=p.sub(0,v)
    stations=list(range(ax,az+1,26))
    for i in stations:
        for ink,w,b,B in [('slate',4,-6,0),('rust',4,1,3),('cream',4,4,4),
                          ('brickwork',3,5,h-8),('copper',4,h-10,h-9),
                          ('buff',3,h-8,h-3),('iron',4,h-3,h-2)]:
            q.box(ink,i-w,b,-w,i+w,B,w)
        for y0 in (7,h//2,h-14):
            q.box('gunmetal',i-4,y0,-4,i+4,y0,4)
            q.box('copper',i-4,y0+1,-4,i+4,y0+1,4)
        for s in (-1,1):
            q.box('cream',i+3*s,9,-2,i+3*s,h-15,2)
            q.box('band',i+3*s,10,0,i+3*s,h-16,0)
            q.box('globe',i+4*s,h//2+2,0)
            q.box('rust',i-1,5,s*3,i+1,h-11,s*3)
            q.box('copper',i,6,s*3,i,h-13,s*3)
            q.box('flank',i-1,h-8,3,i+1,h-5,3)
            q.box(q.stair('gear',S),i,h-6,4)
            q.box('globe',i+s*3,h-6,4)
    for i in stations[:-1]:
        for dx in range(4,23):
            a=dx-13
            y=h-13+round(sqrt(100-a*a))
            q.box('brickwork',i+dx,y,-2,i+dx,h-2,2)
            q.box('cream',i+dx,y-1,-2,i+dx,y,2)
            q.box('iron',i+dx,y-2,-1,i+dx,y-2,1)
        q.box('chain',i+13,h-8,0,i+13,h-5,0)
        q.box('paper',i+12,h-10,-1,i+14,h-9,1)
        q.box('copper',i+12,h-11,-1,i+14,h-11,1)
    q.box('iron',ax-4,h-2,-4,az+3,h-2,4)
    q.box('copper',ax-4,h-1,-4,az+3,h+1,4)
    q.box('water',ax-3,h,-2,az+2,h+1,2)
    for j in (-4,4):
        q.box('patina',ax-4,h+1,j,az+3,h+1,j)
        for i in stations:q.box('globe',i,h+2,j)
    q.box('iron',k-4,h-2,3,k+4,h-2,22)
    q.box('copper',k-4,h-1,3,k+4,h+1,22)
    q.box('water',k-2,h,2,k+2,h+1,22)
    for i in (-4,4):
        q.box('patina',k+i,h+1,3,k+i,h+1,22)
        q.box('globe',k+i,h+2,22)
    q.box('spill',k-2,-3,23,k+2,h+1,24)
    q.box('spill',k-1,-3,25,k+1,h,25)
    q.box('spill',k,-3,26,k,h-2,26)
    b=x-direction*18
    q.box('water',b-1,h,3,b+1,h+1,4)
    q.box('spill',b-1,-3,5,b+1,h+1,5)
    q.box('spill',b,-3,6,b,h,6)
    p.land.features['aqueductSpans']+=len(stations)-1


def spring(p,s):
    """A high turquoise spring in the banded rock, feeding a chain of lower pools."""
    # x grows into the side wall. An independent stone apron under the pool
    # keeps the canyon colour at the waterline.
    def box(k,x,y,z,X,Y,Z):
        p.box(k,min(s*x,s*X),y,z,max(s*x,s*X),Y,Z)
    z=-132 if s<0 else -121
    # A contour-following inset, a dark wet face and light quartz-blue mineral seams.
    for a,b,h,k in [(123,145,24,'talus'),(126,144,33,'rust'),(125,143,36,'darkred'),
                    (123,143,38,'brickwork'),(125,144,39,'hummock')]:
        low={'talus':-5,'rust':25,'darkred':34,'brickwork':37,'hummock':39}[k]
        p.box(k,min(a*s,b*s),low,z-15,max(a*s,b*s),h,z+15,'cylinder')
    for j in range(-7,8):
        h=40-round(abs(j)**1.24*.61)
        x=121+min(4,abs(j)//2)
        box('rust',x,-5,z+j,137,h-1,z+j)
        box('hummock',x,h,z+j,132,h,z+j)
        if abs(j)>4:
            box('leaflime',x-1,h-abs(j)*2,z+j,x,h,z+j)
            p.box('henna',x*s,h+1,z+j)
        else:
            box('malachite',120,5,z+j,121,h,z+j)
            if j%2==0:box('azuretile',120,20,z+j,120,h-2,z+j)
            for y in range(9,h-2,7):
                if j in (-3,0,3):p.box('poolLight',s*120,y,z+j)
            box('water',120,h,z+j,127,h,z+j)
            box('spill',119,7,z+j,119,h,z+j)
            if j in (-3,-2,-1,2):
                box('spill',118,7,z+j,118,h-2,z+j)
    # Low lip projects over the lagoon and splits the cascades.
    for y,Y,x,X,w,k in [(-6,3,111,130,11,'redrock'),(4,5,108,128,12,'rust'),
                        (6,6,108,127,12,'brickwork'),(7,7,109,125,10,'hummock')]:
        p.box(k,min(x*s,X*s),y,z-w,max(x*s,X*s),Y,z+w,'cylinder')
    for j in range(-6,7):
        x=108+abs(j)//3
        box('water',x,7,z+j,120,7,z+j)
        if abs(j)<5 and j!=1:box('spill',x-1,-3,z+j,x-1,7,z+j)
    for j in (-9,9):
        for k,i in enumerate(('fig','henna','sage')):p.box(i,s*(115+k),8,z+j)
        p.box('twig',s*120,8,z+j,s*120,13,z+j)
        p.bulb('leaflime',s*120,14,z+j,4,2,3)
        p.bulb('leafy',s*118,12,z+j+2,3,1,3)
    p.land.features['springs']+=1


def tower(p,clock=True):
    """Recessed arcades support four clock faces and a stacked copper lantern roof."""
    for ink,y,Y,w in [('iron',1,2,12),('rust',3,4,11),('buff',5,5,11),
                      ('brickwork',6,24,10),('gunmetal',25,26,12),
                      ('copper',27,27,12),('buff',28,30,10),('darkred',31,49,10),
                      ('copper',50,50,12),('gunmetal',51,51,13),
                      ('patina',52,52,13),('jade',53,54,12),('patina',55,56,10),
                      ('malachite',57,58,8),('copper',59,59,7),('iron',60,60,6),
                      ('paper',61,66,4),('malachite',67,67,6),('patina',68,69,5),
                      ('jade',70,70,4),('patina',71,72,3),('copper',73,74,2),
                      ('gold',75,75,1),('gunmetal',76,80,0)]:
        p.box(ink,-w,y,-w,w,Y,w)
    p.box('globe',0,81,0)
    for n in range(4):
        q=p.sub(0,0,n)
        q.box('air',-5,1,0,5,12,13)
        q.box('air',-4,13,0,4,14,11)
        q.box('air',-2,15,0,2,15,11)
        q.box('copper',-5,12,9,-5,14,11)
        q.box('copper',5,12,9,5,14,11)
        q.box('copper',-4,15,10,4,15,11)
        q.box('iron',-2,15,10,2,16,11)
        q.box('chain',0,11,6,0,15,6)
        q.box('globe',0,10,6)
        for i in (-4,-2,0,2,4):
            q.box('iron',i,18,10,i,23,10)
            q.box('paper',i,19,10,i,22,10)
        for s in (-1,1):
            i=9*s
            q.box('cream',i-1,4,9,i+1,24,11)
            q.box('copper',i,5,11,i,22,11)
            q.box('gunmetal',i-1,7,10,i+1,7,12)
            q.box('gunmetal',i-1,22,10,i+1,22,12)
            q.box('globe',i,8,12)
            q.box('globe',i,23,12)
            q.box('copper',i,30,10,i,48,10)
            q.box('iron',i,30,11,i,47,11)
            q.box('cream',i,35,11,i,44,11)
        q.box('patina',-8,31,10,8,47,10)
        q.box('copper',-7,32,11,7,46,11)
        q.box('trunk',4,61,4,4,66,4)
        q.box('iron',0,61,4,0,66,4)
        q.box('globe',5,60,5)
        rosette(q.sub(0,13,y=39),9,clock=clock)
    p.box('paper',-2,16,-2,2,16,2)


def roof(q,u,v,n,halfwidth,depth,height):
    a=q.sub(u,v,n)
    for z in range(-depth,depth+1):
        h=height+(depth-abs(z))//2
        a.box('mahogany',1-halfwidth,height,z,halfwidth-1,h,z)
        a.box('copper' if z%4==0 else 'jade',-halfwidth,h,z,halfwidth,h,z)
        for x in range(1-halfwidth,halfwidth,6):
            a.box('patina',x,h,z,x,h+1,z)
    a.box('iron',-halfwidth-1,height+depth//2+1,0,halfwidth+1,height+depth//2+1,0)


def pumping_house(p):
    """Walk-in two-aisle compressor hall."""
    p.box('gunmetal',-15,1,-10,15,2,10)
    p.box('brickwork',-15,3,-10,15,14,10)
    p.box('air',-14,1,-9,14,14,9)
    p.box('iron',-15,14,-10,15,14,10)
    p.edge('copper',-16,13,-11,16,11)
    for n in (0,2):
        q=p.sub(0,0,n)
        for x in range(-15,16,6):
            q.box('cream',x-1,2,-11,x+1,12,-10)
            q.box('copper',x,3,-11,x,11,-11)
            q.box('gunmetal',x-1,2,-12,x+1,3,-10)
            q.box('globe',x,4,-12)
        for x in range(-12,13,6):
            if x==0:
                q.box('air',-2,1,-12,2,7,-10)
                q.box('air',-1,8,-11,1,8,-10)
                q.box('copper',-3,9,-13,3,9,-10)
                q.box('globe',0,10,-13)
            else:
                q.box('iron',x-1,4,-10,x+1,11,-10)
                q.box('glassblue',x-1,5,-10,x+1,10,-10)
                q.box('copper',x,5,-10,x,10,-10)
                q.box('iron',x-1,7,-10,x+1,7,-10)
        for z in (-7,0,7):q.box('trunk',-15,1,z,-15,13,z)
        for z in (-4,4):
            q.box('glassblue',-15,4,z-2,-15,9,z+2)
            q.box('iron',-15,7,z-2,-15,7,z+2)
            q.box('chain',-11,10,z,-11,13,z)
            q.box('globe',-11,9,z)
        pipe(q.sub(0,6),4,-13,-4,6)
        q.box('iron',-13,1,5,-5,2,7)
        for x in (5,11):
            q.box('copper',x-1,1,5,x+1,3,7)
            q.box('slate',x-1,4,5,x+1,4,7)
            q.box('band',x,5,6,x,10,6)
            q.box('iron',x-1,9,5,x+1,9,7)
            q.box('globe',x,10,6)
    roof(p,0,0,0,17,12,15)
    for x,y in [(-9,32),(-4,28)]:
        p.box('darkred',x-1,13,4,x+1,y,6)
        for j in range(y-8,y,6):p.box('copper',x-1,j,4,x+1,j,6)
        p.box('gunmetal',x-2,y,3,x+2,y+1,7)
        p.box('iron',x,y+1,5)
        p.box('globe',x,y+2,5)


def cableway(p,x,z,Z,lo,hi):
    """Two sagging lines; carriers hang below the line by their trolleys."""
    length=Z-z
    def level(v):
        f=v/length
        return round(lo+(hi-lo)*f-4*f*(1-f)*12)
    def cabin(q):
        q.box('iron',-2,-9,-3,2,-9,3)
        q.box('brickwork',-2,-8,-3,2,-7,3)
        q.box('copper',-2,-6,-3,2,-6,3)
        q.box('glassblue',-2,-5,-3,2,-4,3)
        q.box('air',-1,-8,-2,1,-4,2)
        q.box('iron',-3,-3,-3,3,-3,3)
        q.box('copper',-2,-2,-2,2,-2,2)
        q.box('iron',0,-1,-1,0,0,1)
        for u in (-2,2):
            for v in (-3,3):
                q.box('gunmetal',u,-6,v,u,-4,v)
                q.box('globe',u,-10,v)
    for s in (-1,1):
        for v in range(length+1):
            p.box('iron',x+s*5,level(v),z+v)
        for j in (26 if s<0 else 53,108 if s<0 else 83):
            if j<length-6:
                cabin(p.sub(x+s*5,z+j,y=level(j)))
                p.land.features['gondolas']+=1
    for v,y in [(z,lo),(Z,hi)]:
        p.box('brickwork',x-7,-6,v-4,x+7,3,v+4)
        p.box('iron',x-7,4,v-4,x+7,4,v+4)
        p.box('copper',x-6,5,v-3,x+6,6,v+3)
        for j in (-4,4):
            p.box('iron',x+j-1,1,v-1,x+j+1,y,v+1)
            for b in range(6,y-3,12):
                p.box('copper',x+j-1,b,v-1,x+j+1,b+1,v+1)
                p.box('gunmetal',x-3,b,v,x+3,b,v)
        for i in range(6,y-13):
            a=(i-6)%16
            u=x+abs(a-8)-4
            p.box('copper',u,i,v)
            p.box('iron',2*x-u,i,v)
        p.box('copper',x-7,y-1,v-1,x+7,y,v+1)
        p.box('gunmetal',x-10,y-14,v-6,x+10,y-13,v+6)
        p.box('copper',x-10,y-12,v-6,x+10,y-12,v+6)
        p.box('brickwork',x-8,y-11,v-5,x+8,y-3,v+5)
        p.box('patina',x-10,y-2,v-7,x+10,y-1,v+7)
        p.box('jade',x-8,y,v-5,x+8,y+1,v+5)
        for j in (-1,1):
            for i in (-6,-3,0,3,6):
                p.box('glassblue',x+i-1,y-9,v+j*5,x+i,y-5,v+j*5)
                p.box('paper',x+i,y-7,v+j*5)
            p.box('iron',x+j*8,y-10,v-4,x+j*8,y-4,v+4)
            for i in (-3,0,3):
                p.box('paper',x+j*8,y-9,v+i,x+j*8,y-5,v+i)
            p.box('globe',x+j*8,y+2,v)
