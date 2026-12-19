"""Volumetric neutron-star and causality effects; no flat Taiji billboard."""
import math
import numpy as np
from generate_machine_assets import mesh_grid, merge, model, rgba, TAU, TEX

def sphere(radius,n=40,m=96):
    return mesh_grid(n,m,lambda v,u:(radius*math.sin(math.pi*v)*math.cos(TAU*u),
                                    radius*math.cos(math.pi*v),radius*math.sin(math.pi*v)*math.sin(TAU*u)))

def turbulence(u,v):
    result=np.zeros_like(u)
    for i,(fx,fy,weight) in enumerate([(3,2,.48),(7,5,.24),(15,11,.14),(31,19,.08),(63,41,.04)]):
        result+=weight*np.sin(TAU*fx*u+fy*v*math.pi+1.3*np.sin(TAU*(i+2)*u-v*8))
    return result

def star():
    model('neutron_core',sphere(42),'neutron_core_layer',True)
    model('neutron_core_glow',sphere(43.1,24,64),'neutron_core_glow_layer')
    # Flux curtains follow a dipole, fading across the field rather than wire outlines.
    curtains=[]
    for k in range(6):
        phi=k*TAU/6
        def field(v,u,phi=phi):
            theta=.72+(math.pi-1.44)*v
            r=(78+8*math.sin(math.pi*u))*math.sin(theta)**2
            angle=phi+(u-.5)*.20+.15*math.sin(math.pi*v)
            return (r*math.cos(theta),r*math.sin(theta)*math.cos(angle),r*math.sin(theta)*math.sin(angle))
        curtains.append(mesh_grid(54,6,field))
    model('neutron_corona',merge(curtains),'neutron_corona_layer')
    # Inflow has a bright inner rim and a diffuse flared outer edge, not a uniform ring.
    disks=[]
    for sign in [-1,1]:
        def disk(v,u,sign=sign):
            r=53+131*v
            y=sign*(.35+2.8*v*v)+.6*v*math.sin(TAU*u*3+v*7)
            return (r*math.cos(TAU*u),y,r*math.sin(TAU*u))
        disks.append(mesh_grid(14,160,disk))
    model('neutron_accretion_ring',merge(disks),'neutron_ring_layer')
    jets=[]
    for sign in [-1,1]:
        for layer in [0,1]:
            def jet(v,u,sign=sign,layer=layer):
                r=(1.3+3*v if layer==0 else 3.3+13*v*v)*(1+.08*math.sin(v*TAU*5))
                return (sign*(40+265*v),r*math.cos(TAU*u),r*math.sin(TAU*u))
            jets.append(mesh_grid(60,12,jet))
    model('neutron_pulse_shell',merge(jets),'neutron_pulse_layer')
    # Camera-facing halo is depth-tested and separate from the solid stellar photosphere.
    vertices=[(-80,-80,0),(80,-80,0),(80,80,0),(-80,80,0)]
    model('neutron_halo',(vertices,[(0,0),(1,0),(1,1),(0,1)],[(1,2,3),(1,3,4)]),'neutron_halo_layer')
    u,v=np.meshgrid(np.linspace(0,1,768),np.linspace(0,1,384))
    n=turbulence(u,v)
    hot=np.exp(-((v-.09)/.07)**2)+np.exp(-((v-.91)/.07)**2)
    rgb=np.stack([215+16*n+25*hot,237+8*n+15*hot,253+2*n],axis=-1)
    rgba('neutron_core_layer',rgb,255)
    rgba('neutron_core_glow_layer',np.broadcast_to([187,223,255],rgb.shape),10+12*(n+1))
    rgba('neutron_corona_layer',np.broadcast_to([102,182,255],rgb.shape),
         38*np.sin(math.pi*u)**2*np.sin(math.pi*v)**.7*(.5+.5*np.sin(v*17+u*9)**2))
    # Longitudinal gradients terminate both jets softly; modest shock knots avoid a laser tube.
    alpha=(1-v)**1.7*np.minimum(v*22,1)*(35+100*np.sin(v*25+.2)**12)
    rgba('neutron_pulse_layer',np.broadcast_to([185,229,255],rgb.shape),alpha)
    spiral=turbulence(u+v*.21,v)
    fine=(.5+.5*np.sin(TAU*23*u-v*80+spiral*2))**8
    inner=np.exp(-v*4)
    rgb=np.stack([160+85*inner,130+115*inner,112+140*inner],axis=-1)
    opacity=np.sin(math.pi*v)**.6*(13+65*inner+28*fine)*(1-v)**.6
    rgba('neutron_ring_layer',rgb,opacity)
    x,y=np.meshgrid(np.linspace(-1,1,512),np.linspace(-1,1,512));r=np.hypot(x,y)
    halo=np.exp(-((r-.53)/.14)**2)*38+np.exp(-(r/.72)**4)*9
    halo*=np.clip((1-r)*7,0,1)
    rgba('neutron_halo_layer',np.broadcast_to([104,176,255],(*x.shape,3)),halo)

def swept_phase(side):
    # A closed 3D teardrop curling around an offset core. Sections shrink to real tips.
    def point(v,u):
        angle=-.65*math.pi+v*1.67*math.pi
        radius=5+11*(1-v)**.55
        center=np.array([side*radius*math.cos(angle),side*(radius*math.sin(angle)+3),
                         side*4.2*math.sin(angle)])
        tangent=np.array([-side*math.sin(angle),side*math.cos(angle),.22*math.cos(angle)])
        tangent/=np.linalg.norm(tangent)
        normal=np.array([math.cos(angle),math.sin(angle),0])
        binormal=np.cross(tangent,normal);binormal/=np.linalg.norm(binormal)
        section=(.12+4.0*np.sin(math.pi*v)**.75)*(1-.50*v)
        return tuple(center+section*(normal*math.cos(TAU*u)+binormal*math.sin(TAU*u)))
    return mesh_grid(100,24,point)

def causality():
    model('causality_yang',swept_phase(1),'causality_yang_layer')
    model('causality_yin',swept_phase(-1),'causality_yin_layer')
    flow=[]
    for side in [-1,1]:
        for k in range(3):
            def strand(v,u,side=side,k=k):
                angle=-math.pi*.65+v*math.pi*1.67
                r=6+13*(1-v)**.55+k*.7
                return (side*r*math.cos(angle)+.08*math.cos(TAU*u),
                        side*(r*math.sin(angle)+3)+.08*math.sin(TAU*u),
                        side*4.2*math.sin(angle)+.7*k)
            flow.append(mesh_grid(110,4,strand))
    model('causality_streams',merge(flow),'causality_streams_layer')
    # Small eye cores are solid geometry, each enclosed by one curled phase.
    eyes=[]
    for side in [-1,1]:
        mesh=sphere(2.2,18,40)
        eyes.append(([(x,y+side*7,z) for x,y,z in mesh[0]],mesh[1],mesh[2]))
    model('causality_eyes',merge(eyes),'causality_eyes_layer')
    u,v=np.meshgrid(np.linspace(0,1,512),np.linspace(0,1,512));n=turbulence(u,v)
    crest=(.5+.5*np.sin(TAU*7*u-v*26+n*3))**8
    rgb=np.stack([137+76*crest+13*n,194+46*crest+9*n,209+42*crest+8*n],axis=-1)
    rgba('causality_yang_layer',rgb,245)
    rgb=np.stack([15+25*crest+3*n,25+48*crest+5*n,32+67*crest+6*n],axis=-1)
    rgba('causality_yin_layer',rgb,250)
    rgba('causality_streams_layer',np.broadcast_to([190,226,239],(*u.shape,3)),
         np.sin(math.pi*v)**.65*(30+105*np.sin(v*37)**10))
    rgba('causality_eyes_layer',np.broadcast_to([239,216,157],(*u.shape,3)),255)

if __name__=='__main__':
    star()
    from generate_celestial_effects import main as celestial_effects
    celestial_effects()
