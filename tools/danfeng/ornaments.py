"""Small Minecraft block-model source. All faces refer to textures already supplied by the client."""
import json

from inventory import ROOT


ASSETS=ROOT/'src/main/resources/assets/gtl_enhancedcore'


def cube(texture,x,y,z,X,Y,Z,rotation=None,faces=('up','down','north','south','east','west')):
    element={'from':[x,y,z],'to':[X,Y,Z],
             'faces':{direction:{'texture':'#'+texture} for direction in faces}}
    if rotation:
        axis,angle,origin=rotation
        element['rotation']={'axis':axis,'angle':angle,'origin':origin}
    return element


def lotus():
    textures={'pad':'green_terracotta','pad2':'moss_block','edge':'pink_concrete','heart':'yellow_wool',
              'cream':'white_concrete','blush':'pink_wool','particle':'pink_wool'}
    # A slotted green pad at water height. Independent inner and outer petals
    # meet a raised golden centre. The outer tips lean away from the stamens.
    pieces=[cube('pad2',1,0,4,15,.94,12),cube('pad',3,0,2,13,.90,4),
            cube('pad2',5,0,1,11,.88,2),cube('pad',3,0,12,7,.92,14),
            cube('pad2',8,0,12,13,.91,15),cube('heart',6,1.5,6,10,5,10)]
    for a in (-1,1):
        def ordered(x,X):
            return sorted((8+a*x,8+a*X))
        lo,hi=ordered(1,6.2)
        pieces += [
            cube('edge',lo,1,6,hi,2.4,10,('z',22.5*a,[8,1,8])),
            cube('edge',6,1,lo,10,2.4,hi,('x',-22.5*a,[8,1,8]))]
        lo,hi=ordered(1.15,4.7)
        pieces += [
            cube('cream',lo,2,6.3,hi,3,9.7,('z',45*a,[8,2,8])),
            cube('cream',6.3,2,lo,9.7,3,hi,('x',-45*a,[8,2,8]))]
        l,h=ordered(1.8,4.7)
        for b in (3.5,9.5):
            pieces.append(cube('blush',l,1.5,b,h,4.1,b+3,('z',22.5*a,[8,1.5,8])))
    return textures,pieces


def leaves():
    textures={'red':'red_concrete','amber':'orange_concrete','gold':'yellow_terracotta',
              'twig':'brown_terracotta','particle':'orange_terracotta'}
    pieces=[]
    # Cutout silhouettes a fraction above the stone, with small stems.
    for j,(x,z,colour,angle) in enumerate(((4,5,'red',22.5),(11,10,'amber',-45),(5,13,'gold',-22.5))):
        scale=(1,.9,.63)[j]
        y=.18+.08*j
        rotation=('y',angle,[x,y,z])
        def bit(key,a,b,c,d):
            pieces.append(cube(key,x+a*scale,y,z+b*scale,x+c*scale,y+.055,z+d*scale,
                               rotation,faces=('up','down')))
        bit('twig',-.23,1,.23,3.3)
        bit(colour,-1.8,-1,1.8,1.1)
        bit(colour,-.6,-3,.6,-1)
        bit(colour,-2.8,-1.7,-1.8,0)
        bit(colour,1.8,-1.7,2.8,0)
        bit(colour,-.9,1.1,.9,1.55)
    return textures,pieces


def models():
    for name,fn in [('pond_lotus',lotus),('fallen_maple_leaves',leaves)]:
        palette,geometry=fn()
        data={'ambientocclusion':False,'render_type':'minecraft:cutout_mipped',
              'textures':{k:'minecraft:block/'+v for k,v in palette.items()},'elements':geometry}
        state={'variants':{'':[{'model':'gtl_enhancedcore:block/'+name,'y':r} for r in (0,90,180,270)]}}
        for folder,item in (('blockstates',state),('models/block',data)):
            yield ASSETS/folder/(name+'.json'),(json.dumps(item,separators=(',',':'))+'\n').encode()
