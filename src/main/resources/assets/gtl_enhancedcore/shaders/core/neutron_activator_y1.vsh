#version 150
in vec3 Position;
in vec2 UV0;
in vec4 Color;
in vec3 Normal;
uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform mat4 Parts[32];
out vec3 N;
out vec3 eye;
out vec3 pos;
out vec2 meters;
flat out vec4 finish;
void main() {
    mat4 t=Parts[gl_InstanceID];
    mat4 mv=ModelViewMat*t;
    vec4 p=mv*vec4(Position,1.);
    gl_Position=ProjMat*p;
    eye=p.xyz;
    N=normalize(transpose(inverse(mat3(mv)))*Normal);
    pos=(t*vec4(Position,1.)).xyz;
    meters=vec2(UV0.x,UV0.y*length(t[1].xyz));
    finish=Color;
}
