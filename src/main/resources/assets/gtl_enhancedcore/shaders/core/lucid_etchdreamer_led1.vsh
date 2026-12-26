#version 330 core
#moj_import <gtl_enhancedcore:machine_finish.glsl>
layout(location=0) in vec3 Position;
layout(location=1) in vec2 UV0;
layout(location=2) in vec4 Color;
layout(location=3) in vec4 Normal;
uniform mat4 ModelViewMat,ProjMat;
out float worldEyeDepth;out vec2 uv;
out vec3 localP,localN,eyeLocal;
flat out int material;
void main(){
    vec3 p=Position;
    vec4 eye=ModelViewMat*vec4(p,1.);worldEyeDepth=length(eye.xyz);gl_Position=ProjMat*eye;
    localP=p;localN=Normal.xyz;eyeLocal=machineObserver(ModelViewMat,ProjMat,p);uv=UV0;
    material=int(Color.a*255.+.5);
}