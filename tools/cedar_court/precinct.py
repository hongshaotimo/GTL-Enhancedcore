"""The three scales of work court: mill, winter garden, and summit."""
import numpy as np
from plan import N,E,S,W,LANES,AVENUES
from winter import outline, flagstone, edging, snowflake
from cabins import fir, lamp, hall, cottage, seat, bollard
from grounds import great_garden, meltpool


def garden(p,x,z,X,Z,r=3,spacing=18,lit=False):
    """A staggered bed of red berries, coppice and snow-covered spruce."""
    t=p.land
    view=p.area(x,z,X,Z)
    view[:]=t.tile('snow')
    outline(view,t.tile('slate'))
    outline(view[1:-1,1:-1],t.tile('cedar'))
    inside=view[2:-2,2:-2]
    m,n=inside.shape
    rng=np.random.default_rng((p.x+x+3919)*197+(p.z+Z+3919))
    patch=rng.integers(0,32,(m,n))
    inside[patch==0]=t.tile('silt')
    inside[patch==1]=t.tile('ivory')
    inside[patch==2]=t.profile('snow',above=['drift'])
    inside[patch==3]=t.profile('hummock',above=['berries'])
    inside[2::5,0]=t.profile('hummock',above=['berries'])
    inside[1::5,-1]=t.profile('hummock',above=['berries'])
    center=(X+x)//2
    count=max(1,(Z-z-r*2)//spacing+1)
    for j in range(count):
        a=int((Z+z)/2 if count==1 else z+r+2+(Z-z-r*2-4)*j/(count-1))
        u=center+(-1 if j%2 else 1)
        p.floor('snow',u-1,a-1,u+1,a+1)
        fir(p,u,a,r if j%3!=1 else max(r-1,2),lit and j%2==0)
        if j+1<count:
            d=a+spacing//2
            p.box('frost',center-2,1,d,center+2,1,d+1)
            p.box('berries',center-1,2,d,center+1,2,d)
    for j in (z+1,Z-1):p.stamp('post',bollard,center,0,j)


def small(p,r):
    u,v,U,V=r.left-r.side,r.start-r.front,r.right+r.side,r.end+r.rear
    p.reserve(u,v,U,V)
    k=(r.number+r.n+abs(r.z)//48+int(r.x>0))%3
    # A few open bays between the gables give taller models a clear skyline.
    roof=(r.h<=14 and r.w<=21 and r.d<=17 and
          ((abs(r.z)//48+(1 if r.n==W else 0))%3!=2 if r.group=='mill' else k==1))
    radius=12 if r.w<=15 else 15
    depth=11 if r.d<=13 else 14
    flagstone(p,-17,v,17,V-3,period=6)
    edging(p,-17,v,17,V-3,['slate','cedar','plaza'])
    p.floor('timber',-4,v,4,-10)
    p.floor('paver',-3,v,3,-10)
    for x in (-4,4):p.floor('paper',x,v+4)
    w=max(8,r.w//2+3)
    d=max(8,r.d//2+3)
    edging(p,-w-1,-d-1,w+1,d+1,['slate','copper'])
    snowflake(p,w-1,d-1,spokes=6 if k==1 else 8)
    if roof:
        h=max(13,r.h+5)
        p.stamp('mill_%d_%d_%d_%d'%(radius,depth,h,k),lambda q:hall(q,radius,depth,h,k),
                directional=True)
        p.land.features['gableWorkshops']+=1
    for s in (-1,1):
        x=18*s
        p.floor('snow',x-2,v+3,x+2,V-1)
        p.box('frost',x,1,v+9,x,1,V-6)
        p.box('berries',x,2,v+10,x,2,v+13)
        p.stamp('post',bollard,s*9,0,v+4)
        if not roof:
            fir(p,s*17,V-5,3 if r.w>=21 or r.d>=19 else 4,True)
            p.stamp('seat',seat,s*9,0,V-6,directional=True)
            lamp(p,15*s,v+9)
            fir(p,x,-1,3)
        else:
            fir(p,x,V-5,2)
            fir(p,x,v+6,3,True)
        p.box('berries',s*13-1,1,v+3,s*13+1,1,v+3)
    if not roof:
        # Low slatted screen behind the build, no block protrudes over the plot.
        z=V-3
        p.box('slate',-11,1,z,11,1,z)
        p.box('cedar',-11,2,z,11,2,z)
        p.box('berries',-11,3,z,11,3,z)
        for x in range(-10,11,5):
            p.box('post',x,2,z,x,3,z)
            p.box('amber',x,4,z)


def terrace(p,r):
    h=r.level
    big=r.group!='grove'
    lip=12 if r.group in ('peak','forge') else 9 if big else 6
    a,b,A,B=r.left-lip,r.start-lip,r.right+lip,r.end+lip
    if not r.lift:
        flagstone(p,a,b,A,B,h,period=14 if big else 8)
        edging(p,a,b,A,B,['slate','warm','chalk','cyan','riser'],h)
        ru,rv=min(abs(a),A)-5,min(abs(b),B)-5
        if min(ru,rv)>4:snowflake(p,ru,rv,h,8 if r.group in ('forge','ore') else 6)
        w=14 if big else 7
        for i in range(h):
            z=b-h+i
            if i:p.box('rock',-w,1,z,w,i,z)
            p.box(p.stair('tread',S),-w,i+1,z,w,i+1,z)
            for s in (-1,1):
                x=(w+1)*s
                p.box('slate',x,1,z,x,i+1,z)
                p.box('paper' if i%4==1 else 'cap',x,i+2,z)
        for x in (a+2,A-2):
            for z in (b+2,B-2):
                p.stamp('post',bollard,x,h,z)
        for x in (a+1,A-1):
            for z in range(b+11,B-9,16):
                p.box('copper',x,1,z,x,h,z)
                p.box('amber',x,h+1,z)
        for x in range(22,A-8,16):
            for sign in (-1,1):
                p.box('timber',sign*x,1,b,sign*x,h,b)
                p.box('amber',sign*x,h+1,b)
        return a,b,A,B
    # The twelve displaced high-energy assemblies stand over unfrozen blue water.
    a,b,A,B=r.left-7,r.start-7,r.right+7,r.end+7
    t=p.land
    water=p.area(a,b,A,B)
    water[:]=t.pond
    water[::8,::8]=t.glow
    water[1::8,::8]=t.ripple
    outline(water,t.icefield,3)
    outline(water,t.glow)
    for x in (a-1,A+1):
        p.box('cap',x,1,b,x,1,B)
        for z in range(b+4,B-3,16):p.stamp('post',bollard,x,0,z)
    p.box('cap',a,1,B+1,A,1,B+1)
    return a,b,A,B


def arcade(q):
    for x in (-5,5):
        for z in range(-15,16,5):
            q.box('rock',x,1,z,x,2,z)
            q.box('post',x,3,z,x,7,z)
            q.box('copper',x,4,z)
        q.box('timber',x,8,-15,x,8,15)
    for z in range(-15,16,5):
        q.box('ebony',-6,8,z,6,8,z)
        q.box('pendant',0,7,z)
    for j in range(-7,8):
        h=9+(7-abs(j))//2
        q.box('deep',j,h,-17,j,h,17)
        q.box('snow',j,h+1,-17,j,h+1,17)
    for z in (-15,15):
        q.box('paper',-1,9,z,1,11,z)
        q.box('chain',0,6,z)
        q.box('chime',0,5,z)
        for j in (-5,5):q.box('icicles',j,9,z+(-2 if z<0 else 2))


def court(p,r):
    u,v,U,V=r.left-r.side,r.start-r.front,r.right+r.side,r.end+r.rear
    p.reserve(u,v,U,V)
    t=p.land
    large=r.group!='grove'
    flagstone(p,u,v,U,V,key='riser',period=14)
    edging(p,u,v,U,V,['slate','timber','chalk',None,'cyan'])
    a,b,A,B=terrace(p,r)
    front=b-r.level-2
    w=14 if large else 7
    if large:great_garden(p,r,a,b,A,B,u,v,U,V)
    p.floor('paver',-w,v,w,front)
    p.area(-w,v,w,front)[::7]=t.tile('rock')
    for s in (-1,1):
        middle=(a+u)//2 if s<0 else (A+U)//2
        span=8 if large else 5
        garden(p,middle-span,v+12,middle+span,V-8,5 if large else 3,22 if large else 17,True)
        p.floor('slate',s*w,v,s*w,front)
        p.area(s*w,v,s*w,front)[::7]=t.tile('paper')
        # Flanking water channels terminate before the stair. A completely
        # separate ribbon down the middle stays a straight, dry walk.
        for j in range(v+11,front-4,17 if large else 14):
            lamp(p,s*(w+4),j)
        L=min(abs(middle)-span-w-8,48)
        if L>=9 and front-v>19:
            x,X=sorted((s*(w+7),s*(w+L+6)))
            meltpool(p,x,v+12,X,front-6,large)
            for j in range(v+15,front-10,14):
                p.box('drift',s*(w+L+6),1,j)
                p.box('amber',s*(w+7),1,j)
        if large:
            x=middle-s*18
            if abs(x)>abs(A)+8 and (B-b)>41:
                p.stamp('arcade',arcade,x,0,0)
                p.floor('cedar',x-5,-16,x+5,16)
            if abs(middle)>98 and front-v>=65:
                offset=min(abs(middle)-30,95)
                cottage(p,s*offset,v+38,W if s>0 else E,(r.number+(1 if s>0 else 0))%3)
                for j in (-20,20):
                    fir(p,s*offset,v+38+j,4,True)
            # Frozen embankments on either side of the grand stair.
            for j in range(33,A-10,24):
                x=s*j
                z=front-1
                if r.level>=10: garden(p,x-5,z+1,x+5,z+9,3,14,True)
                else: fir(p,x,z,3,True)
            for j in range(u+14,U-12,33) if V-B>46 else ():
                if (s==1 and j>0) or (s==-1 and j<=0):
                    fir(p,j,V-11,4)
        else:
            p.stamp('seat',seat,s*15,0,v+6,N,True)
            p.stamp('post',bollard,s*5,0,v+6)
            fir(p,s*(A-4),V-8,3)


def streetscape(p,town):
    for r in town.courts:
        q=p.sub(r.x,r.z,r.n)
        if r.group in ('mill','atelier'):
            small(q,r)
        else:
            court(q,r)
    for s in (-1,1):
        for lane in LANES:
            for v in range(18,225,48):
                for d in (-1,1):
                    a=p.sub(s*lane,d*v)
                    for x in (-12,12):
                        lamp(a,x,0,E)
                        a.stamp('seat',seat,x,0,6,E if x<0 else W,True)
        for side in (-1,1):
            # Snow lights mark the banks without breaking the diagonal walk.
            for j in range(958,2675,32):
                if min(abs(j-k) for k in AVENUES)<62: continue
                for edge in (-25,25):
                    p.stamp('post',bollard,s*j+edge,0,side*j)
