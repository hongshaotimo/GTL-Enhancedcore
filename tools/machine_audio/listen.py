"""Render a listening copy and a self-contained, offline catalogue from the finished Ogg files."""
import argparse
import base64
import collections
from functools import lru_cache
import hashlib
import json
from pathlib import Path
import re
import subprocess

import numpy as np
from scipy import signal
from scipy.io import wavfile

from catalogue import ALIASES, EXTERNAL, SCORES, TEXT, TAGS
from accents import ACCENTS
from render_bank import CUES, destination
from studio import SR, FFMPEG, amp, decode, encode, meter

CHAPTERS = [
    ('steam_forge_hammer', '蒸汽锻造锤',    0,  7.7, .32, -.14),
    ('mega_presser', '特大机床',          6.4,  8.5,  0.,  .09),
    ('mega_wiremill', '特大线材轧机',    13.7,  7.5,  .7,  .19),
    ('pcb_factory', 'PCB 工厂',         20.0,  7.4, .11, -.12),
    ('large_chemical_reactor','大型化学反应釜',26.2,7.6,.6,.07),
    ('cooling_tower', '冷却塔',         32.5,  7.8, 1.1, -.14),
    ('super_particle_collider','超级粒子对撞机',39.0,8.6,.12,.08),
    ('infinity_singularity','无限奇点压缩器',46.1,19.3,0.,0.),
    ('compressed_astral_array','奥术星图',63.9,8.1, .32,-.15),
    ('brilliant_stars', '星璇号空间站',   70.3,  9.7, .4, .08),
]
CONTACTS = {
    'mega_presser': [(78+80*i,'stroke') for i in range(4)],
    'infinity_singularity': [(49,'intake'),(75,'stroke'),(98,'lock'),(198,'lock'),
                             (207,'crush'),(230,'unload'),(320,'return'),(358,'lock')]
}

MACHINES = {
    'nano_forge':'三螺纳米锻造序列 · I', 'nano_forge_2':'三螺纳米锻造序列 · II',
    'nano_forge_3':'三螺纳米锻造序列 · III', 'nano_forge_series':'三螺纳米锻造序列 · IV',
    'gravity_normalizer':'重力规正器 · 一', 'gravity_two':'重力规正器 · 二', 'gravity_three':'重力规正器 · 三',
    'gate_rotor':'星门 · 银河系转环', 'gate_crystal':'星门 · 飞马座转环',
    'gate_old':'星门 · 宇宙转环', 'gate_compact':'星门 · 托兰转环', 'wormhole':'星门 · 虫洞维持',
    'large_boiler':'大型锅炉 · 通用工艺', 'motor':'通用电机 · 扩展设备',
    'molecular_deconstruction':'分子拆解 · 工艺', 'plasma_generator':'等离子发电 · 工艺',
    'cue_stroke':'压头落锤', 'cue_lock':'侧向锁止', 'cue_unload':'卸压排气',
    'cue_crush':'六面压合', 'cue_intake':'进料夹持', 'cue_return':'滑轨回程',
}
MACHINES.update((k,n) for k,n,*rest in CHAPTERS)
GROUPS = {
    'steam':'蒸汽', 'industrial':'机械', 'precision':'精密', 'fluid':'流体',
    'thermal':'热工', 'power':'动力', 'orbital':'场与光学', 'stellar':'巨构',
    'other':'星门与重力', 'accent':'动作'
}


def frame(t):
    return int(round(t*SR))


def ramp(n):
    return np.sin(np.linspace(0, np.pi/2, n))**2


def wave(x, bars):
    values=np.sqrt(np.mean(x[:len(x)//bars*bars].reshape(bars,-1)**2,axis=1))
    return np.rint(np.clip(values/max(1e-6,np.quantile(values,.98)),0,1)**1.2*98+1).astype(int).tolist()


def raw(k):
    entry=bank[k]
    data=(stage/entry['file']).read_bytes()
    if hashlib.sha256(data).hexdigest()!=entry['sha256']:raise ValueError(k)
    return data


@lru_cache(24)
def pcm(key):
    samples=decode(raw(key)).astype('float64')
    if key in CONTACTS:
        for t,event in CONTACTS[key]:
            fx=pcm('cue_'+event)
            cut=frame(t/20)
            count=min(len(fx),len(samples)-cut)
            samples[cut:cut+count] += fx[:count]*1.19
        samples*=min(.76/np.max(np.abs(samples)),1)
    return samples


def render_walk():
    # A walk through the three aisles. Distance law and voice cap mirror MachineAudio.plan.
    scene=[('steam_forge_hammer',1,-3),('steam_macerator',4,5),('steam_mixer',8,-6),
           ('steam_alloy_smelter',6,4),('steam_macerator',4,7),('steam_macerator',2,8),
           ('wiremill',14,-3),('bender',17,-4),('circuit_assembler',21,3),('electric_furnace',22,6),
           ('chemical_reactor',26,-4),('electrolyzer',29,4),('centrifuge',32,6),('mixer',35,-3)]
    sec=24
    times=np.arange(0,sec+.15,.15)
    dx=np.array([x for _,x,z in scene])[:,None]-np.interp(times,[0,5,11,15,21,24],[-6,4,16,21,33,42])
    dz=np.array([z for _,x,z in scene])[:,None]
    distance=np.sqrt(dx*dx+dz*dz+1)
    direction=dz/distance
    t=np.clip((distance-1.75)/16.25,0,1)
    candidates=(1-t)**2*(1+.7*t)
    gains=np.zeros_like(candidates)
    for j in range(len(times)):
        order=np.argsort(-candidates[:,j]*np.where(gains[:,j-1]>0,1.22,1))
        counts=collections.Counter()
        for i in order:
            key=scene[i][0]
            if candidates[i,j]<.025 or counts[key]>=2 or sum(counts.values())>=8:continue
            gains[i,j]=.43*candidates[i,j]*(.55 if counts[key] else 1.)
            counts[key]+=1
        gains[:,j]*=min(1,.65/max(.001,np.linalg.norm(gains[:,j])))
    out=np.zeros((frame(sec),2))
    s=np.arange(frame(sec))/SR
    for i,(k,*_) in enumerate(scene):
        samples=pcm(k)
        audio=np.interp(s*SR*(1+(i%7-3)*.006)+frame(.16*i),np.arange(len(samples)),samples,period=len(samples))
        pan=.80*direction[i]
        for j,level in enumerate((1-pan,1+pan)):
            out[:,j]+=audio*np.interp(s,times,gains[i]*np.sqrt(level*.5))
    return out


def render_reel():
    total=frame(80)
    out=np.zeros((total,2))
    prev=0
    for i,(key,name,start,sec,offset,az) in enumerate(CHAPTERS):
        x=pcm(key)
        st,n=frame(start),frame(sec)
        wet=x[(frame(offset)+np.arange(n))%len(x)].copy()
        wet*=amp(-21.8-meter(wet))
        fade_in=prev-st if i else frame(.42)
        fade_out=st+n-frame(CHAPTERS[i+1][2]) if i+1<len(CHAPTERS) else frame(2.23)
        wet[:fade_in]*=ramp(fade_in)**.72
        wet[-fade_out:]*=ramp(fade_out)[::-1]**.72
        angle=az+.074*np.cos(np.linspace(0,np.pi,n))
        layers=out[st:st+n]
        layers[:,0]+=wet*np.sqrt(1-angle)
        layers[:,1]+=wet*np.sqrt(1+angle)
        prev=st+n
    assert prev==len(out)
    return out


def save_mix(x, name):
    # Both formats are made from the same stereo master. No game, video or music is sampled.
    level=meter(x.mean(axis=1))
    x*=amp(-19.4-level)
    x[:frame(.15)]*=ramp(frame(.15))[:,None]
    x[-frame(.75):]*=ramp(frame(.75))[::-1,None]
    x=.91*np.tanh(x/.91)
    peak=np.max(abs(signal.resample_poly(x,3,1,axis=0)))
    if peak>.88: x*=.88/peak
    quant=np.rint(x*32767).astype('<i2')
    path=output/(name+'.wav')
    wavfile.write(path,SR,quant)
    mp3=output/(name+'.mp3')
    enc=subprocess.run([FFMPEG,'-nostdin','-loglevel','error','-i',str(path),'-map_metadata','-1',
                        '-ar','48000','-c:a','libmp3lame','-b:a','192k','-f','mp3','-'],capture_output=True,check=True)
    mp3.write_bytes(enc.stdout)
    assert mp3.stat().st_size>100000
    print(name,len(x)/SR,round(meter(x.mean(axis=1)),1),round(20*np.log10(peak),1))
    return dict(key=name,seconds=len(x)/SR,wave=wave(x.mean(axis=1),190),blob=base64.b64encode(enc.stdout).decode('ascii'))


def catalogue(registry):
    machines = collections.defaultdict(list)
    families = {}
    for id,row in registry.items():
        if not row.get('eligible'):continue
        family=row['family']
        owner=ALIASES.get(family,family)
        assert owner in SCORES, (id,family)
        if owner in families:assert families[owner]==family,(id,family,owner)
        families[owner]=family
        if args.verified:assert row['sample']=='gtl_enhancedcore:machine/'+owner,(row,owner)
        name=re.sub(r'§.','',row['name']).strip()
        machines[owner].append((id,name))
    assert len(families)==len(set(families.values()))
    for n in ('nano_forge','nano_forge_2','nano_forge_3'): machines[n]=machines['nano_forge_series']
    print('Unique families',len(families))
    entries=[]
    for key in list(SCORES)+list(CUES):
        stats=bank[key]
        active=machines[key]
        label=MACHINES.get(key)
        if label is None:
            prefer=next((n for id,n in active if id.split(':')[1].startswith(('lv_','lp_'))),None)
            if prefer is not None:
                label=re.sub(r'^(基础|低压|LV[-· ]*)','',prefer)
            else:label=active[0][1]
        tag=ACCENTS[CUES[key]][0] if key in CUES else TAGS[key]
        cat='other' if key in EXTERNAL else stats['kind']
        x=pcm(key)
        data=encode(x.astype('<f4')) if key in CONTACTS else raw(key)
        message='已合入动作音' if key in CONTACTS else TEXT[tag][0]
        entries.append(dict(key=key,title=label,group=cat,names=active,desc=message,
                            id=families.get(key,key),seconds=round(len(x)/SR,2),
                            wave=wave(x,136),blob=base64.b64encode(data).decode('ascii')))
    return entries


if __name__=='__main__':
    parser=argparse.ArgumentParser()
    parser.add_argument('stage',type=Path)
    parser.add_argument('registry',type=Path)
    parser.add_argument('output',type=Path)
    parser.add_argument('--verified',action='store_true')
    parser.add_argument('--mix-only',action='store_true')
    args=parser.parse_args()
    stage=args.stage
    output=args.output
    output.mkdir(parents=True,exist_ok=True)
    bank=json.loads((stage/'bank.json').read_bytes())
    reel=save_mix(render_reel(),'GTL-machines')
    walk=save_mix(render_walk(),'GTL-workshop')
    if not args.mix_only:
        registry=json.loads(args.registry.read_bytes())
        entries=catalogue(registry)
        booklet=dict(titles=GROUPS,chapters=[(k,n,start) for k,n,start,*_ in CHAPTERS],mix=[reel,walk],
                     count=sum(1 for v in registry.values() if v.get('eligible')),
                     families=len({v['family']for v in registry.values() if v.get('eligible')}),rows=entries)
        template=Path(__file__).with_name('listen.html').read_text(encoding='utf8')
        data=json.dumps(booklet,ensure_ascii=False,separators=(',',':')).replace('<',r'\u003c')
        (output/'index.html').write_bytes(template.replace('/*BANK*/null',data).encode('utf8'))
        print('HTML',len(entries),len(data))
