"""Deterministic machine geometry. Coordinates are Z,Y,X; rows ascend from the floor.

The originals are immutable inputs from the 2.5.0 migration, not test snapshots
regenerated from the new shapes. Run validate.py before accepting new baselines.
"""
from __future__ import annotations
import gzip
import hashlib
import json
from pathlib import Path
import numpy as np
from scipy.ndimage import label
from scipy.spatial import cKDTree

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[1]
OUTPUT = ROOT / 'src/main/resources/data/gtl_enhancedcore/structures'

def read(path):
    lines = gzip.decompress(path.read_bytes()).decode('ascii').splitlines()
    w, h, d = map(int, lines[0].split())
    return np.frombuffer(''.join(lines[1:]).encode(), dtype='S1').reshape(d, h, w).copy()

def original(name):
    return read(HERE / 'originals' / (name + '.pattern.gz'))

def blank(w, h, d):
    return np.full((d, h, w), b' ', dtype='S1')

def box(a, x0, x1, y0, y1, z0, z1, c):
    assert 0 <= x0 <= x1 < a.shape[2] and 0 <= y0 <= y1 < a.shape[1] and 0 <= z0 <= z1 < a.shape[0]
    a[z0:z1+1, y0:y1+1, x0:x1+1] = c

def octagon(a, cx, cz, y0, y1, radius, c, inner=-1):
    z, x = np.ogrid[:a.shape[0], :a.shape[2]]
    dx, dz = abs(x-cx), abs(z-cz)
    outer = (np.maximum(dx, dz) <= radius) & (dx+dz <= radius*1.5+0.5)
    if inner >= 0:
        outer &= ~((np.maximum(dx, dz) <= inner) & (dx+dz <= inner*1.5+0.5))
    for y in range(y0, y1+1):
        a[:, y, :][outer] = c

def panel(a, x, y, z, shell='I', size=3):
    r = size//2
    # The ports sit flush in a broad chassis apron, not on a projecting 3x3 button.
    # The layer behind the facade stays plain casing; only the visible front layer is
    # hatch-capable, so the whole face accepts hatches without touching inner structure.
    box(a, x-r-2, x+r+2, y-r-1, y+r+1, z-1, z-1, shell)
    # 'Q' = same casing block as the shell, but its predicate also accepts the machine's
    # hatch abilities, making the entire controller face a usable hatch surface.
    box(a, x-r-2, x+r+2, y-r-1, y+r+1, z, z, 'Q')
    box(a, x-r, x+r, y-r, y+r, z, z, 'X')
    a[z,y,x] = 'C'

def furnace():
    old = original('large_furnace')
    a = blank(11, 13, 12)
    a[:,:10,:] = old
    # Steel ribs transfer the refractory chamber load to the existing base.
    for x in [0,10]:
        for z in [2,5,8]:
            box(a,x,x,0,6,z,z,'J')
            a[z,4,x] = 'L'
    for z in [3,7]:
        box(a,3,7,8,8,z-1,z+1,'E')
        for y in range(9,12):
            box(a,4,6,y,y,z-1,z+1,'D')
            a[z,y,5] = ' '
        box(a,4,6,12,12,z-1,z+1,'J')
        a[z,12,5] = 'C'
    # Refractory ribs and supported grate rails remain visible through iron bars.
    for z in [3,5,7]:
        for x in [2,8]:
            box(a,x,x,3,6,z,z,'E')
    for x in [3,5,7]:
        box(a,x,x,6,6,3,8,'C')
    for z in [3,7]:
        box(a,2,8,6,6,z,z,'C')
    return a

def steam():
    a = original('steam_platform')
    # Preserve the original boiler, hull selector and front hatch plate.
    for x in [0,6]:
        for z in [1,3]:
            box(a,x,x,1,3,z,z,'D')
        box(a,x,x,4,4,1,3,'D')
    for y in [1,3]:
        box(a,2,4,y,y,1,1,'D')
        box(a,1,5,y,y,3,3,'A')
    for x in [2,4]:
        box(a,x,x,1,3,2,2,'F')
    # Collar and connected heat shield, no free-standing ornaments.
    box(a,2,4,5,5,1,3,'E')
    a[2,5,3] = ' '
    for z in [1,3]:
        a[z,6,2:5] = 'F'
    return a

def ore():
    a = original('ore_plant')
    # Keep all wash water and original gearbox trains; reinforce their mountings.
    for z in [2,4,6,8,10]:
        box(a,0,0,0,3,z,z,'B')
        box(a,6,6,0,3,z,z,'B')
        box(a,1,5,0,0,z,z,'B')
    for x in [0,6]:
        box(a,x,x,4,4,1,10,'P')
    for z in [1,5,9]:
        box(a,1,5,5,5,z,z,'A')
        a[z,5,2] = a[z,5,4] = 'D'
    source = original('ore_plant')
    a[source == b'E'] = 'E'
    return a

def neutron():
    a = original('zzkzgc')
    # Repair inherited left/right omissions without moving any functional marker.
    for x in range(7):
        for z in range(13):
            for y in range(21):
                l, r = a[z,y,x], a[z,y,14-x]
                if l != r:
                    chosen = r if l == b' ' else l
                    a[z,y,x] = a[z,y,14-x] = chosen
    for y in [4,8,12,16]:
        # Four coolant risers are physically coupled to the central coil spine.
        box(a,4,10,y,y,6,6,'G')
        for x in [4,10]:
            box(a,x,x,y,y,3,9,'G')
        a[6,y,7] = 'I'
        for z in [0,12]:
            for x in [3,4,5,9,10,11]:
                a[z,y,x] = 'B'
        for x in [0,14]:
            box(a,x,x,y,y,2,5,'B')
    # Paired glass inspection strips and external rib clamps break up the tall facade.
    for x in [2,12]:
        box(a,x,x,1,19,0,0,'B')
        for y in [2,6,10,14,18]:
            a[0,y,x] = 'F'
    return a

def iv_plasma():
    a = blank(17,12,23)
    box(a,2,14,0,1,1,21,'I')
    # Twin bed rails, linear induction throat and alternating gantry clamps.
    for x in [3,13]:
        box(a,x,x,2,3,2,20,'G')
        box(a,x,x,4,4,2,20,'D')
    box(a,6,10,2,3,2,20,'A')
    box(a,7,9,4,4,3,19,'J')
    for z in [3,7,11,15,19]:
        for x in [2,14]:
            box(a,x-1,x+1,2,8,z,z+1,'I')
            box(a,x,x,3,7,z,z,'G')
        box(a,3,13,8,9,z,z+1,'I')
        box(a,5,11,8,8,z,z+1,'J')
        box(a,7,9,6,7,z,z+1,'A')
        # Horizontal cooling fins are rooted in the bearing pylons.
        for x in [0,16]:
            box(a,x,x,3,3,z,z+1,'D')
            box(a,x,x,5,5,z,z+1,'D')
    for z in [5,9,13,17]:
        for x in [4,12]:
            box(a,x,x,4,7,z,z+1,'B')
        box(a,4,12,9,9,z,z+1,'B')
    box(a,5,11,2,7,1,2,'A')
    box(a,7,9,10,11,10,13,'G')
    for z in [10,12]:
        box(a,6,10,11,11,z,z,'D')
    box(a,5,11,1,4,20,21,'I')
    panel(a,8,2,22,size=3)
    return a

def iv_refinery():
    a = blank(17,25,17)
    octagon(a,8,8,0,1,8,'I')
    # Packed catalytic column: glass process windows, trays and thick belt flanges.
    for y in range(2,22):
        r = 4 if y < 18 else 3
        octagon(a,8,8,y,y,r,'I' if y%4 in [1,2] else 'B',r-1)
        octagon(a,8,8,y,y,1,'J')
        if y%4 == 2:
            octagon(a,8,8,y,y,r-1,'A')
    octagon(a,8,8,22,22,3,'I')
    octagon(a,8,8,23,24,1,'G')
    # Paired condensers with return headers, no unrelated pedestal boxes.
    for x in [1,15]:
        box(a,x,x,2,15,5,11,'G')
        for y in range(3,15,2):
            box(a,x-1,x+1,y,y,5,11,'D')
        for z in [5,11]:
            box(a,min(x,8),max(x,8),3,3,z,z,'I')
            box(a,min(x,8),max(x,8),15,15,z,z,'G')
    for x in [6,10]:
        box(a,x,x,2,10,13,13,'G')
        box(a,x,x,10,10,11,13,'G')
    box(a,5,11,1,3,13,15,'I')
    panel(a,8,2,16)
    return a

def iv_quantum():
    a = blank(23,13,19)
    box(a,1,21,0,1,1,17,'I')
    # Three parallel analyser channels, a shared injection manifold and detector bank.
    for x in [4,11,18]:
        box(a,x-2,x+2,2,3,2,16,'G')
        for z in range(2,17):
            oct_material = 'J' if z in [3,7,11,15] else 'B'
            box(a,x-2,x+2,4,8,z,z,oct_material)
            box(a,x-1,x+1,5,7,z,z,' ')
            a[z,6,x] = 'D'
            if z in [3,7,11,15]:
                box(a,x-3,x+3,9,9,z,z,'I')
                for xx in [x-3,x+3]:
                    box(a,xx,xx,2,8,z,z,'I')
        box(a,x-2,x+2,4,8,2,2,'A')
        box(a,x-2,x+2,4,8,16,16,'A')
        for xx in [x-2,x+2]:
            for y in [4,8]:
                box(a,xx,xx,y,y,2,16,' ')
        for z in [2,16]:
            box(a,x-1,x+1,5,7,z,z,'I')
            a[z,6,x] = 'B'
    for z in [2,16]:
        box(a,2,20,3,3,z,z,'G')
    # Low rigid bridge carries the central detector rather than separate small towers.
    box(a,8,14,10,10,6,12,'I')
    box(a,9,13,11,12,7,11,'A')
    for z in [7,9,11]:
        box(a,9,13,12,12,z,z,'D')
    for z in [7,11]:
        box(a,8,14,9,9,z,z,'G')
    panel(a,11,2,18)
    return a

def iv_fusion():
    a = blank(21,14,21)
    octagon(a,10,10,0,1,10,'I')
    octagon(a,10,10,2,3,7,'G')
    octagon(a,10,10,4,4,5,'A')
    octagon(a,10,10,5,6,3,'A')
    # Four opposed jaws close around a real assembly platen; one compact octagonal yoke.
    for y in [4,5,9,10]:
        octagon(a,10,10,y,y,8,'I',6)
    for x,z in [(3,10),(17,10),(10,3),(10,17)]:
        box(a,x-1,x+1,2,10,z-1,z+1,'G')
        box(a,x-1,x+1,6,8,z-1,z+1,'J')
        if x == 10:
            box(a,9,11,7,8,min(z,10),max(z,10),'A')
        else:
            box(a,min(x,10),max(x,10),7,8,9,11,'A')
    for x in [5,15]:
        for z in [5,15]:
            box(a,x,x,4,10,z,z,'B')
            box(a,x-1,x+1,11,11,z-1,z+1,'I')
            # Diagonal corner clamps attach to the upper yoke at Y=10.
    box(a,8,12,11,11,8,12,'I')
    box(a,9,11,9,13,9,11,'J')
    for x in [5,15]:
        box(a,min(x,10),max(x,10),11,11,10,10,'G')
    box(a,7,13,1,3,18,19,'I')
    panel(a,10,2,20)
    return a

def singularity():
    a = original('qdys')
    centers = [(141,72),(72,141),(210,141),(141,210)]
    # Replace only the four lower globes. The megastructure silhouette remains intact.
    for cx,cz in centers:
        box(a,cx-18,cx+18,0,28,cz-18,cz+18,' ')
        octagon(a,cx,cz,0,2,16,'B')
        octagon(a,cx,cz,3,4,13,'H')
        octagon(a,cx,cz,5,6,11,'B')
        for y in range(7,27):
            r = 7 if y < 21 else 6
            octagon(a,cx,cz,y,y,r,'C' if y%4 < 2 else 'B',r-2)
            octagon(a,cx,cz,y,y,2,'F')
            if y in [8,14,20,25]:
                octagon(a,cx,cz,y,y,r-1,'H')
        for sx,sz in [(1,0),(-1,0),(0,1),(0,-1)]:
            # Tapered load ribs, rooted cooling fins and recessed luminous seam.
            for y in range(5,29):
                reach = 11 - max(0,(y-8)//5)
                xx,zz = cx+sx*reach,cz+sz*reach
                box(a,xx-1,xx+1,y,y,zz-1,zz+1,'H')
                if y in [8,14,20,26]:
                    if sx:
                        box(a,min(cx,xx),max(cx,xx),y,y,cz-1,cz+1,'B')
                    else:
                        box(a,cx-1,cx+1,y,y,min(cz,zz),max(cz,zz),'B')
                if 6 <= y <= 18 and y%3 == 0:
                    box(a,xx-2,xx+2,y,y,zz-2,zz+2,'K')
            a[cz+sz*7,22,cx+sx*7] = 'D'
        octagon(a,cx,cz,27,28,8,'B')
        octagon(a,cx,cz,29,31,5,'F',3)
        # Keep the four established JEI anchor blocks and physical connections to each.
        a[cz,14,cx] = 'N'
    # Preserve the exact original controller/hatch coordinate and reinforce its backing.
    box(a,139,143,12,16,221,223,'B')
    box(a,139,143,12,12,211,223,'H')
    box(a,139,143,16,16,211,223,'H')
    src = original('qdys')
    protected = np.isin(src,[b'X',b'~'])
    a[protected] = src[protected]
    connect_megastructure(a)
    return a

def causality():
    a = blank(65,57,65)
    octagon(a,32,32,0,2,32,'H')
    octagon(a,32,32,3,3,29,'F')
    # The load bed feeds a thick, upright Taiji vessel rather than a flat floor emblem.
    for x in [8,56]:
        box(a,x-2,x+2,3,5,10,54,'H')
        for z in range(12,54,4):
            box(a,x-3,x+3,6,7,z,z+1,'J')
    for y in range(4,30):
        reach=24-max(0,(y-8)//5)
        for side in [-1,1]:
            x=32+side*reach
            box(a,x-2,x+2,y,y,24,40,'H')
            if y%4==0:
                box(a,x-3,x+3,y,y,25,39,'F')
    yy,xx=np.ogrid[:57,:65]
    dx,dy=xx-32,yy-29
    radius2=dx*dx+dy*dy
    disk=radius2<=21**2
    white=np.broadcast_to(dx>=0,disk.shape).copy()
    white[(dx*dx+(dy-10.5)**2)<=10.5**2]=True
    white[(dx*dx+(dy+10.5)**2)<=10.5**2]=False
    for z in range(28,37):
        face=a[z]
        face[disk]='J' if z in [29,35] else 'H'
        face[(radius2<=26**2)&(radius2>=23**2)]='F' if z in [28,36] else 'H'
        # Radial structural keys join the bearing housing to the working vessel.
        for sx,sy in [(-1,-1),(-1,1),(1,-1),(1,1)]:
            for r in range(14,20):
                x,y=32+sx*r,29+sy*r
                face[y-1:y+2,x-1:x+2]='H'
    for z in [28,36]:
        a[z][disk&white]='W'
        a[z][disk&~white]='K'
        for offset,eye in [(10.5,'K'),(-10.5,'W')]:
            mask=dx*dx+(dy-offset)**2<=3.5**2
            a[z][mask]=eye
            a[z][dx*dx+(dy-offset)**2<=1.5**2]='S'
    # Conductive trusses carry the vessel into the rear and front load rails.
    for z in [16,48]:
        for x in [14,50]:
            box(a,x-2,x+2,4,12,z-2,z+2,'H')
            for y in range(13,25):
                zz=z+(1 if z<32 else -1)*((y-12)//2)
                box(a,x-1,x+1,y,y,zz-1,zz+1,'F')
    # Rooted heat-exchanger banks and feed headers occupy the usable deck.
    for z in [8,56]:
        box(a,12,52,4,5,z-1,z+1,'F')
        for x in [16,24,40,48]:
            box(a,x-2,x+2,4,4,z-3,z+3,'H')
            for dz in [-2,0,2]:
                box(a,x-2,x+2,5,8,z+dz,z+dz,'J')
            box(a,x,x,5,6,min(z,32),max(z,32),'F')
    box(a,28,36,0,6,59,63,'H')
    panel(a,32,3,64,shell='H',size=5)
    return a

def connect_megastructure(a):
    """Close corner-only voxel joints, then brace the inherited detached assemblies.

    Connections follow shortest local spans and are mirrored around the machine axis.
    Occupied blocks and hatch markers are never overwritten.
    """
    def add(p, material):
        z,y,x = map(int,p)
        for xx,zz in [(x,z),(282-x,z),(x,282-z),(282-x,282-z),
                      (z,x),(282-z,x),(z,282-x),(282-z,282-x)]:
            if a[zz,y,xx] == b' ':
                a[zz,y,xx] = material

    def bridge(p,q):
        p,q = np.array(p),np.array(q)
        material = a[tuple(p)]
        if material not in [b'A',b'B',b'F',b'H',b'G',b'C']:
            material = b'B'
        while not np.array_equal(p,q):
            delta = q-p
            axis = int(np.argmax(abs(delta)))
            p[axis] += int(np.sign(delta[axis]))
            add(p,material)

    labs,n = label(a!=b' ')
    parents = list(range(n+1))
    def root(i):
        while parents[i] != i:
            parents[i] = parents[parents[i]]
            i = parents[i]
        return i
    # Compare local edge/corner neighbours once; join only disjoint components.
    for dz in [0,1]:
        for dy in [-1,0,1]:
            for dx in [-1,0,1]:
                if dz == 0 and (dy < 0 or (dy == 0 and dx <= 0)): continue
                if abs(dz)+abs(dy)+abs(dx) <= 1: continue
                shift = np.array([dz,dy,dx])
                low = np.maximum(0,-shift)
                high = np.minimum(a.shape,np.array(a.shape)-shift)
                s = tuple(slice(l,h) for l,h in zip(low,high))
                t = tuple(slice(l+d,h+d) for l,h,d in zip(low,high,shift))
                u,v = labs[s],labs[t]
                locations = np.argwhere((u>0)&(v>0)&(u!=v))
                if not len(locations): continue
                coords = tuple(locations.T)
                pairs = np.stack([u[coords],v[coords]],axis=1)
                _,indices = np.unique(np.sort(pairs,axis=1),axis=0,return_index=True)
                for i in indices:
                    r1,r2 = root(int(pairs[i,0])),root(int(pairs[i,1]))
                    if r1 == r2: continue
                    p = locations[i]+low
                    bridge(p,p+shift)
                    parents[r2] = r1
    # Remaining gaps are between actual assemblies, not individual staircase voxels.
    for iteration in range(100):
        labs,n = label(a!=b' ')
        if n == 1: return
        counts = np.bincount(labs.ravel())
        main = int(np.argmax(counts[1:])+1)
        core = np.argwhere(labs == main)
        rest = np.argwhere((labs>0)&(labs!=main))
        distance, nearest = cKDTree(core).query(rest,workers=1)
        best = int(np.argmin(distance))
        if distance[best] > 18:
            raise AssertionError(f'Unexpected long unsupported span: {distance[best]}')
        bridge(core[nearest[best]],rest[best])
    raise AssertionError('Megastructure connection pass did not converge')

def encode(a):
    d,h,w = a.shape
    rows = [b''.join(row) for aisle in a for row in aisle]
    body = b'\n'.join(rows)+b'\n'
    return f'{w} {h} {d}\n'.encode()+body, {
        'width':w,'height':h,'depth':d,'sha256':hashlib.sha256(body).hexdigest(),
        'characters': [c.decode() for c in np.unique(a)]}

def main():
    designs = {
        'large_furnace':furnace(), 'steam_platform':steam(), 'ore_plant':ore(),
        'zzkzgc':neutron(), 'qdys':singularity(),
        'plasma_machine_tool':iv_plasma(), 'hadron_catalytic_refinery':iv_refinery(),
        'quantum_mass_spectrum_array':iv_quantum(), 'superconducting_fusion_assembler':iv_fusion(),
    }
    baseline = json.loads((ROOT/'src/test/resources/structure-baseline.json').read_text())
    # Keep externally authored WA-1 and CT-1 untouched.
    delivered = json.loads((ROOT/'src/test/resources/structure-design-baseline.json').read_text())
    for ref in ('weather_anchor.pattern.gz', 'causality_terminal.pattern.gz'):
        baseline[ref] = delivered[ref]
    for name,a in designs.items():
        content, entry = encode(a)
        (OUTPUT/(name+'.pattern.gz')).write_bytes(gzip.compress(content,mtime=0))
        baseline[name+'.pattern.gz'] = entry
        print(name, f"{entry['width']}x{entry['height']}x{entry['depth']}", int((a!=b' ').sum()))
    (ROOT/'src/test/resources/structure-design-baseline.json').write_text(json.dumps(baseline,indent=2)+'\n')

if __name__ == '__main__':
    main()
    # Keep the current megastructure revision when rebuilding the complete resource set.
    from megastructure_revision import main as revise_megastructures
    revise_megastructures()
