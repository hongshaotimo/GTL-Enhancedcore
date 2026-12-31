"""Bake and check the pack's machine sounds. By default only the requested staging directory is written."""
import argparse
from concurrent.futures import ProcessPoolExecutor
import hashlib
import json
import os
from pathlib import Path
import re

import numpy as np
from scipy import signal

from catalogue import ALIASES, EXTERNAL, RANGES, SCORES, TAGS, TEXT
from studio import ART, ASSETS, CUTS, SR, decode, encode, meter
from motion import render
from accents import ACCENTS, action

MOD = 'gtl_enhancedcore'
PREFIX = 'subtitles.'+MOD+'.machine.'
CUES = { 'cue_'+k: k for k in ACCENTS }


def filename(key):
    return EXTERNAL[key][0] if key in EXTERNAL else MOD+'/sounds/machine/'+key+'.ogg'


def destination(key):
    return ('resourcepacks/machine_audio/' if key in EXTERNAL else '')+'assets/'+filename(key)


def describe(y, loop):
    rms = np.sqrt(np.mean(y**2))
    peak = np.max(np.abs(signal.resample_poly(y,3,1)))
    delta = float(abs(y[0]-y[-1]))
    jumps = np.abs(np.diff(y))
    frames = y[:len(y)//1200*1200].reshape(-1,1200)
    power = 10*np.log10((frames**2).mean(1)+1e-12)
    p = np.percentile(power,[5,50,95])
    f, bins = signal.welch(y,SR,nperseg=4096)
    boundaries = [0,60,155,440,1200,3300,6800,12001]
    b = [float(bins[(f>=i)&(f<j)].sum()/bins.sum()) for i,j in zip(boundaries,boundaries[1:])]
    seam = delta / max(1e-8, float(np.quantile(jumps,.995)))
    if not np.isfinite(y).all() or rms<.008 or peak>.88:
        raise ValueError(('invalid level',rms,peak))
    if loop and (power.min() < -69 or seam > 1.0):
        raise ValueError(('discontinuous loop',power.min(),seam))
    return dict(peakDb=round(20*float(np.log10(peak)),2), weightedDb=round(meter(y),2),
                rmsDb=round(20*float(np.log10(rms)),2),floorDb=round(float(power.min()),2),
                dynamics=round(float(p[2]-p[0]),2),joinRatio=round(seam,4),spectrum=[round(n,5) for n in b])


def bake(args):
    path, key = args
    file=filename(key)
    cue=key in CUES
    if cue:
        x, layers=action(CUES[key])
        mat='accent'
    else:
        x, layers=render(SCORES[key])
        mat=SCORES[key][2]
    raw=encode(x)
    if raw[:4]!=b'OggS' or raw[29:35]!=b'vorbis' or raw[39]!=1 or int.from_bytes(raw[40:44],'little')!=SR:
        raise ValueError('Wrong codec, channel count or sample rate: '+key)
    pcm=decode(raw)
    if len(pcm)!=len(x):
        raise ValueError((key,len(pcm),len(x)))
    try:
        stats=describe(pcm,not cue)
    except ValueError as e:
        raise ValueError((key,e)) from e
    out=path/file
    out.parent.mkdir(parents=True,exist_ok=True)
    out.write_bytes(raw)
    return key,dict(file=file,size=len(raw),frames=len(pcm),kind=mat,layers=layers,
                     sha256=hashlib.sha256(raw).hexdigest(),**stats)


def events():
    out = {}
    for key in (*SCORES,*ALIASES,*CUES):
        if key in EXTERNAL: continue
        owner=ALIASES.get(key,key)
        if key in CUES:
            tag=ACCENTS[CUES[key]][0]
        else:
            tag=TAGS[owner]
        out['machine.'+key]={'subtitle':PREFIX+tag,'sounds':[
            {'name': MOD+':machine/'+owner,'attenuation_distance': RANGES.get(owner) or 40}]}
    return out


def translations(lang):
    names={PREFIX+tag:pair[0 if lang=='zh_cn' else 1] for tag,pair in TEXT.items()}
    names['pack.gtl_enhancedcore.machines']='GTL 机器运行声' if lang=='zh_cn' else 'GTL machinery sounds'
    return names


def merge(before, additions):
    """Preserve the original text byte-for-byte around new keys, including parallel language edits."""
    contents=before.decode('utf-8')
    old=json.loads(contents)
    for k,v in additions.items():
        if k in old:
            if old[k]!=v: raise ValueError(('conflict',k))
    new={k:v for k,v in additions.items() if k not in old}
    if not new: return before
    eol='\r\n' if '\r\n' in contents else '\n'
    lines=['  '+json.dumps(k)+': '+json.dumps(v,ensure_ascii=False) for k,v in new.items()]
    ix=contents.rfind('}')
    data=contents[:ix].rstrip()+','+eol+(','+eol).join(lines)+eol+contents[ix:]
    assert json.loads(data)=={**old,**additions}
    return data.encode('utf8')


def register(assets):
    folder=assets/MOD
    for path, additions in [(folder/'sounds.json',events()),
                            *((folder/'lang'/(k+'.json'),translations(k))for k in ['en_us','zh_cn'])]:
        before=path.read_bytes()
        after=merge(before,additions)
        if before!=after: path.write_bytes(after)


def main():
    parser=argparse.ArgumentParser()
    parser.add_argument('directory',type=Path)
    parser.add_argument('--jobs',type=int,default=3)
    parser.add_argument('--only',nargs='*')
    parser.add_argument('--install',action='store_true')
    args=parser.parse_args()
    stage=args.directory.resolve()
    assert stage!=ASSETS.parent and stage not in ASSETS.parents and ASSETS.parent not in stage.parents
    stage.mkdir(exist_ok=True,parents=True)
    keys=list(SCORES)+list(CUES)
    report=stage/'bank.json'
    rows=json.loads(report.read_text('utf8')) if report.is_file() and args.only else {}
    errors=[]
    with ProcessPoolExecutor(max_workers=args.jobs) as pool:
        tasks=[(k,pool.submit(bake,(stage,k))) for k in args.only or keys]
        for i,(k,job) in enumerate(tasks):
            try:
                key,stats=job.result()
                rows[key]=stats
            except Exception as e:
                errors.append(str(e))
                print('ERROR', k, str(e),flush=True)
            if i%20==0 or i==len(tasks)-1:
                report.write_text(json.dumps(rows,ensure_ascii=False,indent=2),'utf8')
                print('Rendered',i+1,'/',len(tasks),k,flush=True)
    if errors: raise RuntimeError(errors)
    if set(rows)==set(keys):
        assert len({e['sha256'] for e in rows.values()})==len(keys)
        print('Files:',len(keys),'Events:',len(events()),'Bytes:',sum(z['size'] for z in rows.values()))
    if args.install:
        assert set(rows)==set(keys)
        for k in keys:
            f=filename(k)
            data=(stage/f).read_bytes()
            assert rows[k]['sha256']==hashlib.sha256(data).hexdigest()
            target=ASSETS.parents[1]/destination(k)
            target.parent.mkdir(parents=True,exist_ok=True)
            if not target.exists() or target.read_bytes()!=data: target.write_bytes(data)
        register(ASSETS.parent)


if __name__=='__main__':
    main()
