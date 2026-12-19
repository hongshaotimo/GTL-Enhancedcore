
"""Machine pads, shoreline work decks and observation points."""
from math import sin, cos, pi
from terrain import turn, center, ACCENT
from hub import Frame

def medallion(a, x,z,r, color):
    a.disc('log',x,z,r)
    a.disc('plank',x,z,r-1)
    a.disc('rim',x,z,r-2)
    a.disc(color,x,z,r-3)
    a.disc('oak',x,z,r-4)
    for n in range(4):
        def coord(i,j):
            dx,dz=turn(i,j,n)
            return x+dx,z+dz
        a.poly('teak',[coord(-1,0),coord(0,r-4),coord(1,0)])
        a.rect('warm',*coord(0,r-3))
    a.disc('warm',x,z,1)


def buoy(a,x,z,color):
    a.disc('log',x,z,2)
    a.rect('plank',x-1,z-1,x+1,z+1)
    a.part('pier_'+color,x,z)


def quay(a, p, w,d,color):
    """Small walkable piers and submerged inlays, leaving a clear water plane below the entire hull."""
    g=a.g
    l,z = -(w//2),-(d//2)
    r,back = l+w-1,z+d-1
    def water(mat,depth,colour):
        return g.profile('water',below=['water']*depth+[mat],color=colour)
    deep = water('pebble',5,0x286a87)
    reef = water('patina',2,0x3c98a7)
    band = water('jade',2,0x32829b)
    shine = water('sea',1,0x72cdca)
    a.rect(deep,l-2,z-2,r+2,back+2,12)
    a.rect(deep,l,z,r,back)
    radius=min(w,d)//2
    # Concentric reflected rings are broken at the axes by four bands of sunlit stone.
    for scale in (.55,.84,1.0):
        radius2=round(radius*scale)
        a.disc(reef,0,0,radius2,2 if w>120 else 1)
        for phi in range(0,360,15):
            x0,z0=round(cos(phi*pi/180)*radius2),round(sin(phi*pi/180)*radius2)
            a.disc(shine,x0,z0,1 if phi%45==0 else 0)
    for i in range(4):
        a.poly(band,[turn(x0,z0,i) for x0,z0 in [(0,3),(-5,11),(0,radius-4),(5,11)]])
        a.poly(reef,[turn(x0,z0,i) for x0,z0 in [(0,6),(-2,11),(0,radius-8),(2,11)]])
    # Submerged survey marks at the true extents and controller projection.
    for side in (l,r):
        for end in (z,back):
            a.rect(shine,side,end,side+(6 if side==l else -6),end)
            a.rect(shine,side,end,side,end+(6 if end==z else -6))
            buoy(a,side+(-6 if side==l else 6),end+(-6 if end==z else 6),color)
    tx,_,tz=p['controller']
    xx,zz=turn(tx-a.x,tz-a.z,-a.n)
    a.disc(shine,xx,zz,3,1)
    a.rect(shine,xx,zz)
    # Forecourt is always a full, flat walk surface outside the horizontal marked frame.
    giant=max(p['size'])>=95
    centre=z-(22 if giant else 12)
    reach = max(23,min(72,w//4)) if giant else 23
    y0=z-(43 if giant else 23)
    a.rect('log',-5,y0,5,z-2)
    a.rect('plank',-4,y0,4,z-2)
    a.rect('oak',-2,y0,2,z-2)
    a.rect('log',-reach,centre-4,reach,centre+5,3)
    a.rect('plank',-reach+1,centre-3,reach-1,centre+4,2)
    a.rect('oak',-reach+2,centre-1,reach-2,centre+1)
    medallion(a,0,centre,14 if giant else 8,color)
    for sign in (-1,1):
        a.part('pier_'+color,5*sign,z-3)
        a.part('pier_'+color,5*sign,y0+1)
        a.pavilion(sign*reach,centre,2,color,giant and w>=240)
        for x in range(18,reach-10,9):
            a.part('rail',sign*x,centre+5)
            a.part('rail',sign*x,centre-4)
        if giant:
            a.part('bench',sign*9,centre-6,2)
            a.part('pier_'+color,sign*12,centre+1)
            a.part('pier_'+color,sign*10,centre-8)
    # A longitudinal quay distinguishes the paired stations from the circular observatories.
    if 'light_hunter' in p['id']:
        side=l-13
        a.rect('log',side-3,centre-3,side+3,back+11)
        a.rect('plank',side-2,centre-2,side+2,back+10)
        a.rect('plank',side,centre-3,-reach,centre+2)
        for z0 in range(z-3,back+3,22):
            a.part('pier_'+color,side-3,z0)
            a.part('rail',side+3,z0,1)
        a.pavilion(side,back+9,0,color)


def yard(a,p,w,d,color,number):
    g=a.g
    x,z=-(w//2),-(d//2)
    xx,zz=x+w-1,z+d-1
    name=p['id'].split(':')[1]
    large=max(p['size'])>=95
    medium=not large and max(w,d)>=32
    size=2 if large else 1 if medium else 0
    apron=(12 if p['district']=='village' else 13,23,43)[size]
    wide=(4,8,12)[size]
    cut=(3,5,8)[size]
    centre=z-(6,12,22)[size]
    floor=('tile','clay','paver','tile')[number%4]
    # Rectangular buildable cores, stepped corners, a service circuit and a narrow tonal apron.
    a.rect('rim', x-wide,z-wide,xx+wide,zz+wide,cut)
    a.rect('plank' if color in ('jade','patina') else 'clay',x-wide+1,z-wide+1,xx+wide-1,zz+wide-1,cut)
    a.rect('paver',x-2,z-2,xx+2,zz+2,2)
    a.rect(floor,x-1,z-1,xx+1,zz+1,2)
    # Quiet inlaid working floor. Room-scale motifs replace the large, blank slabs of concrete.
    if max(w,d) >= 18:
        if min(w,d) >= 27 and (large or name.endswith(('reactor_series','factory','furnace'))):
            rad=min(w,d)//2-1
            for radius,mat in [(rad,'paver'),(rad-2,'rim'),(rad-3,color),(rad-4,floor),
                               (rad//2,'paver'),(rad//2-1,'rim'),(rad//2-2,floor)]:
                if radius>0: a.disc(mat,0,0,radius)
            for i in range(8):
                u,v=round((rad-3)*cos(pi*i/4)),round((rad-3)*sin(pi*i/4))
                a.disc('warm',u,v,1)
                if rad>26:
                    a.line('rim',[(round(u*.26),round(v*.26)),(round(u*.79),round(v*.79))],2)
            a.disc('rim',0,0,max(4,rad//6))
            a.disc(color,0,0,max(2,rad//6-2))
            a.disc('warm',0,0,1)
        else:
            for stripe in range(x+6,xx-3,12):
                a.rect('rim',stripe,z+1,stripe,zz-1)
        # A strip on the ground points to the real controller, even for corner anchors.
        tx,_,tz=p['controller']
        u,v=turn(tx-a.x,tz-a.z,-a.n)
        if abs(u)>3:
            a.rect('rim',0,z-2,u,z-2)
        a.rect(color,u,z-2,u,v)
        a.rect('sea',u,v)
    for i in (x,xx):
        for j in (z,zz):
            sx,sz=(1 if i==x else -1),(1 if j==z else -1)
            a.rect(color,i,j,i+sx*min(w//3,6),j)
            a.rect(color,i,j,i,j+sz*min(d//3,6))
            a.rect('warm',i,j)
    # Lights are projected onto the pavement, never on the optional outline or the working floor.
    for i in range(x+6,xx-5,12):
        a.rect('warm',i,z-3)
        a.rect('warm',i,zz+3)
    for j in range(z+6,zz-5,12):
        a.rect('warm',x-3,j)
        a.rect('warm',xx+3,j)
    # Parity is measured after rotation. The walk and the paired accents share the face centre.
    offset=int(w%2==0)
    rw=(2,3,4)[size]
    a.rect('rim',-rw-1,z-apron,rw+1-offset,z-3)
    a.rect('oak' if size==0 else 'plank',-rw,z-apron,rw-offset,z-3)
    a.rect('clay',-rw+1,z-apron,rw-1-offset,z-3)
    if size:
        medallion(a,0,centre,13 if large else 8,color)
    else:
        a.rect(color,-rw,centre,rw-offset,centre)
        a.rect('warm',0,centre)
    for sign in (-1,1):
        outer=(xx+1 if sign==1 else x-1)
        if not size:
            port=sign*4-(offset if sign==1 else 0)
            a.rect('stone',port,centre)
            a.part('marker_'+color,port,centre)
            if d>=6:
                a.planting(outer+sign*4,zz-2,'bloom',1)
            if w>=10:
                a.part('bank',sign*(w//2+1),z-9)
            continue
        front=sign*(17 if large else 10)
        a.part('pier_'+color,front,centre+2)
        a.part('bench',front,centre-3,2)
        a.planting(front,centre-5)
        if large and w>=60:
            a.pavilion(sign*(w//2-10),centre-2,2,'jade' if color=='jade' else 'patina')
            a.rect('oak',front,centre-1,sign*(w//2-10),centre+1)
        # Do not book an entire side of the yard with continuous furniture.
        for j in range(z+9, zz-4, 29 if large else 24):
            a.part('lantern_'+color,outer+sign*(wide-1),j,-sign)
            if large and j+14<zz:
                a.tree(outer+sign*17,j+12,(number+sign)%3)
        if not large and min(w,d)>30:
            a.part('bank',outer+sign*7,zz-8,1)
        if large and w>60 and d>60:
            a.tree(sign*(w//2-13),zz+17,(number+1)%3,number%4)
    if medium and w>=18:
        a.part('trellis_'+color,0,z-apron+2)
    if large and w>67:
        for j in (z+16,zz-16):
            if d>47:
                for sign in (-1,1): a.part('bench',sign*(w//2+6),j,sign)


def machines(scene):
    for idx,p in enumerate(scene.land.plots):
        cx,cz,n,w,d=center(p)
        a=Frame(scene,cx,cz,n)
        color=ACCENT.get(scene.land.rows[p['id']]['theme'],'jade')
        if p['elevation']:
            quay(a,p,w,d,'jade' if idx%2 else 'patina')
        else:
            yard(a,p,w,d,color,idx)

def trails(scene):
    """Alternate avenue lighting. Long crossings have timber rest stops and a view back over the water."""
    from terrain import box, HALF, rect_clear
    import numpy as np
    import cv2

    g=scene.land
    lamps=0
    overlooks=0
    axes=((0,-1),(1,0),(0,1),(-1,0))
    taken = g.forbid.copy()
    for lane, half in g.lanes:
        travel = 0
        alternate=1
        for (x0,z0),(x,z) in zip(lane,lane[1:]):
            travel+=((x-x0)**2+(z-z0)**2)**.5
            if travel<32 or max(abs(x),abs(z))<251: continue
            travel=0
            alternate=-alternate
            dx,dz=(0,alternate) if abs(x-x0)>abs(z-z0) else (alternate,0)
            n=axes.index((-dx,-dz))
            color=('patina','jade','copper','patina')[n]
            px,pz=x+dx*(half+5),z+dz*(half+5)
            if not rect_clear(taken,px,pz,2) or g.grade[pz+HALF,px+HALF]:continue
            a=Frame(scene,px,pz,n)
            bridge=g.lakes[pz+HALF,px+HALF]
            if max(abs(px),abs(pz))>545 and (lamps+overlooks)%9==0:
                tx,tz=px+dx*12,pz+dz*12
                if rect_clear(taken,tx,tz,10) and not g.grade[tz+HALF-9:tz+HALF+10,tx+HALF-9:tx+HALF+10].any():
                    a.rect('log',-3,-7,3,12)
                    a.rect('plank',-2,-7,2,12)
                    a.pavilion(0,12,0,color if color!='copper' else 'jade')
                    a.part('pier_'+color,3,2)
                    a.part('pier_'+color,-3,2)
                    g.lock(tx,tz,10)
                    g.lock(px,pz,6)
                    box(taken,(tx-10,tz-10,tx+10,tz+10),1)
                    overlooks+=1
                    continue
            a.rect('log' if bridge else 'rim',-1,-7,1,1)
            a.rect('plank' if bridge else 'paver',0,-7,0,1)
            a.part(('pier_' if bridge else 'lantern_')+color,0,0)
            g.lock(px,pz,4)
            box(taken,(px-4,pz-4,px+4,pz+4),1)
            lamps+=1
    # Only fence the straight edges of timber spans, with an open walking strip inboard.
    rails=0
    for n,(dx,dz) in enumerate(axes):
        edge = g.bridge_edges & (np.roll(g.paths,(-dz,-dx),axis=(0,1))==0)
        edge &= np.roll(g.paths,(2*dz,2*dx),axis=(0,1))>0
        if dx: edge = edge.T
        for line in np.flatnonzero(edge.any(axis=1)):
            transitions = np.flatnonzero(np.diff(edge[line],prepend=False,append=False))
            for l,r in transitions.reshape(-1,2):
                count = (r-l-1)//10
                if not count: continue
                for k in range(count):
                    j=(l+r-1)//2+10*k-(count-1)*5
                    u,v=(line,j) if dx else (j,line)
                    scene.place('rail_flowers' if k%4==2 else 'rail_walk',u-HALF,v-HALF,n)
                    rails+=1
    # Each bay has its own lit end posts. A continuous rail guards the outer rim.
    f=Frame(scene)
    for side in range(4):
        a=Frame(scene,n=side)
        end=HALF-1+(side in (1,2))
        start,stop=(-HALF+1,HALF-2) if side in (0,1) else (-HALF+2,HALF-1)
        a.rect('rim',start,end-4,stop,end)
        a.rect('plank',start,end-3,stop,end-1)
        a.b('birch_fence[east=true,west=true]' if side%2==0 else 'birch_fence[north=true,south=true]',
            start,1,end,stop,1,end)
        for k in range(-HALF+14,HALF-8,32):
            a.part('pier_jade',k,end)
    for x in (-HALF,HALF-1):
        for z in (-HALF,HALF-1):
            f.rect('rim',x,z)
            f.part('pier_jade',x,z)
    # Protect all hardscape and hand-planted specimens before choosing procedural tree locations.
    active=np.array([col['habitat']<0 for col in g.profiles],np.uint8)[g.floor]
    g.forbid[active>0]=1
    g.forbid=cv2.dilate(g.forbid,np.ones((3,3),np.uint8))
    print('Promenade lights',lamps,'rest pavilions',overlooks,'bridge rails',rails,flush=True)
