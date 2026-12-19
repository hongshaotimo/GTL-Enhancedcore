"""Compile and render the shipping GLSL in a hidden OpenGL context.

Requires moderngl, numpy and Pillow. No game instance or player save is touched.
The resulting images are diagnostics, not screenshots of Minecraft compatibility.
"""
import json
import math
from pathlib import Path
import moderngl
import numpy as np
from PIL import Image, ImageDraw

ROOT = Path(__file__).resolve().parents[1]
SHADERS = ROOT/'src/main/resources/assets/gtl_enhancedcore/shaders/core'
OUTPUT = ROOT/'build/reports/black-hole'


def main():
    OUTPUT.mkdir(parents=True, exist_ok=True)
    ctx = moderngl.create_standalone_context(require=320)
    program = ctx.program(vertex_shader=(SHADERS/'singularity.vsh').read_text(),
                          fragment_shader=(SHADERS/'singularity.fsh').read_text())
    spec = json.loads((SHADERS/'singularity.json').read_text())
    for uniform in spec['uniforms']:
        assert uniform['name'] in program, ('Missing/optimized-out uniform', uniform['name'])
    faces=[[[1,-1,-1],[1,-1,1],[1,1,1],[1,1,-1]],
           [[-1,-1,1],[-1,-1,-1],[-1,1,-1],[-1,1,1]],
           [[-1,1,-1],[1,1,-1],[1,1,1],[-1,1,1]],
           [[-1,-1,1],[1,-1,1],[1,-1,-1],[-1,-1,-1]],
           [[1,-1,1],[-1,-1,1],[-1,1,1],[1,1,1]],
           [[-1,-1,-1],[1,-1,-1],[1,1,-1],[-1,1,-1]]]
    vertices = np.array([face[i] for face in faces for i in [0,1,2,0,2,3]],'f4')*8.1
    vao = ctx.simple_vertex_array(program, ctx.buffer(vertices.tobytes()), 'Position')
    color = ctx.texture((640,640), 4)
    depth = ctx.depth_renderbuffer((640,640))
    fbo = ctx.framebuffer([color], depth)
    ctx.enable(moderngl.BLEND | moderngl.DEPTH_TEST | moderngl.CULL_FACE)
    ctx.blend_func = (moderngl.SRC_ALPHA, moderngl.ONE_MINUS_SRC_ALPHA,
                      moderngl.ONE, moderngl.ONE_MINUS_SRC_ALPHA)
    ctx.depth_func = '<='
    program['DiskTangent'].value = (1,0,0)

    def render(inclination, phase=0, perspective=False, clear_depth=1, sky=False,
               distance=21, horizontal=0, viewport=(0,0,640,640),
               field_view=None,projection_override=None):
        near, far = .1, 100
        if perspective:
            f = 1/math.tan(math.radians(48)/2)
            projection = np.array([[f*viewport[3]/viewport[2],0,0,0],[0,f,0,0],[0,0,-(far+near)/(far-near),-2*far*near/(far-near)],
                                   [0,0,-1,0]], dtype='f4')
        else:
            projection = np.array([[1/8.5,0,0,0],[0,1/8.5,0,0],[0,0,-2/(far-near),-(far+near)/(far-near)],
                                   [0,0,0,1]], dtype='f4')
        if projection_override is not None:projection=projection_override
        program['ProjMat'].write(projection.T.astype('f4').tobytes())
        view=np.eye(4,dtype='f4') if field_view is None else field_view
        if field_view is None:view[:3,3]=[horizontal,0,-distance]
        program['FieldViewMat'].write(view.T.astype('f4').tobytes())
        program['InverseFieldViewMat'].write(np.linalg.inv(view).T.astype('f4').tobytes())
        ctx.front_face='cw' if np.linalg.det(view)<0 else 'ccw'
        angle = math.radians(inclination)
        program['DiskNormal'].value = (0,math.cos(angle),math.sin(angle))
        program['PhaseTime'].value = phase
        background = (.44,.63,.85,1) if sky else (.018,.026,.043,1)
        fbo.use()
        ctx.viewport = viewport
        fbo.depth_mask = True
        fbo.clear(*background, depth=clear_depth)
        with ctx.query(time=True) as timing:
            for opaque in [1,0]:
                program['OpaquePass'].value = opaque
                fbo.depth_mask = bool(opaque)
                vao.render()
        pixels = np.frombuffer(fbo.read(components=4), 'u1').reshape(640,640,4)[::-1].copy()
        return pixels, timing.elapsed/1e6

    cases = [('front',12,False,False),('upper',40,False,False),('pole',85,False,False),
             ('edge',0,False,False),('below',-25,False,False),('perspective_sky',18,True,True)]
    sheet = Image.new('RGB',(1920,1340),(10,13,18))
    draw = ImageDraw.Draw(sheet)
    report = {'renderer':ctx.info['GL_RENDERER'],'cases':{}}
    for index,(name,angle,perspective,sky) in enumerate(cases):
        pixels,ms = render(angle,perspective=perspective,sky=sky)
        background = pixels[0,0,:3]
        changed = (np.max(np.abs(pixels[:,:,:3].astype(int)-background),axis=2)>3)
        assert changed.sum()>5000, (name,'Blank field')
        assert not changed[:20].any() and not changed[-20:].any(),(name,'Proxy edge visible')
        assert not changed[:,:20].any() and not changed[:,-20:].any(),(name,'Proxy edge visible')
        core = pixels[260:380,260:380,:3]
        assert (core.max(axis=2)<10).sum()>9000, (name,'Horizon not black')
        assert (pixels[:,:,:3].min(axis=2)>248).sum()==0,(name,'White saturation')
        Image.fromarray(pixels).save(OUTPUT/(name+'.png'))
        x,y=(index%3)*640,(index//3)*670
        sheet.paste(Image.fromarray(pixels).convert('RGB'),(x,y))
        draw.text((x+12,y+644),name,fill='white')
        report['cases'][name]={'visible_pixels':int(changed.sum()),'gpu_ms':round(ms,3)}
    first,_=render(12,phase=0)
    later,_=render(12,phase=25)
    animation_change=float(np.abs(first.astype(float)-later.astype(float)).mean())
    assert animation_change>.03,'Flow animation is static'
    hidden,_=render(12,clear_depth=.01)
    assert np.all(hidden==hidden[0,0]),'Field draws through a foreground occluder'
    reflected=np.eye(4,dtype='f4');reflected[0,0]=-1;reflected[2,3]=-21
    mirrored,_=render(12,field_view=reflected)
    assert np.abs(mirrored.astype(float)-first[:,::-1].astype(float)).mean()<1,'Mirrored volume disappeared or doubled'
    for distance in [8,12,40,80]:
        pixels,_=render(12,perspective=True,distance=distance)
        changed=(pixels[:,:,:3]!=pixels[0,0,:3]).any(axis=2)
        assert changed.sum()>1000,('Missing near/far field',distance)
    shifted,_=render(12,perspective=True,horizontal=5)
    assert shifted[320,480,:3].max()<10,'Field does not follow its projected center'
    preview,_=render(40,viewport=(128,128,384,384))
    assert (preview[:128]==preview[0,0]).all(),'JEI viewport leak'
    assert preview[320,320,:3].max()<10,'JEI viewport lost its core'
    widescreen,_=render(12,perspective=True,viewport=(0,140,640,360))
    assert widescreen[320,320,:3].max()<10,'Widescreen core missing'
    render(12)
    depth_values=np.frombuffer(fbo.read(attachment=-1,components=1,dtype='f4'),'f4').reshape(640,640)[::-1]
    assert depth_values[320,320]<1 and depth_values[0,0]==1,'Opaque horizon depth missing or viewport contaminated'
    assert np.all(depth_values[170:185,310:330]==1),'Translucent disk must not write an opaque depth sheet'
    report.update(animation_mean_change=animation_change,foreground_depth_test=True,
                  shader_compiled=True,transparent_edges=True,near_far_views=4,
                  off_center_anchor=True,preview_viewport=True,widescreen=True,
                  opaque_core_depth=True,transparent_disk_no_depth_write=True,mirrored_volume=True)
    # Matrices are produced by the actual Java helper, not duplicated in Python.
    fixtures=ROOT/'build/reports/black-hole-camera-frames.json'
    assert fixtures.exists(),'Run the Java regression suite to create real frame fixtures first'
    errors=[]
    for frame in json.loads(fixtures.read_text()):
        view=np.array(frame['field_view_column_major'],'f4').reshape(4,4).T
        projection=np.array(frame['projection_column_major'],'f4').reshape(4,4).T
        pixels,_=render(12,perspective=True,sky=True,field_view=view,projection_override=projection,
                        viewport=(0,140,640,360))
        x,y=frame['expected_center_ndc']
        px,py=round((x+1)*320),round((1-y)*180+140)
        assert pixels[py,px,:3].max()<12,('Core detached during camera movement',frame['yaw'],frame['pitch'])
        dark=np.argwhere(pixels[:,:,:3].max(axis=2)<4)
        measured=(dark.min(axis=0)+dark.max(axis=0))/2
        error=float(np.linalg.norm(measured-[py,px]))
        assert error<3,('World-projected anchor drift',frame['yaw'],frame['pitch'],error)
        # An untextured center cross uses ordinary world projection for comparison.
        im=Image.fromarray(pixels);d=ImageDraw.Draw(im)
        d.line((px-7,py,px+7,py),fill='magenta');d.line((px,py-7,px,py+7),fill='magenta')
        if frame['yaw'] in [-15,0,15] and frame['pitch']==-15:
            im.save(OUTPUT/('camera-yaw-%s.png'%frame['yaw']))
        errors.append(error)
    report['java_camera_sweep_frames']=len(errors)
    report['maximum_anchor_error_pixels']=max(errors)
    sheet.save(OUTPUT/'diagnostics.png')
    (OUTPUT/'validation.json').write_text(json.dumps(report,indent=2)+'\n')
    print(json.dumps(report,indent=2))


if __name__=='__main__':
    main()
