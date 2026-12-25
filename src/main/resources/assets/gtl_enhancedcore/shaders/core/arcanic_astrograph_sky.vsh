#version 150
in vec3 Position;
in vec2 UV0;
in vec4 Color;
in vec3 Normal;
uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform float Seconds;
uniform float Drive;
uniform float Compression;
out vec3 pos;
out vec3 anchor;
out vec3 eye;
out vec3 face;
out vec2 st;
flat out int tag;
const float T=6.283185307;
void main(){
 tag=int(round(Color.a*255.));pos=Position;anchor=Position;
 st=vec2(UV0.x,1.-UV0.y);
 face=Normal;
 float cyc=Seconds*T/72.;
 // Orbit the catalog around each disk's true angular momentum axis. Sizes are always in world units.
 if(tag==53||tag==54){
  vec3 center=tag==53?vec3(-9,22,0):vec3(58,48,-16);
  vec3 axis=normalize(tag==53?vec3(-.294,.830,.476):vec3(.343,.615,.711));
  float rad=length(pos-center);
  float a=cyc*(tag==53?1.:-2.)+.24*Drive*sin(cyc*3.-rad*.082);
  // Keep the complete primary star sweep inside the free drum (all phases, including decompression).
  vec3 p=(pos-center)*(tag==53?.84:1.);
  pos=center+(p*cos(a)+cross(axis,p)*sin(a)+axis*dot(axis,p)*(1.-cos(a)))*(1.-.36*Compression);
 }
 mat4 iv=inverse(ModelViewMat);
 eye=ProjMat[3].w==0.?iv[3].xyz-pos:iv[2].xyz;
 gl_Position=ProjMat*ModelViewMat*vec4(pos,1.);
}