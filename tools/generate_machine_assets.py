"""Deterministic pixel-art tool and a compact pulsar with a thin accretion flow.

OBJ lengths are model units; the renderer applies 0.210 blocks per unit.
"""
import json
import math
from pathlib import Path
import numpy as np
from PIL import Image, ImageDraw

ROOT = Path(__file__).resolve().parents[1]
ASSETS = ROOT/'src/main/resources/assets/gtl_enhancedcore'
OBJ = ASSETS/'models/obj'
TEX = ASSETS/'textures/block/obj'
TAU = math.tau

def mesh_grid(n,m,point):
    vertices,uvs,faces = [],[],[]
    for i in range(n+1):
        for j in range(m+1):
            vertices.append(point(i/n,j/m))
            uvs.append((j/m,i/n))
    for i in range(n):
        for j in range(m):
            a=i*(m+1)+j+1
            b=a+1
            c=b+m+1
            d=a+m+1
            for f in [(a,b,c),(a,c,d)]:
                p,q,r=(np.asarray(vertices[k-1]) for k in f)
                if np.linalg.norm(np.cross(q-p,r-p))>1e-8:
                    faces.append(f)
    return vertices,uvs,faces

def merge(meshes):
    vs,uv,fs=[],[],[]
    for v,u,f in meshes:
        shift=len(vs)
        vs.extend(v);uv.extend(u);fs.extend(tuple(k+shift for k in face) for face in f)
    return vs,uv,fs

def model(name,mesh,texture,cull=False):
    v,u,f=mesh
    lines=[f'mtllib {name}.mtl',f'o {name}']
    lines += ['v %.6f %.6f %.6f'%p for p in v]
    lines += ['vt %.6f %.6f'%p for p in u]
    lines += [f'usemtl {name}','s off']
    lines += ['f '+' '.join(f'{k}/{k}' for k in face) for face in f]
    (OBJ/(name+'.obj')).write_text('\n'.join(lines)+'\n')
    (OBJ/(name+'.mtl')).write_text(f'newmtl {name}\nmap_Kd #texture0\nKd 1 1 1\nKa 1 1 1\nKe 1 1 1\nd 1\nillum 2\n')
    (OBJ/(name+'.json')).write_text(json.dumps({
        'loader':'forge:obj','flip_v':False,'automatic_culling':cull,
        'shade_quads':False,'emissive_ambient':True,
        'model':f'gtl_enhancedcore:models/obj/{name}.obj',
        'textures':{'texture0':f'gtl_enhancedcore:block/obj/{texture}',
                    'particle':f'gtl_enhancedcore:block/obj/{texture}'}},indent=2)+'\n')
    print(name,len(v),'vertices',len(f),'triangles')

def rgba(name,rgb,alpha):
    rgb=np.clip(rgb,0,255)
    out=np.empty((*rgb.shape[:2],4),dtype=np.uint8)
    out[:,:,:3]=rgb
    out[:,:,3]=np.clip(alpha,0,255)
    Image.fromarray(out).save(TEX/(name+'.png'))

def star_assets():
    def sphere(radius):
        return mesh_grid(40,96,lambda v,u:(radius*math.sin(math.pi*v)*math.cos(TAU*u),
                                          radius*math.cos(math.pi*v),
                                          radius*math.sin(math.pi*v)*math.sin(TAU*u)))
    model('neutron_core',sphere(55),'neutron_core_layer',True)
    model('neutron_core_glow',sphere(56.4),'neutron_core_glow_layer')
    # A disk with a real empty inner edge, not a thick luminous torus.
    model('neutron_accretion_ring',mesh_grid(12,160,lambda v,u:(
        (72+100*v)*math.cos(TAU*u), 1.4*math.sin(3*TAU*u)*v,
        (72+100*v)*math.sin(TAU*u))), 'neutron_ring_layer')
    # Dipole field lines emerge near the poles and return to the stellar surface.
    arcs=[]
    for k in range(8):
        az=k*TAU/8
        length=90 if k%2 else 98
        theta0=math.asin(math.sqrt(55/length))
        def arc(v,u,az=az,length=length,theta0=theta0):
            theta=theta0+(math.pi-2*theta0)*v
            r=length*math.sin(theta)**2
            rho=r*math.sin(theta)
            tube=0.8
            angle=az+0.28*math.sin(math.pi*v)
            return (r*math.cos(theta)+tube*math.sin(TAU*u),
                    (rho+tube*math.cos(TAU*u))*math.cos(angle),
                    (rho+tube*math.cos(TAU*u))*math.sin(angle))
        arcs.append(mesh_grid(56,5,arc))
    model('neutron_corona',merge(arcs),'neutron_corona_layer')
    # Nested narrow jet and faint sheath, both attached to the stellar poles.
    jets=[]
    for sign in [-1,1]:
        for sheath in [False,True]:
            def jet(v,u,sign=sign,sheath=sheath):
                radius=(2.0+3.5*v) if not sheath else (4.0+9.0*v)
                radius*=1+0.10*math.sin(v*math.pi*7)
                return (sign*(53+207*v),radius*math.cos(TAU*u),radius*math.sin(TAU*u))
            jets.append(mesh_grid(40,16,jet))
    model('neutron_pulse_shell',merge(jets),'neutron_pulse_layer')
    u,v=np.meshgrid(np.linspace(0,1,512),np.linspace(0,1,256))
    # Restrained hot surface with coherent magnetic banding; no dark cracked planet skin.
    detail=0.5+0.5*np.sin(18*TAU*u+1.6*np.sin(v*math.pi*9))*np.sin(v*math.pi)**2
    hot=np.exp(-((v-.08)/.12)**2)+np.exp(-((v-.92)/.12)**2)
    rgb=np.stack([190+35*detail+25*hot,222+18*detail+15*hot,250+5*detail],axis=-1)
    rgba('neutron_core_layer',rgb,255)
    rgba('neutron_core_glow_layer',np.broadcast_to([200,239,255],rgb.shape),12+20*hot)
    field=38+65*np.sin(math.pi*v)**2
    rgba('neutron_corona_layer',np.broadcast_to([100,180,246],rgb.shape),field)
    jet_alpha=(1-v)**1.4*np.minimum(v*20,1)*(100+40*np.cos(v*math.pi*8)**6)
    rgba('neutron_pulse_layer',np.broadcast_to([190,230,255],rgb.shape),jet_alpha)
    streak=(0.5+0.5*np.sin(19*TAU*u+v*24+2*np.sin(5*TAU*u)))**5
    radial=np.sin(math.pi*v)**.7
    rgb=np.stack([205+35*v,226-73*v,250-150*v],axis=-1)
    rgba('neutron_ring_layer',rgb,radial*(13+43*streak))

def pattern_tool():
    # Pixel-authored at inventory scale: steel body, blueprint display, encoder pen.
    im=Image.new('RGBA',(32,32))
    d=ImageDraw.Draw(im)
    dark='#18262f';shadow='#354651';steel='#79929a';edge='#d1e1de'
    d.polygon([(5,2),(22,2),(25,5),(25,26),(22,29),(5,29),(3,27),(3,5)],fill=dark)
    d.polygon([(6,3),(21,3),(23,5),(23,25),(21,27),(5,27),(4,25),(4,6)],fill=steel)
    d.rectangle((6,5,21,23),fill=shadow)
    d.rectangle((7,6,20,22),fill='#103f48')
    for y in [8,12,16,20]: d.line((8,y,19,y),fill='#205964')
    for x in [9,13,17]: d.line((x,7,x,21),fill='#205964')
    # A white master pattern connected to three cyan encoded cells.
    d.rectangle((10,9,17,16),outline='#b9ede2',width=1)
    d.rectangle((12,11,15,14),fill='#61cfc7')
    d.line((9,18,18,18),fill='#e3f6e9')
    for x in [9,13,17]: d.rectangle((x,18,x+1,20),fill='#76ded1')
    d.line((6,3,20,3),fill=edge)
    d.line((4,7,4,23),fill=edge)
    d.line((23,6,23,24),fill='#536773')
    for x in [7,11,15]:
        d.rectangle((x,25,x+1,26),fill='#d2ac58')
    for x,y in [(6,5),(21,5),(6,24),(21,24)]: d.point((x,y),fill=edge)
    d.polygon([(25,10),(29,12),(25,26),(21,29),(21,24)],fill=dark)
    d.polygon([(26,12),(28,13),(24,25),(22,27),(23,23)],fill='#b9d1d0')
    d.line((26,14,23,24),fill='#4d777d',width=1)
    d.rectangle((25,12,28,14),fill='#e1b85f')
    d.point((22,27),fill='#f6efce')
    im.save(ASSETS/'textures/item/pattern_generator.png')

def field_assets():
    model('weather_phase_core',mesh_grid(20,48,lambda v,u:(
        2.3*math.sin(math.pi*v)*math.cos(TAU*u),2.3*math.cos(math.pi*v),
        2.3*math.sin(math.pi*v)*math.sin(TAU*u))), 'weather_phase_core_layer')
    ribbons=[]
    for k in range(3):
        def ribbon(v,u,k=k):
            angle=TAU*(1.2*v+k/3)
            radius=3+2*math.sin(math.pi*v)+(u-.5)*.30
            return (radius*math.cos(angle),-5+10*v,radius*math.sin(angle))
        ribbons.append(mesh_grid(100,2,ribbon))
    model('weather_phase_field',merge(ribbons),'weather_phase_field_layer')
    u,v=np.meshgrid(np.linspace(0,1,256),np.linspace(0,1,128))
    rgb=np.full((*u.shape,3),255)
    rgba('weather_phase_core_layer',rgb,35+40*np.sin(5*TAU*u+v*9)**8)
    rgba('weather_phase_field_layer',rgb,200*np.sin(math.pi*v)**.5)
    # A double-sided projected Taiji seal; its dark half uses normal alpha blending.
    vertices=[(-18,-18,0),(18,-18,0),(18,18,0),(-18,18,0)]
    uv=[(0,1),(1,1),(1,0),(0,0)]
    faces=[(1,2,3),(1,3,4),(3,2,1),(4,3,1)]
    model('causality_taiji',(vertices,uv,faces),'causality_taiji_layer')
    x,y=np.meshgrid(np.linspace(-1,1,512),np.linspace(1,-1,512))
    r=np.sqrt(x*x+y*y)
    white=x>=0
    white[x*x+(y-.5)**2<=.25]=True
    white[x*x+(y+.5)**2<=.25]=False
    white[x*x+(y-.5)**2<=.0225]=False
    white[x*x+(y+.5)**2<=.0225]=True
    rgb=np.zeros((*x.shape,3))
    rgb[white]=[206,239,241];rgb[~white]=[12,24,35]
    edge=(r>.97)&(r<=1)
    rgb[edge]=[212,176,102]
    alpha=np.where(r<=1,170,0)
    alpha[edge]=230
    rgba('causality_taiji_layer',rgb,alpha)
    streams=[]
    for sign in [-1,1]:
        def stream(v,u,sign=sign):
            theta=TAU*v*1.15
            r=2+18*v
            return (sign*r*math.sin(theta)+.15*math.cos(TAU*u),
                    sign*(r*math.cos(theta)+4*(1-v))+.15*math.sin(TAU*u),
                    0.4+.9*math.sin(math.pi*v))
        streams.append(mesh_grid(120,6,stream))
    model('causality_streams',merge(streams),'causality_streams_layer')
    u,v=np.meshgrid(np.linspace(0,1,128),np.linspace(0,1,256))
    rgb=np.broadcast_to([168,227,249],(*u.shape,3))
    rgba('causality_streams_layer',rgb,(45+150*np.sin(6*math.pi*v)**6)*np.sin(math.pi*v)**.35)

if __name__=='__main__':
    star_assets()
    pattern_tool()
    field_assets()
    from generate_megastructure_effects import star
    star()
    from generate_celestial_effects import main as celestial_effects
    celestial_effects()
