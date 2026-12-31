"""Copper Canyon • machine wards, carrier roads and rotation of the measured envelopes."""
from collections import Counter
from pathlib import Path
import sys

TOOLS = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(TOOLS / 'tidal_harbor'))
sys.path.insert(0, str(TOOLS / 'danfeng'))
from inventory import DATA, ORDER, HANGING, FIXED, inventory, verify_survey
from estate import N, E, S, W, SIZE, HALF, SURFACE, Court
from woodland.plan import FACES, place, boundary, turn, distance

ID = 'copper_canyon_v1'
SEED = 2912957


class City:
    def __init__(self):
        self.rows = inventory()
        self.counts = Counter()
        self.courts = []
        self.paths = []
        self.add(51, 0, -437, S, 'crucible', 13)
        self.add(1, 0, 326, N, 'quarry', 7)
        self.foundries()
        self.hillside()
        self.frontier()
        self.routes()

    def add(self, key, x, z, n, group, level):
        row = self.rows[key]
        slot = self.counts[key]
        self.counts[key] += 1
        assert slot < row['copies'] and (key not in FIXED or n == N), (key,slot,n)
        w,h,d = row['size']
        lift = HANGING.get(key,0)
        if lift: level = 0
        plot = place(row, slot, x, z, n, group)
        dy = level + lift - plot['elevation']
        plot.update(elevation=level+lift, platformHeight=level, suspended=lift,
                    frontFacing=FACES[n], upwardsFacing='up')
        plot['controller'][1] += dy
        for marker in plot.get('controllerMarkers',[]):
            marker['displayNameKey'] = 'block.'+marker['id'].replace(':','.')
            marker['controller'][1] += dy
            for j in (1,4): marker['bounds'][j] += dy
        edges = dict(market=(29-w//2,29-d//2,20-d//2),mill=(42-w//2,40-d//2,25-d//2),
                     crucible=(61,94,45),quarry=(60,80,48),step=(29,48,27),
                     bluff=(46,73,39),mesa=(58,85,48),summit=(88,113,66))
        r = Court(key,x,z,n,group,level,lift,w,d,h,*edges[group],plot)
        plot['courtBounds'] = list(r.rect(r.left-r.side,r.start-r.front,r.right+r.side,r.end+r.rear))
        plot['forecourt'] = list(r.at(0,r.start-r.front+6))
        self.courts.append(r)

    def road(self,x,z,X,Z,w=7):
        assert x==X or z==Z
        self.paths.append([min(x,X),min(z,Z),max(x,X),max(z,Z),w])

    def foundries(self):
        # Early steam and electric workshops share the long east-west vista.
        # Each avenue has an unobstructed carriageway between its two shopfronts.
        for side,z,keys in [
            (-1,0,[136]*12+[171,172]),
            (1,0,[41]*6+[42,42,43,44,70,78,79,80]),
            (-1,-161,[27]*10+[2,15,7,68]),
            (1,-161,[197]*4+[198]*2+[185,186,88,89,90,96,103,104]),
            (-1,161,[123,125,147,147,147,159,159,159,152,152,152,118,177]),
            (1,161,[243,244,254,256,257,239,213,218,220,225,225,225,255])]:
            for j,k in enumerate(keys):
                x=side*(234+90*(j//2))
                sign=1 if j%2 else -1
                self.add(k,x,z+sign*39,N if sign==1 else S,'market',0)
        for x,k in zip((-757,-586,-415,-244,244,415,586,757),(215,215,215,23,26,234,252,253)):
            self.add(k,x,291,N,'mill',2)

    def hillside(self):
        # Distinct, broad forecourts for the medium-sized workshops.
        for z,ks in [(-335,[11,3,6,91,93,94]),(-545,[49,46,12,92,92,92]),
                     (-805,[45,48,128,67,95,98,126,210,214]),
                     (430,[199,124,122,199,173,208]),
                     (643,[224,224,202,132,246,194,200,150,208]),
                     (846,[224,227,190,235,231,238,195,196,193])]:
            xs=(-725,-520,-315,315,520,725) if len(ks)==6 else range(-800,801,200)
            for j,(x,k) in enumerate(zip(xs,ks,strict=True)):
                self.add(k,x,z,S if z<0 else N,'step',(4,8,6)[(j+abs(z))%3])

    def frontier(self):
        # Three staggered rows on each side of the plateau. Entries look back
        # down the slope towards the connecting roads. Long roofs alternate
        # with open sky, and the largest fields never meet at a corner.
        bands=[
            ('bluff',[-761,-258,258,761],
             [[97,99,100,101],[149,187,201,209],[133,121,129,130],[137,73,72,69]],
             [1214,1175,1248,1198], [6,11,9,7]),
            ('mesa',[-1330,-790,-260,260,790,1330],
             [[50,52,54,55,247,176],[175,191,241,242,178,222],
              [228,248,131,250,74,22],[24,4,14,13,47]],
             [1780,1701,1765,1728,1814,1755], [16,8,12,16,12,8]),
            ('summit',[-1830,-937,0,937,1830],
             [[127,53,223,245,249],[240,237,233,71,192],
              [236,230,251,226,229],[188,5,174,232,189]],
             [2376,2446,2410,2357,2450],[12,18,22,16,20])]
        for group,line,keys,depths,levels in bands:
            for side,ks in enumerate(keys):
                lane=line if len(ks)==len(line) else [-1260,-665,0,665,1260]
                for j,(u,k) in enumerate(zip(lane,ks,strict=True)):
                    i=(j+side)%len(depths)
                    x,z=turn(u,-depths[i],side)
                    self.add(k,x,z,(side+2)%4,group,levels[i])

    def routes(self):
        self.road(-944,0,944,0,10)
        self.road(0,-245,0,190,10)
        for a in (-1,1):
            for z in (-161,161): self.road(184*a,z,944*a,z,8)
            for x in (184,459,819):
                self.road(a*x,-161,a*x,161,6)
            for z in (-238,-441,237,338):
                self.road((236 if z<0 else 170)*a,z,944*a,z,7)
            self.road(a*875,-695,a*875,747)
            self.road(a*236,-695,a*236,-238,6)
            self.road(a*279,-238,a*279,-161)
            self.road(a*170,161,a*170,537)
        for z in (-684,535,746):self.road(-944,z,944,z,8)
        for k in (944,1460,2060):
            for a in (-k,k):
                self.road(-k,a,k,a,10)
                self.road(a,-k,a,k,10)
        for n in range(4):
            for u in (-985,0,985):
                self.road(*turn(u,-944,n),*turn(u,-1460,n),9)
            for u in (-1035,322 if n==W else 0,1035):
                self.road(*turn(u,-1460,n),*turn(u,-2060,n),9)
        for r in self.courts:
            x,z=r.plot['forecourt']
            if r.group in ('crucible','quarry'):continue
            if r.group in ('bluff','mesa','summit'):
                n=(r.n+2)%4
                u,_=turn(x,z,-n)
                k={'bluff':944,'mesa':1460,'summit':2060}[r.group]
                self.road(x,z,*turn(u,-k,n),8)
            elif r.group=='market':self.road(x,z,x,round(z/161)*161,4)
            elif r.group=='mill':self.road(x,z,x,237,5)
            else:
                road={-335:-238,-545:-441,-805:-684,430:338,643:535,846:746}[r.z]
                self.road(x,z,x,road,6)

    def check(self):
        assert self.counts == {k:r['copies'] for k,r in self.rows.items()}
        clashes=[]
        for i,r in enumerate(self.courts):
            if max(map(abs,r.box))>=HALF-32:clashes.append(('edge',r.number,r.box))
            assert r.plot['elevation']+r.h+1<=319-SURFACE
            for t in self.courts[:i]:
                if distance(r.box,t.box)<3:clashes.append(('near',r.number,t.number,r.box,t.box))
            for x,z,X,Z,h in self.paths:
                if distance(boundary(r.plot),(x-h,z-h,X+h,Z+h))<=2:
                    clashes.append(('street',r.number,boundary(r.plot),(x,z,X,Z,h)))
        gaps={}
        for cutoff,minimum in [(95,220),(200,410),(300,1100)]:
            big=[r for r in self.courts if max(r.w,r.h,r.d)>=cutoff]
            gap,k,j=min((distance(boundary(r.plot),boundary(t.plot)),r.number,t.number)
                        for i,r in enumerate(big) for t in big[:i])
            gaps[cutoff]=round(gap,1)
            if gap<minimum:clashes.append(('gap',cutoff,k,j,gap))
        if clashes:
            for clash in clashes[:25]:print(clash)
            raise ValueError(f'{len(clashes)} placement conflicts')
        return gaps

    def output(self):
        plots = sorted((r.plot for r in self.courts),
                       key=lambda p:(('early','mid','late').index(p['stage']),p['id'],p['slotIndex']))
        return dict(schemaVersion=1,bounds=[-HALF,-HALF,HALF-1,HALF-1],aeBounds=[-64,-64,64,64],
                    aeForecourt=[0,8],plots=plots,workshops=[],streets=self.paths,
                    maxStructureHeight=max(p['size'][1]+p['elevation']+1 for p in plots)),dict(
                    schemaVersion=1,reservations=list(self.rows.values()),effectiveSharedIds=[])

if __name__=='__main__':
    e=City()
    print(len(e.courts),e.check())
