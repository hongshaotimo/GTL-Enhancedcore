"""Build or compare Star Vault's four isolated worldgen files and its decoration models."""
from collections import Counter,defaultdict
import argparse
import hashlib
import json
from pathlib import Path

import cv2
import numpy as np
from skyplan import DATA, ORDER, Plan, PRESET, HALF, SIZE, SEED, SURFACE, boundary, turn, verify_survey
from sky import Vault, Pen, streets, beams, balustrades, patch, cloud_banks
from instruments import models
from docks import docks
from zenith import zenith
from generate import shapes, overlaps


def earthbore(e):
    """TE-1 has one fixed contact with no placeable preview candidate."""
    site, = (r for r in e.courts if r.plot['id']=='gtladditions:titan_crip_earthbore')
    cx,cy,cz=site.plot['controller']
    # In its native right-to-left, up, back-to-front lattice @=(102,2,98), F=(62,0,47).
    dx,dz=turn(102-62,98-47,site.n)
    x,y,z=cx+dx,cy-2,cz+dz
    a,b,A,B=boundary(site.plot)
    assert not site.lift and site.level+1==y and a<=x-6<=x+6<=A and b<=z-6<=z+6<=B
    return site.number,(x,y,z)


def drill_rose(land,contact):
    """One bedrock pin at the centre of a flush, gold and lapis compass."""
    x,y,z=contact
    pen=Pen(land,x,z,base=y-1)
    for i in range(-6,7):
        for j in range(-6,7):
            radius=i*i+j*j
            if radius<=22:
                k='navy' if radius<=2 or radius>=17 else 'brass' if radius<=5 else 'azure'
                if i*j==0 and radius==16:k='opal'
            elif i*j==0:
                k='brass' if radius==25 else 'opal'
            else:
                continue
            pen.box(k,i,0,j)
    pen.box('drillContact',0,1,0)


def terrain(e):
    land=Vault()
    p=Pen(land)
    streets(p,e)
    docks(p,e)
    zenith(p)
    cloud_banks(p)
    beams(p,e)
    balustrades(p)
    land.complete()
    drill_rose(land,earthbore(e)[1])
    return land


def verify(e,t,report):
    protected=defaultdict(list)
    issues=[]
    def reserve(box,k):
        for i in range(box[0]//32,box[3]//32+1):
            for j in range(box[2]//32,box[5]//32+1):
                protected[i,j].append((box,k))
    heights=np.array([len(q['above']) for q in t.profiles])
    wet=t.shore()
    clear=np.array([mat not in ('water','air') and not above and habitat<0 for mat,below,above,habitat,_ in t.profile_names])
    free=clear[t.grid].astype('u1')
    controls=set()
    modules=Counter()
    arrivals=[(0,8,0)]
    paths={}
    for r in e.courts:
        x,z,X,Z=boundary(r.plot)
        y=r.plot['elevation']
        b=(x-1,y+1,z-1,X+1,y+r.h+1,Z+1)
        reserve(b,r.number)
        patch(free,x,z,X,Z)[:]=0
        land=patch(t.grid,x-1,z-1,X+1,Z+1)
        if r.lift:
            assert patch(wet,x-1,z-1,X+1,Z+1).all() and heights[land].max()<=r.lift
        else:
            if not (heights[land]==y).all() or patch(wet,x-1,z-1,X+1,Z+1).any():
                issues.append(('support',r.number,r.group, y,np.unique(heights[land])))
            for j in np.unique(land):
                if any(k in ('air','water','starlily','iris','azalea','cap') for k in t.profile_names[j][2]):
                    issues.append(('platform',r.number,t.profile_names[j]))
        for marker in [r.plot,*r.plot.get('controllerMarkers',[])]:
            pos=tuple(marker['controller'])
            assert pos not in controls and all(lo<=v<=hi for lo,v,hi in zip(b[:3],pos,b[3:])), (pos,b)
            controls.add(pos)
            if 'bounds' in marker:
                a=marker['bounds']
                assert all(b[i]<a[i]<=a[i+3]<b[i+3] for i in (0,2)) and y<a[1]<=a[4]<=y+r.h
                modules[marker['id']]+=1
        x,z=r.plot['forecourt']
        arrivals.append((x,z,r.number))
        _,v=turn(x-r.x,z-r.z,-r.n)
        for dx in (-1,0,1):
            paths[r.number,r.x,r.z,dx]=([r.at(dx,j) for j in range(v,r.start-(7 if r.lift else 1))],r)
    assert modules=={mid:n for k,(mid,n) in ORDER.items() if k[0]=='F'}
    assert len(controls)==436 and len(set((x,z) for x,z,n in arrivals))==197
    for x,z,n in arrivals:
        if not patch(free,x-1,z-1,x+1,z+1).all():issues.append(('arrival',n,x,z))
        reserve((x-1,1,z-1,x+1,4,z+1),'entry'+str(n))
    reserve((-64,1,-64,64,319-SURFACE,64),'AE')
    overlay={pt:{} for route,r in paths.values() for pt in route}
    lookup=defaultdict(list)
    for x,z in overlay:lookup[x//32,z//32].append((x,z))
    count=refs=contacts=0
    drill,contact=earthbore(e)
    for check,k,source in shapes(t):
        x,y,z,X,Y,Z=check
        assert -HALF<=x<=X<HALF and -HALF<=z<=Z<HALF and -64-SURFACE<y<=Y<=319-SURFACE,check
        refs+=(X//16-x//16+1)*(Z//16-z//16+1)
        count+=1
        if k=='drillContact':
            assert check==contact*2 and source=='direct'
            contacts+=1
        if (y<=2 and Y>0) or (y<=0<=Y and k=='air'):
            patch(free,x,z,X,Z)[:]=0
        if Y<1:continue
        for i in range(x//32,X//32+1):
            for j in range(z//32,Z//32+1):
                for box,n in protected.get((i,j),()):
                    if overlaps(check,box) and not (n==drill and k=='drillContact' and check==contact*2):
                        issues.append((source,k,n,check,box))
                for a,b in lookup.get((i,j),()):
                    if x<=a<=X and z<=b<=Z:overlay[a,b].update(dict.fromkeys(range(max(1,y),Y+1),k))
    assert contacts==1
    report['earthboreContact']=contact
    assert refs<1000000, refs
    cv2.floodFill(free,None,(HALF,HALF+8),2,flags=4)
    missing=[(n,x,z) for x,z,n in arrivals if free[z+HALF,x+HALF]!=2]
    for route,r in paths.values():
        h=0
        for x,z in route:
            key,_,above,_,_=t.profile_names[t.grid[z+HALF,x+HALF]]
            col={0:key,**dict(enumerate(above,1))}
            col.update(overlay[x,z])
            top=max((j for j,k in col.items() if k!='air'),default=-1)
            if top<h or top>r.level or top-h>1 or key in ('air','water') or (top==h+1 and col[top]!='tread'+str((r.n+2)%4)):
                issues.append(('approach',r.number,x,z,h,top,col))
                break
            h=top
        else:
            if h!=r.level:issues.append(('landing',r.number,h,r.level))
    report.update(controls=len(controls),moduleKinds=len(modules),moduleMarkers=sum(modules.values()),
                  walkable=len(arrivals)-len(missing),approachColumns=len(overlay),shapes=count,
                  tileReferences=refs,profiles=len(t.profiles),waterColumns=int(wet.sum()))
    if issues or missing:
        print(report)
        print('issues',len(issues),Counter(str(a[0]) for a in issues))
        print('unreachable',len(missing),missing[:15])
        for item in issues[:16]:print(item)
        raise ValueError('Clearance or site access failed')


def build(e,t):
    plan,catalog=e.output()
    assert catalog==json.loads((DATA/'tidal_harbor_v1_machines.json').read_bytes())
    architecture=dict(schemaVersion=1,authoritativeSurface=True,physicalSigns=False,groundMap=dict(
        resource='/data/gtl_enhancedcore/worldgen/'+PRESET+'.ground.gz',seed=SEED,profiles=t.profiles),
        scene=t.scene())
    for suffix,content in [('layout',plan),('machines',catalog),('architecture',architecture)]:
        yield DATA/(PRESET+'_'+suffix+'.json'),(json.dumps(content,ensure_ascii=False,separators=(',',':'))+'\n').encode()
    yield DATA/(PRESET+'.ground.gz'),t.encode()
    yield from models()


def main():
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--write',action='store_true')
    parser.add_argument('--survey',type=Path)
    parser.add_argument('--receipt',type=Path)
    args=parser.parse_args()
    e=Plan()
    if args.survey:verify_survey(e.rows,args.survey)
    report=dict(preset=PRESET,gaps=e.check(),width=SIZE,stages=dict(Counter(r.group for r in e.courts)),
                kinds=len(e.rows),plots=len(e.courts),suspended=sum(r.lift>0 for r in e.courts),
                maxHeight=e.output()[0]['maxStructureHeight'])
    t=terrain(e)
    report.update(t.features)
    verify(e,t,report)
    print(report)
    report['assets']={}
    for file,blob in build(e,t):
        if args.write:
            file.parent.mkdir(parents=True,exist_ok=True)
            if not file.exists() or file.read_bytes()!=blob:file.write_bytes(blob)
        assert file.read_bytes()==blob,file
        # A blockstate and its block model can share a filename.
        resource=file.relative_to(DATA.parents[2]).as_posix()
        assert resource not in report['assets'], resource
        report['assets'][resource]=[len(blob),hashlib.sha256(blob).hexdigest()]
    if args.receipt:args.receipt.write_text(json.dumps(report,ensure_ascii=False,indent=2)+'\n',encoding='utf8')

if __name__=='__main__':main()
