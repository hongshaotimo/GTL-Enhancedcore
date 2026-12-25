#version 330 core
#moj_import <gtl_enhancedcore:machine_finish.glsl>
layout(location=0) in vec3 Position;
layout(location=1) in vec2 UV0;
layout(location=2) in vec4 Color;
layout(location=3) in vec4 Normal;
layout(location=4) in vec3 Delta0;
layout(location=5) in vec3 Delta1;
layout(location=6) in vec3 Delta2;layout(location=7) in vec3 Delta3;layout(location=8) in vec3 Delta4;layout(location=9) in vec3 Tag;
uniform vec4 Weights1,Weights2,Weights3,Weights4; uniform float IgniterZ;
uniform int Mode;
uniform mat4 ModelViewMat,ProjMat;
uniform vec4 Weights0;
out vec2 uv;
out vec3 localP,localN,eyeLocal;
flat out int material;
void main(){
    vec3 p=Position;
    if(Mode>=2){int g=int(Tag.x+.5);vec4 w=g==0?Weights0:g==1?Weights1:g==2?Weights2:g==3?Weights3:Weights4;
      p+=Delta0*w.x+Delta1*w.y+Delta2*w.z+Delta3*w.w;if(g==4)p+=Delta4*IgniterZ;}
    gl_Position=ProjMat*ModelViewMat*vec4(p,1);
    localP=p;localN=Normal.xyz;eyeLocal=machineObserver(ModelViewMat,ProjMat,p);uv=UV0;
    material=Mode>=2?int(Tag.y+.5):int(Color.a*255.+.5);
}