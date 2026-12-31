"""Walk-level details. Local +Z is the planted side of each bench."""
from berths import N,E,S,W
from coast import perimeter, post


def palm(p,u,v,h=12,rot=0,y=0):
    def tree(q):
        a=1 if h<12 else 2
        k=h//2-1
        q.box('bark',0,1,0)
        q.box('timber',0,2,0,0,k-1,0)
        q.box(q.stair('bend',E),0,k,0)
        q.box('timber',1,k+2,0,1,h-5 if a==2 else h-2,0)
        if a==2:
            q.box(q.stair('bend',E),1,h-4,0)
            q.box('bark',2,h-2,0)
        q.box('bark',a,h-1,0)
        q.box('lush',a-1,h,0,a+1,h,0)
        q.box('lush',a,h,-1,a,h,1)
        q.box('azalea',a-1,h-1,-1,a+1,h-1,1)
        # Each swept pair of pinnae spans two blocks. The four fans meet
        # corner-to-corner just under the crown, between the longer blades.
        for n in range(4):
            d=q.sub(a,0,n)
            facing=str(d.n)
            d.box('blade'+facing,0,h,-2)
            d.box('blade'+facing,0,h,-4)
            d.box('end'+facing,0,h,-6)
            d.box('end'+facing,0,h-1,-3)
            for j in (1,2,3,4):
                d.box('plume'+facing,-j,h if j<4 else h-1,-j)
            d.box('plume'+facing,-3,h-1,-3)
            d.box('blade'+facing,0,h+1,-1)
            d.box('end'+facing,0,h+1,-3)
            d.box('lush',-1,h-1,-2)
            d.box('shoots',-1,h+1,-1)
        q.box('azalea',a,h+1,0)
        q.box('shoots',a,h+2,0)
    p.stamp('palm'+str(h),tree,u,y,v,rot,directional=True)
    p.land.features['palms']+=1


def planter(p,u,v,length=11,rot=0,tree=0,y=0):
    def make(q):
        a=length//2
        q.box('shell',-a,1,-2,a,1,2)
        q.box('soil',-a+1,1,-1,a-1,1,1)
        q.box('azalea',-a+1,2,-1,a-1,2,1)
        q.box('hibiscus',-a+1,3,0,a-1,3,0)
        for x in (-a,a):
            q.box('aqua',x,1,-1,x,1,1)
            q.box('cap',x,2,-1,x,2,1)
            q.box('goldlight',x,2,0)
        for x in range(-a+2,a,4):q.box('pink',x,2,-1)
    p.stamp('garden'+str(length),make,u,y,v,rot)
    if tree:palm(p,u,v,tree,rot,1+y)
    p.land.features['beds']+=1


def bench(p,u,v,rot=0,y=0):
    def make(t):
        t.box(t.stair('benchwood',S),-2,1,0,2,1,0)
        t.box('azalea',-2,1,1,2,1,1)
        t.box('hibiscus',-2,2,1,2,2,1)
        for i in (-3,3):
            t.box('deep',i,1,0)
            t.box('goldlight',i,2,0)
    p.stamp('seat',make,u,y,v,rot,directional=True)


def lamp(p,u,v,rot=0,y=0):
    def light(q):
        q.box('deep',0,1,0)
        q.box('brass',0,2,0)
        q.box('aqua',0,3,0,0,5,0)
        q.box('gilt',0,6,0)
        q.box('brim',0,7,0)
        q.box('ledge',-2,6,0,2,6,0)
        q.box('brass',0,6,0)
        for x in (-2,2):
            q.box('cream',x,5,0)
            q.box('goldlight',x,4,0)
            q.box('brim',x,3,0)
    p.stamp('lightmast',light,u,y,v,rot)


def kiosk(p,u,v,rot=0):
    """A low octagonal sea lookout with benches. The roof is open at the sides."""
    def make(t):
        for x in (-4,4):
            for z in (-4,4):
                t.box('aqua',x,1,z)
                t.box('porcelain',x,2,z,x,6,z)
                t.box('brass',x,7,z)
                t.box('goldlight',x,8,z)
        t.box('chalk',-5,8,-5,5,8,5,'cylinder')
        t.box('cream',-5,9,-5,5,9,5,'cylinder')
        t.box('deep',-4,10,-4,4,10,4,'cylinder')
        t.box('teal',-3,11,-3,3,12,3,'cylinder')
        t.box('aqua',-2,13,-2,2,13,2,'cylinder')
        t.box('gilt',0,14,0)
        t.box('goldlight',0,15,0)
        t.box('paper',0,8,0)
        t.box('chain',0,6,0,0,7,0)
        t.box('pendant',0,5,0)
        for n in range(4):
            q=t.sub(0,0,n)
            q.box('chalk',-3,7,-4,3,7,-4)
            q.box('cap',-5,9,-5,5,9,-5)
            q.box('chalk',-5,8,-5,5,8,-4)
            for sign in (-1,1):
                q.box(q.stair('arch',E if sign==1 else W),3*sign,6,-4)
            if n%2:q.box(q.stair('benchwood',N),-2,1,-4,2,1,-4)
    p.stamp('kiosk',make,u,0,v,rot,directional=True)
    p.land.features['lookouts']+=1


def garden(p,u,v,U,V,period=17):
    """Soft beds of flower, grass and moss transitioning to a low white kerb."""
    import numpy as np
    a=p.area(u,v,U,V)
    t=p.land
    z,x=np.ogrid[v:V+1,u:U+1]
    a[:]=t.profile('grass',below=('soil',),habitat=0)
    waves=(np.sin(x*.37+z*.24)+np.sin(z*.62-x*.19))
    a[waves>1.15]=t.profile('grass',above=('azalea',))
    a[waves>1.6]=t.profile('grass',above=('azalea','hibiscus'))
    a[waves<-.8]=t.profile('grass',above=('fern',))
    a[waves<-1.4]=t.profile('grass',above=('orchid',))
    a[waves<-1.65]=t.profile('grass',above=('daisy',))
    perimeter(p,u,v,U,V,['chalk','aqua'])
    if U-u>=V-v:
        for x in range(u+8,U-4,period):
            c=(u+v+x)%4
            palm(p,x,(v+V)//2,10+c,c)
    else:
        for z in range(v+8,V-4,period):
            c=(u+v+z)%4
            palm(p,(u+U)//2,z,10+c,c)


def archway(t,half=8,tall=9):
    """A slender glazed bay with a shallow stepped arch and pendant."""
    for s in (-1,1):
        x=s*half
        t.box('aqua',x,1,0,x,2,0)
        t.box('porcelain',x,3,0,x,tall-2,0)
        t.box('brass',x,tall-1,0)
        t.box('chalk',x,tall,0)
        t.box('cream',x-s,tall-1,0)
        t.box(t.stair('arch',E if s>0 else W),x-2*s,tall-1,0)
    t.box('shell',1-half,tall,0,half-1,tall,0)
    t.box('aqua',-half,tall+1,0,half,tall+1,0)
    t.box('paper',0,tall,0)
    t.box('chain',0,tall-1,0)
    t.box('pendant',0,tall-2,0)


def lighthouse(p,u,v,scale=1):
    def build(t):
        def ring(k,r,y,Y):
            t.box(k,-r,y,-r,r,Y,r,'cylinder')
        for r,k,y,Y in [(12,'deep',1,2),(11,'aqua',3,3),(10,'chalk',4,5),(9,'cream',6,6),(8,'porcelain',7,13),
                        (8,'teal',14,15),(8,'brass',16,16),(7,'shell',17,25),(7,'aqua',26,26),(7,'deep',27,27),
                        (6,'chalk',28,34),(6,'brass',35,35),(7,'aqua',36,37),(9,'shell',38,38),(10,'deep',39,39),
                        (9,'cream',40,40),(5,'gilt',41,41),(5,'clear',42,49),(4,'paper',42,49),(6,'brass',50,50),
                        (7,'deep',51,51),(6,'teal',52,53),(5,'aqua',54,54),(4,'aqua',55,55),
                        (3,'brass',56,56),(1,'gilt',57,58)]:
            ring(k,r,y,Y)
        for n in range(4):
            q=t.sub(0,0,n)
            for y,r in [(9,8),(20,7),(29,6)]:
                q.box('marine',-1,y,-r,1,y+3,-r)
                q.box('paper',0,y,-r,0,y+2,-r)
                q.box('cap',-2,y+4,-r,2,y+4,-r)
            q.box('gilt',0,42,-5,0,49,-5)
            q.box('paper',-1,43,-5,1,48,-5)
            for a,b in ((0,9),(6,6)):
                q.box('deep',a,41,-b)
                q.box('goldlight',a,42,-b)
        t.box('gilt',0,59,0,0,64,0)
        t.box('goldlight',0,65,0)
        t.box('teal',1,62,0,5,64,0)
        t.box('chalk',6,61,0,8,63,0)
        t.box('brass',9,61,0)
    p.stamp('beacon',build,u,0,v)
    p.land.features['lighthouses']+=1
