#version 150
in vec3 Position;
in vec2 UV0;
in vec4 Color;
in vec3 Normal;
uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform mat4 Parts[32];
out vec3 eye;
out vec3 N;
out vec3 cell;
out vec2 uv;
flat out vec4 finish;
void main() {
    mat4 m=ModelViewMat*Parts[gl_InstanceID];
    vec4 p=m*vec4(Position,1.);
    gl_Position=ProjMat*p;
    eye=p.xyz;
    cell=(Parts[gl_InstanceID]*vec4(Position,1.)).xyz;
    N=normalize(transpose(inverse(mat3(m)))*Normal);
    uv=UV0;
    finish=Color;
}
