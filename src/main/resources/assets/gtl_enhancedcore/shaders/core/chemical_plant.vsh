#version 150
// 28-byte SHM1; no vertex displacement. All animation in validated translation tracks.
in vec3 Position;
in vec2 UV0;
in vec4 Color;
in vec3 Normal;
uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform mat3 NormalToWorld;
uniform mat4 Parts[32];
out vec2 T;
out vec3 N;
out vec3 V;
out vec3 A;
flat out vec3 Q;
void main(){
 mat4 node=Parts[gl_InstanceID];
 vec4 p=node*vec4(Position,1.0);vec4 eye=ModelViewMat*p;
 gl_Position=ProjMat*eye;
 T=UV0;Q=Color.rgb;
 N=normalize(NormalToWorld*mat3(node)*Normal);
 V=NormalToWorld*transpose(mat3(ModelViewMat))*(ProjMat[3].w>.5?vec3(0.,0.,1.):-eye.xyz);
 A=p.xyz*vec3(-1.,1.,-1.);
}
