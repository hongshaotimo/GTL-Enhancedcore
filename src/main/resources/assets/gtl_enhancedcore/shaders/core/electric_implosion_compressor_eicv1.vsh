#version 150
in vec3 Position;
in vec2 UV0;
in vec4 Color;
in vec3 Normal;
uniform mat4 ModelViewMat, ProjMat;
uniform mat4 Parts[1];
out vec3 eye,vN;
out vec2 uv;
out vec4 c;
void main() {
 mat4 X=ModelViewMat*Parts[0];
 vec4 t=X*vec4(Position,1.);
 eye=t.xyz;
 vN=normalize(transpose(inverse(mat3(X)))*Normal);
 uv=UV0;c=Color;
 gl_Position=ProjMat*t;
}