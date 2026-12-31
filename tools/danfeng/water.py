"""Still water, edge planting and spring-fed drops. Pool beds are actual submerged blocks."""
import numpy as np
from works import outline
from joinery import grove


def pool_palette(land):
    return [land.profile('water',below=bed,above=top,color=color) for bed,top,color in (
        (('water','water','water','deep'),(),0x30637a),
        (('water','water','blue'),(),0x3d7b8e),
        (('water','sand'),(),0x568e92),
        (('water','pondweed','soil'),(),0x447970),
        (('wetTop','wetLow','soil'),(),0x4b806e),
        (('water','blue'),('lily',),0x71994c),
        (('water','poolLight'),(),0x8cc3b3),
        (('water','water','water','water','deep'),(),0x275669),
        (('water','pondweed','soil'),('lotus',),0xf6aea7),
        (('water','light'),('lily',),0x9aaf5b)
    )]


def pool(p,a,b,c,d,lip='riser',deep=False):
    land=p.land
    assert c-a>=6 and d-b>=6,(a,b,c,d)
    p.reserve(a,b,c,d)
    view=p.area(a,b,c,d)
    tiles=pool_palette(land)
    rng=np.random.default_rng((p.x*13101+p.z*2309+a*5701+b*17) & 0xffffffff)
    z,x=np.indices(view.shape,dtype=np.int16)
    to_edge=np.minimum(np.minimum(z,d-b-z),np.minimum(x,c-a-x))
    field=rng.random(view.shape,dtype=np.float32)
    # The centre stays calm to reflect a roof or a complete machine in the water.
    view[:]=tiles[7 if deep else 0]
    view[to_edge<=3]=tiles[1]
    view[(to_edge<3)&(field<0.52)]=tiles[2]
    view[(to_edge<=4)&(field<0.28)]=tiles[3]
    view[(to_edge<=3)&(field<0.10)]=tiles[4]
    view[(to_edge==1)&(((x+z)%15)==0)]=tiles[6]
    # Small asymmetric rafts with breathing space. Do not sprinkle a uniform grid.
    for i in range(1+int((d-b+c-a)/17)):
        u=rng.integers(2,c-a-1)
        v=rng.integers(2,d-b-1)
        if i%2:
            v=min(rng.integers(2,8),d-b-2)
            if i%4==1:v=d-b-v
        else:
            u=min(rng.integers(2,8),c-a-2)
            if i%4==2:u=c-a-u
        for j,k in [(0,0),(1,0),(2,1),(2,-1),(-2,1),(-1,0),(0,-2),(-1,-2),(0,1)]:
            if 0<u+j<c-a and 0<v+k<d-b and field[v+k,u+j]<0.65:
                view[v+k,u+j]=tiles[8 if field[v+k,u+j]<.16 else 5]
    if lip:outline(view,land.tile(lip))
    land.features['pools']+=1


def mirror(p,r):
    """Only the ornamental bottom of a reflecting pool is inlaid. The surface is water."""
    a,b,c,d=r.left,r.start,r.right,r.end
    view=p.area(a,b,c,d)
    z,x=np.mgrid[b:d+1,a:c+1]
    edge=np.minimum(np.minimum(x-a,c-x),np.minimum(z-b,d-z))
    def bed(mask,mat,colour):
        profile=p.land.profile('water',below=('water',)*4+(mat,),color=colour)
        view[mask]=profile
    bed((edge==2)|(edge==3),'blue',0x386b7b)
    bed((edge==6),'jade',0x41898a)
    bed((edge==2)&((x%16==0)|(z%16==0)),'poolLight',0x8ab7b5)
    radius=min(r.w,r.d)*.36
    rr=np.hypot(x,z)
    bed((abs(rr-radius)<.8)|(abs(rr-radius*.75)<.6),'blue',0x336273)
    bed((abs(rr-radius)<.9)&(abs(np.sin(np.arctan2(x,z)*8))<.19),'poolLight',0x629295)
    for s in (-1,1):
        for t in (-1,1):
            lotus(p,(a if s<0 else c),(b if t<0 else d),7)
            lotus(p,(a if s<0 else c),t*int(r.d*.23),6,1)


def island(p,x,z,kind='pine',rot=0,scale=1):
    """Crooked rocky spit with real submerged toe, reeds, soil, shrubs and a shade tree."""
    t=p.sub(x,z,rot)
    land=p.land
    t.reserve(-7,-5,7,5)
    bed=land.profile('loam',below=('soil','stone','crag','crag','stone'),habitat=2)
    rush=land.profile('grass',below=('soil','stone','crag','stone'),above=('rush1','rush2'))
    rock=land.profile('crag',below=('stone',)*5,above=('ash',))
    for r,s,a,b in [(5,4,0,0),(3,2,-4,1),(3,2,4,-1)]:
        z0,x0=np.mgrid[-s:s+1,-r:r+1]
        sl=t.area(a-r,b-s,a+r,b+s)
        sl[(x0/r)**2+(z0/s)**2<=1]=bed
    for i,j in [(-5,2),(-6,1),(4,-2),(5,-2),(2,3),(3,3),(-3,-3),(-2,-3)]:
        t.area(i,j,i,j)[:]=rush
    for i,j in [(-4,3),(0,4),(6,-1),(5,0),(1,-4),(4,1)]:
        t.area(i,j,i,j)[:]=rock
    t.box('crag',-2,1,-2,1,1,1)
    t.box('grass',-1,1,-1,1,1,1)
    t.box('azalea',0,2,1,1,2,1)
    t.box('pink',-1,2,1)
    t.box('ash',-2,1,-1,-2,3,0)
    t.box('moss',-3,1,0,-3,2,0)
    t.box('stone',-3,1,-2,-3,1,-1)
    t.box('azalea',-2,4,-1)
    t.box('crag',3,1,0,3,2,0)
    t.box('azalea',2,1,-2,3,1,-1)
    grove(t,0,0,1,kind,scale)
    land.features['islands']+=1


def lotus(p,x,z,r=6,rot=0):
    """A strip of partly submerged pad clusters. Preserve nearby shores and decks."""
    t=p.sub(x,z,rot)
    tiles=pool_palette(p.land)
    rng=np.random.default_rng((t.x*7907+t.z*199+32102)&0xffffffff)
    view=t.area(-r,-r//2,r,r//2)
    z,x=np.mgrid[-r//2:r//2+1,-r:r+1]
    dice=rng.random(view.shape)
    f=(x/r)**2+((z+np.sin(x*.33))/(r*.5))**2
    mask=np.isin(view,tiles)&(f<1.05)&(dice<.72-.29*f)
    view[mask]=tiles[5]
    view[mask&(dice<.18)]=tiles[8]
    view[mask&(dice<.038)]=tiles[9]


def shoal(p,x,z,rot=0,lit=False):
    """A low island that leaves the sight line clear, with sand, reeds and wet stone."""
    t=p.sub(x,z,rot)
    land=p.land
    t.reserve(-9,-5,10,6)
    grass=land.profile('grass',below=('soil','soil','crag','stone','stone'),habitat=2)
    base=land.profile('grass',below=('soil','crag','rock','rock','stone'))
    moss=land.profile('hummock',below=('soil','crag','rock','rock','stone'))
    edge=land.profile('sand',below=('sand','soil','rock','rock','rock'))
    for v,a,b in [(-3,-1,2),(-2,-4,4),(-1,-6,4),(0,-5,6),(1,-4,3),(2,0,2)]:
        t.area(a,v,b,v)[:]=grass
    for a,b,h in [(-6,-1,2),(-5,-1,3),(-4,-2,2),(-4,1,2),(-3,1,3),(1,2,2),(4,-1,3),(5,0,2),(6,0,3)]:
        t.area(a,b,a,b)[:]=edge
        t.box('cane',a,1,b,a,h,b)
    for a,b,h,k in [(2,-1,2,'ash'),(1,0,2,'stone'),(0,-2,1,'crag'),(0,1,1,'moss'),(-2,0,2,'crag'),(-3,-1,1,'step'),(3,0,1,'moss')]:
        t.area(a,b,a,b)[:]=base
        t.box(k,a,1,b,a,h,b)
    for a,b in [(-3,0),(-2,-1),(0,0),(3,-1),(2,1)]:
        t.area(a,b,a,b)[:]=moss
        t.box('azalea' if a!=0 else 'pink',a,1,b)
    if lit:
        t.box('basalt',1,2,0,1,3,0)
        t.box('paper',1,4,0)
        t.box('tile',0,5,-1,2,5,1)
        t.box('crest',1,6,0)
    lotus(t,3,4,6)
    lotus(t,-6,-4,4)
    land.features['shoals']+=1


def cascade(p,x,bottom,heights=(4,7,10),half=2):
    """Face north in local space. Each weir steps four blocks up-valley.
    Side cheeks and a continuous rear contain the falling water all the way to the pool.
    """
    def draw(t):
        prev=0
        for i,high in enumerate(heights):
            z=i*4
            t.box('rock',-half-2,1,z+1,half+2,high,z+4)
            t.box('slate',-half-1,prev+1,z+1,half+1,high,z+1)
            t.box('spill',-half,prev+1,z,half,high-1,z)
            t.box('water',-half,high,z,half,high,z+3)
            t.box('blue',-half,high-1,z+1,half,high-1,z+3)
            t.box('poolLight',-half,prev+1,z+1,half,prev+1,z+1)
            for s in (-1,1):
                a=(half+1)*s
                b=(half+2)*s
                t.box('rock',a,1,z,a,high,z+3)
                t.box('riser',a,high,z,a,high,z+3)
                t.box('cap',a,high+1,z,a,high+1,z+3)
                t.box('slate',b,1,z+1,b,high-1,z+3)
                t.box('paper',b,high-1,z+1)
                t.box('grass',b,high,z+1,b,high,z+3)
                t.box('azalea',b,high+1,z+1,b,high+1,z+3)
                t.box('pink',b,high+1,z+2)
            prev=high
        t.box('riser',-half-1,high,z+4,half+1,high,z+4)
    # The spill is cut last into the stepped retaining wall.
    draw(p.sub(x,bottom))
    p.area(x-half,bottom-1,x+half,bottom)[:]=pool_palette(p.land)[1]
    p.land.features['cascades']+=1
