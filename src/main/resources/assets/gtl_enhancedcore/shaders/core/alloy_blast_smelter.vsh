#version 150
in vec3 Position;
in vec2 UV0;
in vec4 Color;
in vec3 Normal;
uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform mat4 Part;
out vec2 vUV;
out vec3 vNormal;
out vec3 vPoint;
flat out vec4 vMaterial;
void main(){
    vec4 p=Part*vec4(Position,1.0);
    vPoint=p.xyz;
    vNormal=mat3(Part)*Normal;
    vMaterial=Color;
    vUV=UV0;
    gl_Position=ProjMat*ModelViewMat*p;
}
