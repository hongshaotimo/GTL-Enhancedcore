#version 330 core
layout(location=0) in vec3 Position;
layout(location=1) in vec2 UV0;
layout(location=2) in vec4 Color;
layout(location=3) in vec3 Normal;
layout(location=4) in vec3 OpenDelta;
layout(location=5) in vec3 DriftDelta;
layout(location=6) in vec3 BendDelta;
layout(location=7) in vec3 CurlDelta;
layout(location=8) in vec3 PulseDelta;
uniform mat4 ModelViewMat,ProjMat;
uniform vec4 Weights;uniform float Pulse;uniform vec2 Travel;uniform int Morph;
out vec2 uv;out vec3 nrm;out vec3 vs;out vec3 localPos;
void main(){vec3 p=Position;if(Morph==1)p+=OpenDelta*Weights.x+DriftDelta*Weights.y+BendDelta*Weights.z+CurlDelta*Weights.w+PulseDelta*Pulse;
else p.xy+=Travel;localPos=p;vs=(ModelViewMat*vec4(p,1.)).xyz;gl_Position=ProjMat*vec4(vs,1.);nrm=mat3(ModelViewMat)*Normal;uv=UV0;}