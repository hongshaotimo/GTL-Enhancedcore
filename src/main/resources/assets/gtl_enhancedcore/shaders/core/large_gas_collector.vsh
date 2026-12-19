#version 150
in vec3 Position;
in vec2 UV0;
in vec4 Color;
in vec3 Normal;
uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform mat4 Part;
out vec3 point;
out vec3 normal;
out vec2 texCoord;
flat out vec4 matData;
void main(){
    vec4 p=Part*vec4(Position,1.0);
    point=p.xyz; normal=mat3(Part)*Normal;
    texCoord=UV0; matData=Color;
    gl_Position=ProjMat*ModelViewMat*p;
}
