#version 330 core
#moj_import <gtl_enhancedcore:machine_finish.glsl>
layout(location=0) in vec3 Position;
layout(location=1) in vec2 UV0;
layout(location=2) in vec4 Color;
layout(location=3) in vec4 Normal;
layout(location=4) in vec3 Delta2;
layout(location=5) in vec3 Delta3;
layout(location=6) in vec3 Delta4;
layout(location=7) in vec3 Delta5;
layout(location=8) in vec3 Delta6;
layout(location=9) in vec3 Delta7;
layout(location=10) in vec3 Delta8;
layout(location=11) in vec3 Delta9;
layout(location=12) in vec3 Delta10;
layout(location=13) in vec3 Delta11;
layout(location=14) in vec3 Delta12;
layout(location=15) in vec3 Delta13;
uniform mat4 ModelViewMat,ProjMat;
uniform vec4 Weights0,Weights1,Weights2;uniform vec2 Weights3;
uniform int Morph;uniform float Strength;
out vec2 uv;out vec3 nrm,vs,observer;out vec4 stockPoint;out vec3 stockNormal;
out vec3 stockSurface;
void main() {
    vec3 p=Position;
    if(Morph==1)p+=Color.xyz*Weights0.x + Normal.xyz*Weights0.y + Delta2*Weights0.z + Delta3*Weights0.w + Delta4*Weights1.x + Delta5*Weights1.y + Delta6*Weights1.z + Delta7*Weights1.w + Delta8*Weights2.x + Delta9*Weights2.y + Delta10*Weights2.z + Delta11*Weights2.w + Delta12*Weights3.x + Delta13*Weights3.y;
    stockPoint=vec4(Position,Normal.w);stockSurface=Position;stockNormal=Normal.xyz;
    vs=(ModelViewMat*vec4(p,1.)).xyz;gl_Position=ProjMat*vec4(vs,1.);
    nrm=mat3(ModelViewMat)*Normal.xyz;uv=UV0;
    observer=machineObserver(ModelViewMat,ProjMat,p);
}
