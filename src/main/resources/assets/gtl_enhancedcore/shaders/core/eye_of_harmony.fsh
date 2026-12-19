#version 150
#moj_import <gtl_enhancedcore:machine_finish.glsl>
// EH-2. Oxidized brass, brushed gold, engraved titanium and optical enamel.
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
 int w=256>>m;ivec2 origin=(m==0?ivec2(0):ivec2(1024,1024-8*w))+ivec2(i%4,i/4)*w;
 return texelFetch(Sampler0,origin+ivec2(floor(fract(st)*float(w))),0).rgb;
}
float sat(float x){return clamp(x,0.,1.);}
float sq(float x){return x*x;}
float spike(float x){return exp(-x*x);}
void main(){
 int k=int(round(finish.a*255.));
 float lod=clamp(log2(256.*max(length(dFdx(uv)),length(dFdy(uv)))),0.,8.);
 int lv=int(floor(lod));
 vec3 albedo=mix(tile(k,lv,uv),tile(k,min(lv+1,8),uv),fract(lod));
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
  vec2 grain=vec2(tile(k,0,uv+vec2(.00390625,0)).g-tile(k,0,uv-vec2(.00390625,0)).g,
      tile(k,0,uv+vec2(0,.00390625)).r-tile(k,0,uv-vec2(0,.00390625)).r);
  n=normalize(n+(t*grain.x+b*grain.y)*(gilt?.41:.27)*(1.-smoothstep(.4,3.5,lod)));
 }
 float rim=sq(sq(1.-sat(dot(n,v))));
 vec3 substrate=albedo*albedo;
 vec3 linear=machineLight(substrate,n,v,metal,rough,lod,machineFace(n));
 // Roll off hot brass before adding the focal disk and the emissive inlays.
 if(gilt)linear/=1.+.42*max(0.,linear.r-1.08);
 linear+=substrate*(.16*max(0.,1.-Exposure));
 float sec=Seconds*.3926990817;
 float radius=length(p);
 float pulse=.5+.5*cos(2.*sec);
 float facing=max(0.,dot(nl,-normalize(p)));
 float focal=spike((radius-35.5)*.021)*facing;
 float inner=max(dot(reflect(-normalize(e),nl),-normalize(p)),0.);
 vec3 quasar=vec3(.15,.42,1.)*(.12+.16*pulse)+vec3(1.,.62,.22)*pow(inner,22.)*1.25;
 linear+=Effects*(.26+.7*Drive)*quasar*focal;
 vec3 c=sqrt(max(linear,vec3(0.)))*Exposure;
 // The transfer starts at the base, runs through twelve bridges, then reaches the aperture.
 float sampleAt=p.y<-91.?length(p-vec3(0.,-110.,112.)):abs(p.y+109.)*.39+(110.-radius)*.85;
 float along=sec*4.-sampleAt*.125;
 float wave=pow(.5+.5*cos(along),9.);
 float jet=(.36+.76*wave+.27*pulse)*Drive;
 float emission=max(finish.r,max(finish.g,finish.b))*Effects;
 if(gem || k==7){
  vec3 opal=mix(albedo,vec3(.66,.93,1.),.12*rim);
  c+=emission*opal*(.58+.63*jet+.085*pulse);
  if(k>=11 && k<=14)c+=vec3(.15,.133,.107)*emission*jet;
 }
 vec3 compressed=.74+.26*(1.-exp(-max(c-.74,vec3(0.))/.26));
 fragColor=vec4(mix(c,compressed,step(vec3(.74),c)),1.);
}