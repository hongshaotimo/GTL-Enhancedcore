"""Upright Taiji fields, sharing the physical hull's frame and channel dimensions."""
import json
import math
import sys
from pathlib import Path
import numpy as np
from PIL import Image
from generate_machine_assets import mesh_grid,merge,model,rgba,TEX,TAU
from generate_megastructure_effects import sphere,turbulence
sys.path.insert(0, str(Path(__file__).resolve().parent/'structure_design'))
from floating_causality import local_point, boundary, FACE_RADIUS, EYE_OFFSET, CORE_DEPTH

def face_point(u,v,n):
    return tuple(local_point(u,v,n))

def main():
    # A textured physical sphere carries the core symbol, not a billboard.
    model('causality_eyes',sphere(9,40,96),'causality_eyes_layer',True)
    for side,name in [(-1,'yin'),(1,'yang')]:
        paths=[]
        for half in [-1,1]:
            def channel(v,u,side=side,half=half):
                y=half*(4+(FACE_RADIUS-6)*v)
                x=boundary(y)+side*1.6
                r=.3+.08*math.sin(v*math.pi*12)**2
                return face_point(x+r*math.cos(TAU*u),y,7+r*math.sin(TAU*u))
            paths.append(mesh_grid(130,8,channel))
        model('causality_'+name,merge(paths),'causality_'+name+'_layer')
    # Two tapered streams connect the levitated core to the inner bearing.
    # They remain entirely in front of the hull, with no beam down to ground.
    axes=[]
    for side in [-1,1]:
        for radius in [.24,.85]:
            def axis(v,u,side=side,radius=radius):
                radius*=.5+.5*math.sin(math.pi*v)
                return (radius*math.cos(TAU*u),side*(9+63*v),
                        CORE_DEPTH+12*math.sin(math.pi*v)-4*v+radius*math.sin(TAU*u))
            axes.append(mesh_grid(64,10,axis))
    model('causality_streams',merge(axes),'causality_streams_layer')
    coronas=[]
    for side in [-1,1]:
        y=side*EYE_OFFSET
        vertices,_,faces=mesh_grid(6,64,lambda v,u:face_point(
            6*v*math.cos(TAU*u),y+6*v*math.sin(TAU*u),8.1))
        uv=[(.5+x/12,.5+(yy-y)/12) for x,yy,_ in vertices]
        coronas.append((vertices,uv,faces))
    model('causality_iris_glow',merge(coronas),'causality_iris_layer')
    rings=[]
    for tilt,r in [(28,11.5),(-22,13)]:
        angle=math.radians(tilt)
        def orbit(v,u,angle=angle,r=r):
            theta=TAU*v;rr=r+.08*math.cos(TAU*u)
            x,y,z=rr*math.cos(theta),.08*math.sin(TAU*u),rr*math.sin(theta)
            return (x,y*math.cos(angle)-z*math.sin(angle),y*math.sin(angle)+z*math.cos(angle))
        rings.append(mesh_grid(140,5,orbit))
    model('causality_orbits',merge(rings),'causality_orbit_layer')
    u,v=np.meshgrid(np.linspace(0,1,512),np.linspace(0,1,256))
    # Repeat an actual Yin/Yang projection around the central sphere's longitude.
    x=np.cos(TAU*u)*np.sin(math.pi*v);y=np.cos(math.pi*v)
    white=x>=0
    white[(x*x+(y-.5)**2)<.25]=True
    white[(x*x+(y+.5)**2)<.25]=False
    white[(x*x+(y-.5)**2)<.025]=False
    white[(x*x+(y+.5)**2)<.025]=True
    n=turbulence(u,v)
    rgb=np.zeros((*u.shape,3));rgb[white]=[214,227,230];rgb[~white]=[15,22,33]
    rgb+=n[...,None]*10
    # Fine panel seams give the orb a machine-surface appearance.
    seam=(np.abs(np.sin(TAU*u*18))<.035)|(np.abs(np.sin(math.pi*v*12))<.04)
    rgb[seam]*=.58
    rgba('causality_eyes_layer',rgb,255)
    for name,color in [('yin',[215,115,76]),('yang',[117,211,235]),('streams',[192,225,244])]:
        frames=[]
        for frame in range(12):
            flow=(.5+.5*np.sin(v*math.pi*32-frame*TAU/12+turbulence(u,v)*2))**7
            alpha=(25+150*flow)*np.sin(math.pi*v)**.5
            if name=='streams':alpha*=.5
            data=np.zeros((*u.shape,4),dtype=np.uint8)
            data[:,:,:3]=color;data[:,:,3]=alpha.astype(np.uint8);frames.append(data)
        filename=f'causality_{name}_layer.png'
        Image.fromarray(np.concatenate(frames,axis=0)).save(TEX/filename)
        (TEX/(filename+'.mcmeta')).write_text(json.dumps({'animation':{'width':512,'height':256,'frametime':2,'interpolate':True}})+'\n')
    x,y=np.meshgrid(np.linspace(-1,1,512),np.linspace(-1,1,512));r=np.hypot(x,y);angle=np.arctan2(y,x)
    flare=np.exp(-(r/.18)**2)*170+np.exp(-((r-.42)/.08)**2)*50
    flare+=np.exp(-r*3)*np.maximum(np.cos(angle*8),0)**24*70
    flare*=np.clip((1-r)*8,0,1)
    rgba('causality_iris_layer',np.broadcast_to([131,202,255],(*x.shape,3)),flare)
    rgba('causality_orbit_layer',np.broadcast_to([188,218,235],(*u.shape,3)),
         20+90*(.5+.5*np.sin(v*TAU*9))**8)

if __name__=='__main__':main()
