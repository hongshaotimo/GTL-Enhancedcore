#version 150
#moj_import <gtl_enhancedcore:machine_finish.glsl>
#moj_import <gtl_enhancedcore:industrial_metal.glsl>
// EH-2. Tempered steel, ground nickel, copper bus and optical enamel.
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
 return alloyTile(Sampler0,i,256,m,st);
}
float sat(float x){return clamp(x,0.,1.);}
float sq(float x){return x*x;}
float spike(float x){return exp(-x*x);}
void main(){
 int k=int(round(finish.a*255.));
 float lod=alloyLod(uv,256.,8.);
 int lv=int(floor(lod));
 vec3 albedo=mix(tile(k,lv,uv),tile(k,min(lv+1,8),uv),fract(lod));
 vec3 n=normalize(normal),v=normalize(NormalToWorld*e),nl=normalize(localNormal);
 bool gilt=k>=4 && k<=7;
 bool gem=k>=10 && k<=14;
 float rough=gilt?.29:(gem?.23:.43);
 float metal=gilt?.89:(gem?.08:(k==3?.53:.76));
 // Use the part-locked relief in alloyLight for both bright and dark rails.
 float rim=sq(sq(1.-sat(dot(n,v))));
 // Same blue steel skins, smoked service covers and titanium bands as the actual foot.
 vec3 substrate=millStock(albedo*albedo,k);
 float tone=dot(albedo,vec3(.23,.69,.08));
 if(k==1||k==2||k==5) {
   float paint=k==5?.57:(k==1?.32:.54);
   substrate=vec3(.004,.040,.101)*clamp(tone/paint,.42,1.42);
   rough=.56;
   metal=.57;
 } else if(k==6) {
   substrate=vec3(.137,.148,.176)*clamp(tone/.82,.42,1.36);
   rough=.43;
 } else if(k==8) {
   substrate=mix(vec3(.011,.023,.038),vec3(.10,.129,.175),tone);
 } else if(k==0||k==9) {
   substrate=vec3(.008,.012,.017)*clamp(tone/.132,.65,1.34);
   rough=.55;
 } else if(gem) {
   // Recessed glass is blue with a narrow white readout. Keep the disc independent.
   substrate=(k==13||k==14?vec3(.108,.061,.016):vec3(.007,.058,.098))*tone;
   rough=.42;
 }
 vec3 linear=alloyLight(substrate,n,v,metal,rough,lod,machineFace(n));
 // Roll off hot brass before adding the focal disk and the emissive inlays.
 if(gilt)linear/=1.+.42*max(0.,max(linear.b,linear.r)-1.08);
 linear+=substrate*(.16*max(0.,1.-Exposure));
 float sec=Seconds*.3926990817;
 float radius=length(p);
 float pulse=.5+.5*cos(2.*sec);
 float facing=max(0.,dot(nl,-normalize(p)));
 float focal=spike((radius-35.5)*.021)*facing;
 float inner=max(dot(reflect(-normalize(e),nl),-normalize(p)),0.);
 vec3 quasar=vec3(.15,.42,1.)*(.12+.16*pulse)+vec3(1.,.62,.22)*pow(inner,22.)*1.25;
 linear+=Effects*(.16+.64*Drive)*quasar*focal;
 vec3 c=sqrt(max(linear,vec3(0.)))*Exposure;
 // The transfer starts at the base, runs through twelve bridges, then reaches the aperture.
 float sampleAt=p.y<-91.?length(p-vec3(0.,-110.,112.)):abs(p.y+109.)*.39+(110.-radius)*.85;
 float along=sec*4.-sampleAt*.125;
 float wave=pow(.5+.5*cos(along),9.);
 float jet=(.36+.76*wave+.27*pulse)*Drive;
 float emission=max(finish.r,max(finish.g,finish.b))*Effects;
 if(gem || k==7){
  vec3 lens=k==13||k==14||k==7?vec3(.67,.395,.123):vec3(.096,.55,.736);
  float mark=(k==12||k==14)?.71:(k==7?.04:.28);
  c+=emission*lens*(mark+.49*jet+.042*pulse+.034*rim);
 }
 vec3 compressed=.74+.26*(1.-exp(-max(c-.74,vec3(0.))/.26));
 fragColor=vec4(mix(c,compressed,step(vec3(.74),c)),1.);
}