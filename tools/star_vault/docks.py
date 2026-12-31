"""Landing courts for the great machines. All lengths are taken from the largest measured envelope."""
import math
import numpy as np

from skyplan import N,E,S,W
from sky import octagon,compass,outline
from gardens import lamp,standard,seat,finial,herb,tree,pool,grove,pergola,telescope,stool


def pave(q,u,v,U,V):
    land=q.land
    a=q.area(u,v,U,V)
    a[:]=land.tile('plaza')
    a[::11,:]=land.tile('riser')
    a[:,::11]=land.tile('riser')
    a[::11,::11]=land.tile('poolLight')


def plinth(q,r,border):
    """A rim, four anchor markings and a circuit of inlaid stars on a solid stepped footing."""
    h=r.level
    land=q.land
    u,v,U,V=r.left-border,r.start-border,r.right+border,r.end+border
    a=q.area(u,v,U,V)
    z,x=np.ogrid[v:V+1,u:U+1]
    edge=np.minimum(np.minimum(x-u,U-x),np.minimum(z-v,V-z))
    def paint(k,mask):a[mask]=land.raised(k,h)
    a[:]=land.raised('plaza',h)
    paint('riser',(x%16==0)|(z%16==0))
    paint('marine',(x%16==0)&(z%16==0))
    paint('poolLight',(x%32==0)&(z%32==0))
    for d,k in enumerate(['navy','wheat','shell','riser','marine','plaza'][:border]):
        paint(k,edge==d)
    paint('brass',(edge==1)&((x+z)%7==0))
    paint('paper',(edge==0)&((x+z)%11==0))
    for i in (-1,1):
        for j in (-1,1):
            xi=u+border-1 if i<0 else U-border+1
            zj=v+border-1 if j<0 else V-border+1
            paint('ochre',((abs(x-xi)<1)&(abs(z-zj)<=border-1))|((abs(z-zj)<1)&(abs(x-xi)<=border-1)))
            paint('paper',(x==xi)&(z==zj))
    radius=min(54,(min(U-u,V-v)-border-2)//2)
    if h and min(r.w,r.d)>=44:
        # Inlaid filigree remains completely flush with the plinth, including all light sources.
        inside=edge>=border
        size=min(r.w,r.d)
        ax,az=(r.w*.455,r.d*.446)
        d=np.hypot(x/ax,z/az)
        theta=np.arctan2(z/az,x/ax)
        paint('marine',inside&(abs(d-1)*size<7))
        paint('navy',inside&(abs(d-1)*size<5))
        paint('wheat',inside&(abs(d-1)*size<1.5))
        paint('paper',inside&(abs(d-1)*size<5)&(abs(np.sin(theta*12))*size<15))
        # The outer corners carry a second, turned four-point star.
        for i in (-1,1):
            for j in (-1,1):
                cx,cz=round(i*r.w*.39),round(j*r.d*.39)
                l=min(18,max(4,size//12))
                a1,b1=abs(x-cx),abs(z-cz)
                star=np.maximum(a1,b1)+3*np.minimum(a1,b1)
                paint('marine',inside&(star<=l+3))
                paint('wheat',inside&(star<=l+1))
                paint('navy',inside&(star<=l-1))
                paint('paper',inside&(a1+b1<=max(1,l//4)))
        for f in (-1,1):
            angle=abs((x/ax)*.49+f*z/az)
            paint('ochre',inside&(d<1)&(angle*size<=1.25))
    if h and r.w>=190:
        for b in (-1,1):
            j=round(b*r.w*.315)
            compass(q,j,0,min(21,r.d//6),h,b<0)
        for d in (0,1):
            paint('wheat' if d==0 else 'navy', (edge>=border)&(abs(z)==5-3*d)&(abs(x)<r.w*.45))
    compass(q,0,0,radius,h,r.group!='mineral')
    if h:
        half=min(max(4,(U-u)//5),20)
        for j in range(h):
            step=v-h+j
            if j:q.box('shell',-half,1,step,half,j,step)
            q.box(q.stair('tread',S),-half,j+1,step,half,j+1,step)
            for s in (-1,1):
                i=s*(half+1)
                q.box('navy',i,1,step,i,j+1,step)
                q.box('paper' if j%3==0 else 'wheat',i,j+2,step)
        if r.group in ('mineral','forge','zenith'):
            for s in (-1,1):
                for x0 in range(half+17,U-10,32):
                    # A recessed fin and a lantern carried by the outer face of the plinth.
                    x=s*x0
                    q.box('navy',x-2,1,v-2,x+2,h-1,v-1)
                    q.box('flute',x-1,1,v-3,x+1,h-1,v-3)
                    q.box('brass',x-1,h-1,v-3,x+1,h-1,v-1)
                    q.box('poolLight',x,2,v-3,x,h-2,v-3)
                    q.box('lamp',x,h,v-2)
                q.stamp('finial',finial,s*(half+13),0,v-h-4)
        for i in (u+2,U-2):
            for j in (v+2,V-2):q.stamp('lamp',lamp,i,h,j)
        for s in (-1,1):
            q.stamp('standard',standard,s*(half+4),0,v-h-2)
    if max(r.w,r.d)>=80:
        for s in (-1,1):
            for pos in range(v+10,V-4,21):
                x=U if s>0 else u
                q.box('flute',x,1,pos,x,h-1,pos+2)
                q.box('paper',x,2,pos+1,x,h-2,pos+1)
                q.box('wheat',x,h-1,pos,x,h-1,pos+2)


def orbit_pool(q,r):
    """Light caustics on the bottom of a still pool keep every floating envelope open."""
    land=q.land
    u,v,U,V=r.left-7,r.start-7,r.right+7,r.end+7
    for d,k in enumerate(['flint','brass','pearl','navy'],1):
        q.rim(k,u-d,v-d,U+d,V+d)
    a=q.area(u,v,U,V)
    z,x=np.ogrid[v:V+1,u:U+1]
    d=np.hypot(x/(U+.5),z/(V+.5))
    a[:]=land.pond('navy')
    a[(d<1)&(d>.73)]=land.pond('azure')
    a[d<.47]=land.pond('violet')
    a[abs(np.sin(13*d+np.arctan2(x,z)*4))<.13]=land.pond('blue')
    a[(abs(d-.84)<.72/min(U,V))|(abs(d-.60)<.5/min(U,V))]=land.pond('poolLight')
    a[(x%23==0)&(z%23==0)]=land.pond('poolLight')
    a[(d<.38)&(np.abs(x)+np.abs(z)<=min(U,V)*.28)]=land.pond('poolLight')
    for x in (u-4,U+4):
        for z in (v-4,V+4):
            q.stamp('finial',finial,x,0,z)


def galleries(p,e):
    for x,s,rows in e.halls:
        end=45+54*(rows-1)
        q=p.sub(x,0,0 if s==1 else 2)
        octagon(q,-90,8,90,end+36,17,[('navy',2),('wheat',1),('chalk',3),('marine',1),('plaza',300)])
        q.floor('navy',-7,9,7,end+25)
        q.floor('chalk',-6,9,6,end+25)
        q.floor('plaza',-4,9,4,end+25)
        for z in range(45,end+1,54):
            compass(q,0,z,6)
            for d in (-1,1):
                q.stamp('lamp',lamp,d*9,0,z+6)
                q.stamp('lamp',lamp,d*9,0,z-6)
                q.stamp('vaultBench',seat,d*8,0,z+13,W if d<0 else E,True)
                q.stamp('arcade',pergola,d*80,0,z,E)
                herb(q,d*80-3,z+17,d*80+3,z+28,True)
                grove(q,d*80,z+22,2)
                i=d*22
                herb(q,i-7,z+22,i+7,z+30,True)
                tree(q,i,z+26,(z//54+(1 if d>0 else 0))%3)
                k=d*51
                pool(q,k-11,z+23,k+11,z+29)
                q.stamp('standard',standard,k-12,0,z+26)
                q.stamp('standard',standard,k+12,0,z+26)
        compass(q,0,end+23,8)
        for d in (-1,1):
            q.stamp('finial',finial,d*10,0,21)
            q.stamp('scope',telescope,d*9,0,end+26,S,True)
    for r in e.courts:
        if r.group not in ('east','hall'):continue
        q=p.sub(r.x,r.z,r.n)
        if r.group=='east':
            octagon(q,-26,-34,26,30,9,[('navy',1),('wheat',1),('chalk',1),('plaza',80)])
            herb(q,-17,17,17,26,True)
            for d in (-1,1):
                tree(q,d*12,21,r.number%3)
                q.stamp('standard',standard,d*15,0,-19)
                q.stamp('dome',stool,d*20,0,0)
        # Two low parterres frame the approach. Leave the forecourt and the
        # whole controller axis unobstructed, including in the narrowest aisle.
        q.floor('wheat',-4,-31,4,r.start-4)
        q.floor('chalk',-3,-31,3,r.start-4)
        q.floor('riser',-2,-31,2,r.start-4)
        for d in (-1,1):
            u,U=sorted((7*d,18*d))
            q.floor('navy',u,-27,U,-19)
            q.floor('wheat',u+1,-26,U-1,-20)
            herb(q,u+2,-25,U-2,-21,True)
            q.box('hummock',u+3,1,-23,U-3,1,-23)
            for k in range(u+3,U-2):
                q.box('starlily' if k%3 else 'iris',k,2,-23)
            q.box('lamp',u+1,1,-26)
            q.box('lamp',U-1,1,-20)
            q.floor('paper',d*4,-25)
            q.floor('paper',d*4,-18)
            # A short perennial border on either side of each small machine.
            if r.w<=15:
                inner=r.w//2+10
                lo,hi=sorted((inner*d,20*d))
                q.floor('chalk',lo-1,-11,hi+1,11)
                herb(q,lo,-10,hi,10,True)
                q.stamp('lamp',lamp,(lo+hi)//2,0,0)
                for j in (-9,9):
                    q.box('azalea',lo,1,j,hi,1,j)
                    q.box('lamp',(lo+hi)//2,2,j)
        plinth(q,r,5)
        for s in (-1,1):
            pad=r.w//2+7
            q.stamp('lamp',lamp,s*pad,0,r.start-6)
            q.stamp('dome',stool,s*pad,0,r.end+5)


def approach(q,r,u,v,U,V):
    # Clear approach axis. Two smaller courts have a double row of trees instead of tall gates.
    width=10 if r.group in ('mineral','forge','zenith') else 7
    for i,k in [(0,'navy'),(1,'wheat'),(2,'shell'),(3,'riser'),(4,'plaza')]:
        q.floor(k,i-width,v,width-i,r.start-8)
    for x in (-width,width):
        for z in range(v+5,r.start-9-r.level,10):
            q.floor('paper',x,z)
    if r.group=='terrace':
        for d in (-1,1):
            x=(U-13) if d>0 else (u+13)
            herb(q,x-5,v+16,x+5,V-11)
            for j,z in enumerate(range(v+24,V-12,31)):
                tree(q,x,z,(j+r.number)%3)
            z=r.start-26
            start=min(x,d*14)
            end=max(x,d*14)
            if end-start>=8:pool(q,start,z-5,end,z+4)
            q.stamp('lamp',lamp,d*11,0,v+6)
            q.stamp('vaultBench',seat,d*16,0,z-7,S,True)
        return
    cut=22
    for d in (-1,1):
        x=U if d>0 else u
        field=(x-24*d)
        herb(q,field-9,v+cut,field+9,V-cut)
        pool(q,field-4,v+cut+5,field+4,V-cut-5)
        for j,z in enumerate(range(v+cut+6,V-cut-4,31)):
            tree(q,field+d*8,z,(r.number+j)%3)
            q.stamp('lamp',lamp,field-d*8,0,z)
        for z in range(v+cut+26,V-cut-5,60):
            q.stamp('vaultBench',seat,field-d*11,0,z,E if d==1 else W,True)
        for y in (v+23,V-23):
            q.stamp('finial',finial,x-d*12,0,y)
        mid=(v+r.start-8-r.level)//2
        left,right=sorted((d*(width+9),field-17*d))
        if right-left>=9:
            herb(q,left,mid-13,right,mid+12,True)
            pool(q,left+2,mid-7,right-2,mid+6)
            for i in range(left+7,right-4,26):
                tree(q,i,mid+11,(i//26)%3)
                q.stamp('lamp',lamp,i,0,mid-15)
            if right-left>46:q.stamp('arcade',pergola,(left+right)//2,0,mid-19)
        for z in range(v+11,r.start-r.level-11,15):
            q.stamp('standard',standard,d*(width+2),0,z)
        if r.group in ('forge','mineral','zenith'):
            q.stamp('finial',finial,d*(width+8),0,v+16)
            q.stamp('scope',telescope,d*(width+5),0,v+22,S,True)
    if U-u>92:
        herb(q,u+39,V-19,U-39,V-8)
        for j,x in enumerate(range(u+46,U-43,28)):
            tree(q,x,V-13,j%3)
            q.stamp('lamp',lamp,x+6,0,V-20)
    compass(q,0,v+15,width-2)


def docks(p,e):
    galleries(p,e)
    for r in e.courts:
        if r.group in ('east','hall'):continue
        q=p.sub(r.x,r.z,r.n)
        u,v,U,V=r.left-r.side,r.start-r.front,r.right+r.side,r.end+r.rear
        cut=12 if r.group=='terrace' else 23
        octagon(q,u,v,U,V,cut,[('navy',2),('wheat',1),('marine',1),('chalk',3),('plaza',1500)])
        edge=9 if cut<=18 else 15
        pave(q,u+edge,v+edge,U-edge,V-edge)
        approach(q,r,u,v,U,V)
        if r.lift:
            orbit_pool(q,r)
        else:
            plinth(q,r,8)
