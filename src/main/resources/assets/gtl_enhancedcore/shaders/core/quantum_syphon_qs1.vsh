#version 330 core
layout(location=0) in vec3 Position;
layout(location=1) in vec2 UV0;
layout(location=2) in vec4 Color;
layout(location=3) in vec3 Normal;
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
uniform mat4 ModelViewMat,ProjMat;
uniform vec4 Weights;uniform vec4 PathA;uniform vec3 PathB;uniform int Morph;
out vec2 uv;out vec3 nrm;out vec3 vs;out float Presence;
void main(){vec3 p=Position;if(Morph==1)p+=Delta0*Weights.x+Delta1*Weights.y+Delta2*Weights.z+Delta3*Weights.w+Delta4*PathA.x+Delta5*PathA.y+Delta6*PathA.z+Delta7*PathA.w+Delta8*PathB.x+Delta9*PathB.y+Delta10*PathB.z;
Presence=Morph==1?Weights.x:1.;vs=(ModelViewMat*vec4(p,1.)).xyz;gl_Position=ProjMat*vec4(vs,1.);nrm=mat3(ModelViewMat)*Normal;uv=UV0;}