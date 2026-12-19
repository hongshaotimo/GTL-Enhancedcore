#version 150
in vec3 Position;
in vec2 UV0;
in vec4 Color;
in vec3 Normal;
uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform mat4 Part;
out vec3 rootPos;
out vec3 rootN;
out vec2 tc;
flat out vec4 md;
void main(){
    vec4 p=Part*vec4(Position,1.);
    rootPos=p.xyz;rootN=mat3(Part)*Normal;tc=UV0;md=Color;
    gl_Position=ProjMat*ModelViewMat*p;
}
