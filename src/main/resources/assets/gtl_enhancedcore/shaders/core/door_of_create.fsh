#version 150
#moj_import <gtl_enhancedcore:machine_finish.glsl>
#moj_import <gtl_enhancedcore:industrial_metal.glsl>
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
 return alloyTile(Sampler0,i,512,m,st);
}
float sat(float x){return clamp(x,0.,1.);}
float sq(float x){return x*x;}
void main(){
 int k=int(round(finish.a*255.));
 float lod=alloyLod(uv,512.,9.);
 int lv=int(floor(lod));
 vec3 albedo=mix(tile(k,lv,uv),tile(k,min(lv+1,9),uv),fract(lod));
 vec3 n=normalize(normal),v=normalize(NormalToWorld*e),nl=normalize(localNormal);
 bool gilt=k>=4 && k<=7;
 bool gem=k>=10 && k<=14;
 float rough=gilt?.29:(gem?.23:.43);
 float metal=gilt?.89:(gem?.08:(k==3?.53:.76));
 // Use the part-locked relief in alloyLight for both bright and dark rails.
 float rim=sq(sq(1.-sat(dot(n,v))));
 vec3 substrate=millStock(albedo*albedo,k);
 if(k==1||k==2||k==5)substrate=mix(substrate,vec3(.007,.031,.087),.62);
 if(k==6)substrate*=vec3(.58,.68,.77);
 if(gem)substrate=mix(substrate,vec3(.024,.056,.107),.67);
 vec3 linear=alloyLight(substrate,n,v,metal,rough,lod,machineFace(n));
 // Roll off hot brass before adding the focal disk and the emissive inlays.
 if(gilt)linear/=1.+.42*max(0.,max(linear.b,linear.r)-1.08);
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
 float emission=finish.r*Effects*(k==7?.067:.36);
 if(gem||k==7){
  c+=emission*mix(albedo,vec3(1.,.82,.56),.12*rim)*(.76+.75*jet+.06*pulse);
  if(k>=11 && k<=14)c+=vec3(.17,.123,.077)*emission*jet;
 }
 vec3 compressed=.74+.26*(1.-exp(-max(c-.74,vec3(0.))/.26));
 fragColor=vec4(mix(c,compressed,step(vec3(.74),c)),1.);
}