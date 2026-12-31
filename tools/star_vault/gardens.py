"""Botanical terraces and the observatory's small-scale street furniture."""
from functools import partial
from math import cos, sin, tau, pi
import random
import numpy as np

from skyplan import N, E, S, W
from sky import disk, compass, outline


def branch(q,mat,a,b):
    def point(i):
        x,z=q.at(i[0],i[2])
        return [x,q.y+i[1],z,i[3]]
    left=[min(a[i]-a[3],b[i]-b[3]) for i in range(3)]
    right=[max(a[i]+a[3],b[i]+b[3]) for i in range(3)]
    q.box(mat,*left,*right,kind='taper',endpoints=[point(a),point(b)])


def crown(t,variant=0):
    rng=random.Random(301+variant)
    style=variant%3
    tree=('cedarBark','trunk','fir')[style]
    leaf=('bloom','pink','pine')[style]
    # A low asymmetric, layered silhouette leaves machine façades visible above the trees.
    base=10+variant%3
    if style==2:
        t.box(tree,0,1,0,0,base+3,0)
        for j in range(6):
            radius=(4,4,3,3,2,1)[j]
            dx=(0,-1,0,1,0,0)[j]
            t.bulb(leaf,dx,4+2*j,0,radius,2,radius)
            for _ in range(3):
                a=rng.random()*tau
                t.bulb(leaf,round(radius*cos(a)),4+2*j,round(radius*sin(a)),1,1,1)
        t.box('pine',0,16,0)
        return
    a=(0,2,0,1)
    b=(-1,base-3,1,1)
    branch(t,tree,a,b)
    for i in range(4):
        arm=t.sub(0,0,i)
        arm.box(tree,0,1,1,0,1,2)
    for j in range(6):
        angle=tau*j/6+rng.uniform(-.3,.3)
        r=rng.randint(4,6)
        dx,dz=round(r*cos(angle)),round(r*sin(angle))
        y=base+rng.randint(-2,2)
        branch(t,tree,(-1,base-5,1,1),(dx,y,dz,1))
        t.bulb(leaf,dx,y+1,dz,4,2,4)
        t.bulb(leaf,dx+1,y+3,dz-1,2,1,3)
        t.bulb(leaf,dx-1,y,dz+1,3,2,2)
        t.bulb(leaf,dx//2,y+3,dz//2,3,2,3)
        for i in (-1,1):
            x,z=dx+round(2*cos(angle+.72*i)), dz+round(2*sin(angle+.72*i))
            t.box(leaf,x,y-2,z,x,y,z)
            if style==1:
                t.box('wisteria',x,y-3,z)
                if j%2==0:t.box('wisteria',x+i,y-2,z)
            elif j%3==0 and i==1:
                t.box('chain',x,y-4,z,x,y-3,z)
                t.box('pendulum',x,y-5,z)
    t.bulb(leaf,-1,base+4,1,4,2,4)
    t.bulb(leaf,0,base+5,0,2,2,2)


def tree(q,x,z,variant=0,y=0):
    v=variant%9
    q.stamp('crown'+str(v),partial(crown,variant=v),x,y,z,(x+z)%4)
    q.land.features[('cherries','laburnums','cypress')[v%3]]+=1


def standard(t):
    for y,k in enumerate(['flint','brass','flute','flute','navy','wheat','lamp'],1):
        t.box(k,0,y,0)
    for x in (-1,1):
        t.box('whiteBrick',x,5,0)
        t.box('chain',x,4,0)
        t.box('pendulum',x,3,0)


def finial(t):
    for r,y,Y,k in [(3,1,1,'chalk'),(2,2,2,'brass'),(2,3,4,'flint'),(1,5,15,'flute'),
                    (1,16,16,'brass'),(2,17,17,'navy'),(1,18,18,'paper'),(1,19,19,'wheat')]:
        t.box(k,-r,y,-r,r,Y,r)
    for n in range(4):
        q=t.sub(0,0,n)
        q.box('azure',0,5,1,0,15,1)
        q.box('poolLight',0,8,1,0,12,1)
        q.box('jewels',0,5,2)
        q.box('lamp',0,18,2)
    t.box('brass',0,20,0,0,24,0)
    t.box('paper',0,23,0)
    t.box('pendulum',0,25,0)


def seat(t):
    k=t.stair('tread',S)
    t.box(k,-2,1,0,2,1,0)
    for i in (-3,3):
        t.box('navy',i,1,0)
        t.box('cap',i,2,0)
    t.box('hummock',-3,1,1,3,1,1)
    for j in range(-3,4):
        t.box('iris' if j%2 else 'starlily',j,2,1)


def lamp(t):
    t.box('navy',0,1,0)
    t.box('ochre',0,2,0)
    t.box('lamp',0,3,0)


def stool(t):
    t.box('chalk',0,1,0)
    t.box('brass',0,2,0)
    t.box('dome',0,3,0)


def telescope(t):
    t.box('navy',0,1,0)
    t.box('brass',0,2,0)
    t.box(t.stair('scope',N),0,3,0)


def herb(q,u,v,U,V,lush=False):
    """Sweeps of a few species rather than uniformly scattered confetti."""
    land=q.land
    a=q.area(u,v,U,V)
    x,z=q.at(u,v)
    rng=np.random.default_rng(((x+2816)*4271+z+2816)*7+q.n)
    dz,dx=np.ogrid[v:V+1,u:U+1]
    f=np.cos((dx+q.x)*.38+(dz+q.z)*.15)+np.sin(dz*.7)+np.cos(dx*.28-dz*.31)
    n=rng.random(a.shape)
    def lawn(grass=None):
        return land.tile('grass') if grass is None else land.profile('grass',('soil','soil'),(grass,))
    a[:]=lawn()
    a[f<-.4]=land.tile('hummock')
    a[(n<.27)&(f<.7)]=lawn('sedge')
    a[(n<.18)&(f<-.6)]=lawn('fern')
    a[(n<.24)&(f>.6)]=lawn('starbud')
    a[(n<(.66 if lush else .39))&(f>.8)]=lawn('iris')
    a[(n<(.57 if lush else .32))&(f<-.5)]=lawn('starlily')
    a[(n<.12)&(f>1.6)]=lawn('allium')
    a[(n<.14)&(abs(f)<.3)]=lawn('bluebell')
    a[(n<.023)&(f<-.6)]=lawn('jewels')


def pool(q,u,v,U,V,fountains=False):
    a=q.area(u,v,U,V)
    land=q.land
    Z,X=a.shape
    z,x=np.ogrid[0:Z,0:X]
    d=np.minimum(np.minimum(z,Z-z-1),np.minimum(x,X-x-1))
    y=abs(np.sin(x*.25+z*.55))
    a[:]=land.pond('azure')
    a[(y<.22)&(d>=2)]=land.pond('violet')
    a[((x+z*2)%13==0)&(d>=2)]=land.pond('poolLight')
    a[(d==2)&((x*5+z*3)%13<2)]=land.pond('blue','lily')
    a[(d==2)&((x*7+z*5)%23==0)]=land.pond('blue','lotus')
    a[d==1]=land.tile('brass')
    a[d==0]=land.tile('chalk')
    if fountains:
        c=(u+U)//2
        for j in range(v+5,V-3,12):
            q.stamp('jet',fountain,c,0,j)


def fountain(t):
    # The jets terminate inside the pool. All spilling water has a retaining rim.
    t.box('deep',-1,-1,-1,1,0,1)
    t.box('poolLight',0,0,0,0,2,0)
    t.box('spill',-1,1,0,1,2,0)
    t.box('spill',0,1,-1,0,2,1)
    t.box('water',0,3,0)
    t.box('glassIce',0,4,0)
    t.box('pendulum',0,5,0)


def planter(t):
    t.box('navy',-3,1,-3,3,1,3)
    t.box('grass',-2,1,-2,2,1,2)
    t.edge('cap',-3,2,-3,3,3)
    for i in range(4):
        q=t.sub(0,0,i)
        q.box('lamp',3,2,3)
        q.box('starlily',0,2,2,2,2,2)
        q.box('iris',-1,2,2)


def grove(q,x,z,n):
    q.stamp('planter',planter,x,0,z)
    tree(q,x,z,n,y=1)


def pergola(t):
    # Colonnade, with an open roof and draped vines below its cross members.
    t.box('navy',-15,7,-4,15,7,4)
    for i in (-13,0,13):
        for j in (-3,3):
            t.box('navy',i-1,1,j-1,i+1,1,j+1)
            t.box('brass',i,2,j)
            t.box('flute',i,3,j,i,5,j)
            t.box('wheat',i-1,6,j-1,i+1,6,j+1)
    t.box('glassIce',-14,7,-3,14,7,3)
    for i in range(-15,16,3):
        t.box('chalk',i,8,-5,i,8,5)
    for d in (-1,1):
        t.box('brass',-15,7,4*d,15,7,4*d)
        t.box('pink',-15,8,4*d,15,8,4*d)
        for i in range(-14,15):
            if (i+d)%3:t.box('wisteria',i,7,5*d)
            if i%4==1:t.box('azalea',i-1,9,4*d,i+1,9,4*d)
        for i in (-7,7):
            t.box('chain',i,5,d*3,i,6,d*3)
            t.box('pendulum',i,4,d*3)
    t.box('opal',-14,7,0,14,7,0)
