"""Rasterize connected streets, plant wooded escarpments and carve lowland lakes."""
import cv2
import numpy as np
from estate import HALF, SIZE, SEED, N,E,S,W
from works import Pen, patch
from joinery import bench, canopy, flowers, lamp
from water import pool_palette


def avenues(p,e):
    land=p.land
    lane=np.zeros_like(land.grid)
    for x,z,X,Z,half in e.paths:
        patch(lane,x-half,z-half,X+half,Z+half)[:]=1
    from_edge=cv2.distanceTransform(lane,cv2.DIST_C,3)
    grid=land.grid
    for k,name in enumerate(('rock','cream','granite','paver'),1):
        grid[from_edge>=k]=land.tile(name)
    z,x=np.ogrid[-HALF:HALF,-HALF:HALF]
    grid[(from_edge>3)&(z%16==0)&(x%16==0)]=land.tile('paper')
    # Perpendicular seams go under, rather than across, the pale edge detail.
    for u,v,U,V,w in e.paths:
        if u==U:
            patch(grid,u-w+3,v,u+w-3,V)[(-v)%16::16,:]=land.tile('plaza')
            for x in (u-w+1,u+w-1):
                patch(grid,x,v,x,V)[(-v)%16::16]=land.tile('paper')
        else:
            patch(grid,u,v-w+3,U,v+w-3)[:,(-u)%16::16]=land.tile('plaza')
            for z in (v-w+1,v+w-1):
                patch(grid,u,z,U,z)[:,(-u)%16::16]=land.tile('paper')
    land.exclusion[:]=lane
    for r in e.courts:p.reserve(*r.box)
    return lane


def furnishing(p,e,lane):
    land=p.land
    # Keep the full carriageway, every door and all tall sight lines open.
    used=land.exclusion.copy()
    used[:]=cv2.dilate(used,np.ones((3,3),np.uint8))
    def free(a,b,c,d):
        return not patch(used,a,b,c,d).any()
    def claim(a,b,c,d):
        patch(used,a,b,c,d)[:]=1
        p.reserve(a,b,c,d)
    # Rest stops at the major breaks in the skyline. The path through each
    # pavilion is open on all four sides, with a direct link back to the road.
    for x,z,X,Z,w in sorted(e.paths,key=lambda s:-(s[2]-s[0]+s[3]-s[1])):
        vertical=x==X
        length=X-x+Z-z
        if length<140:continue
        for i in range(87,length-43,289):
            for sign in ((-1,1) if i%2==0 else (1,-1)):
                u=x+(sign*(w+15) if vertical else i)
                v=z+(i if vertical else sign*(w+15))
                if not free(u-12,v-12,u+12,v+12):continue
                claim(u-12,v-12,u+12,v+12)
                t=p.sub(u,v,0 if vertical else W)
                edge=sign if vertical else -sign
                t.floor('rock',-8,-10,8,10)
                t.floor('deck',-7,-9,7,9)
                t.floor('cedar',-6,-8,6,8)
                t.floor('paver',*([min(-8*edge,-14*edge),-3,max(-8*edge,-14*edge),3]))
                canopy(t,0,-7,14,half=7,beam=9,step=7)
                bench(t,4*edge,0,rot=-edge)
                for s in (-1,1):flowers(t,0,s*8,rot=1-s)
                land.features['pavilions']+=1
                break
    # Paired stone lanterns and irregular alternation of tree groups and sitting bays.
    for xi,zi,X,Z,w in e.paths:
        vertical=xi==X
        length=X-xi+Z-zi
        for k in range(8,length+1,20):
            for side in (-1,1):
                x=xi+(side*(w+3) if vertical else k)
                z=zi+(k if vertical else side*(w+3))
                if not free(x-1,z-1,x+1,z+1):continue
                claim(x-1,z-1,x+1,z+1)
                t=p.sub(x,z,0 if vertical else 1)
                t.floor('rock',-1,-1,1,1)
                t.floor('riser',0,0)
                lamp(t,0,0,0,(k//20)%4==0)
                land.features['waysideLights']+=1
                if k%60!=28:continue
                u=x+(side*8 if vertical else 0)
                v=z+(0 if vertical else side*8)
                if not free(u-5,v-5,u+5,v+5):continue
                claim(u-5,v-5,u+5,v+5)
                t=p.sub(u,v,0 if vertical else W)
                s=side if vertical else -side
                t.floor('paver',-4,-4,4,4)
                t.floor('paver',min(-4*s,-7*s),-2,max(-4*s,-7*s),2)
                t.floor('grass',min(s,4*s),-3,max(s,4*s),3)
                if k%180==28:
                    bench(t,0,0,rot=-s)
                    t.box('azalea',s*3,1,-3,s*3,1,3)
                    t.box('pink',s*3,1,0,s*3,1,2)
                else:
                    t.area(s*2,0,s*2,0)[:]=land.open
                    cx,cz=t.at(s*2,0)
                    land.trees.append((cx+HALF,cz+HALF,(k//20+xi+zi+side)%6))
    # A real rim promenade prevents accidental walks straight off the plateau.
    for n in range(4):
        t=p.sub(0,0,n)
        a,c=-HALF+1,HALF-1
        t.floor('paver',a,-HALF+1,c,-HALF+9)
        t.floor('cream',a,-HALF+8,c,-HALF+8)
        t.box('rock',a,1,-HALF+1,c,1,-HALF+1)
        t.box('rail',a,2,-HALF+1,c,2,-HALF+1)
        t.reserve(a,-HALF+1,c,-HALF+9)
        for u in range(a+14,c-8,32):
            t.box('riser',u,1,-HALF+1,u,2,-HALF+1)
            t.box('paper',u,3,-HALF+1)
            t.box('tile',u,4,-HALF+1)
    return land.features


def ridge_column(land,h,kind):
    if not h:return land.open if not kind else land.wood
    # Change the outcrop strata, not just the colour of the topmost block.
    stack=['ash' if kind%2 else 'stone']*(h+1)
    for i in range(1,h-2):
        if i%13==2:stack[i]='crag'
        if i%13 in (3,4):stack[i]='stone' if kind%2 else 'ash'
        if i%7==0:stack[i]='ash'
        if i%21==6:stack[i]='vein'
    if kind>1:
        stack[-1]='ash' if kind==2 else 'crag'
        stack[-2]='stone' if kind==2 else 'vein'
        return land.profile(stack[0],above=stack[1:],color=(0x8d8d85 if kind==2 else 0x6f7374))
    stack[-1]='grass' if not kind else 'woodland'
    if h<5:stack[-2]='soil'
    c=(0x719552,0x877044)[kind]
    c=c+(h//4)*0x010101
    return land.profile(stack[0],above=stack[1:],habitat=kind,color=c)


def highlands(land,lane):
    rng=np.random.default_rng(SEED)
    def field(period):
        n=2+SIZE//period
        coarse=rng.standard_normal((n,n),dtype=np.float32)
        return cv2.resize(coarse,(SIZE,SIZE),interpolation=cv2.INTER_CUBIC)
    cv2.setNumThreads(1)
    grid=land.grid
    virgin=(grid==land.open)&(land.exclusion==0)
    # Distance to the nearest piece of civil engineering limits the slope.
    # Strata stand back from bridges and gardens. Open valleys cross the rings.
    away=cv2.distanceTransform(virgin.astype('u1'),cv2.DIST_L2,5)
    relief=field(235)*.53+field(103)*.31+field(41)*.18+field(16)*.08+field(6)*.035
    zi,xi=np.ogrid[-HALF:HALF,-HALF:HALF]
    rim=np.maximum(abs(zi),abs(xi))
    relief+=np.clip((rim-2420)*.0018,0,.67).astype('f')
    saddle=field(55)
    rock=np.clip(away*.92-9+saddle*3,0,64)
    raw=np.minimum(rock,np.maximum(0,relief*66+np.minimum(away*.22,13)-4))
    # Group strata into banks, low rolling shelves, then taller stratified cliffs.
    steps=np.array([*range(11),12,14,16,18,21,24,27,30,34,38,42,46,50,54,59,64],dtype='u1')
    lut=steps[np.abs(np.arange(65)[:,None]-steps).argmin(axis=1)]
    height=lut[np.rint(raw).astype('u1')]
    height[~virgin]=0
    del rock,raw,rim
    # Bands, fingers and dark coves instead of regular circular ponds.
    water=virgin & (away>3.7) & (relief<-.39+np.minimum(away,90)*.0014)
    reach=cv2.distanceTransform(water.astype('u1'),cv2.DIST_C,3)
    water=(cv2.dilate((reach>=4).astype('u1'),np.ones((11,11),'u1'))!=0)&water
    # Rocky islands emerge only in the deeper inland bays. A little extra
    # noise roughens the outline without intruding into the reserved land.
    isles=field(19)*.52+field(42)*.50
    raised=(reach>14)&water&(isles>1.21)
    water[raised]=False
    height[water]=0
    height[raised]=np.clip((isles[raised]-1.21)*8,0,10).astype('u1')
    del isles
    reach=cv2.distanceTransform(water.astype('u1'),cv2.DIST_C,3)
    edge=cv2.distanceTransform((~water).astype('u1'),cv2.DIST_C,3)
    shore=virgin&(edge<=4)&~water
    height[shore&~raised]=0
    density=field(72)*.61+field(29)*.25+field(187)*.29+height*.008
    woods=density>.18
    fill=np.zeros((65,4),'u1')
    for h in steps:
        for j in range(4 if h>=4 else 2):fill[h,j]=ridge_column(land,int(h),j)
    facing=height-cv2.erode(height,np.ones((3,3),'u1'))
    cliffs=(height>=4)&(facing>=1)&((saddle>-.33)|(facing>=3))
    texture=woods.astype('u1')
    texture[cliffs]=2+(density[cliffs]>.5).astype('u1')
    grid[virgin]=fill[height[virgin],texture[virgin]]
    grid[shore&~raised]=land.profile('grass',below=('soil','soil'),habitat=2)
    del cliffs,texture,facing,raised
    tiles=pool_palette(land)
    ripples=rng.random(grid.shape,dtype=np.float32)
    grid[water]=tiles[0]
    grid[water&(reach>13)]=tiles[7]
    grid[water&(reach<5)]=tiles[1]
    grid[water&(reach<3)]=tiles[2]
    grid[water&(reach<6)&(ripples<.27)]=tiles[3]
    grid[water&(reach<4)&(ripples<.10)]=tiles[4]
    grid[water&(reach<9)&(saddle>.52)&(ripples>.74)]=tiles[5]
    grid[water&(reach<7)&(saddle>.66)&(ripples>.94)]=tiles[8]
    del relief,reach,edge,ripples,saddle
    # Native woodland trees are cheap to sample: one five-byte planting record,
    # not a large scene stamp for each crown. Keep all crowns clear of roads.
    kind=field(87)*.6+field(28)*.35
    fall=field(129)
    # Jittered cells prevent ruler-straight forests. A local height test keeps
    # the trunk of multi-column trees on a real bench without floating corners.
    x,z=np.meshgrid(np.arange(6,SIZE-6,6,dtype='i'),np.arange(6,SIZE-6,6,dtype='i'))
    x=x.ravel()+rng.integers(-1,2,x.size)
    z=z.ravel()+rng.integers(-1,2,z.size)
    habitat=np.array([b['habitat'] for b in land.profiles])
    slope=cv2.dilate(height,np.ones((7,7),'u1'))-cv2.erode(height,np.ones((7,7),'u1'))
    q=np.clip(.39+density[z,x]*.7,.035,.95)
    ok=(away[z,x]>=6.1)&(slope[z,x]<13)&(habitat[grid[z,x]]>=0)&(rng.random(x.size)<q)
    x,z=x[ok],z[ok]
    climate=kind[z,x]+rng.normal(0,.30,len(x))
    species=np.select([climate<-.59,climate<-.30,climate<.1,climate<.49,climate<.82],[3,4,0,1,2],5)
    species[(height[z,x]>34)&(fall[z,x]<-.2)]=3
    bench=(height[z,x]==height[z+1,x+1])&(height[z,x]==height[z+1,x])&(height[z,x]==height[z,x+1])
    species[(species==1)&~bench]=5
    land.trees.extend((int(u),int(v),int(k)) for u,v,k in zip(x,z,species))
    land.features.update(highlandCells=int(np.count_nonzero(height)),wildWater=int(water.sum()),
                         forestFloor=int((woods&virgin&~water).sum()),naturalTrees=len(land.trees))
    # Small fallen-leaf drifts under coloured canopies. Exclude all machine
    # envelopes, paths, building footprints and the unbroken AE platform.
    sprinkle(land,x,z,species,rng,lane)
    return height


def sprinkle(land,x,z,species,rng,lane):
    grid=land.grid
    litter={k:land.profile(k,below=('soil','soil') if k in ('grass','woodland') else (),
                            above=('litter',),color=c) for k,c in
            [('grass',0x8f944b),('woodland',0xa66e38),('paver',0xa28777),('plaza',0xb9a696)]}
    indices={land.open:litter['grass'],land.lawn:litter['grass'],land.wood:litter['woodland'],
             land.tile('paver'):litter['paver'],land.tile('plaza'):litter['plaza']}
    potential=np.zeros(256,'u1')
    for f,t in indices.items():potential[f]=t
    before=len(land.trees)
    mask=(species!=3)&(species!=4)
    for _ in range(7):
        u=x+rng.integers(-4,5,len(x))
        v=z+rng.integers(-4,5,len(z))
        which=mask&(potential[grid[v,u]]>0)&(land.exclusion[v,u]==0)
        grid[v[which],u[which]]=potential[grid[v[which],u[which]]]
    for u,v,k in land.trees[:before]:
        if grid[v,u] in litter.values():grid[v,u]=land.open
    # Only trees in manually drawn gardens scatter onto nearby paving.
    for i in land.instances:
        if not i['template'].startswith(('garden_ruby','garden_gold','garden_fire')) or i['y']>1:continue
        a,b=i['x'],i['z']
        for j in range(40):
            u=a+int(rng.integers(-7,8))
            v=b+int(rng.integers(-7,8))
            if max(abs(u),abs(v))<=65 or (abs(a-u)+abs(b-v))<4:continue
            f=grid[v+HALF,u+HALF]
            if potential[f] and not lane[v+HALF,u+HALF]:grid[v+HALF,u+HALF]=potential[f]
    land.features['fallenLeafCells']=int(np.isin(grid,list(litter.values())).sum())
