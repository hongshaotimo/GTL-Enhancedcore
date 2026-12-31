"""Timber framing, copper lamp standards and hand-shaped specimen trees.
Except for the stamp wrappers, everything in this file can also be baked into a template.
"""
import math
from plan import N, E, S, W, FACES
from winter import material

for i,face in enumerate(FACES):
    for k,part in (('rope','cedar_garland'),('rise','cedar_garland_rise')):
        material(k+str(i),'gtl_enhancedcore:'+part+'[facing='+face+']',0x526044)
material('fence','spruce_fence',0x664933)
material('ridge','dark_prismarine_slab[type=bottom]',0x24433e)
material('butter','yellow_stained_glass',0xffce4d)
material('claret','red_concrete',0xb6242a)
material('paint','white_terracotta',0xe9d7c7)
material('window','light_gray_stained_glass_pane[east=true,west=true]',0xcbd9e4)
material('spruce','green_terracotta',0x45502b)


def bollard(q):
    q.box('slate',0,1,0)
    q.box('copper',0,2,0)
    q.box('amber',0,3,0)


def lightpost(q):
    for key,y,Y in [('slate',1,1),('basalt',2,2),('copper',3,3),('post',4,7),('warm',8,8)]:
        q.box(key,0,y,0,0,Y,0)
    q.box('ebony',-2,8,0,2,8,0)
    q.box('drift',-2,9,0,2,9,0)
    for s in (-1,1):
        q.box(q.stair('bracket',W if s==1 else E),s,7,0)
        q.box('chain',s*2,7,0)
        q.box('amber',s*2,6,0)
        q.box('berries',s,1,0)
    q.box('copper',0,9,0)
    q.box('star',0,10,0)


def lamp(p,x,z,n=0,h=0):
    p.stamp('double',lightpost,x,h,z,n,True)
    p.land.features['doubleLanterns']+=1


def seat(q):
    for x in (-2,2):
        q.box('slate',x,1,0)
        q.box('rail',x,2,0)
        q.box('slate',x,1,1)
        q.box('amber',x,2,1)
    q.box(q.stair('bench',S),-1,1,0,1,1,0)
    q.box('frost',-1,1,1,1,1,1)
    q.box('berries',-1,2,1,1,2,1)


def garland(q,r,y,sag=2,bells=True):
    # Sample the two ends of each strand at the block faces. With a step,
    # rotate a sloping segment to put its taller end at the higher neighbour.
    def height(x):
        return y-sag+round(sag*(x/(r-.5))**2)
    for x in range(1-r,r):
        a,b=height(x-.5),height(x+.5)
        assert abs(a-b)<=1
        key=q.stair('rope' if a==b else 'rise',N if a<=b else S)
        q.box(key,x,min(a,b),0)
        if x%4==0:
            q.box('chime' if x==0 and bells else 'amber',x,min(a,b)-1,0)


def spruce(q,r=3,lit=False):
    """Asymmetric tiers, dark skirts, white shoulders and a thin leading shoot."""
    h=3*r+4
    q.box('fir',0,1,0,0,h-1,0)
    layer=0
    for y in range(3,h-2,3):
        b=max(1,round(r*(1-.86*(y-3)/(h-4))))
        q.box('pine',-b,y,0,b,y,0)
        q.box('pine',0,y,-b,0,y,b)
        q.box('pine',-b+1,y,-b+1,b-1,y+1,b-1,'cylinder')
        a=max(1,b-1)
        q.box('frost',-a,y+1,-a,a,y+1,a,'cylinder')
        q.box('frost',-a+1,y+2,-a+1,a-1,y+2,a-1,'cylinder')
        if b>1:
            q.box('pine',-b,y,-1,b,y,1)
            q.box('pine',-1,y,-b,1,y,b)
        for n in range(4):
            s=q.sub(0,0,n)
            if b>1:
                t=(n+layer)%2
                s.box('frost',-1,y+t,-b,1,y+t,-b+1)
            if lit and (n+layer)%3!=0:
                s.box('amber' if layer%2==0 else 'chime',0,y-1,-b)
        layer+=1
    q.box('frost',0,h-2,0,0,h,0)
    q.box('frost',-1,h-2,0,1,h-2,0)
    q.box('frost',0,h-2,-1,0,h-2,1)
    q.box('star' if lit else 'drift',0,h+1,0)


def fir(p,x,z,r=3,lit=False,h=0):
    p.stamp(('holiday' if lit else 'spruce')+str(r),lambda q:spruce(q,r,lit),x,h,z)
    p.land.features['specimenTrees']+=1


def window(q,w=2,h=4):
    # A recessed frosted light with a heavy lintel and a sill of red berries.
    q.box('ebony',-w-1,0,0,w+1,h+1,0)
    q.box('paper',-w,1,0,w,h,0)
    q.box('glass',-w,1,-1,w,h,-1)
    q.box('ebony',0,1,-1,0,h,-1)
    q.box('timber',-w,h-1,-1,w,h-1,-1)
    q.box('cedar',-w-1,0,-1,w+1,0,-1)
    q.box('soffit',-w-1,h+1,-1,w+1,h+1,-1)
    q.box('cedar',-w,0,-2,w,0,-2)
    q.box('berries',-w,1,-2,w,1,-2)
    for j in (-w-1,w+1):
        q.box('post',j,1,-1,j,h,-1)
        q.box('icicles',j,h,-2)
        q.box('drift',j,h+2,-1)
        q.box('seat',j,h+1,-2)


def gable(q,half,d,eaves,body='paint',rake='deep',open_end=False,steep=False):
    """A true gable. Purlins, framed ends and rakes are visible from inside."""
    for x in range(-half-2,half+3):
        rise=half+2-abs(x)
        roof=eaves+(rise*5//4 if steep else rise*4//5)
        q.box('ebony',x,roof-1,-d-2,x,roof,d+2)
        q.box(rake,x,roof,-d-2,x,roof,d+2)
        q.box('snow',x,roof+1,-d-2,x,roof+1,d+2)
        if abs(x)%4==1:
            q.box('icicles',x,roof-2,-d-2)
            q.box('icicles',x,roof-2,d+2)
        if abs(x)>half:continue
        for z in (-d,d):
            q.box(body,x,eaves-1,z,x,roof-1,z)
            sign=-1 if z<0 else 1
            if x%5==0:q.box('timber',x,eaves-1,z+sign,x,roof-1,z+sign)
            q.box('post',x,roof-2,z+sign,x,roof-1,z+sign)
            q.box('cedar',x,roof-1,z+2*sign)
            if abs(x)<half-4:
                q.box('timber',x,eaves-1+abs(x)//2,z+sign)
    height=eaves+((half+2)*5//4 if steep else (half+2)*4//5)
    q.box('riser',0,height+1,-d-3,0,height+1,d+3)
    q.box('drift',0,height+2,-d-3,0,height+2,d+3)
    for sign in (-1,1):
        z=(d+1)*sign
        q.box('ebony',-half-1,eaves-1,z,half+1,eaves-1,z)
        q.box('copper',0,height+1,z+2*sign)
        q.box('star',0,height+2,z+2*sign)
        for x in range(-half+3,half,6):
            q.box('chime',x,eaves-2,z)
        a=q.sub(0,z,S if sign>0 else N,y=eaves+1)
        if half>=9:
            window(a,1,3 if half<12 else 4)
        else:
            a.box('paper',-1,0,0,1,1,0)
            a.box(a.stair('wreath',N),0,1,-1)
    if not open_end:
        for sign in (-1,1):
            q.box('post',sign*half,1,-d,sign*half,eaves-1,d)
            for z in range(-d+2,d,5): q.box('icicles',sign*(half+2),eaves-2,z)


def truss(q,r,y):
    q.box('post',-r,y,0,r,y,0)
    for s in (-1,1):
        for j in range(1,4):q.box('timber',s*(r-j),y-4+j,0,s*(r-j),y-3+j,0)
        q.box('copper',s*r,y-1,0)
        q.box('chain',s*(r-4),y-1,0)
        q.box('amber',s*(r-4),y-2,0)


def hall(q,r,d,eave,k):
    """Machine house with open front and sides. The floor stays entirely editable."""
    for z in (-d,0,d):
        truss(q.sub(0,z),r,eave-1)
        for x in (-r,r):
            q.box('post',x,1,z,x,eave-1,z)
            q.box('slate',x,1,z,x,2,z)
            q.box('copper',x,3,z)
            q.box(q.stair('wreath',N),x,5,z-1)
    q.box('rock',-r+1,1,d,r-1,2,d)
    q.box('cedar',-r+1,3,d,r-1,eave-2,d)
    for j in (-r+4,0,r-4):window(q.sub(j,d,y=3),2,4)
    for x in (-r,r):
        q.box('ebony',x,eave-1,-d,x,eave-1,d)
        q.box('cedar',x,1,1,x,1,d-1)
        q.box('berries',x,2,1,x,2,d-1)
        for z in range(-d+2,d-1,4):
            q.box('icicles',x+(-2 if x<0 else 2),eave-2,z)
        for z in (-d+1,-d+2,d-2,d-1):
            s=-1 if x<0 else 1
            q.box(q.stair('woodpile',E if x>0 else W),x+s,1,z)
    gable(q,r,d,eave,'paint' if k!=1 else 'cream',('deep','brick','patina')[k],True)
    garland(q.sub(0,-d-1),r-1,eave-2)
    for s in (-1,1):
        q.box('quarry',s*r,1,-d-1)
        q.box('amber',s*r,2,-d-1)


def chalet(q,k):
    """An open shelter with two galleries, a lighted loft and a stone chimney."""
    gable(q,13,10,15,('ivory','paint','cream')[k],('deep','brick','patina')[k],steep=k==1)
    for n in (N,S):
        a=q.sub(0,0,n)
        for v in (-13,13):
            a.box('rock',min(v,6 if v>0 else -6),1,-10,max(v,6 if v>0 else -6),2,-10)
            a.box('timber',min(v,6 if v>0 else -6),3,-10,max(v,6 if v>0 else -6),7,-10)
        for j in (-9,9): window(a.sub(j,-10,y=2))
        a.box('post',-13,8,-10,13,8,-10)
        a.box('paint',-13,9,-10,13,13,-10)
        for x in (-10,0,10): window(a.sub(x,-10,y=9),1,3)
        for x in (-6,6):
            a.box('post',x,1,-10,x,14,-10)
            a.box('copper',x,2,-10)
            a.box(a.stair('wreath',N),x,5,-11)
        truss(a.sub(0,-10),6,8)
        garland(a.sub(0,-11),5,8,1)
        for j in range(5):
            a.box('deep',-7,8+j,-15+j,7,8+j,-15+j)
            a.box('snow',-7,9+j,-15+j,7,9+j,-15+j)
        for v in (-6,6):
            a.box('post',v,1,-15,v,7,-15)
            a.box('quarry',v,1,-15,v,2,-15)
            a.box('soffit',v,8,-16)
            a.box('chime',v,7,-16)
        for v in (-4,4): a.box('icicles',v,7,-15)
    for n in (E,W):
        a=q.sub(0,0,n)
        a.box('rock',-9,1,-13,9,2,-13)
        a.box('cedar',-9,3,-13,9,13,-13)
        a.box('post',-10,8,-13,10,8,-13)
        a.box('post',-10,14,-13,10,14,-13)
        for j in (-5,5):
            window(a.sub(j,-13,y=2))
            window(a.sub(j,-13,y=9),2,3)
            a.box('cedar',j-2,1,-11,j+2,1,-11)
            a.box('seat',j-2,1,-10,j+2,1,-10)
        a.box('post',0,1,-13,0,13,-13)
        a.box(a.stair('woodpile',N),-2,1,-14,2,1,-14)
    q.box('plank',-12,8,-9,12,8,9)
    q.box('paper',-2,8,-1,2,8,1)
    q.box('cedar',-4,8,-3,4,8,-3)
    q.box('cedar',-4,8,3,4,8,3)
    for x in (-4,4):
        for z in (-3,3):
            q.box('chain',x,6,z,x,7,z)
            q.box('amber',x,5,z)
    q.box('rock',5,1,4,7,29,6)
    q.box('slate',4,29,3,8,29,7)
    q.box('copper',5,30,4,7,30,6)
    q.box('shade',6,30,5)
    q.edge('drift',5,31,4,7,6)
    q.box('quarry',4,1,3,8,4,7)
    q.box('ebony',3,5,2,9,5,7)
    q.box('light',5,1,3,7,2,3)
    q.box('glass',5,1,2,7,2,2)
    for x in (4,8):
        q.box('amber',x,6,3)
        q.box(q.stair('woodpile',N),x,1,2)
    frontage(q,k)


def cottage(p,x,z,n=0,k=0):
    q=p.sub(x,z,n)
    q.reserve(-17,-16,17,16)
    q.floor('cedar',-14,-10,14,10)
    q.rim('post',-14,-10,14,10)
    q.floor('timber',-7,-16,7,16)
    q.floor('wine',-2,-11,2,11)
    for i in (-3,3):q.floor('copper',i,-11,i,11)
    q.stamp('inn'+str(k),lambda a:chalet(a,k),directional=True)
    p.land.features['lodges']+=1


def frontage(q,k):
    # Distinct shopfronts for the lodges. Everything remains inside the tile
    # used by cottage(), including the roof lantern and projecting balconies.
    if k==1:
        # An open loft with red window shutters and garlands across the balcony.
        q.box('ebony',-12,13,-14,12,13,-10)
        for x in (-12,-8,-4,0,4,8,12):
            q.box('post',x,14,-14,x,15,-14)
            q.box('copper',x,16,-14)
            if x%8==0:q.box('amber',x,17,-14)
            q.box('timber',x,12,-13,x,12,-11)
        q.box('timber',-12,15,-14,12,15,-14)
        q.box('frost',-12,14,-14,12,14,-14)
        q.box('timber',-12,14,-15,12,14,-15)
        q.box('berries',-12,15,-15,12,15,-15)
        for j in (-1,1):
            for x in (3,7,12):q.box('wine',j*x,9,-11,j*x,12,-11)
        garland(q.sub(0,-15),11,18,2,False)
    elif k==2:
        # A small ridgeline cupola with a copper lantern box.
        q.box('fir',-3,23,-3,3,29,3)
        q.box('post',-4,28,-4,4,29,4)
        q.box('paper',-2,30,-2,2,34,2)
        for i in range(4):
            a=q.sub(0,0,i)
            a.box('glass',-2,30,-3,2,34,-3)
            for j in (-3,0,3):
                a.box('post',j,30,-3,j,34,-3)
            a.box('copper',-3,32,-3,3,32,-3)
        for r in range(5,-1,-1):
            y=40-r
            q.box('patina',-r,y,-r,r,y,r)
            q.box('snow',-r,y+1,-r,r,y+1,r)
        q.box('star',0,42,0)
        for j in (-10,10):
            for x in range(j-3,j+4):
                q.box('wine' if x%2 else 'cream',x,9,-13,x,9,-12)
                q.box('drift',x,10,-13)
            q.box('chime',j,8,-13)
    else:
        # A shop sign in a carved frame, with a wreath of fir branches.
        for x in (-10,10):
            q.box('timber',x-1,7,-13,x+1,7,-12)
            q.box('warm',x,6,-13)
            q.box('amber',x,5,-13)
        q.box('post',0,23,-14,0,23,-10)
        q.box('timber',0,19,-14,0,19,-11)
        for i in range(25):
            x=round(math.cos(i*math.tau/25)*4)
            y=round(math.sin(i*math.tau/25)*4)
            q.box('pine' if i%3 else 'frost',x,19+y,-14)
            if i%3==1:q.box('star',x,19+y,-15)
        q.box('wine',-1,15,-15,1,15,-15)
        for s in (-1,1):
            q.box('wine',s*2,14,-15,s*2,14,-15)
            q.box('gold',s,15,-15)
        q.box('star',0,19,-14)
