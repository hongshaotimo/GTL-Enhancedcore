"""Render the shipping shaders and Java-produced camera frames in a hidden OpenGL context.

Images are shader diagnostics, not Minecraft screenshots. No player instance is touched.
"""
from pathlib import Path
import json
import math
import sys
sys.path.insert(0,str(Path(__file__).resolve().parents[1]/"_probe/shader-python"))
import moderngl
import numpy as np
from PIL import Image,ImageDraw

ROOT=Path(__file__).resolve().parents[1]
SHADERS=ROOT/"src/main/resources/assets/gtl_enhancedcore/shaders/core"
OUT=ROOT/"_audit/stellar-forge-20260926"
PATHS=json.loads((ROOT/"src/main/resources/assets/gtl_enhancedcore/stellar_forge_paths.json").read_text())


def smooth(a,b,x):
    t=np.clip((x-a)/(b-a),0,1)
    return t*t*(3-2*t)


def pressure(t):return smooth(2.6,5.8,t)*(1-smooth(6.3,8.8,t))
def pulse(t):return smooth(5.72,5.96,t)*(1-smooth(6.12,6.5,t))
def wave(t,d):return smooth(6.18+d,6.30+d,t)*(1-smooth(6.53+d,6.83+d,t))


def view(eye,up=(0,1,0)):
    eye=np.array(eye,dtype="f4")
    forward=-eye/np.linalg.norm(eye)
    right=np.cross(forward,up);right/=np.linalg.norm(right)
    actual_up=np.cross(right,forward)
    m=np.eye(4,dtype="f4");m[:3,:3]=[right,actual_up,-forward];m[:3,3]=-m[:3,:3]@eye
    return m


def projection(aspect=1.5):
    near,far=.1,1000;f=1/math.tan(math.radians(52)/2)
    return np.array([[f/aspect,0,0,0],[0,f,0,0],[0,0,-(far+near)/(far-near),-2*far*near/(far-near)],[0,0,-1,0]],"f4")


def ribbon(paths,eye,width,color,alpha,stride=1):
    vertices=[]
    for path in paths:
        path=np.array(path,"f4");distance=0
        for i in range(0,len(path)-1,stride):
            a=path[i];b=path[min(i+stride,len(path)-1)]
            side=np.cross(b-a,eye-a)
            if np.linalg.norm(side)<1e-8:side=np.cross((0,1,0),b-a)
            if np.linalg.norm(side)<1e-8:side=np.array([1,0,0],"f4")
            side*=width/np.linalg.norm(side);stop=distance+np.linalg.norm(b-a)
            quad=[list(a-side)+[*color,alpha,distance,-1],list(a+side)+[*color,alpha,distance,1],
                  list(b+side)+[*color,alpha,stop,1],list(b-side)+[*color,alpha,stop,-1]]
            vertices.extend(quad[k] for k in [0,1,2,0,2,3]);distance=stop
    return np.array(vertices,"f4")


def main():
    OUT.mkdir(parents=True,exist_ok=True)
    ctx=moderngl.create_standalone_context(require=320)
    programs={}
    for name in ("stellar_forge","stellar_flow"):
        program=ctx.program(vertex_shader=(SHADERS/(name+".vsh")).read_text(),fragment_shader=(SHADERS/(name+".fsh")).read_text())
        for uniform in json.loads((SHADERS/(name+".json")).read_text())["uniforms"]:
            assert uniform["name"] in program,(name,uniform["name"],"Missing uniform")
        programs[name]=program
    star,flow=programs.values()
    faces=[[[1,-1,-1],[1,-1,1],[1,1,1],[1,1,-1]],[[-1,-1,1],[-1,-1,-1],[-1,1,-1],[-1,1,1]],
           [[-1,1,-1],[1,1,-1],[1,1,1],[-1,1,1]],[[-1,-1,1],[1,-1,1],[1,-1,-1],[-1,-1,-1]],
           [[1,-1,1],[-1,-1,1],[-1,1,1],[1,1,1]],[[-1,-1,-1],[1,-1,-1],[1,1,-1],[-1,1,-1]]]
    triangles=np.array([face[i] for face in faces for i in [0,1,2,0,2,3]],"f4")*15.1
    vao=ctx.simple_vertex_array(star,ctx.buffer(triangles.tobytes()),"Position")
    color=ctx.texture((960,640),4);depth=ctx.depth_renderbuffer((960,640));fbo=ctx.framebuffer([color],depth)
    ctx.enable(moderngl.BLEND|moderngl.DEPTH_TEST)
    ctx.blend_func=(moderngl.SRC_ALPHA,moderngl.ONE_MINUS_SRC_ALPHA,moderngl.ONE,moderngl.ONE_MINUS_SRC_ALPHA)
    ctx.depth_func="<="

    def render(time,eye=(79,48,104),clear_depth=1,only_star=False,field=None,proj=None,distance=None,viewport=(0,0,960,640)):
        matrix=view(eye) if field is None else field
        inverse=np.linalg.inv(matrix).astype("f4");local_eye=inverse[:3,3]
        camera_distance=np.linalg.norm(local_eye) if distance is None else distance
        phase=time%9
        for program in programs.values():
            program["ProjMat"].write((projection() if proj is None else proj).T.astype("f4").tobytes())
            program["FieldViewMat"].write(matrix.T.astype("f4").tobytes())
            program["PhaseTime"].value=time
            program["Detail"].value=1 if camera_distance<150 else 0
        star["InverseFieldViewMat"].write(inverse.T.tobytes())
        star["Pressure"].value=pressure(phase);star["Pulse"].value=pulse(phase);star["Visibility"].value=1-smooth(280,320,camera_distance)
        flow["CyclePhase"].value=phase
        fbo.use();ctx.viewport=viewport;fbo.depth_mask=True;fbo.clear(.016,.022,.033,1,depth=clear_depth)
        with ctx.query(time=True) as timer:
            ctx.enable(moderngl.CULL_FACE);ctx.front_face="cw" if np.linalg.det(matrix)<0 else "ccw"
            for mode in (0,1):
                fbo.depth_mask=mode==0;star["Pass"].value=mode;vao.render()
            ctx.disable(moderngl.CULL_FACE);fbo.depth_mask=False
            if not only_star:
                groups=[(0,PATHS["arcs"],.23,(.18,.88,1),.5+.38*pressure(phase)),
                        (1,PATHS["feeds"],.18,(1,.87,.5),.92),(2,PATHS["channels"],.21,(1,.70,.22),1)]
                for item in PATHS["waves"]:
                    alpha=wave(phase,item["delay"])
                    if alpha>.001:groups.append((3,[item["path"]],.23,(1,.64,.13),alpha))
                stride=1 if camera_distance<100 else 2 if camera_distance<190 else 4
                for kind,paths,width,rgb,alpha in groups:
                    vertices=ribbon(paths,local_eye,width,rgb,alpha, stride if kind==0 else 1)
                    if len(vertices):
                        buffer=ctx.buffer(vertices.tobytes());arr=ctx.vertex_array(flow,[(buffer,"3f 4f 2f","Position","Color","UV0")])
                        flow["Kind"].value=kind;arr.render();arr.release();buffer.release()
        pixels=np.frombuffer(fbo.read(components=4),"u1").reshape(640,960,4)[::-1].copy()
        return pixels,timer.elapsed/1e6

    report={"renderer":ctx.info["GL_RENDERER"],"shader_compile":True,"cases":{}}
    sheet=Image.new("RGB",(1920,1320));draw=ImageDraw.Draw(sheet)
    for i,(name,t) in enumerate([("Accumulate",2),("Compress",5.6),("Forge",6.05),("Outer wave",6.9)]):
        pixels,ms=render(t)
        changed=np.max(np.abs(pixels[:,:,:3].astype(int)-pixels[0,0,:3].astype(int)),axis=2)>5
        assert changed.sum()>3000,(name,"Empty shader")
        assert not changed[:12].any() and not changed[-12:].any(),(name,"Full-screen spill")
        assert np.count_nonzero(pixels[:,:,:3].min(axis=2)>245)==0,(name,"Blown-out white")
        Image.fromarray(pixels).save(OUT/(name.replace(" ","_")+".png"))
        sheet.paste(Image.fromarray(pixels).convert("RGB"),((i%2)*960,(i//2)*660))
        draw.text(((i%2)*960+16,(i//2)*660+641),name,fill="white")
        report["cases"][name]={"visible_pixels":int(changed.sum()),"gpu_ms":round(ms,3)}
    hidden,_=render(6.9,clear_depth=.01)
    assert np.all(hidden==hidden[0,0]),"Field renders through a foreground occluder"
    report["foreground_occlusion"]=True
    a,_=render(2,eye=(0,0,95),only_star=True);b,_=render(5.8,eye=(0,0,95),only_star=True)
    assert np.abs(a.astype(float)-b.astype(float)).mean()>.1,"Compression/flow animation is static"
    start,_=render(8.9999);end,_=render(9.0001)
    assert np.abs(start.astype(float)-end.astype(float)).mean()<.08,"Nine-second loop flashes at the seam"
    report["continuous_loop"]=True
    far,_=render(6,eye=(0,0,260));assert np.abs(far[:,:,:3].astype(int)-far[0,0,:3]).max()>40,"Distant LOD vanished"
    for p in [dict(eye=(0,0,18)),dict(eye=(0,0,8)),dict(eye=(70,50,80),viewport=(120,80,720,480))]:
        im,_=render(3,**p);assert im[:,:,:3].max()>100,"Near-volume/subviewport field missing"
    fixture=ROOT/"build/reports/stellar-forge-camera-frames.json"
    if fixture.exists():
        records=json.loads(fixture.read_text())
        for record in records:
            field=np.array(record["view"],"f4").reshape(4,4).T;proj=np.array(record["projection"],"f4").reshape(4,4).T
            pixels,_=render(3,field=field,proj=proj,only_star=True)
            px=round((record["center"][0]+1)*480);py=round((1-record["center"][1])*320)
            assert pixels[py,px,:3].mean()>160,"Camera/rotation/mirror detached the star"
        report["java_camera_frames"]=len(records)
    frames=[]
    for frame in range(90):
        im,_=render(frame/10)
        frames.append(Image.fromarray(im).resize((720,480),Image.Resampling.LANCZOS).convert("RGB"))
    frames[0].save(OUT/"stellar-forge-loop.gif",save_all=True,append_images=frames[1:],duration=100,loop=0)
    sheet.save(OUT/"shader-diagnostics.png")
    (OUT/"gpu-validation.json").write_text(json.dumps(report,indent=2)+"\n")
    print(json.dumps(report,indent=2))


if __name__=="__main__":main()
