#version 330 core
#moj_import <gtl_enhancedcore:machine_finish.glsl>
layout(location=0) in vec3 Position;
layout(location=1) in vec2 UV0;
layout(location=2) in vec4 Color;
layout(location=3) in vec4 Normal;
layout(location=4) in vec3 Delta0;
layout(location=5) in vec3 Delta1;
layout(location=6) in vec3 Delta2;
layout(location=7) in vec3 Delta3;
layout(location=8) in vec3 Delta4;
layout(location=9) in vec3 Delta5;
layout(location=10) in vec3 Delta6;
layout(location=11) in vec3 Delta7;
layout(location=12) in vec3 Delta8;
layout(location=13) in vec3 Delta9;
layout(location=14) in vec3 Delta10;
uniform int Mode;
uniform mat4 ModelViewMat,ProjMat;
uniform vec4 Weights0;
uniform vec4 Weights1;
uniform vec3 Weights2;
out vec2 uv;
out vec3 localP,localN,eyeLocal;
flat out int material;
void main(){
    vec3 p=Position;
    if(Mode==2 || Mode==3 || Mode==4) p+=Delta0*Weights0.x+Delta1*Weights0.y+Delta2*Weights0.z+Delta3*Weights0.w+Delta4*Weights1.x+Delta5*Weights1.y+Delta6*Weights1.z+Delta7*Weights1.w+Delta8*Weights2.x+Delta9*Weights2.y+Delta10*Weights2.z;
    gl_Position=ProjMat*ModelViewMat*vec4(p,1);
    localP=p;localN=Normal.xyz;eyeLocal=machineObserver(ModelViewMat,ProjMat,p);uv=UV0;
    material=int(Color.a*255.+.5);
}