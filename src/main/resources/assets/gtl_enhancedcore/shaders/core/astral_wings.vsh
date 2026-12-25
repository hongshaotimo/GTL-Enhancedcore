#version 150
in vec3 Position;
in vec2 UV0;
in vec4 Color;
in vec4 Normal;
out vec4 stockPoint;
out vec3 stockNormal;
out vec3 stockSurface;
uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform mat3 NormalToWorld;
uniform mat4 Parts[32];
out vec2 uv;
out vec3 localPos;
out vec3 localView;
out vec3 normal;
out vec3 work;
out vec3 ray;
out vec3 side;
flat out vec4 material;
uniform vec4 FlightL;
uniform vec4 FlightR;
float hinge(float x){return x<=0.?0.:x<.9?x*x/1.8:x-.45;}
void main(){
 mat4 part=Parts[gl_InstanceID];
 localPos=Position;uv=UV0;material=Color;
 vec3 p0=Position;mat3 jac=mat3(1.);
 // The two wing transforms have opposite lateral offsets. Only the central clasp has zero offset.
 if(abs(part[3].x)>.10){
  vec4 c=part[3].x<0.?FlightL:FlightR;
  float r=abs(p0.x),sg=sign(p0.x),h=hinge(r-1.48),dh=clamp((r-1.48)/.9,0.,1.);
  p0+=vec3(-sg*c.z*h,-c.w*h,c.x*hinge(r-.15)+c.y*h);
  jac[0]=vec3(1.-c.z*dh,-sg*c.w*dh,sg*(c.x*clamp((r-.15)/.9,0.,1.)+c.y*dh));
 }
 mat3 inv=inverse(mat3(part)*jac);
 side=transpose(inv)*Normal.xyz;normal=NormalToWorld*side;
 vec4 p=part*vec4(p0,1.);work=p.xyz;
 mat4 viewInverse=inverse(ModelViewMat);
 ray=ProjMat[3].w==0.?work-viewInverse[3].xyz:-viewInverse[2].xyz;
 localView=inv*ray;
 stockPoint=vec4(Position,Normal.w);
 stockNormal=Normal.xyz;
 stockSurface=NormalToWorld*p.xyz;
 gl_Position=ProjMat*ModelViewMat*p;
}
