#version 150
#moj_import <gtl_enhancedcore:machine_finish.glsl>
in vec3 Position;
in vec2 UV0;
in vec4 Color;
in vec3 Normal;
uniform mat4 ProjMat;
uniform mat4 ModelViewMat;
uniform mat3 NormalToWorld;
uniform mat4 Parts[32];
out vec3 n;
out vec3 pos;
out vec3 sight;
out vec2 st;
out vec4 m;
void main(){
 mat4 part=Parts[gl_InstanceID];
 vec4 p=part*vec4(Position,1.);
 pos=p.xyz;
 n=normalize(NormalToWorld*mat3(part)*Normal);
 sight=NormalToWorld*machineObserver(ModelViewMat,ProjMat,pos);
 st=UV0;m=Color;
 gl_Position=ProjMat*ModelViewMat*p;
}
