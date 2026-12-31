"""The two excavation sites, fluted rimrock spires and their winding towers."""
import math
from wards import N


def derrick(q,s,height):
    """Battered legs, lattice cross braces, brass winding drum and loaded skip."""
    H=height
    for sign in (-1,1):
        for v in (-5,5):
            x=sign*10
            q.box('gunmetal',x-2,1,v-2,x+2,3,v+2)
            q.box('copper',x-2,4,v-2,x+2,4,v+2)
            for j in range(5,H):
                u=sign*round(10-6*j/H)
                q.box('gunmetal',u-1,j,v-1,u+1,j,v+1)
                q.box('copper',u,j,v+(1 if v>0 else -1))
                if j%10==6:q.box('band',u-1,j,v-1,u+1,j,v+1)
        for j in range(8,H-10,12):
            x=sign*round(10-6*(j+5)/H)
            q.box('iron',x-1,j,-5,x+1,j,5)
            u=abs(x)
            for v in (-5,5):
                for i in range(12):
                    a=round((i/12*2-1)*u)
                    q.box('trunk',a-1,j+i,v,a+1,j+i,v)
                    q.box('trunk',-a-1,j+i,v,-a+1,j+i,v)
                q.box('globe',0,j+6,v)
    q.box('copper',-7,H-5,-7,7,H-4,7)
    q.box('iron',-6,H-3,-6,6,H+3,6)
    q.box('copper',-7,H+4,-7,7,H+4,7)
    q.box('patina',-6,H+5,-6,6,H+5,6)
    q.box('jade',-4,H+6,-4,4,H+6,4)
    for n in range(4):
        a=q.sub(0,0,n)
        a.box('band',-5,H-3,-6,5,H+2,-6)
        a.box('glassblue',-4,H-2,-6,4,H+1,-6)
        for i in (-3,0,3):a.box('paper',i,H-2,-6,i,H+1,-6)
        a.box('trunk',6,H-3,6,6,H+4,6)
        a.box('globe',6,H+6,6)
    # Counterweight over the rock side. The boom stops in front of the machine pad.
    for j in range(-13,39):
        for v in (-2,2):
            q.box('iron',-s*j,H+7,v)
            q.box('copper',-s*j,H+11,v)
            q.box('gold' if (j+3)%8==0 else 'iron',-s*j,H+7+abs((j+3)%8-4),v)
        if j%4==0:q.box('gunmetal',-s*j,H+7,-2,-s*j,H+7,2)
    q.box('copper',-2,H+8,-2,2,H+15,2)
    q.box('patina',-1,H+16,-1,1,H+16,1)
    q.box('globe',0,H+17,0)
    for j in range(1,28):q.box('iron',-s*j,H+16-round(j*5/27),0)
    x=s*11
    q.box('slate',x-2,H,-2,x+2,H+7,2)
    q.box('copper',x-2,H+2,-2,x+2,H+3,2)
    x=-s*34
    q.box('copper',x-2,H+7,-3,x+2,H+11,3)
    q.box(q.stair('gear',N),x,H+9,-4)
    for v in (-2,2):q.box('chain',x,H-11,v,x,H+6,v)
    q.box('iron',x-3,H-16,-3,x+3,H-12,3)
    q.box('copper',x-3,H-14,-3,x+3,H-13,3)
    q.box('bronze',x-2,H-12,-2,x+2,H-11,2)
    q.box('globe',x,H-17,0)


def butte(q,rx,rz,h,n):
    """Carve a broad toe, deep pale band and undercut crown into a red sandstone stack."""
    def rock(k,x,z,y,Y,i=0,j=0):
        q.box(k,i-x,y,j-z,i+x,Y,j+z,'cylinder')
    for j in range(0,h-5,4):
        k=['redrock','rust','brickwork','carmine','talus','rust','saffron','dune',
           'carmine','darkred','redrock','brickwork','talus','dune'][(j//4+n)%14]
        w=1-.36*j/h+.045*math.sin(j*.29+n)
        u,v=round(w*rx),round(w*rz)
        rock(k,u,v,j+1,min(j+4,h-4))
        if j%24==12:rock('dust',u,v,j+2,j+2)
    rock('darkred',max(3,round(rx*.66)),round(rz*.64),h-4,h-3)
    rock('rust',round(rx*.8),round(rz*.82),h-2,h-1)
    rock('brickwork',round(rx*.74),round(rz*.73),h,h)
    for i,j in [(-1,2),(1,1),(-2,-1),(2,-2)]:
        q.box(['fig','sage','torchflower'][abs(i+n+j)%3],i,h+1,j)
    for j in range(2):
        x=(-1 if j else 1)*int(rx*.57)
        m=round(h*(.42+j*.23))
        u=max(2,round(rx*.33))
        v=max(3,round(rz*.46))
        rock('dune',u,v,1,m-4,x)
        rock('talus',u,v,m-3,m-2,x)
        rock('rust',u,v,m-1,m,x)
        q.box('fig',x,m+1,0)


def headworks(p,r,end,b,B,V):
    large=r.group=='crucible'
    span=r.w//2+4
    # The rear wall is broken into buttresses so the silhouette stays legible
    # from the entrance, even before the player has installed a controller.
    steps=6 if large else 3
    for i in range(-steps,steps+1):
        x=round((span+22)*i/steps)
        h=round((78 if large else 48)+(31 if large else 20)*math.sin(1.95*i+.6))
        butte(p.sub(x,(B+V)//2),21 if large else 19,16,h,i)
        if i%3:
            butte(p.sub(x-11,B+11),8,9,round(h*.55),i+1)
    for s in (-1,1):
        x=s*end
        for j in range(4 if large else 3):
            z=b+round((j+.62)*(B-b)/(4 if large else 3))
            butte(p.sub(x-s*7,z),6,24,round(58+26*math.sin(j*8+s)),s+j)
            butte(p.sub(x-s*8,z-17),5,12,round(28+13*math.cos(j+s)),s-j)
        derrick(p.sub(s*(end-22),b-17),s,(56 if large else 36)+(4 if s>0 else 0))
    p.land.features['headframes']+=2
