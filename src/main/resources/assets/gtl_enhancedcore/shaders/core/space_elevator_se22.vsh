#version 330 core
layout(location=0) in vec3 Position;layout(location=1) in vec2 UV0;
layout(location=2) in vec4 Color;layout(location=3) in vec3 Normal;
uniform mat4 ModelViewMat,ProjMat; uniform float SectionY;
out vec2 uv;out vec3 nrm;out vec3 vs;
flat out vec4 vTint;flat out vec3 vProps;
void main(){
    vs=(ModelViewMat*vec4(Position-vec3(0,SectionY,0),1.)).xyz;
    gl_Position=ProjMat*vec4(vs,1.);
    nrm=mat3(ModelViewMat)*Normal;uv=UV0;vTint=Color;vProps=Normal;
}