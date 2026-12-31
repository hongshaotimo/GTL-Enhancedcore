"""A clock with four faces, open belfry, and a festooned cedar across the lake."""
import math
from plan import N,E
from cabins import garland, window, truss


def spire(q,foot,r,ratio=1.6,k='deep'):
    last=foot
    for j in range(r+1):
        a=r-j
        top=round(foot+ratio*(.65*j+.45*j*j/r))
        q.box(k,-a,last,-a,a,top,a)
        if a:
            for x in (-a,a):
                q.box('snow',x,top+1,-a,x,top+1,a)
                q.box('copper',x,last,-a,x,top,-a)
                q.box('copper',x,last,a,x,top,a)
                q.box('drift',x,top+2,-a,x,top+2,a)
            for z in (-a,a):
                q.box('snow',-a+1,top+1,z,a-1,top+1,z)
        last=top+1
    q.box('copper',0,last,0,0,last+2,0)
    q.box('gold',0,last+3,0)
    q.box('star',0,last+4,0)


def dial(q):
    # Fixed at ten past ten. Dark minute ticks, a recessed luminous dial,
    # two copper bezels and an enamel centre catch the light after dusk.
    for x in range(-10,11):
        for y in range(-10,11):
            r=math.hypot(x,y)
            if r>10.4:continue
            if r>9.8:
                q.box('timber',x,y,0)
            elif r>8.6:
                q.box('copper',x,y,-1,x,y,0)
            elif r>7.9:
                q.box('slate',x,y,-1,x,y,0)
            else:
                q.box('paper',x,y,0)
                q.box('butter',x,y,-1)
    for n in range(12):
        a=math.tau*n/12
        for r in range(5 if n%3==0 else 6,8):
            q.box('graphite',round(math.sin(a)*r),round(math.cos(a)*r),-2)
    for end in ((-4,3),(6,4)):
        for j in range(19):
            x,y=[round(v*j/18) for v in end]
            q.box('ebony',x,y,-2)
    q.box('gold',0,0,-3)
    for s in (-1,1):
        for t in (-1,1):
            q.box('warm',8*s,8*t,0)
            q.box('star',8*s,8*t,-1)


def clock(q):
    # Lower walls opened through both axes. There is light in the arcade,
    # and the gold bell is visible through all four openings of the cupola.
    for i in range(4):
        a=q.sub(0,0,i)
        a.box('slate',-12,1,-12,-5,3,12)
        a.box('air',-12,1,-4,-5,4,4)
        a.box('rock',-11,4,-11,-6,15,11)
        a.box('air',-11,4,-4,-6,10,4)
    # The full cross is opened only after the last wall has been placed.
    for n in (N,E):
        a=q.sub(0,0,n)
        a.box('air',-4,1,-14,4,10,14)
    q.box('paper',-3,11,-3,3,11,3)
    q.box('cedar',-10,12,-10,10,49,10)
    for layer,k,w in [(14,'post',13),(15,'deep',13),(16,'snow',13),
                       (31,'ebony',13),(32,'warm',13),(33,'snow',13),
                       (55,'timber',12),(56,'deep',14),(57,'snow',14)]:
        q.box(k,-w,layer,-w,w,layer,w)
    for n in range(4):
        # Work in local coordinates facing out of each side of the tower.
        a=q.sub(0,0,n).sub(0,-11)
        truss(a.sub(0,-1),5,11)
        for x in (-10,-5,5,10):
            a.box('post',x,1,-1,x,13,-1)
            a.box('slate',x,1,-1,x,3,-1)
            a.box('copper',x,4,-1)
            a.box('amber',x,7,-2)
            a.box('post',x,17,0,x,30,0)
            a.box('copper',x,18,0)
            a.box('copper',x,29,0)
        for j in (-7,0,7):
            if j: window(a.sub(j,0,y=6),1,4)
            a.box('paint',j-2,17,0,j+2,30,0)
            window(a.sub(j,0,y=19),1 if j else 2,8)
        garland(a.sub(0,-2),11,15)
        garland(a.sub(0,-2),11,32,3)
        a.box('ivory',-10,34,0,10,54,0)
        for x in (-11,11):
            a.box('fir',x,34,0,x,54,0)
            a.box('copper',x,36,0)
            a.box('copper',x,52,0)
        dial(a.sub(0,-1,y=44))
        for x in (-12,12):
            a.box('rock',x,1,-1,x,15,-1)
            spire(a.sub(x,-1),16,3,1.8,'patina')
        for x in (-8,8):
            a.box('post',x,58,3,x,68,3)
            a.box('gold',x,59,3)
        truss(a.sub(0,3),8,68)
        garland(a.sub(0,2),8,60,1,False)
        for j in range(-13,14,3):a.box('icicles',j,55,-3)
    q.box('copper',0,65,0,0,69,0)
    for j,r in enumerate((4,4,3,3,2,1)):
        q.box(('gold','honey','gold','gold','honey','gold')[j],-r,60+j,-r,r,60+j,r,'cylinder')
    q.box('light',-1,59,-1,1,59,1)
    spire(q,69,12,1.8)


def lantern_tree(p):
    """Tree tiers are faceted silhouettes with powder on the shoulders and
    a festoon that follows the outer foliage. The star is double sided."""
    p.box('fir',-2,1,-2,2,50,2)
    p.box('post',-1,1,-3,1,11,3)
    p.box('post',-3,1,-1,3,11,1)
    for j in range(9):
        r=17-j*2
        y=8+j*5
        for i in range(7):
            b=max(1,r-round(i*.85))
            p.box('pine' if i<2 else 'frost',-b,y+i,-b,b,y+i,b,'cylinder')
        for i in range(24):
            angle=math.tau*i/24+j*.27
            u,v=math.cos(angle),math.sin(angle)
            x,z=round(u*r),round(v*r)
            if r>3:
                p.bulb('pine',x,y,z,2,1,2)
                p.bulb('frost',x,y+1,z,2,1,2)
                p.box('drift',x,y+3,z)
                if i%2==j%2:
                    p.box('gold',x,y-2,z)
                    p.box('light' if i%3 else 'claret',x,y-3,z)
                    p.box('chime',x,y-4,z)
        for i in range(120):
            angle=math.tau*i/120
            y1=y+1+int(2.1*math.sin(6*angle+j*.6))
            b=r+1-(1 if y1>=y+3 else 0)
            x,z=round(math.cos(angle)*b),round(math.sin(angle)*b)
            p.box('paper' if i%4==0 else 'gold' if i%2==0 else 'claret',x,y1,z)
    p.box('copper',0,53,0,0,57,0)
    for n in (N,E):
        q=p.sub(0,0,n)
        for x in range(-5,6):
            for y in range(-5,6):
                d=abs(x)+abs(y)
                if d<=3 or x*y==0 or (abs(x)==abs(y)==2):
                    q.box('gold' if d>=3 else 'paper',x,59+y,0)
                if d<=1:
                    q.box('light',x,59+y,-1,x,59+y,1)
    for n in range(4):
        q=p.sub(0,0,n)
        for x,r,y,z,k in [(-5,1,3,-6,'wine'),(-1,2,3,-6,'deep'),(2,1,2,-10,'warm'),(5,1,5,-6,'claret')]:
            q.box(k,x-r,1,z-r,x+r,y,z+r)
            q.box('gold',x,1,z-r,x,y,z+r)
            q.box('gold',x-r,1,z,x+r,y,z)
            q.box('chime',x,y+1,z)
        q.box('amber',6,1,-9)


def greenhouse(q):
    """Winter gardens. A vaulted glass roof and open gables frame the paths."""
    for s in (-1,1):
        x=11*s
        q.box('slate',x,1,-22,x,1,22)
        q.box('timber',x,2,-22,x,2,22)
        q.box('smoke',x,3,-22,x,9,22)
        q.box('post',x,10,-22,x,10,22)
    for j in range(-12,13):
        h=10+round(10*math.sqrt(1-(j/12)**2))
        q.box('crystal',j,h,-23,j,h,23)
        if abs(j)>9:
            q.box('crystal',j,10 if abs(j)==12 else (11 if abs(j)==11 else 14),-23,j,h,23)
    for z in range(-22,23,11):
        for s in (-1,1):
            q.box('post',s*11,1,z,s*11,11,z)
            q.box('copper',s*11,2,z)
            q.box('copper',s*11,8,z)
            q.box('amber',s*12,6,z)
        truss(q.sub(0,z),11,11)
        for j in range(-12,13):
            y=10+round(10*math.sqrt(1-(j/12)**2))
            y0=10 if abs(j)==12 else 10+round(10*math.sqrt(1-((abs(j)+1)/12)**2))
            q.box('deep',j,y0,z,j,y,z)
            q.box('snow',j,y+1,z)
        q.box('chain',0,8,z,0,10,z)
        q.box('amber',0,7,z)
    q.box('warm',0,20,-24,0,20,24)
    q.box('snow',0,21,-24,0,21,24)
    for n in (0,2):
        a=q.sub(0,0,n)
        garland(a.sub(0,-23),11,11)
        a.box('copper',0,11,-23,0,19,-23)
        a.bulb('paper',0,15,-23,3,3,0)
        a.box('star',0,15,-24)
        for j in (-8,8):
            a.box('cedar',j-2,1,-19,j+2,1,19)
            a.box('berries',j-1,2,-19,j+1,2,19)
        for j in (-6,6):
            a.box('frost',j,2,-19,j,2,-2)
        for j in (-5,5):
            a.box('amber',j,1,-19)
