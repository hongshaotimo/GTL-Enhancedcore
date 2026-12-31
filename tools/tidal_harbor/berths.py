"""Tideport. Headings refer to the front of the entire measured envelope.
Only survey and order data are shared with the earlier estate. All positions are new.
"""
from collections import Counter
import math
from pathlib import Path
import sys

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / 'danfeng'))
from inventory import DATA, ORDER, FIXED, HANGING, inventory, verify_survey
from estate import Court, HALF, SIZE, SURFACE, N, E, S, W
from woodland.plan import FACES, boundary, distance, place, turn

PRESET = 'tidal_harbor_v1'
SEED = 29122026
RINGS = (1456, 2048)

class Port:
    def __init__(self):
        self.rows = inventory()
        self.copies = Counter()
        self.courts, self.paths, self.piers = [], [], []
        self.add(51, 0, -535, S, 'breakwater', 10)
        self.add(1, 0, 352, N, 'oreport', 5)
        self.marinas()
        self.peninsulas()
        self.archipelago()
        self.causeways()

    def add(self, key, x, z, n, group, level=0):
        row = self.rows[key]
        i = self.copies[key]
        self.copies[key] += 1
        assert i < row['copies'] and (key not in FIXED or n == N), (key, n)
        w,h,d = row['size']
        margins = dict(pier=(19-w//2, 24-d//2, 20-d//2), exchange=(19-w//2, 25-d//2, 20-d//2),
                       breakwater=(56, 84, 43), oreport=(41, 86, 31), cape=(26, 44, 24),
                       island=(48, 82, 37), offshore=(75, 122, 56))
        lift = HANGING.get(key,0)
        if lift: level=0
        plot = place(row, i, x, z, n, group)
        delta = level + lift - plot['elevation']
        plot.update(elevation=level+lift, platformHeight=level, suspended=lift,
                    frontFacing=FACES[n], upwardsFacing='up')
        plot['controller'][1] += delta
        for m in plot.get('controllerMarkers', []):
            m['displayNameKey'] = 'block.'+m['id'].replace(':','.')
            m['controller'][1] += delta
            for j in (1,4): m['bounds'][j]+=delta
        r = Court(key,x,z,n,group,level,lift,w,d,h,*margins[group],plot)
        plot['courtBounds'] = list(r.rect(r.left-r.side,r.start-r.front,r.right+r.side,r.end+r.rear))
        plot['forecourt'] = list(r.at(0, r.start-r.front+(4 if group=='pier' else 6)))
        self.courts.append(r)

    def street(self,x,z,X,Z,r=6):
        assert x==X or z==Z
        self.paths.append([min(x,X),min(z,Z),max(x,X),max(z,Z),r])

    def marinas(self):
        # Six long fingers. Main street goes between facing rows, with a transverse
        # vista through the middle. Fixed north-facing machines share the exchange.
        for x, north, south in [
            (-242,[136]*6,[136]*6+[171,172]),
            (242,[41]*6,[42,42,43,44,70,78,79,80]),
            (-442,[27]*8,[27,27,2,15,7,68,123,125]),
            (442,[88,89,90,96,103,104,118,177],[197]*4+[198,198,185,186]),
            (-642,[243,244,254,256,257,239],[]),
            (642,[147]*3+[159]*3+[152]*2,[152,213,218,220,225,225,225,255])]:
            for sign, ids in [(-1,north),(1,south)]:
                if not ids: continue
                self.piers.append((x,sign,len(ids)//2))
                for j,key in enumerate(ids):
                    self.add(key,x+(-32 if j%2==0 else 32),sign*(31+j//2*43), E if j%2==0 else W,'pier')
        for x,key in zip((-323,-280,-237,-194,194,237,280,323),[23,26,234,252,253,215,215,215]):
            self.add(key,x,278,N,'exchange')

    def peninsulas(self):
        for z,facing,west,east in [
            (-290,N,[6,3,11],[91,93,94]),
            (-481,S,[12,67,46,49],[92,92,92,95]),
            (-680,S,[45,48,128],[98,210,126]),
            (290,S,[122,124],[199,199]),
            (481,N,[173,208,208,214],[202,200,150,190]),
            (680,N,[231,235,238],[195,196,193])]:
            for side,keys in ((-1,west),(1,east)):
                for x,key in zip({2:[485,660],3:[316,488,660],4:[296,455,614,773]}[len(keys)],keys):
                    self.add(key,x*side,z,facing,'cape', (3,4,0)[key%3])
        for x,key in [(-158,132),(0,246),(158,194)]: self.add(key,x,680,N,'cape',4)
        for x in (-856,856):
            for z in (-158,158):
                self.add(227 if x>0 and z>0 else 224,x,z,S if z<0 else N,'cape',3)

    def archipelago(self):
        # The inner arc faces out to sea and the other arcs look inward.
        # Half-step offsets keep avenues between the islands. The third arc
        # alternates long and short silhouettes to keep clear side views.
        inner = (97,99,100,101,149,187,201,209,133,121,129,130,137,73,72,69)
        outer = (50,52,54,55,247,176,175,191,241,242,178,248,
                 222,228,131,250,74,22,24,4,14,13,47,0)
        rim = (53,127,237,249,245,240,223,233,232,236,
               230,251,226,229,188,192,71,189,5,174)
        for ring,(radius,keys) in enumerate([(1204,inner),(1720,outer),(2524,rim)]):
            for i,key in enumerate(keys):
                if not key: continue
                radians=math.tau*(i+0.5)/len(keys)
                normal=int(radians*2/math.pi+0.5)%4
                rho=radius + (round(355*math.sin(2*radians)**2) if ring==2 else 0)
                x,z=round(math.sin(radians)*rho),-round(math.cos(radians)*rho)
                n=normal if ring==0 else (normal+2)%4
                if key in FIXED:n=N
                self.add(key,x,z,n,'offshore' if ring==2 else 'island', (8 if ring==2 else 4)+2*(i%3))

    def causeways(self):
        # All intersections and transport landings are at wharf level.
        for a in (-1,1):
            self.street(0,0,a*RINGS[1],0,9)
            self.street(0,a*780,0,a*RINGS[1],9)
            self.street(a*770,0,a*770,a*382)
            for side in (-1,1):
                self.street(side*230,a*382,side*800,a*382)
                self.street(side*230,a*581,side*730,a*581)
                self.street(side*232,a*382,side*232,a*788)
            self.street(-232,a*786,232,a*786)
        self.street(-232,581,232,581)
        self.street(-232,-382,232,-382,8)
        self.street(-232,382,-150,382)
        self.street(150,382,232,382)
        self.street(0,0,0,213,10)
        self.street(-770,208,770,208)
        self.street(-770,-208,-158,-208)
        self.street(158,-208,770,-208)
        for a in (-1,1):
            self.street(a*151,208,a*151,382)
            self.street(a*235,-208,a*235,-382)
            self.street(a*116,-307,a*116,-382,7)
            self.street(a*361,208,a*361,382)

        for x in (-642,-442,-242,242,442,642):
            self.street(x,-208,x,208,8)
        for r in self.courts:
            x,z = r.plot['forecourt']
            if r.group in ('island','offshore'):
                target=RINGS[1 if r.group=='offshore' else 0]
                along=round(math.sqrt(target**2-(x if r.n%2==0 else z)**2))
                aim=along if (z if r.n%2==0 else x)>0 else -along
                X,Z=(x,aim) if r.n%2==0 else (aim,z)
                dx,dz=turn(0,-1,r.n)
                assert (X-x)*dx+(Z-z)*dz>=0,(r.number,x,z,X,Z)
                self.street(x,z,X,Z,8)
            elif r.group=='cape':
                self.street(x,z,x,0 if abs(z)<250 else (382 if abs(r.z)<600 else 581)*(1 if r.z>0 else -1))
            elif r.group=='exchange': self.street(x,z,x,208)
            elif r.group=='pier': self.street(x,z,r.x+(32 if r.n==E else -32),z,3)
            elif r.group=='breakwater':self.street(x,z,0,-382,10)
            elif r.group=='oreport':self.street(x,z,0,208,10)

    def output(self):
        plots = sorted((r.plot for r in self.courts),
                       key=lambda p:(('early','mid','late').index(p['stage']),p['id'],p['slotIndex']))
        return dict(schemaVersion=1,bounds=[-HALF,-HALF,HALF-1,HALF-1],aeBounds=[-64,-64,64,64],
                    aeForecourt=[0,8],plots=plots,workshops=[],streets=self.paths,
                    maxStructureHeight=max(p['size'][1]+p['elevation']+1 for p in plots)),dict(
                    schemaVersion=1,reservations=list(self.rows.values()),effectiveSharedIds=[])

    def check(self):
        assert self.copies == {k:r['copies'] for k,r in self.rows.items()},self.copies
        for i,r in enumerate(self.courts):
            p=r.plot
            assert max(map(abs,r.box)) < HALF-32, (r.number,r.box)
            assert p['elevation']+r.h+1<=319-SURFACE
            for t in self.courts[:i]:
                assert distance(r.box,t.box)>2,(r.number,t.number,r.box,t.box)
            for x,z,X,Z,h in self.paths:
                assert distance(boundary(p),(x-h,z-h,X+h,Z+h))>2,('road',r.number,boundary(p),(x,z,X,Z,h))
        gaps={}
        for cutoff,lim in [(95,215),(200,350),(300,600)]:
            big=[r for r in self.courts if max(r.w,r.h,r.d)>=cutoff]
            gap,k,j=min((distance(boundary(r.plot),boundary(t.plot)),r.number,t.number)
                        for i,r in enumerate(big) for t in big[:i])
            assert gap>=lim,(cutoff,gap,k,j)
            gaps[cutoff]=round(gap,1)
        return gaps

if __name__=='__main__':
    port=Port()
    print(Counter(r.group for r in port.courts),port.check())
