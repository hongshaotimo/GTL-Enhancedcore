#version 150
in vec3 Position;
in vec2 UV0;
in vec4 Color;
in vec3 Normal;
uniform mat4 ModelViewMat,ProjMat;
uniform mat4 Parts[1];
out vec3 vView, vNormal;
out vec2 vUV;
out vec4 vColor;
void main(){
 mat4 M=ModelViewMat*Parts[0];
 vec4 p=M*vec4(Position,1);
 vView=p.xyz;
 vNormal=normalize(mat3(M)*Normal);
 vUV=UV0;vColor=Color;
 gl_Position=ProjMat*p;
}