"""Orbital campus. Local +Z runs from the approach towards the rear of each stage."""
from collections import Counter
from pathlib import Path
import math
import sys

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / 'danfeng'))
from inventory import DATA, ORDER, HANGING, FIXED, inventory, verify_survey
from estate import Court, HALF, SIZE, N, E, S, W
from woodland.plan import place, boundary, distance, turn, FACES

PRESET = 'star_vault_v1'
SURFACE = -12
SEED = 20261229
RADIUS = 214
ORBITS = ((1450, 2680), (2050, 3900))


class Plan:
    def __init__(self):
        self.rows = inventory()
        self.count = Counter()
        self.courts = []
        self.paths = []
        self.halls = []
        self.add(51, 0, -480, S, 'forge', 12)
        self.add(1, 0, 385, N, 'mineral', 6)
        self.galleries()
        self.annexes()
        self.belts()
        self.skyways()

    def add(self, key, x, z, n, group, level=0):
        row = self.rows[key]
        slot = self.count[key]
        self.count[key] += 1
        assert slot < row['copies'] and (key not in FIXED or n == N), (key, n)
        w, h, d = row['size']
        margins = dict(hall=(24-w//2, 33-d//2, 26-d//2), east=(26-w//2, 34-d//2, 30-d//2),
                       forge=(61, 89, 56), mineral=(55, 83, 43), terrace=(26, 43, 24),
                       lunar=(51, 82, 42), solar=(54, 92, 44), zenith=(79, 124, 66))
        lift = HANGING.get(key, 0)
        if lift:
            level = 0
        plot = place(row, slot, x, z, n, group)
        dy = level + lift - plot['elevation']
        plot.update(elevation=level+lift, platformHeight=level, suspended=lift,
                    frontFacing=FACES[n], upwardsFacing='up')
        plot['controller'][1] += dy
        for m in plot.get('controllerMarkers', []):
            m['displayNameKey'] = 'block.' + m['id'].replace(':','.')
            m['controller'][1] += dy
            for j in (1, 4):
                m['bounds'][j] += dy
        r = Court(key, x, z, n, group, level, lift, w, d, h, *margins[group], plot)
        plot['courtBounds'] = list(r.rect(r.left-r.side, r.start-r.front, r.right+r.side, r.end+r.rear))
        plot['forecourt'] = list(r.at(0, r.start-r.front+6))
        self.courts.append(r)

    def galleries(self):
        # Each hall has its own garden spine and a clear view from the main boulevard.
        for cx, north, south in [
            (-420, [136]*10, [136,136,171,172,2,15,7,68,123,125]),
            (420, [41]*6+[42,42,43,44], [70,78,79,80,88,89,90,96,103,104]),
            (-642, [27]*10+[118,177], [197]*4+[198,198,185,186,243,244]),
            (642, [254,256,257,239,147,147,147,159,159,159], [152]*3+[213,218,220,225,225,225,255])]:
            for s, ids in [(-1, north), (1, south)]:
                self.halls.append((cx, s, len(ids)//2))
                for i, key in enumerate(ids):
                    self.add(key, cx + (-42 if i%2==0 else 42), s*(45+i//2*54),
                             E if i%2==0 else W, 'hall')
        for x,key in zip((-484,-420,-356,-292,292,356,420,484), (23,26,234,252,253,215,215,215)):
            self.add(key,x,394,N,'east')

    def annexes(self):
        for z, keys in [
            (-525, [45,48,128,98,210,126]), (-738, [12,67,46,49,92,92]),
            (567, [122,124,199,199,173,208]), (778, [6,3,11,91,93,94])]:
            for i,key in enumerate(keys):
                x=(350,539,728)[i%3] * (-1 if i<3 else 1)
                self.add(key,x,z,S if z<0 else N,'terrace',4)
        for s,keys in [(-1,[92,95,208,214,202,200]), (1,[150,190,231,235,238,193])]:
            for z,key in zip((-486,-293,-100,100,293,486),keys):
                self.add(key,934*s,z,E if s<0 else W,'terrace',4)
        for z,keys in [(-786,[132,224,194]),(592,[195,246,196]),(793,[224,227,224])]:
            for x,key in zip((-151,0,151),keys):
                self.add(key,x,z,S if z<0 else N,'terrace',4)

    def belts(self):
        # Each dot on the outer two orbits has a short direct walk to its own landing.
        inner = [(97,99,100,101), (133,121,129,130), (149,187,201,209), (137,73,72,69)]
        outer = [(50,52,54,55,247,176), (175,191,241,242,178,222),
                 (228,248,131,250,74,22), (24,4,14,13,47,0)]
        crown = [(53,127,237,249,245), (240,223,226,233,174),
                 (230,251,71,236,188), (232,192,5,229,189)]
        for n in range(4):
            for u,key in zip((-726,-240,240,726), inner[n]):
                self.add(key,*turn(u,-1190,n),n,'lunar',6)
            for u,key in zip((-1336,-803,-266,266,803,1336),outer[n]):
                if key:
                    self.add(key,*turn(u,-1728,n),(n+2)%4,'solar',8)
            for u,key in zip((-1820,-912,0,912,1820),crown[n]):
                # The four ends of the principal axes carry the eye far beyond the service loop.
                v=2478 if u else 2498
                self.add(key,*turn(u,-v,n),(n+2)%4,'zenith',12)

    def path(self,x,z,X,Z,width=7):
        assert x==X or z==Z
        self.paths.append([min(x,X), min(z,Z), max(x,X), max(z,Z), width])

    def skyways(self):
        for s in (-1,1):
            self.path(0,0,s*2050,0,10)
            self.path(0,0,0,s*274,10)
            self.path(0,s*915,0,s*2050,10)
            self.path(s*420,-369,s*420,332,9)
            self.path(s*642,-419,s*642,332,9)
            self.path(s*820,-916,s*820,916,8)
            self.path(s*250,-923,s*250,-352,7)
            self.path(s*222,329,s*222,920,7)
            self.path(0,s*916,s*820,s*916,8)
            self.path(s*250,-420,s*820,-420)
            self.path(s*250,-641,s*820,-641)
            self.path(s*222,469,s*820,469)
            self.path(s*222,676,s*820,676)
            self.path(s*250,-362,s*642,-362)
            self.path(s*222,332,s*820,332)
            self.path(s*132,219,s*222,219,7)
            self.path(s*222,219,s*222,329,7)
        self.path(-250,-685,250,-685)
        self.path(-222,516,222,516)
        self.path(-222,696,222,696)
        for court in self.courts:
            x,z=court.plot['forecourt']
            if court.group in ('lunar','solar','zenith'):
                radius,limit=ORBITS[int(court.group=='zenith')]
                along=min(radius, limit-abs(x if court.n%2==0 else z))
                target=along if (z if court.n%2==0 else x)>0 else -along
                X,Z=(x,target) if court.n%2==0 else (target,z)
                dx,dz=turn(0,-1,court.n)
                assert (X-x)*dx + (Z-z)*dz >= 0,(court.number,x,z,X,Z)
                self.path(x,z,X,Z,8)
            elif court.group=='hall':
                self.path(x,z,court.x+(42 if court.n==E else -42),z,4)
            elif court.group=='east':
                self.path(x,z,x,332,6)
            elif court.group=='terrace':
                if abs(court.x)==934:
                    self.path(x,z,820*(1 if court.x>0 else -1),z)
                else:
                    self.path(x,z,x,{-525:-420,-738:-641,-786:-685,567:469,778:676,592:516,793:696}[court.z])
            elif court.group=='forge':
                self.path(x,z,0,-264,10)
            elif court.group=='mineral':
                self.path(x,z,0,218,10)

    def output(self):
        plots = sorted((r.plot for r in self.courts),
                       key=lambda p:(('early','mid','late').index(p['stage']),p['id'],p['slotIndex']))
        return dict(schemaVersion=1,bounds=[-HALF,-HALF,HALF-1,HALF-1],aeBounds=[-64,-64,64,64],
                    aeForecourt=[0,8],plots=plots,workshops=[],streets=self.paths,
                    maxStructureHeight=max(p['size'][1]+p['elevation']+1 for p in plots)),dict(
                    schemaVersion=1,reservations=list(self.rows.values()),effectiveSharedIds=[])

    def check(self):
        assert self.count == {k:r['copies'] for k,r in self.rows.items()}
        assert len(self.courts)==196 and len(self.rows)==150
        for i,r in enumerate(self.courts):
            assert max(map(abs,r.box))<HALF-32 and r.plot['elevation']+r.h+1<=319-SURFACE, (r.number,r.box)
            for t in self.courts[:i]:
                assert distance(r.box,t.box)>2,(r.number,t.number,r.box,t.box)
            for x,z,X,Z,h in self.paths:
                assert distance(boundary(r.plot),(x-h,z-h,X+h,Z+h))>2,('road',r.number,boundary(r.plot),(x,z,X,Z,h))
        result={}
        for cutoff,minimum in [(95,300),(200,480),(300,1200)]:
            big=[r for r in self.courts if max(r.w,r.h,r.d)>=cutoff]
            gap,k,j=min((distance(boundary(r.plot),boundary(t.plot)),r.number,t.number)
                        for i,r in enumerate(big) for t in big[:i])
            assert gap>=minimum,(cutoff,gap,k,j)
            result[cutoff]=round(gap,1)
        return result

if __name__=='__main__':
    p=Plan()
    print(p.check())
