"""Local building coordinates and the four gardens around the AE court."""
from math import sin, cos, pi
import cv2

from terrain import HALF, turn, circle, box, poly, chamfer, path, FACES


class Frame:
    """North is local -z. Paving, furniture and the portico rotate with the entrance."""
    def __init__(self, scene, x=0, z=0, n=0):
        self.s = scene
        self.g = scene.land
        self.x,self.z,self.n=x,z,n

    def at(self, x,z):
        dx,dz = turn(x,z,self.n)
        return self.x+dx,self.z+dz

    def part(self, name, x,z, n=0):
        if name=='bench':
            name='bench_'+FACES[(n+self.n+2)%4]
        self.s.place(name,*self.at(x,z),self.n+n)

    def b(self, m,x,y,z,xx=None,yy=None,zz=None,shape='box',**kwargs):
        a,c = self.at(x,z)
        u,v = self.at(x if xx is None else xx,z if zz is None else zz)
        self.s.direct.b(m,a,y,c,u,yy,v,shape,**kwargs)

    def color(self,m):
        return m if isinstance(m,int) else self.g.profile(m)

    def rect(self, m, x,z,xx=None,zz=None,k=0):
        xx,zz=x if xx is None else xx,z if zz is None else zz
        if k:
            self.poly(m,chamfer(min(x,xx),min(z,zz),max(x,xx),max(z,zz),k))
        else:
            a,b = self.at(x,z)
            c,d = self.at(xx,zz)
            box(self.g.floor,(min(a,c),min(b,d),max(a,c),max(b,d)),self.color(m))

    def poly(self,m,pts):
        poly(self.g.floor, [self.at(x,z) for x,z in pts],self.color(m))

    def disc(self,m,x,z,r,thickness=-1):
        circle(self.g.floor,*self.at(x,z),r,self.color(m),thickness)

    def line(self,m,pts,width):
        path(self.g.floor,[self.at(*v) for v in pts],width,self.color(m))

    def basin(self,x,z,rx,rz,rim='rim',natural=False):
        cx,cz=self.at(x,z)
        for i,material in ((3,'paver'),(2,rim),(0,self.g.profile('water',below=['water','pebble'],color=0x59b6b1)),
                           (-3,self.g.profile('water',below=['water','water','patina'],color=0x439ba7))):
            if natural and i>0: continue
            if rx+i<1 or rz+i<1: continue
            cv2.ellipse(self.g.floor,(cx+HALF,cz+HALF),(rx+i,rz+i),self.n*90,0,360,self.color(material),-1)
        for a in range(8):
            dx = round(.77*rx*cos(a*pi/4))
            dz = round(.77*rz*sin(a*pi/4))
            self.rect(self.g.profile('water',below=['sea'],color=0x6ac1be),x+dx,z+dz)
            if a%2:
                self.rect(self.g.profile('water',below=['water','pebble'],above=['lily'],color=0x6f9e51),x+dx+1,z+dz)

    def tree(self,x,z,kind=0,n=0):
        self.disc('rim',x,z,6)
        self.disc('moss',x,z,5)
        self.disc('earth',x,z,3)
        self.part('tree'+str(kind),x,z,n)
        for j in range(4):
            dx,dz=turn(0,5,j)
            self.b('bloom' if (j+n)%2 else 'hedge',x+dx,1,z+dz)
            dx,dz=turn(2,4,j)
            self.b('hedge',x+dx,1,z+dz)
            dx,dz=turn(-2,4,j)
            self.b('flower',x+dx,1,z+dz)

    def rockery(self,x,z,n=0):
        self.disc('shore',x,z,4)
        self.disc('moss',x,z,3)
        self.rect('moss',x-3,z-2,x+3,z+2)
        self.rect('moss',x-2,z-3,x+2,z+3)
        self.part('littoral',x,z,n)

    def iris(self,x,z,n=0):
        """Low planted crescent with a few bright flowers. X and Z are local to the garden."""
        for u,v,m in [(-3,0,'hedge'),(-2,1,'bloom'),(-2,0,'leaf'),(-1,0,'hedge'),(-1,1,'hedge'),
                      (0,-1,'flower'),(0,0,'bloom'),(1,1,'flower'),(1,0,'blue_orchid'),
                      (2,-1,'hedge'),(2,0,'bloom'),(3,0,'hedge'),(3,1,'flower')]:
            i,j=turn(u,v,n)
            self.rect('moss',x+i,z+j)
            self.b(m,x+i,1,z+j)
        i,j=turn(-2,0,n)
        self.b('bloom',x+i,2,z+j)

    def pavilion(self,x,z,n,color,long=False):
        rx,rz = ((11 if long else 7),6)
        if n%2: rx,rz=rz,rx
        self.rect('log',x-rx,z-rz,x+rx,z+rz,2)
        self.rect('plank',x-rx+1,z-rz+1,x+rx-1,z+rz-1,1)
        self.rect('oak',x-rx+2,z-rz+2,x+rx-2,z+rz-2,1)
        self.part(('gallery_' if long else 'pavilion_')+color,x,z,n)

    def planting(self,x,z,m='bloom',r=2):
        self.disc('moss',x,z,r)
        self.b('hedge',x-r,1,z,x+r,1,z)
        self.b(m,x-r+1,1,z-1,x+r-1,1,z-1)
        self.b('hedge',x-r+1,1,z+1,x+r-1,1,z+1)
        self.b(m,x-r+1,2,z,x+r-1,2,z)


def hub(scene):
    f=Frame(scene)
    # Four L-shaped bays, open to the central gallery. Cable space below is supplied by PlotLayout.
    f.rect('tile',-80,-80,79,79,15)
    f.disc('rim',0,0,49)
    for i in range(4):
        a=Frame(scene,n=i)
        color = ('jade','patina')[i%2]
        a.rect('clay',-8,28,8,85)
        a.rect('cream',-5,26,5,85)
        a.rect('rim',-3,28,3,85)
        for side in (-1,1):
            a.rect(color,side*7,32,side*7,78)
            for v in range(42,81,9):
                a.rect('warm',side*7,v)
        a.basin(23,23,14,14)
        a.tree(19,20,0,i%2)
        a.iris(26,10)
        a.iris(10,26,1)
        a.rockery(36,20,i)
        a.part('snow_lamp',36,15)
        a.iris(24,36,2)
        a.disc('log',31,32,6)
        a.disc('plank',31,32,5)
        a.part('bench',31,34)
        a.part('rail',31,28)
        a.part('pier_'+color,27,33)
        a.part('pier_'+color,35,33)
        for u,v,w,d in ((11,42,73,73),(42,11,73,42)):
            a.rect('paver',u,v,w,d,4)
            a.rect('rim',u+1,v+1,w-1,d-1,4)
            a.rect('tile',u+2,v+2,w-2,d-2,3)
        a.rect('tile',44,37,71,47)
        for x in range(16,72,9):
            a.rect('warm',x,71)
            a.rect('warm',71,x)
        for x,z in ((11,45),(45,11),(74,43),(43,74),(73,73)):
            a.part('pier_'+color,x,z)
        a.part('gate_'+color,0,39)
        a.planting(13,40)
        a.planting(40,13)
        a.planting(36,36,'hedge',3)
        a.part('bench',8,59,3)
        a.part('bench',-8,59,1)
        for q,sign in enumerate((-1,1)):
            a.tree(21*sign,81,(i+q)%3,q+1)
            a.part('lantern_'+color,9*sign,76,(-sign)%4)
    f.disc('log',0,0,17)
    f.disc('plank',0,0,16)
    f.disc('rim',0,0,15)
    f.disc('jade',0,0,13)
    f.disc('white',0,0,12)
    f.disc('rim',0,0,9)
    f.disc('tile',0,0,8)
    for n in range(4):
        a=Frame(scene,n=n)
        a.poly('jade',[(0,11),(-3,4),(0,2),(3,4)])
        a.poly('patina',[(0,9),(0,3),(2,4)])
        a.poly('copper',[(2,3),(6,7),(3,2)])
        a.rect('warm',0,13)
        a.rect('sea',0,6)
        a.part('bollard',11,12)
    f.disc('slate',0,0,3)
    f.disc('gold',0,0,2)
    f.disc('teak',0,0,1)


def shared(scene):
    """Four clear work decks. Each garden overlooks the water from a different shore."""
    for n in range(4):
        a=Frame(scene,n=n)
        color=('jade','patina')[n%2]
        flower=(0,1,2,0)[n]
        a.rect('rim',80,80,223,223,5)
        a.rect('plank',85,85,218,218,6)
        a.rect('grass',88,88,215,215,7)
        a.rect('clay',91,91,212,212,7)
        a.rect('grass',97,97,206,206,10)
        a.rect('paver',102,102,202,166,6)
        a.rect('rim',103,103,201,165,6)
        a.rect('tile',105,105,199,163,5)
        a.rect('clay',108,108,196,160,4)
        for v in (104,164):
            for u in range(112,197,12):
                a.rect('warm',u,v)
                a.rect(color,u-2,v,u-1,v)
                a.rect(color,u+1,v,u+2,v)
        a.basin(151,187,(42,46,38,44)[n],(13,12,15,14)[n])
        a.rect('log',145,165,157,190)
        a.rect('plank',146,165,156,190)
        a.pavilion(151,188,0,color,n%2==0)
        for x in (145,157):
            a.part('pier_'+color,x,169)
            a.part('rail',x,176,1)
        for x,z,kind in ((108,177,3),(195,194,flower),(206,102,flower),(97,130,flower),
                         (126,201,(flower+1)%3),(174,202,3),(201,170,2)):
            a.tree(x,z,kind,(x+z+n)%4)
        for x,z in ((117,174),(135,201),(166,171),(185,199),(110,194)):
            a.rockery(x,z,(x+n)%4)
        for x,z in ((117,200),(140,173),(164,201),(179,171),(193,178),(125,171),(130,172)):
            a.iris(x,z,(x+n)%4)
        for x,z in ((112,187),(135,172),(180,201),(169,199),(188,175)):
            a.part('snow_lamp',x,z)
            a.disc('moss',x,z,2)
        a.rect('moss',167,199,168,201)
        for z in (111,141,183,207):
            a.part('lantern_'+color,89,z,1)
            a.part('lantern_'+color,214,z,3)
        a.part('trellis_'+color,151,98)
        a.part('bench',178,168,2)
        a.part('bench',124,168,2)
        for z in (110,120,141,153):
            a.planting(99,z)
            a.planting(205,z)
        for x in (114,126,138,162,174,186):
            a.planting(x,98,'hedge' if x%4 else 'bloom')
        for x,z in ((102,102),(202,102),(102,166),(202,166)):
            a.part('pier_'+color,x,z)
        # Channels framed by the village bridges, with covered seating half-way across.
        for sign in (-1,1):
            a.rect('clay',sign*6,81,sign*82,87)
            a.rect('clay',sign*6,218,sign*82,224)
            a.basin(20*sign,157,12,56,natural=True)
        a.rect('log',-7,91,7,217)
        a.rect('plank',-6,91,6,217)
        a.rect('oak',-4,91,4,217)
        for sign in (-1,1):
            for z in (106,139,174,206):
                a.rect('log',sign*6,z-3,sign*34,z+3)
                a.rect('plank',sign*5,z-2,sign*34,z+2)
                for dz in (-3,3):
                    a.part('rail',sign*17,z+dz)
                a.part('pier_'+color,sign*27,z-3)
                a.part('pier_'+color,sign*27,z+3)
            for z in (96,117,128,150,163,184,195,214):
                a.part('rail',7*sign,z,1)
            for z in (122,190):
                a.part('lantern_'+color,7*sign,z,(-sign)%4)
            a.pavilion(sign*19,157,1,color)
            a.rect('oak',sign*5,155,sign*16,159)
            a.part('pier_'+color,7*sign,152)
            a.part('pier_'+color,7*sign,162)
            # Loose tree groups screen the shared work decks beyond the first small plots.
            for x,z,kind in ((67,104,3),(76,126,(n+1)%3),(75,177,1),(65,204,n%3)):
                a.tree(x*sign,z,kind,(n+sign)%4)
            for x,z in ((59,116),(70,137),(66,194),(56,209),(36,122),(41,190)):
                a.iris(x*sign,z,(x+n)%4)
    for n in range(4):
        a=Frame(scene,n=n)
        a.rect('clay',148,80,154,105)
        a.rect('clay',148,207,154,239)
        a.rect('clay',80,148,105,154)
        a.rect('clay',198,148,239,154)
    f=Frame(scene)
    for x in (-152,152):
        for z in (-219,85):
            f.rect('rim',x-3,z-3,x+3,z+3,1)
            f.rect('jade',x-2,z-2,x+2,z+2,1)
            f.rect('white',x-1,z-1,x+1,z+1)
