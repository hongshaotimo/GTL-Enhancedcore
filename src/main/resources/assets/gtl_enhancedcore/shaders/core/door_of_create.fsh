#version 150
#moj_import <gtl_enhancedcore:machine_finish.glsl>
// DC-1. Chased gilt, flame-blued plates, engraved jade and mother-of-pearl.
// Analytic daylight and focal-disk reflections; emission is self-lit and never modifies the world light map.
uniform sampler2D Sampler0;
uniform mat3 NormalToWorld;
uniform float Seconds;
uniform float Exposure;
uniform float Drive;
uniform float Effects;
in vec3 normal;
in vec3 localNormal;
in vec2 uv;
in vec3 e;
in vec3 p;
flat in vec4 finish;
out vec4 fragColor;
vec3 tile(int i,int m,vec2 st){
 int w=512>>m;ivec2 origin=(m==0?ivec2(0):ivec2(2048,2048-8*w))+ivec2(i%4,i/4)*w;
 return texelFetch(Sampler0,origin+ivec2(floor(fract(st)*float(w))),0).rgb;
}
float sat(float x){return clamp(x,0.,1.);}
float sq(float x){return x*x;}
void main(){
 int k=int(round(finish.a*255.));
 float lod=clamp(log2(512.*max(length(dFdx(uv)),length(dFdy(uv)))),0.,9.);
 int lv=int(floor(lod));
 vec3 albedo=mix(tile(k,lv,uv),tile(k,min(lv+1,9),uv),fract(lod));
 vec3 n=normalize(normal),v=normalize(NormalToWorld*e),nl=normalize(localNormal);
 bool gilt=k>=4 && k<=7;
 bool gem=k>=10 && k<=14;
 float rough=gilt?.29:(gem?.23:.43);
 float metal=gilt?.89:(gem?.08:(k==3?.27:.69));
 // Subpixel brushed normal. Finite derivatives fade out as the mip footprint grows.
 vec3 dx=dFdx(p),dy=dFdy(p);
 vec2 u=dFdx(uv),w=dFdy(uv);
 vec3 t=dx*w.y-dy*u.y;
 if(dot(t,t)>1e-10 && lod<3.5){
  float hand=sign(u.x*w.y-u.y*w.x);
  t=normalize(NormalToWorld*t)*hand;
  vec3 b=cross(n,t);
  b*=hand*sign(dot(b,NormalToWorld*(dy*u.x-dx*w.x)));
  vec2 grain=vec2(tile(k,0,uv+vec2(.001953125,0)).g-tile(k,0,uv-vec2(.001953125,0)).g,
      tile(k,0,uv+vec2(0,.001953125)).r-tile(k,0,uv-vec2(0,.001953125)).r);
  n=normalize(n+(t*grain.x+b*grain.y)*(gilt?.41:.27)*(1.-smoothstep(.4,3.5,lod)));
 }
 float rim=sq(sq(1.-sat(dot(n,v))));
 vec3 substrate=albedo*albedo;
 vec3 linear=machineLight(substrate,n,v,metal,rough,lod,machineFace(n));
 // Roll off hot brass before adding the focal disk and the emissive inlays.
 if(gilt)linear/=1.+.42*max(0.,linear.r-1.08);
 linear+=substrate*(.16*max(0.,1.-Exposure));
 float sec=Seconds*.3926990817;
 vec3 source=vec3(0.,-36.,-17.)-p;
 float edge=exp(-.00021*dot(source,source));
 float mirror=pow(sat(dot(reflect(-normalize(e),nl),normalize(source))),11.);
 float nearDoor=exp(-abs(p.z+16.)*.055);
 vec3 dusk=mix(vec3(.25,.6,1.),vec3(1.,.35,.105),(1.-smoothstep(-78.,-28.,p.y)));
 linear+=Effects*Drive*edge*(.24*mirror+.17*nearDoor*abs(nl.x))*dusk;
 vec3 c=sqrt(max(linear,vec3(0.)))*Exposure;
 float travel=abs(p.x)*.052+abs(p.y+95.)*.036;
 float wave=pow(.5+.5*cos(travel-4.*sec),8.);
 float pulse=.5+.5*cos(2.*sec);
 float jet=(.4+.78*wave+.2*pulse)*Drive;
 float emission=finish.r*Effects;
 if(gem||k==7){
  c+=emission*mix(albedo,vec3(1.,.82,.56),.12*rim)*(.76+.75*jet+.06*pulse);
  if(k>=11 && k<=14)c+=vec3(.17,.123,.077)*emission*jet;
 }
 vec3 compressed=.74+.26*(1.-exp(-max(c-.74,vec3(0.))/.26));
 fragColor=vec4(mix(c,compressed,step(vec3(.74),c)),1.);
}