"""Generate the park with Python 3.12, numpy and OpenCV. Only --survey updates the captured input."""
import argparse
import json
from pathlib import Path

import cv2
import numpy as np

from plan import HERE, HALF, WORLDGEN, PRESET, catalog, layout, validate, boundary
from terrain import Land
from parts import Scene
from hub import hub, shared
from gardens import machines, trails


def encode(data):
    return (json.dumps(data,ensure_ascii=False,separators=(',',':'))+'\n').encode('utf-8')


def check_plan(land, plan):
    # All plot footprints are blocked for this check. The player should reach every entrance by surface paths.
    lookup = np.asarray([c['surface']!='minecraft:water' and c['habitat']==-1 and not c['above']
                         for c in land.profiles],dtype=np.uint8)
    walk=lookup[land.floor]
    for p in plan['plots']:
        x,z,xx,zz=boundary(p)
        walk[z+HALF:zz+HALF+1,x+HALF:xx+HALF+1]=0
        profile=land.profiles[land.ground(*p['forecourt'])]
        assert not profile['above'] and profile['habitat']==-1 and profile['surface']!='minecraft:water'
    cv2.floodFill(walk,None,(HALF,HALF+3),2,flags=4)
    missed = [(p['id'],p['forecourt']) for p in plan['plots'] if walk[p['forecourt'][1]+HALF,p['forecourt'][0]+HALF]!=2]
    assert not missed, missed
    assert all(walk[z+HALF,x+HALF]==2 for x in (-152,152) for z in (-219,85))


def generate(survey):
    data = catalog(survey)
    plan = layout(data)
    metrics = validate(plan)
    land = Land(plan, data)
    land.landscape()
    scene = Scene(land)
    hub(scene)
    shared(scene)
    machines(scene)
    trails(scene)
    check_plan(land,plan)
    land.plant()
    metrics.update(trees=len(land.trees),profiles=len(land.profiles),instances=len(scene.instances),
                   types=len(data['reservations']),modelTypes=sum('model' in row for row in data['reservations']),
                   waterCells=int(np.bincount(land.floor.ravel(),minlength=len(land.profiles))[np.array([p['surface']=='minecraft:water' for p in land.profiles])].sum()))
    print(metrics,flush=True)
    return {f'{PRESET}_machines.json':encode(data), f'{PRESET}_layout.json':encode(plan),
            f'{PRESET}_architecture.json':encode(scene.architecture()), f'{PRESET}.ground.gz':land.encode()}


def main():
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--check',action='store_true')
    parser.add_argument('--survey',type=Path,help='survey.json from NaturalWoodlandSurvey')
    parser.add_argument('--output',type=Path,default=WORLDGEN)
    args=parser.parse_args()
    fixture=HERE/'survey.json'
    survey=json.loads((args.survey or fixture).read_text('utf-8'))
    result=generate(survey)
    if args.survey and not args.check:
        fixture.write_text('{\n'+',\n'.join('  '+json.dumps(k)+': '+json.dumps(v,ensure_ascii=False,sort_keys=True,
                           separators=(',',':')) for k,v in sorted(survey.items()))+'\n}\n','utf-8',newline='\n')
    for name,content in result.items():
        file=args.output/name
        if args.check:
            if file.read_bytes()!=content: raise SystemExit(f'Out of date: {name}')
        else:
            file.parent.mkdir(parents=True,exist_ok=True)
            file.write_bytes(content)
        print(name, len(content))


if __name__=='__main__':
    main()
