"""Reference-driven celestial Taiji mechanism, bounded below 300 blocks tall."""
import math
import numpy as np
from generate import blank, box, panel, octagon
from megastructure_revision import beam, truss, connect_local

CX,CY,CZ=128,157,100
TILT=.42

def plane_z(y):return CZ+round((y-CY)*TILT)

def rotor(a,cx,cy,r,outer,material,thickness=3):
    for y in range(cy-outer,cy+outer+1):
        for x in range(cx-outer,cx+outer+1):
            d=(x-cx)**2+(y-cy)**2
            if r*r<=d<=outer*outer:
                z=plane_z(y)
                a[z-thickness:z+thickness+1,y,x]=material

def build():
    a=blank(257,289,201)
    # A compact service plinth feeds the suspended assembly through a broad rising trunk.
    octagon(a,CX,150,0,3,28,'H')
    for y in range(4,64):
        z=181-round(y*1.45)
        radius=6 if y<35 else 9
        box(a,CX-radius,CX+radius,y,y,z-radius,z+radius,'H')
        box(a,CX-2,CX+2,y,y,z-2,z+2,'J')
        if y%10 in [0,1]:box(a,CX-radius-1,CX+radius+1,y,y,z-radius-1,z+radius+1,'F')
    # Segmented lower and upper axis bearings, tapering into the reference's beam axis.
    for cy,cz,rmax in [(48,54,42),(271,148,37)]:
        for dy in range(-10,11):
            r=round(rmax-abs(dy)*1.7)
            octagon(a,CX,cz,cy+dy,cy+dy,r,'F' if dy in [-7,-6,6,7] else 'H',r-5)
        for sx in [-1,1]:
            beam(a,(CX+sx*36,cy,cz),(CX+sx*12,cy-10,cz),2,'J')
            beam(a,(CX+sx*12,cy-10,cz),(CX,cy-10,cz),2,'H')
    # Main tilted bearing, wide enough for layered armor, signal panels and radial locks.
    rotor(a,CX,CY,94,106,'H',5)
    rotor(a,CX,CY,97,103,'F',6)
    rotor(a,CX,CY,91,95,'J',4)
    for i,theta in enumerate(np.linspace(0,math.tau,40,endpoint=False)):
        x,y=round(CX+100*math.cos(theta)),round(CY+100*math.sin(theta));z=plane_z(y)
        radial=np.array([math.cos(theta),math.sin(theta),TILT*math.sin(theta)])
        tangent=np.array([-math.sin(theta),math.cos(theta),TILT*math.cos(theta)])
        p=np.array([x,y,z+7])
        # Paired engraved bar patterns evoke the reference's legible ring markings.
        for band in [-2,2]:
            for j in [-3,-1,1,3]:
                if i%3==1 and j==1:continue
                q=p+radial*band+tangent*j
                beam(a,q-radial,q+radial,0,'L')
        if i%5==0:
            beam(a,(CX+89*math.cos(theta),CY+89*math.sin(theta),plane_z(round(CY+89*math.sin(theta)))),
                 (CX+108*math.cos(theta),CY+108*math.sin(theta),plane_z(round(CY+108*math.sin(theta)))),2,'H')
    # Sculpted Yin/Yang plates with a real serpentine channel and an open central aperture.
    for y in range(CY-87,CY+88):
        dy=y-CY;z=plane_z(y)
        for x in range(CX-87,CX+88):
            dx=x-CX;r=math.hypot(dx,dy)
            if r>87 or r<19:continue
            white=dx>=0
            if dx*dx+(dy-43.5)**2<=43.5**2:white=True
            if dx*dx+(dy+43.5)**2<=43.5**2:white=False
            half=6+int(3*(1-r/87))
            a[z-half:z+half+1,y,x]='W' if white else 'K'
            a[z-3:z+4,y,x]='H'
            # Continuous load ribs and recessed tooling channels, not scattered noise.
            if x%13 in [0,1] or y%17 in [0,1]:
                a[z+half-1:z+half+1,y,x]='H' if white else 'F'
                a[z-half:z-half+2,y,x]='H' if white else 'F'
            if 0<abs(dy)<87:
                split=-math.copysign(math.sqrt(max(0,43.5**2-(abs(dy)-43.5)**2)),dy)
                if abs(dx-split)<2.5:
                    a[z-half:z+half+1,y,x]=' '
                elif abs(dx-split)<4.5:
                    a[z-half:z+half+1,y,x]='J'
    # Both eyes are deep mechanical irises, with nested sleeves and radial actuator ribs.
    for side in [-1,1]:
        eye_y=CY+side*43
        for radius,outer,mat,thickness in [(0,7,'S',12),(8,12,'J',13),(13,17,'F',11),
                                             (18,22,'H',10),(23,25,'W' if side>0 else 'K',9)]:
            rotor(a,CX,eye_y,radius,outer,mat,thickness)
        for t in np.linspace(0,math.tau,12,endpoint=False):
            p=(CX+10*math.cos(t),eye_y+10*math.sin(t),plane_z(eye_y)+15)
            q=(CX+24*math.cos(t),eye_y+24*math.sin(t),plane_z(eye_y)+10)
            beam(a,p,q,1,'F')
    # Four outside stabilizers carry the disk, with load collars and satellite collectors.
    for sx in [-1,1]:
        for sz in [-1,1]:
            x=CX+sx*105;z=CZ+sz*47
            for y in range(44,270):
                sway=round(5*math.sin((y-44)/226*math.pi))
                xx=x+sx*sway
                box(a,xx-3,xx+3,y,y,z-3,z+3,'H')
                box(a,xx-1,xx+1,y,y,z-1,z+1,'J')
                if y%23 in [0,1]:box(a,xx-5,xx+5,y,y,z-5,z+5,'F')
            for y in [61,251]:
                octagon(a,x,z,y-3,y+3,16,'H',10)
                octagon(a,x,z,y+4,y+4,14,'J',11)
                for d in [-1,1]:beam(a,(x,y,z),(x+d*13,y,z),2,'F')
                target_y=CY+(y-CY)*.78
                target_x=CX+sx*math.sqrt(max(0,96**2-(target_y-CY)**2))
                truss(a,(x,y,z),(target_x,target_y,plane_z(round(target_y))),width=3)
            # Mid-height flying saucer collectors have thickness and anchored radial webs.
            octagon(a,x,z,118,123,17,'H')
            octagon(a,x,z,124,126,15,'F',10)
            octagon(a,x,z,114,117,10,'J')
            for angle in np.linspace(0,math.tau,8,endpoint=False):
                beam(a,(x,128,z),(x+15*math.cos(angle),126,z+15*math.sin(angle)),1,'F')
    # The giant faces are keyed to their bearing on both sides of the S-channel.
    for theta in np.linspace(0,math.tau,16,endpoint=False):
        beam(a,(CX+83*math.cos(theta),CY+83*math.sin(theta),plane_z(round(CY+83*math.sin(theta)))),
             (CX+96*math.cos(theta),CY+96*math.sin(theta),plane_z(round(CY+96*math.sin(theta)))),2,'H')
    # Central axis bearings connect to the ring through thick double-web forks.
    for y in [57,257]:
        z=plane_z(y)
        for sx in [-1,1]:
            beam(a,(CX+sx*10,y,z),(CX+sx*28,y+(-8 if y<100 else 8),z),3,'F')
    # Low maintenance deck: matched pipe headers and fin banks, inset front controller.
    for x in [110,146]:
        for z in [135,151,167]:
            box(a,x-5,x+5,4,5,z-5,z+5,'H')
            for dz in [-4,-2,0,2,4]:box(a,x-4,x+4,6,9,z+dz,z+dz,'J')
            beam(a,(x,5,z),(CX,5,z),1,'F')
    for z in range(176,201):box(a,120,136,0,10,z,z,'H')
    panel(a,CX,7,200,shell='H',size=5)
    # The thin top cap is a continuous extension of the existing upper bearing.
    beam(a,(CX,278,148),(CX,285,148),3,'F')
    connect_local(a,max_gap=15)
    return a

if __name__ == '__main__':
    raise SystemExit('Historical geometry only: CT-1 is now authored in the modeling workspace.')
