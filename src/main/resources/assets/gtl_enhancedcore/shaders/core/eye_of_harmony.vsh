#version 150
in vec3 Position;
in vec2 UV0;
in vec4 Color;
in vec3 Normal;
uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform mat3 NormalToWorld;
uniform mat4 Parts[32];
out vec3 normal;
out vec2 uv;
out vec3 e;
out vec3 p;
out vec3 localNormal;
flat out vec4 finish;
void main(){
 mat4 transform=Parts[gl_InstanceID];
 p=(transform*vec4(Position,1.)).xyz;
 localNormal=mat3(transform)*Normal;
 normal=NormalToWorld*localNormal;
 mat4 iv=inverse(ModelViewMat);
 e=ProjMat[3].w==0.?iv[3].xyz-p:iv[2].xyz;
 uv=UV0;finish=Color;
 gl_Position=ProjMat*ModelViewMat*vec4(p,1.);
}
