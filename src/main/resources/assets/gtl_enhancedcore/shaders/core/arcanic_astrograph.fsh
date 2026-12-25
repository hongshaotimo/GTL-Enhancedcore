#version 150
#moj_import <gtl_enhancedcore:machine_finish.glsl>
#moj_import <gtl_enhancedcore:industrial_metal.glsl>
// AA-1 | Brushed plate, spectral reflection and cross-polarized enamel. No world lighting side effects.
uniform sampler2D Sampler0;
uniform sampler2D Sampler1;
uniform mat3 NormalToWorld;
uniform float Seconds;
uniform float Drive;
uniform float Effects;
uniform float Exposure;
uniform float Daylight;
in vec3 normal;
in vec3 localNormal;
in vec2 uv;
in vec3 e;
in vec3 p;
flat in vec4 finish;
out vec4 fragColor;
const float PI=3.14159265;
vec3 tile(sampler2D atlas,int i,int mip,vec2 st){
 return alloyTile(atlas,i,512,mip,st);
}
float sat(float x){return clamp(x,0.,1.);}
float sq(float x){return x*x;}
vec3 fresnel(float u,vec3 f0){return f0+(1.-f0)*pow(sat(1.-u),5.);}
vec3 brdf(vec3 n,vec3 v,vec3 l,vec3 albedo,vec3 f0,float rough,float metal){
 vec3 h=normalize(l+v); float nv=max(dot(n,v),.015),nl=sat(dot(n,l)),nh=sat(dot(n,h));
 float a2=sq(rough*rough);
 float dd=a2/(PI*sq(nh*nh*(a2-1.)+1.)+.00001);
 float k=sq(rough+1.)*.125;
 float gg=.25/(mix(nv,1.,k)*mix(nl,1.,k));
 vec3 ff=fresnel(sat(dot(h,v)),f0);
 return nl*((1.-metal)*(1.-ff)*albedo/PI+ff*min(dd*gg,3.5));
}
void main(){
 int k=int(round(finish.a*255.));
 float lod=alloyLod(uv,512.,9.);
 int m=int(lod);int m1=min(m+1,9);
 vec3 albedo=pow(mix(tile(Sampler0,k,m,uv),tile(Sampler0,k,m1,uv),fract(lod)),vec3(2.2));
 albedo=millStock(albedo,k);
 if(k==1||k==2||k==5)albedo=mix(albedo,vec3(.012,.045,.098),.61);
 if(k==6)albedo*=vec3(.71,.78,.85);
 if(k>=10)albedo*=.69;
 vec3 packedData=mix(tile(Sampler1,k,m,uv),tile(Sampler1,k,m1,uv),fract(lod));
 bool gilt=(k==1||k==4||k==5||k==6),gem=k>=10;
 float metal=gilt?.89:gem?.22:k==3?.48:.75;
 float rough=clamp(packedData.b+.12,.33,.88);
 vec3 n=normalize(normal),v=normalize(NormalToWorld*e);
 vec2 du=dFdx(uv),dv=dFdy(uv);
 vec3 dx=dFdx(p),dy=dFdy(p);
 vec3 tangent=dx*dv.y-dy*du.y;
 if(dot(tangent,tangent)>1.e-12){
  float hand=sign(du.x*dv.y-du.y*dv.x);
  tangent=normalize(NormalToWorld*tangent)*hand;
  vec3 bitangent=cross(n,tangent);
  bitangent*=hand*sign(dot(bitangent,NormalToWorld*(dy*du.x-dx*dv.x)));
  float relief=.17*(1.-smoothstep(.65,4.,lod));
  n=normalize(n+(tangent*(packedData.r-.5)+bitangent*(packedData.g-.5))*relief);
 }
 vec3 f0=mix(vec3(.04),albedo,metal);
 vec3 r=reflect(-v,n),rl=transpose(NormalToWorld)*r;
 vec3 center=vec3(-9,22,0);
 vec3 l=normalize(NormalToWorld*(center-p));
 vec3 base=alloyLight(albedo,n,v,metal,rough,lod,machineFace(n))*(.066+.934*Daylight);
 base+=brdf(n,v,l,albedo,f0,rough,metal)*vec3(1.43,1.26,1.12)*(.64+.38*Drive)*Effects;
 float fres=pow(sat(1.-dot(n,v)),4.);
 vec3 ambient=vec3(.58,.49,.38)*pow(sat(dot(r,l)),10.)*Effects;
 ambient+=vec3(.23,.54,.92)*sq(sat(1.-abs(rl.y+.22*rl.x)*8.))*Effects;
 base+=.72*ambient*(fresnel(sat(dot(n,v)),f0)*(.93-.42*rough)+albedo*(1.-metal));
 float wave=.5+.5*cos(6.2831853*Seconds/3.-p.y*.19+abs(p.x)*.091);
 base+=albedo*finish.rgb*Effects*(gem?.71:.25)*(1.3+1.7*Drive+.45*wave);
 if(gem)base+=fres*vec3(.20,.42,.68)*Effects;
 fragColor=vec4(Exposure*max(base,vec3(0.)),1.);
}
