"""Level paving, solid retaining tiers and the inlaid eight-petal court seal."""
from functools import lru_cache
import numpy as np
from estate import S
from joinery import lamp
from works import outline


@lru_cache(maxsize=None)
def top(land,level,key):
    if level==0:return land.tile(key)
    return land.profile('rock',above=('rock',)*(level-1)+(key,))


def pave(p,y,key,a,b,c,d):
    p.area(a,b,c,d)[:]=top(p.land,y,key)


def band(p,y,key,a,b,c,d,width=1):
    outline(p.area(a,b,c,d),top(p.land,y,key),width)


def paving(p,a,b,c,d,level=0,main='paver',accent='plaza',bay=12):
    """Large rectangular stone panels with a fine, staggered coursing line."""
    tab=p.area(a,b,c,d)
    z,x=np.ogrid[b:d+1,a:c+1]
    tab[:]=top(p.land,level,main)
    tab[(z%bay==0)|((x+((z//bay)%2)*bay)%(2*bay)==0)]=top(p.land,level,accent)


def seal(p,x,z,radius,y=0):
    r=radius
    view=p.area(x-r,z-r,x+r,z+r)
    zz,xx=np.mgrid[-r:r+1,-r:r+1]
    a=np.maximum(abs(xx),abs(zz)).astype('f')
    b=np.minimum(abs(xx),abs(zz)).astype('f')
    # Reflect into one 22.5 degree wedge of the star.
    u=np.maximum(a,(a+b)/np.sqrt(2))/r
    v=np.minimum(b,(a-b)/np.sqrt(2))/r
    order=np.where(b<a*0.41421,1.,0.)
    t=np.hypot(xx,zz)/r
    def paint(mask,mat):
        view[mask]=top(p.land,y,mat)
    def line(f,mat,w=1):
        paint(abs(f)*r<=w*.55,mat)
    # Interlocking square and diamond, then a second bevel.
    g=np.minimum(a,(a+b)/np.sqrt(2))/r
    line(g-.615,'copper',2.5)
    line(g-.619,'ochre',1.1)
    jewel=abs(u-.87)+1.05*v
    paint(jewel<.125,'brick')
    paint(jewel<.084,'copper')
    paint(jewel<.040,'paper')
    line(np.maximum(abs(u-.615),v)-.057,'copper',1)
    length=u+.052*order
    petal=v-np.minimum(.53*(length-.045),.45*(.65-length))
    paint(petal<.014,'brick')
    paint(petal<-.022,'copper')
    paint((petal<-.053)&(order==0),'ochre')
    paint((petal<-.030)&(v<.023),'cream')
    paint(t<.16,'brick')
    paint(t<.122,'ochre')
    paint(t<.064,'paper')
    p.land.features['inlays']+=1


def lozenge(p,x,z,r,y=0):
    view=p.area(x-r,z-r,x+r,z+r)
    b,a=np.mgrid[-r:r+1,-r:r+1]
    for i,mat in [(r,'copper'),(r-1,'cream'),(r-2,'brick'),(1,'paper')]:
        view[abs(a)+abs(b)<=i]=top(p.land,y,mat)


def inlay(p,r):
    """Flush joints in the hardstand, never raised borders inside the build volume."""
    a,b,c,d,h=r.left,r.start,r.right,r.end,r.level
    view=p.area(a,b,c,d)
    z,x=np.mgrid[b:d+1,a:c+1]
    edge=np.minimum(np.minimum(x-a,c-x),np.minimum(z-b,d-z))
    corner=np.minimum(x-a,c-x)+np.minimum(z-b,d-z)
    scale=24 if max(r.w,r.d)>180 else 16
    def draw(mask,key):view[mask]=top(p.land,h,key)
    if min(r.w,r.d)>=25:
        lines=(x%scale==0)|(z%scale==0)
        draw(lines&(edge>5),'slate' if r.group=='sanctum' else 'ash')
        draw((x%scale==0)&(z%scale==0)&(edge>7),'paper')
        length=min(20,min(r.w,r.d)//4)
        draw(((corner==length)&(edge>=3))|((edge==3)&(corner<length)),'copper')
        draw((corner==length-3)&(edge>=5),'cream')
    if min(r.w,r.d)>96:
        # Paired gate marks at the centre of each side.
        u,v=np.minimum(x-a,c-x),np.minimum(z-b,d-z)
        for along,further in [(x,v),(z,u)]:
            span=np.abs(along)
            draw(((further==4)&(span<15))|((further==7)&(span<12)),'cream')
            draw((span+further==19)&(further>=4)&(further<=7),'copper')
            draw((further==5)&(span<=13),'copper')
            draw((further==5)&(span%4==0)&(span<13),'paper')
    if r.number==240:
        # The central sphere hangs over a flush astrolabe; its small physical
        # console remains on its uninterrupted, full-height support.
        radius=np.hypot(x,z)
        for dist,key in [(60,'slate'),(59,'cream'),(56,'copper'),(42,'copper'),(41,'cream')]:
            draw(np.abs(radius-dist)<.59,key)
        angle=np.arctan2(x,z)
        draw((np.abs(np.sin(angle*12))<.14)&(radius>55)&(radius<60),'paper')
        seal(p,0,0,37,h)


def platform(p,r,margins,main='paver',outer='slate'):
    """An unbroken bearing surface supports even the extreme corners of the final tier."""
    side,front,rear=margins
    h=r.level
    a,b,c,d=r.left-side,r.start-front,r.right+side,r.end+rear
    if h:
        # Two stepped stone courses outside the active surface.
        pave(p,1,'rock',a-2,b-2,c+2,d+2)
        pave(p,max(1,h//2),'rock',a-1,b-1,c+1,d+1)
    pave(p,h,main,a,b,c,d)
    band(p,h,'riser',a,b,c,d)
    band(p,h,outer,a+1,b+1,c-1,d-1)
    band(p,h,'cream',a+2,b+2,c-2,d-2)
    if side>=10:
        band(p,h,'copper',a+3,b+3,c-3,d-3)
    # A second fine line marks the buildable envelope. Leave the entire frame volume empty.
    band(p,h,'copper',r.left-3,r.start-3,r.right+3,r.end+3)
    band(p,h,'cream',r.left-2,r.start-2,r.right+2,r.end+2)
    if side>=8:
        for u,s in ((r.left,-1),(r.right,1)):
            for v,t in ((r.start,-1),(r.end,1)):
                lozenge(p,u+4*s,v+4*t,3,h)
    inlay(p,r)
    for x in (a+2,c-2):
        for z in (b+2,d-2):
            lamp(p,x,z,h)
    if side>9:
        for x in (a+1,c-1):
            for z in range(b+9,d-6,16):
                p.area(x,z,x,z+1)[:]=top(p.land,h,'paper')
        for z in (b+1,d-1):
            for x in range(a+9,c-6,16):
                p.area(x,z,x+1,z)[:]=top(p.land,h,'paper')
    p.land.features['platforms']+=1
    return a,b,c,d


def stairs(p,lip,h,half,landing=0,base=0):
    """Rise towards +v, beginning at ground height. Add a landing every few risers."""
    if not h:return lip
    n=(h-1)//landing if landing else 0
    start=lip-h-2*n
    z=start
    # Cut out any lower courses along this walk. The visible steps have solid cores.
    pave(p,base,'paver',-half-1,start,half+1,lip-1)
    for i in range(1,h+1):
        y=base+i
        if i>1 and landing and (i-1)%landing==0:
            p.box('rock',-half-1,base+1,z,half+1,y-1,z+1)
            p.box('plaza',-half,y-1,z,half,y-1,z+1)
            for side in (-1,1):
                u=side*half
                p.box('copper',u,y-1,z,u,y-1,z+1)
                p.box('paper',u+side,y,z+1)
                p.box('cap',u+side,y+1,z+1)
            z+=2
        p.box('rock',-half-1,base+1,z,half+1,y,z)
        p.box(p.stair('stair',S),-half+1,y,z,half-1,y,z)
        for s in (-1,1):
            u=s*half
            p.box(p.stair('tread',S),u,y,z)
            if half>8:p.box(p.stair('edge',S),u-2*s,y,z)
            p.box('copper' if i%3 else 'paper',u+s,y,z)
            p.box('cap',u+s,y+1,z)
        z+=1
    assert z==lip
    p.land.features['flights']+=1
    return start


def promenade(p,x0,z0,x1,z1,width=6):
    """Aligned with the v-axis. Keep a kerb and a single inset line of warm stone."""
    assert x0==x1 or z0==z1
    a,c=min(x0,x1),max(x0,x1)
    b,d=min(z0,z1),max(z0,z1)
    for k,key in [(width,'rock'),(width-1,'cream'),(width-2,'paver')]:
        if x0==x1:p.floor(key,a-k,b,a+k,d)
        else:p.floor(key,a,b-k,c,d+k)
