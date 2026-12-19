#version 150
// One opaque depth-writing pass. Dew silhouettes are geometry, not bloom or world lights.
uniform sampler2D Sampler0;
uniform sampler2D Sampler1;
uniform float Frame;
uniform float State;
uniform float Pass;
uniform float Exposure;
uniform float Daylight;
uniform float ExteriorOnly;
uniform vec4 SiteSky;
uniform vec4 SiteBlock;
in vec2 T;
in vec3 N;
in vec3 V;
in vec3 A;
flat in vec3 Q;
out vec4 fragColor;
const float TAU=6.28318530718;
float sector(vec4 L){
 float center=mix(L.x,L.y,smoothstep(1.0,11.0,A.z));
 float side=smoothstep(2.0,5.5,abs(A.x));
 float crown=smoothstep(4.0,7.6,A.y);
 return mix(mix(center,L.z,side),L.w,crown);
}
void main(){
 if(Pass>.5 || (ExteriorOnly>.5 && A.z>.5))discard;
 vec3 s=texture(Sampler1,T).rgb;vec3 paint=texture(Sampler0,T).rgb;
 float metal=s.r;float rough=clamp(s.g,.19,.65);
 int tag=int(Q.r*255.0+.5);int group=int(Q.b*255.0+.5);
 float angle=fract(Frame/48.0+Q.g);
 if(group==2 && (State<.5 || angle<.115 || angle>.936))discard;
 vec3 norm=normalize(N);vec3 eye=normalize(V);
 vec3 along=normalize(cross(norm,abs(norm.y)>.97?vec3(1.,0.,0.):vec3(0.,1.,0.)));
 norm=normalize(norm+along*(s.b-.5)*.42);
 vec3 refl=reflect(-eye,norm);float grazing=pow(1.-max(0.,dot(norm,eye)),4.);
 vec3 sun=normalize(vec3(.35,.84,-.39));
 float direct=max(dot(sun,norm),0.0);
 float key=pow(max(0.,dot(refl,sun)),mix(117.,15.,rough));
 float broad=exp(-abs(refl.y-.38)/(.049+rough*.41));
 float low=exp(-abs(refl.y+.31)/(.09+rough*.59));
 float validSky=sector(SiteSky)*min(clamp(Daylight,.0,1.),clamp(Exposure,0.,1.));
 float local=sector(SiteBlock);
 vec3 env=max(vec3(.07,.086,.091)+vec3(.91,.90,.87)*validSky, vec3(.91,.72,.49)*local);
 vec3 asMetal=paint*(.55+.29*direct+.28*broad) + vec3(.18,.21,.216)*(.31*broad+.55*key+.24*grazing);
 vec3 asLeaf=paint*(.62+.42*direct+.078*low)+paint*vec3(.19,.26,.11)*max(0.,-dot(sun,norm));
 vec3 rgb=env*mix(asLeaf,asMetal,metal);
 if(group==1 && tag==12 && State>.5){
  float drive=.26+.68*pow(max(0.,cos(TAU*(Frame/96.+Q.g))),7.);
  rgb=mix(rgb,vec3(.37,.92,.68),drive);
 }
 if(group==2 && (tag==13 || tag==14)){
  float dew=.42+.40*sin(angle*3.14159265);
  rgb=mix(rgb,vec3(.46,.79,.712),dew)+vec3(.1,.15,.115)*grazing;
 }
 fragColor=vec4(clamp(rgb,0.,1.),1.);
}
