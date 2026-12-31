"""Validate Danfeng's map and ornament assets. No read/write access to worlds."""
from collections import Counter
import argparse
import hashlib
import json
from pathlib import Path
import cv2
import numpy as np

from inventory import DATA, ORDER, PRESET, verify_survey
from ornaments import models
from estate import Estate, HALF, SIZE, SEED, SURFACE, boundary, turn
from works import Land, Pen, state, patch
from landscape import avenues, furnishing, highlands
from capital import capital
from courts import precincts


def draw(e):
    land=Land()
    p=Pen(land)
    lane=avenues(p,e)
    precincts(p,e)
    capital(p,e)
    furnishing(p,e,lane)
    highlands(land,lane)
    return land


def shapes(land):
    for inst in land.instances:
        ox,oy,oz=inst['x'],inst['y'],inst['z']
        n=inst['rotation']//90
        for shape in land.templates[inst['template']]:
            a,y,b,c,Y,d=shape['bounds']
            a,b=turn(a,b,n)
            c,d=turn(c,d,n)
            yield (min(a,c)+ox,y+oy,min(b,d)+oz,max(a,c)+ox,Y+oy,max(b,d)+oz),shape['material'],inst['template']
    for shape in land.shapes:
        yield tuple(shape['bounds']),shape['material'],'direct'


def overlaps(box,other):
    return all(box[i]<=other[i+3] and other[i]<=box[i+3] for i in range(3))


def approaches(e):
    """Three-wide routes from each landing to its upper terrace, crossing
    *both* bridges at the north pond. The point of a hanging site is the lip."""
    routes=[]
    for r in e.courts:
        x,z=r.plot['forecourt']
        u,start=turn(x-r.x,z-r.z,(-r.n)%4)
        end=r.start-(8 if r.lift else 2)
        if r.group=='sanctum':
            # The two side bridges meet on the wide landing below the main stairs.
            for sign in (-1,1):
                routes.extend([(r,[(x,-v) for v in range(91,96)],0) for x in (-1,0,1)])
                for d in (-1,0,1):
                    routes.append((r,[(sign*q,-95+d) for q in range(78)],0))
                    routes.append((r,[(sign*77+d,-v) for v in range(95,160)],0))
                    routes.append((r,[(sign*q,-159+d) for q in range(78)],0))
            start=159-313
        for dx in (-1,0,1):
            routes.append((r,[r.at(u+dx,v) for v in range(start,end+1)],r.level))
    return routes


def walkups(land,routes,overlay):
    issues=[]
    for r,points,level in routes:
        previous=0
        for x,z in points:
            mat,below,above,habitat,col=land.profile_names[land.grid[z+HALF,x+HALF]]
            column={0:mat,**dict(enumerate(above,1))}
            column.update(overlay[x,z])
            solid=max((k for k,v in column.items() if k<=previous+1 and v not in ('air','litter')),default=-10)
            if (solid<previous or solid>level or column[solid] in ('water','spill','lily','lotus')
                or (solid>previous and column[solid]!='stair'+str((2+r.n)%4))
                or any(column.get(solid+k,'air') not in ('air','litter') for k in (1,2,3))):
                issues.append((r.number,x,z,previous,solid,level,column))
                break
            previous=solid
        else:
            if previous!=level:issues.append((r.number,'expected',level,'got',previous))
    assert not issues,(len(issues),issues[:4])


def margins(e,land,report):
    """Conservative bounds on both geometry and routes: no relying on a hollow
    ellipsoid, diagonal steps, plants as solid support or walking on water."""
    occupied={}
    controls=set()
    frames=[]
    modules=Counter()
    errors=[]
    def reserve(box,name):
        frames.append(box)
        for x in range(box[0]//32,box[3]//32+1):
            for z in range(box[2]//32,box[5]//32+1):
                occupied.setdefault((x,z),[]).append((box,name))
    height=np.array([len(q['above']) for q in land.profiles],dtype='u1')
    dry=np.array([k[0] not in ('water','spill','air') for k in land.profile_names])
    arrival=np.array([k[0] not in ('water','air') and not k[2] and k[3]<0 for k in land.profile_names])
    arrivals=[(0,8,0)]
    for r in e.courts:
        p=r.plot
        x,z,X,Z=boundary(p)
        y=p['elevation']
        h=y+r.h
        box=(x-1,y+1,z-1,X+1,h+1,Z+1)
        reserve(box,r.number)
        view=patch(land.grid,x-1,z-1,X+1,Z+1)
        if not r.lift:
            if not (dry[view].all() and (height[view]==y).all() and
                    all(land.profiles[k]['habitat']==-1 for k in np.unique(view))):
                errors.append(('footing',r.number,np.unique(view),y))
        else:
            if not (height[view]<=r.lift).all() or dry[view].any():errors.append(('pool',r.number))
        for marker in (p,*p.get('controllerMarkers',[])):
            pos=tuple(marker['controller'])
            assert pos not in controls and all(lo<=v<=hi for lo,v,hi in zip(box[:3],pos,box[3:])),(marker['id'],pos,box)
            controls.add(pos)
            if marker!=p:
                a=marker['bounds']
                assert all(box[i]<a[i]<=a[i+3]<box[i+3] for i in (0,2)) and y<a[1]<=a[4]<=h,(a,box)
                modules[marker['id']]+=1
        arrivals.append((*p['forecourt'],r.number))
    assert modules=={m:n for code,(m,n) in ORDER.items() if code.startswith('F')}
    assert len(controls)==436
    assert len({(x,z) for x,z,_ in arrivals})==197
    for x,z,n in arrivals:
        if not arrival[patch(land.grid,x-1,z-1,x+1,z+1)].all():errors.append(('arrival',n,x,z))
        reserve((x-1,1,z-1,x+1,4,z+1),'entry'+str(n))
    free=(dry[land.grid]&(height[land.grid]==0)).astype('u1')
    for r in e.courts:
        patch(free,*boundary(r.plot))[:]=0
    for x,z,species in land.trees:
        assert 4<=x<SIZE-4 and 4<=z<SIZE-4 and land.profiles[land.grid[z,x]]['habitat']>=0
        u,v,h=x-HALF,z-HALF,int(height[land.grid[z,x]])
        check=(u-4,h+1,v-4,u+4,h+18,v+4)
        for a in range((u-4)//32,(u+4)//32+1):
            for b in range((v-4)//32,(v+4)//32+1):
                for box,n in occupied.get((a,b),()):
                    if overlaps(box,check):errors.append(('tree',n,check))
        free[z-1:z+2,x-1:x+2]=0
    routes=approaches(e)
    overlay={pt:{} for r,path,h in routes for pt in path}
    cells={}
    for x,z in overlay:cells.setdefault((x//32,z//32),[]).append((x,z))
    refs=count=0
    for check,k,source in shapes(land):
        x,y,z,X,Y,Z=check
        assert -HALF<=x<=X<HALF and -HALF<=z<=Z<HALF and -11<y<=Y<=319-SURFACE,check
        refs+=(X//16-x//16+1)*(Z//16-z//16+1)
        count+=1
        if y<=2 and Y>=1 and k!='air' or k=='air' and y<=0<=Y:
            patch(free,x,z,X,Z)[:]=0
        if Y<1:continue
        for a in range(x//32,X//32+1):
            for b in range(z//32,Z//32+1):
                for u,v in cells.get((a,b),()):
                    if x<=u<=X and z<=v<=Z:
                        overlay[u,v].update(dict.fromkeys(range(max(1,y),Y+1),k))
                for box,n in occupied.get((a,b),()):
                    if overlaps(box,check):
                        errors.append((source,k,n,check,box))
    assert refs<=1000000,refs
    cv2.floodFill(free,None,(HALF,HALF+8),2,flags=4)
    missing=[(n,x,z) for x,z,n in arrivals if free[z+HALF,x+HALF]!=2]
    if missing:errors.append(('unreachable',missing))
    report.update(controls=len(controls),moduleCounts=dict(modules),arrivals=len(arrivals),walkable=len(arrivals)-len(missing),
                  shapes=count,tileReferences=refs,profiles=len(land.profiles))
    if errors:
        print(len(errors),'violations:',*errors[:10],errors[-1],sep='\n')
        raise ValueError('Danfeng clearance or route error')
    walkups(land,routes,overlay)
    report.update(approachPlots=len({(r.x,r.z) for r,path,h in routes}),approachColumns=len(overlay))


def artifacts(e,land):
    plan,catalog=e.output()
    leaves=['leaf0','leaf1','leaf2','pine','oakleaf','leaf3']
    ground=dict(resource='/data/gtl_enhancedcore/worldgen/'+PRESET+'.ground.gz',seed=SEED,profiles=land.profiles,
                treeLeaves=[state(k) for k in leaves])
    architecture=dict(schemaVersion=1,authoritativeSurface=True,physicalSigns=False,groundMap=ground,scene=land.scene())
    result={}
    for suffix,content in [('layout',plan),('machines',catalog),('architecture',architecture)]:
        result[PRESET+'_'+suffix+'.json']=(json.dumps(content,ensure_ascii=False,separators=(',',':'))+'\n').encode()
    result[PRESET+'.ground.gz']=land.encode()
    return result


def main():
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--write',action='store_true',help='Write Danfeng map, lotus and fallen-leaf assets after validation')
    parser.add_argument('--survey',type=Path,help='Optional fresh in-game measurement directory')
    parser.add_argument('--receipt',type=Path)
    args=parser.parse_args()
    e=Estate()
    if args.survey:verify_survey(e.rows,args.survey)
    report=dict(gaps=e.check(),groups=dict(Counter(r.group for r in e.courts)),preset=PRESET,
                machineKinds=len(e.rows),plots=len(e.courts),suspended=sum(1 for r in e.courts if r.lift),
                width=SIZE,maxHeight=e.output()[0]['maxStructureHeight'])
    land=draw(e)
    report.update(land.features)
    margins(e,land,report)
    result=artifacts(e,land)
    report['resources']={name:{'sha256':hashlib.sha256(data).hexdigest(),'bytes':len(data)} for name,data in result.items()}
    for dest,data in [*((DATA/name,data) for name,data in result.items()),*models()]:
        if args.write:
            if not dest.exists() or dest.read_bytes()!=data:dest.write_bytes(data)
        assert dest.read_bytes()==data, str(dest)+' differs: review and regenerate with --write'
    if args.receipt:args.receipt.write_text(json.dumps(report,ensure_ascii=False,indent=2)+'\n',encoding='utf8')
    print({k:v for k,v in report.items() if k not in ('resources','moduleCounts')})


if __name__=='__main__': main()
