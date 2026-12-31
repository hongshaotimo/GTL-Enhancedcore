"""Timber frames, tiled gables, lanterns and hand-trained trees. All lengths are inclusive."""
import random
from estate import N,E,S,W


def lamp(p,x,z,y=0,tall=False):
    def draw(t):
        t.box('rock',0,1,0)
        if tall:
            t.box('post',0,2,0,0,4,0)
            t.box('copper',0,5,0)
            t.box('plum',-1,6,0,1,6,0)
            t.box('tile',-1,7,0,1,7,0)
            for a in (-1,1):
                t.box('pendant',a,5,0)
        else:
            t.box('paper',0,2,0)
            t.box('tile',0,3,0)
    p.stamp('avenue' if tall else 'pathlight',draw,x,y,z)


def rail(p,a,b,y=0):
    """Stone-footed rails along v=0, lamp posts on the corners."""
    bays=max(1,round((b-a)/9))
    posts=[round(a+(b-a)*i/bays) for i in range(bays+1)]
    p.box('rock',a,y+1,0,b,y+1,0)
    p.box('rail',a,y+2,0,b,y+2,0)
    for i,x in enumerate(posts):
        p.box('riser',x,y+1,0,x,y+2,0)
        if i%2==0:
            p.box('paper',x,y+3,0)
            p.box('tile',x,y+4,0)
        else:p.box('cap',x,y+3,0)


def bench(p,x,z,y=0,rot=0):
    def draw(t):
        t.box('seat',-2,1,0,2,1,0)
        t.box('ebony',-2,1,1,2,1,1)
        t.box('seat',-2,2,1,2,2,1)
        for s in (-1,1):
            t.box('cedarEnd',3*s,1,0,3*s,1,1)
            t.box('rail',3*s,2,1)
    p.stamp('bench',draw,x,y,z,rot)


def grove(p,x,z,y=0,kind='ruby',variant=0,rot=0):
    """Low-pitched crowns with a woody limb under every pad of foliage."""
    def draw(t):
        rng=random.Random(2910+variant)
        if kind=='pine':
            t.box('fir',0,1,0,0,10,0)
            for i,(u,v) in enumerate([(3,0),(-2,-1),(0,2),(-1,0)]):
                h=4+i*2
                t.box('fir',min(0,u),h,min(0,v),max(0,u),h,max(0,v))
                t.bulb('pine',u,h+1,v,4-i//2,1,3)
                t.bulb('pine',u,h+2,v,2,1,2)
            t.bulb('pine',0,13,0,2,2,2)
            return
        shadow,middle,tip={
            'ruby':('leaf3','leaf0','leaf1'), 'gold':('leaf1','leaf4','leaf2'),
            'fire':('leaf0','leaf1','leaf4'), 'green':('pine','oakleaf','azalea'),
            'spring':('pink','bloom','bloom')
        }[kind]
        t.box('trunk',0,1,0,0,4,0)
        t.box('trunk',1,3,0,1,8,0)
        t.box('trunk',0,7,0,0,10,0)
        # Layered lobes, exposed scaffold and broken tips instead of one ball.
        for i,(u,v) in enumerate([(-4,0),(2,3),(4,-2),(-1,-3),(0,0)]):
            h=4+i+rng.randrange(2)
            if i==4:h=10
            a,b=round(u/2),round(v/2)
            t.box('trunk',min(a,0),h-1,0,max(a,1),h-1,0)
            t.box('trunk',a,h-1,min(0,b),a,h,max(0,b))
            t.box('trunk',min(a,u),h,b,max(a,u),h,b)
            t.box('trunk',u,h,min(b,v),u,h,max(b,v))
            t.bulb(shadow,u,h+1,v,3,1,2)
            t.bulb(middle,u,h+2,v,3 if i!=4 else 4,2,3)
            t.bulb(tip,u-rng.choice([-1,1]),h+3,v+1,2,1,2)
            t.bulb(middle,u+2,h+1,v-2,1,1,1)
            if i<4:t.box(shadow,u-1,h-1,v+1,u-1,h+1,v+1)
    p.stamp('garden_'+kind+str(variant),draw,x,y,z,rot)
    p.land.features['trainedTrees']+=1


def planter(p,x,z,y,kind,variant=0,rot=0):
    def draw(t):
        t.box('rock',-4,1,-4,4,1,4)
        t.edge('riser',-4,1,-4,4,4)
        t.box('grass',-3,1,-3,3,1,3)
        for a,b,r in [(-2,-2,1),(3,0,1),(0,3,1),(-3,2,1)]:
            t.bulb('azalea',a,2,b,r,0,1)
        for a,b,m in [(2,-2,'sun'),(-1,1,'orange'),(-2,0,'fern'),(0,-2,'poppy'),(2,2,'daisy')]:
            t.box(m,a,2,b)
    p.stamp('tree_bed',draw,x,y,z,rot)
    grove(p,x,z,y+1,kind,variant,rot)


def flowers(p,x,z,y=0,rot=0):
    def draw(t):
        t.box('rock',-5,1,-2,5,1,2)
        t.box('grass',-4,1,-1,4,1,1)
        t.box('azalea',-4,2,1,4,2,1)
        t.box('pink',-3,2,0,-2,2,0)
        t.box('azalea',2,2,0,4,2,0)
        for i,mat in enumerate(['orange','red','poppy','sedge','sun','orange','fern','poppy','red']):
            t.box(mat,i-4,2,-1)
        for a in (-5,5):
            t.box('cap',a,2,-2,a,2,2)
    p.stamp('herbs',draw,x,y,z,rot)


def gable(t,half,length,beam,bays,posts,ornate):
    """A tiled roof runs along +v. Eaves rise at the corners and thicken at the ridge."""
    lo,hi=-2,length+2
    eave=beam+1
    for sign in (-1,1):
        edge=sign*half
        # Cap beam and light rafter line. The inner roof rises 1 per 2 horizontal cells.
        x=sign*posts
        t.box('cedar',x,beam-1,0,x,beam,length)
        t.box('ebony',edge,eave-1,lo,edge,eave-1,hi)
        for offset in range(half):
            u=sign*(half-offset)
            h=eave+offset//2
            tile='graphite' if offset%2 else 'tile'
            t.box(tile,u,h,lo,u,h,hi)
            if offset%2==0:
                t.box('roof' if offset else 'shade',u,h-1,lo,u,h-1,hi)
            for v in (lo,hi):
                t.box('roof',u,h,v)
                if offset%2: t.box('crest',u,h+1,v)
                if offset<2:
                    t.box('roof',u,h+1,v)
                    t.box('crest',u,h+2,v)
        for v in (lo+1,hi-1):
            t.box('roof',edge,eave,v)
            t.box('crest',edge,eave+1,v)
    peak=eave+half//2
    t.box('roof',0,peak-1,lo,0,peak,hi)
    t.box('crest',0,peak+1,lo,0,peak+1,hi)
    for v in (lo,hi):
        t.box('graphite',0,peak+1,v)
        t.box('crest',0,peak+2,v)
        for side in (-1,1):
            t.box('copper',side,peak,v)
    for i in range(bays+1):
        v=round(i*length/bays)
        t.box('ebony',-half+1,beam,v,half-1,beam,v)
        t.box('cedar',0,beam+1,v,0,peak-1,v)
        for sign in (-1,1):
            u=sign*posts
            t.box('rock',u,1,v,u,2 if ornate else 1,v)
            t.box('lacquer' if ornate else 'cedarEnd',u,2, v,u,beam-2,v)
            t.box('copper',u,beam-2,v)
            t.box('beam',u-1,beam-1,v,u+1,beam-1,v)
            t.box('soffit',u,beam-2,v-1,u,beam-2,v+1)
            t.box('post',u,beam-1,v-1,u,beam-1,v+1)
            if ornate:
                t.box('post',u,2,v)
                t.box('cream',u,3,v)
                for j in range(1, min(4,beam-4)):
                    t.box('cedar',u-sign*j,beam-4+j,v,u-sign*j,beam-1,v)
                t.box('plum',u-sign,beam-2,v)
        if i<bays:
            m=round((i+.5)*length/bays)
            for sign in (-1,1):
                u=posts*sign
                # A lantern hung from each load-bearing longitudinal beam.
                t.box('chain',u,beam-2,m)
                t.box('pendant',u,beam-3,m)
                if ornate:
                    t.box('plum',u-1,beam-1,m,u+1,beam-1,m)
                    t.box('paper',u,beam-2,m)
        if i in (0,bays):
            for u in range(-half+2,half-1):
                top=eave+(half-abs(u))//2-1
                if top>beam:
                    t.box('post' if u%4==0 else 'cedar',u,beam+1,v,u,top,v)
            t.box('paper',0,beam,v)
            t.box('copper',0,beam+1,v)
            if half>=7:
                # A stepped timber verge, copper crest and a small lantern
                # at each end keep long covered galleries legible at night.
                end=v-1 if v==0 else v+1
                t.box('beam',-half+2,beam,end,half-2,beam,end)
                t.box('cream',-half+3,beam+1,end,half-3,beam+1,end)
                for a in range(1,half-1):
                    y=eave+(half-a)//2-1
                    for s in (-1,1):t.box('post',s*a,y,end)
                t.box('copper',-1,beam+1,end,1,beam+2,end)
                t.box('paper',0,beam+1,end)
                t.box('pendant',0,beam-1,end)
                t.box('ebony',0,beam+3,end,0,peak-1,end)
    if half>=7:
        for v in range(1,length,4):
            t.box('roof',0,peak+1,v)
            if v<6 or v>length-6:t.box('crest',0,peak+2,v)
        for v in (lo,hi):
            t.box('copper',0,peak+2,v)
            t.box('tile',0,peak+3,v)


def canopy(p,x,z,length,rot=0,y=0,half=5,beam=7,step=9,ornate=True,posts=None):
    count=max(1,round(length/step))
    spacing=half-2 if posts is None else posts
    key=f'roof_{half}_{length}_{beam}_{count}_{spacing}_{int(ornate)}'
    p.stamp(key,lambda t:gable(t,half,length,beam,count,spacing,ornate),x,y,z,rot)
    p.land.features['gables']+=1


def bridge(p,x,z,length,rot=0,covered=True,half=5):
    # At street height, with an open waterway down to the bottom of the piers.
    t=p.sub(x,z,rot)
    bed=('post','water','water','water','deep')
    t.area(-half,0,half,length)[:]=t.land.profile('cedar',below=bed)
    t.area(-half+2,0,half-2,length)[:]=t.land.profile('deck',below=bed)
    t.reserve(-half-2,-2,half+2,length+2)
    t.box('post',-half,-1,0,half,-1,length)
    for side in (-1,1):
        u=side*half
        t.box('beam',u,1,0,u,1,length)
        t.box('rail',u,2,0,u,2,length)
        count=max(1,round(length/10))
        for i in range(count+1):
            v=round(length*i/count)
            t.box('rock',u-1,-6,v-1,u+1,-2,v+1)
            t.box('riser',u-1,-2,v-1,u+1,-1,v+1)
            t.box('cedarEnd',u,1,v,u,2,v)
            t.box('paper',u,3,v)
            t.box('tile',u,4,v)
    if covered:
        canopy(t,0,1,length-2,half=half+1,beam=7,ornate=False)
    t.land.features['bridges']+=1
