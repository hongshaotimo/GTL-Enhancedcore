"""Fresh isolated integrated-world Astrograph rendering and Oculus off/on/off audit."""
import argparse
from pathlib import Path
from frame_pacing_client import prepare, run
from memory_client import ROOT, DEFAULT_JAVA


def main():
    p=argparse.ArgumentParser(description=__doc__)
    p.add_argument('--name',default='world-baseline-489')
    p.add_argument('--source',type=Path,default=Path('C:/Minecraft/.minecraft/versions/GregTech Leisure-Enhanced'))
    p.add_argument('--core',type=Path,required=True)
    p.add_argument('--helper',type=Path,required=True)
    p.add_argument('--java',type=Path,default=DEFAULT_JAVA)
    p.add_argument('--timeout',type=int,default=540)
    p.add_argument('--prepare-only',action='store_true')
    args=p.parse_args();args.probe=None;args.structure_inventory=False
    args.audit_profile={'class':'AstrographWorldClientChecks','helper':'astrograph-world-audit.jar',
                        'property':'-Dgtl.astrographWorld.audit=true','marker':'astrograph-world.marker',
                        'output':'astrograph-world.json','options':{'lang':'en_us','renderDistance':'6'}}
    root=(ROOT/'_work/astrograph-black-screen-20261107/validation').resolve()
    target=(root/args.name).resolve()
    if not target.is_relative_to(root) or target==root:p.error('Isolated validation child required')
    receipt=prepare(args,target)
    # Shaderpack binaries are immutable local inputs; saves are never copied.
    import os, json
    if (args.source/'shaderpacks').is_dir():
        (target/'shaderpacks').mkdir(exist_ok=True)
        for file in (args.source/'shaderpacks').iterdir():
            if file.is_file():os.link(file,target/'shaderpacks'/file.name)
    receipt['worldOpened']='fresh audit only';(target/'inputs.json').write_text(json.dumps(receipt,indent=2),encoding='utf-8')
    if args.prepare_only:return 0
    code=run(args,target,receipt)
    gates=pixel_gates(target)
    return code or int(gates['worldBlackDetected'] or gates['crosshairSquareCandidateDetected'])


def pixel_gates(target):
    """Measure real frame output; a completed harness alone never denotes visual PASS."""
    import json
    from PIL import Image
    rows=[]
    for path in sorted(target.glob('world-*.png'),key=lambda p:int(p.stem.split('-')[-1])):
        im=Image.open(path).convert('RGB');w,h=im.size
        # Exclude minimap, status bars and chat; inspect the world area around the reticle.
        area=im.crop((int(w*.12),int(h*.12),int(w*.80),int(h*.78)))
        values=list(area.getdata());black=sum(max(v)<16 for v in values)/len(values)
        cx,cy=w//2,h//2
        box=im.crop((cx-9,cy-9,cx+10,cy+10));pixels=list(box.getdata())
        corners=[box.getpixel(p) for p in ((0,0),(18,0),(0,18),(18,18))]
        square=sum(max(v)<20 for v in pixels)/len(pixels)>.8 and all(max(v)<20 for v in corners)
        rows.append({'scenario':int(path.stem.split('-')[-1]),'worldBlackFraction':black,
                     'worldBlackGate':black>.90,'crosshairSquareCandidate':square,'screenshot':path.name})
    result={'scope':'Pixel candidates require screenshot comparison; dark crosshair background may be legitimate in a black world.',
            'rows':rows,'worldBlackDetected':any(r['worldBlackGate'] for r in rows),
            'crosshairSquareCandidateDetected':any(r['crosshairSquareCandidate'] for r in rows)}
    (target/'pixel-gates.json').write_text(json.dumps(result,indent=2),encoding='utf-8')
    return result


if __name__=='__main__':raise SystemExit(main())
