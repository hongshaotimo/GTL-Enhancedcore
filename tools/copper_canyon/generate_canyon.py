"""Build and verify the independent Copper Canyon preset and its landscape blocks."""
import argparse
from collections import Counter
import hashlib
import json
from pathlib import Path

from wards import DATA, ID, SIZE, SEED, City, boundary, turn, verify_survey
# Load the common clearance, entry and grade checks before registering our palette.
from harbor import verify
from strata import Canyon, Pen, approaches, desert, state, strata
from workshops import yards
from gardens import streetlife
from heart import heart
from craft import models
from works import material


def earthbore_socket(city, land):
    """TE-1 requires one existing bedrock contact. Its drill point is off-centre."""
    court, = (r for r in city.courts if r.plot['id'] == 'gtladditions:titan_crip_earthbore')
    cx, cy, cz = court.plot['controller']
    # Installed 125 x 131 x 100 pattern, in file order (right-to-left, up, back-to-front).
    # Controller @ = (102, 2, 98), sole site F = (62, 0, 47).
    dx, dz = turn(102 - 62, 98 - 47, court.n)
    x, y, z = cx + dx, cy - 2, cz + dz
    a, b, A, B = boundary(court.plot)
    assert a <= x-4 <= x+4 <= A and b <= z-4 <= z+4 <= B
    assert court.lift == 0 and y == court.level+1 and (x, z) != (cx, cz)
    # A flush copper ferrule makes the contact easy to spot in the empty courtyard.
    pen = Pen(land, x, z, base=court.level)
    for u in range(-4, 5):
        for v in range(-4, 5):
            d = u*u + v*v
            if d <= 18:
                key = 'gunmetal' if d <= 2 or d > 13 else 'patina' if d <= 5 else 'copper'
                pen.box(key, u, 0, v)
    return x, y, z


def terrain(city):
    land=Canyon()
    p=Pen(land)
    strata(land)
    approaches(p,city)
    yards(p,city)
    heart(p)
    streetlife(p,city)
    desert(land)
    return land


def build(city,t):
    plan,catalog=city.output()
    assert catalog==json.loads((DATA/'danfeng_terraces_v1_machines.json').read_bytes())
    assert catalog==json.loads((DATA/'tidal_harbor_v1_machines.json').read_bytes())
    foliage=['leafy','oakleaf','leaflime','pine','leafgold','pink']
    architecture=dict(schemaVersion=1,authoritativeSurface=True,physicalSigns=False,groundMap=dict(
        resource='/data/gtl_enhancedcore/worldgen/'+ID+'.ground.gz',seed=SEED,
        profiles=t.profiles,treeLeaves=list(map(state,foliage))),scene=t.scene())
    for suffix,content in [('layout',plan),('machines',catalog),('architecture',architecture)]:
        yield DATA/(ID+'_'+suffix+'.json'),(json.dumps(content,ensure_ascii=False,separators=(',',':'))+'\n').encode()
    yield DATA/(ID+'.ground.gz'),t.encode()
    yield from models()


def main():
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--write',action='store_true')
    parser.add_argument('--survey',type=Path)
    parser.add_argument('--receipt',type=Path)
    args=parser.parse_args()
    city=City()
    if args.survey:verify_survey(city.rows,args.survey)
    report=dict(preset=ID,gaps=city.check(),width=SIZE,stages=dict(Counter(r.group for r in city.courts)),
                kinds=len(city.rows),plots=len(city.courts),suspended=sum(r.lift>0 for r in city.courts),
                maxHeight=city.output()[0]['maxStructureHeight'])
    t=terrain(city)
    report.update(t.features)
    contact=earthbore_socket(city,t)
    verify(city,t,report)
    # Only the mandatory F cell may occupy the verified empty envelope.
    material('drillContact','bedrock',0x535056)
    Pen(t).box('drillContact',*contact)
    report.update(earthboreContact=contact, shapes=report['shapes']+1,
                  tileReferences=report['tileReferences']+1)
    print(report,flush=True)
    report['assets']={}
    for file,blob in build(city,t):
        if args.write:
            file.parent.mkdir(parents=True,exist_ok=True)
            if not file.exists() or file.read_bytes()!=blob:file.write_bytes(blob)
        assert file.read_bytes()==blob,file
        resource=file.relative_to(DATA.parents[2]).as_posix()
        assert resource not in report['assets']
        report['assets'][resource]=[len(blob),hashlib.sha256(blob).hexdigest()]
    if args.receipt:args.receipt.write_text(json.dumps(report,ensure_ascii=False,indent=2)+'\n',encoding='utf8')


if __name__=='__main__':main()
