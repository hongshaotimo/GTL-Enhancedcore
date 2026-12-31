"""Civic furniture, copper pipes, desert shade trees and the road network's service bays."""
from wards import N,S
from strata import patch
import numpy as np
import cv2


def bollard(q):
    q.box('iron',0,1,0)
    q.box('copper',0,2,0)
    q.box('globe',0,3,0)


def lamppost(q):
    for k,y,Y in [('slate',1,2),('copper',3,3),('gunmetal',4,7),('gold',8,8),('railcap',9,9)]:
        q.box(k,0,y,0,0,Y,0)
    q.box('iron',-2,7,0,2,7,0)
    for s in (-1,1):
        q.box('waxcap',s,8,0)
        q.box('chain',s*2,6,0)
        q.box('globe',s*2,5,0)


def bench(q):
    # +z is the back of the seat.
    q.box(q.stair('bench',S),-2,1,0,2,1,0)
    q.box('leaflime',-2,1,1,2,1,1)
    q.box('henna',-2,2,1,2,2,1)
    for s in (-3,3):
        q.box('flank',s,1,0)
        q.box('globe',s,2,0)


def shade(p,x,z,style=0,h=0,rot=0):
    # Flat, forked crowns keep sight lines open from a walking player's eye height.
    def tree(q):
        high=8+(style%3)*2
        k=['leaflime','leafgold','leafy','pink'][style%4]
        q.box('twig',0,1,0,0,high-4,0)
        q.box('twig',0,high-4,0,1,high-3,0)
        q.box('twig',1,high-3,0,1,high-1,0)
        for a,b,c,d,e in [(3,0,0,4,4),(-3,1,-2,4,3),(0,-3,-1,3,3)]:
            u=1 if a>0 else -1
            q.box('twig',min(0,a),high-4,min(b,0),max(a,0),high-4,max(0,b))
            q.box('twig',a,high-4,b,a,high+c,b)
            q.bulb(k,a,high+c,b,d,1,e)
            q.box(k,a-2,high+c+1,b-2,a+2,high+c+1,b+2,'cylinder')
            q.box('leaflime' if style!=1 else 'leafgold',a+u*2,high+c-2,b)
        q.bulb(k,0,high+1,1,3,1,4)
        q.box(k,-1,high+2,0,1,high+2,2)
    p.stamp('acacia'+str(style),tree,x,h,z,rot)
    p.land.features['shadeTrees']+=1


def cypress(q):
    q.box('fir',0,1,0,0,10,0)
    q.bulb('pine',0,7,0,2,5,2)
    q.bulb('pine',0,11,0,1,4,1)
    q.box('pine',0,16,0)


def urn(q):
    q.box('slate',-1,1,-1,1,1,1)
    q.box('copper',0,2,0)
    q.box('brickwork',-1,3,-1,1,3,1)
    q.box('jade',-1,4,-1,1,4,1)
    q.box('sage',0,5,0)
    for i in (-1,1):
        q.box('henna',i,5,0)
        q.box('fig',0,5,i)


def trough(p,x,z,rot=0,variant=0,base=0):
    def pattern(q):
        q.box('brickwork',-5,1,-2,5,1,2)
        q.box('hummock',-4,1,-1,4,1,1)
        q.box('leaflime',-4,2,-1,4,2,0)
        for i in (-5,5):
            q.box('waxcap',i,2,-2,i,2,2)
            q.box('globe',i,2,0)
        for j,k in enumerate(['fig','sage','henna','torchflower']):
            q.box(k,-3+j*2,2,1)
            q.box('henna' if (j+variant)%3 else 'sage',-3+j*2,3,-1)
    p.stamp('trough'+str(variant%3),pattern,x,base,z,rot)
    p.land.features['planters']+=1


def garden(p,x,z,rx,rz,phase=0,tree=True):
    """Walled ground bed with a flowering hedge and staggered specimens."""
    assert rx>=3 and rz>=3
    q=p.sub(x,z)
    q.floor('metal',-rx,-rz,rx,rz)
    q.floor('hummock',-rx+1,-rz+1,rx-1,rz-1)
    a=q.area(-rx+2,-rz+2,rx-2,rz-2)
    a[:]=p.land.profile('grass',below=['soil','soil'],habitat=2)
    for j in (-1,1):
        q.box('brickcap',j*rx,1,-rz+1,j*rx,1,rz-1)
        q.box('sandcap',-rx,1,j*rz,rx,1,j*rz)
        q.box('leaflime',j*(rx-1),1,-rz+1,j*(rx-1),1,rz-1)
        for v in range(-rz+2,rz-1,3):
            q.box(('sage','henna','torchflower','fig')[(phase+v+j)%4],j*(rx-1),2,v)
        for i in (-rx,rx):
            q.box('flank',i,1,j*rz)
            q.box('globe',i,2,j*rz)
    if tree:
        if phase%5==4:q.stamp('spire',cypress,0,0,0)
        else:shade(q,0,0,phase%4,rot=phase%4)
    p.land.features['walledGardens']+=1


def pipe(q,y,a,b,band=9):
    # A horizontal header along X, with bolted flanges and visible pressure dials.
    q.box('band',a,y-1,-1,b,y+1,1)
    q.box('copper',a,y,-1,b,y,-1)
    for i in range(a+2,b-1,band):
        q.box('gunmetal',i,y-2,-2,i,y+2,2)
        q.box('gold',i,y-1,-2,i,y+1,-2)
        q.box(q.stair('dial',N),i,y,-3)


def shadehouse(q):
    for s in (-6,6):
        for z in (-4,4):
            q.box('slate',s,1,z,s,2,z)
            q.box('cedarEnd',s,3,z,s,7,z)
            q.box('copper',s,6,z)
    for z in (-4,4):
        q.box('ebony',-7,7,z,7,7,z)
        for x in (-4,4):q.box('globe',x,6,z)
    for i in range(-6,7):
        h=8+(6-abs(i))//2
        q.box('redcloth' if (i+6)//2%2 else 'linen',-8,h,i,8,h,i)
    q.box('copper',-8,12,0,8,12,0)
    q.box('slate',-5,1,3,5,1,3)
    q.box('seat',-5,2,3,5,2,3)
    for x in (-6,6):q.box('globe',x,2,3)


def streetlife(p,e):
    t=p.land
    used=cv2.dilate(t.exclusion,np.ones((3,3),'u1'))
    def claim(x,z,r):
        a=patch(used,x-r,z-r,x+r,z+r)
        if a.any():return False
        a[:]=1
        p.reserve(x-r,z-r,x+r,z+r)
        return True
    for x,z,X,Z,w in sorted(e.paths,key=lambda i:-(i[2]-i[0]+i[3]-i[1])):
        vertical=x==X
        length=X-x+Z-z
        if length<85: continue
        for s in (-1,1):
            # Each shelter touches the carriageway. Reserve the full shore of
            # each planter before running the topographic distance transform.
            q=p.sub(x,z,1 if vertical else 0)
            for i in range(50 if s<0 else 105,length-24,213):
                a,b=q.at(i,s*(w+15))
                if not claim(a,b,12):continue
                stage=q.sub(i,s*(w+15),0 if s==1 else 2)
                stage.floor('brickwork',-10,-10,10,10)
                stage.floor('cream',-9,-9,9,9)
                stage.floor('buff',-5,-15,5,-7)
                stage.reserve(-5,-15,5,-7)
                stage.stamp('stall',shadehouse)
                trough(stage,0,7,variant=i)
                t.features['restStops']+=1
            for i in range(12,length-10,32):
                a,b=q.at(i,s*(w+3))
                if not claim(a,b,1):continue
                q.floor('brickwork',i-1,s*(w+3)-1,i+1,s*(w+3)+1)
                q.floor('buff',i,s*(w+2))
                q.reserve(i,s*(w+1),i,s*(w+1))
                q.floor('buff',i,s*(w+1))
                q.stamp('marker',bollard,i,0,s*(w+3))
                t.features['lanterns']+=1
                if (i-12)%64:continue
                u,v=q.at(i,s*(w+13))
                if not claim(u,v,8):continue
                q.floor('rust',i-6,s*(w+13)-6,i+6,s*(w+13)+6)
                q.floor('hummock',i-4,s*(w+13)-4,i+4,s*(w+13)+4)
                shade(q,i,s*(w+13),((i//64)+x+z)%3,rot=i//32)
                trough(q,i,s*(w+8),variant=i)
