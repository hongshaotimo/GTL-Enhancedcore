#version 150
#moj_import <gtl_enhancedcore:machine_finish.glsl>
uniform sampler2D Sampler0;
uniform mat3 NormalToWorld;
uniform sampler2D Sampler1;
uniform float Exposure;
uniform float Frame;
uniform float Pass;
uniform float State;
in vec2 uv;
in vec3 normal;
in vec3 work;
in vec3 ray;
in vec3 localView;
in vec3 localPos;
in vec3 side;
flat in vec4 material;
out vec4 fragColor;
vec3 readPixel(int k,int level){
    int w=64>>level;
    ivec2 p=(level==0 ? ivec2(0) : ivec2(256,256-8*w))+ivec2(k%4,k/4)*w;
    return texelFetch(Sampler0,p+ivec2(floor(fract(uv)*float(w))),0).rgb;
}
float gate(float f,float a,float b,float c,float d){return smoothstep(a,b,f)*(1.-smoothstep(c,d,f));}
#define FACTORY
const float pitch=1.05;
const vec3 heat=vec3(1.0,0.49,0.12);
vec4 gas(vec3 x){
 vec4 a=texture(Sampler1,x.xy+.24*x.z);
 vec4 b=texture(Sampler1,x.zy-.32*x.x);
 vec4 c=texture(Sampler1,x.xz+.4*x.y);
 return .51*a+.33*b+.16*c;
}
void main(){
 int k=int(round(material.a*255.));float t=6.2831853*Frame/192.;float on=step(.5,State);
 vec3 n=normalize(normal);vec3 v=-normalize(ray);vec3 g=normalize(side);float eye=clamp(abs(dot(g,v)),0.,1.);
 float rim=pow(1.-eye,3.);vec3 wobble=vec3(sin(t),cos(t),sin(t*2.));
 vec2 dd=fwidth(uv)*52.;float lod=clamp(log2(max(max(dd.x,dd.y),1.)),0.,6.);
 vec3 tx=mix(readPixel(k,int(lod)),readPixel(k,min(int(lod)+1,6)),fract(lod));
 if(Pass>2.5){
  if(dot(ray,side)>0.)discard;
  vec3 dir=normalize(localView);vec3 q=localPos-dot(localPos,dir)*dir;
  float r2=dot(q,q);if(r2>=1.)discard;
  vec4 z=gas(q*.6+.066*wobble);
  float fall=exp(-5.8*r2)*smoothstep(0.,.5,1.-r2);
  vec3 col=(k==14?heat:tx)*fall*(.46+.39*z.r);
#ifdef FUSION
  col*=.37;
#endif
  fragColor=vec4(col*Exposure,0.);return;
 }
 float key=max(0.,dot(n,normalize(vec3(-.48,.79,.6))));float bounce=max(0.,dot(n,normalize(vec3(.56,.34,-.66))));
 vec3 h=normalize(v+normalize(vec3(-.48,.79,.6)));float shine=max(dot(g,h),0.);
 vec3 col=tx*(vec3(.46,.52,.61)+vec3(.71,.62,.52)*key+.35*bounce+.07*n.y);
 if(Pass<1.5 && k<9){
  bool trim=k==3 || k==5;
  vec3 plate=machinePanel(tx,n,normalize(NormalToWorld*v),trim,lod,machineFace(n));
  // Retain the cooler factory bounce under the polished mill finish.
  fragColor=vec4(mix(plate,col,.32)*Exposure,1.);return;
 }
 col+=vec3(1.,.9,.8)*(.26*pow(shine,46.)+.11*pow(shine,9.))+(.11+.13*bounce)*vec3(.55,.85,1.)*rim;
 if(k>=9&&k<=11)col=mix(col,tx,.29)+material.rgb*(.37+.75*on);
#ifdef FACTORY
 if(k==9)col=tx*vec3(.91,.87,.81)*(.94+.05*sin(work.x*5.6)+.058*on);
 if(k==11)col*=.67+.18*sin(3.*t+work.x*1.6);
#endif
 vec3 p=localPos/(pitch*11.);vec4 z=gas(p+.039*wobble);
 if(k==12){
  vec4 grit=gas(p*3.2);float r=grit.a+.41*grit.g+.43*z.r;
  col=col*max(.21,r*2.-.81)+.29*vec3(.87,.74,.6)*smoothstep(.67,.94,grit.b);
  col+=heat*(.27*z.g+1.9*smoothstep(.58,.83,z.g))*smoothstep(.39,.56,z.r);
 }
 if(k>12){
  vec4 streak=gas(1.8*p+.072*wobble+.037*z.rgb);float r=clamp(.8*z.r+.31*streak.b+.45*z.g-.025,0.,1.);
  col=mix(.25*tx,tx*1.61,smoothstep(.24,.73,r))+.71*vec3(1.,.88,.77)*smoothstep(.54,1.,r)+rim*heat*.61;
 }
#ifdef DRAKE
 if(k==12){
  float dist=length(localPos.xy-vec2(sign(localPos.x)*14.,51.));
  vec4 veil=gas(localPos*.021+vec3(.036*wobble.xy,.087*wobble.z));
  float vein=smoothstep(.51,.875,veil.g*.67+.29*z.b+.19*veil.r);
  float ion=.5+.5*cos(.22*dist+2.*t-veil.r*2.2);
  col=mix(vec3(.038,.046,.14),vec3(.38,.16,.67),clamp(.92*veil.r+.11*z.b+.24*ion-.16,0.,1.));
  col+=vec3(.31,.61,.86)*(pow(ion,5.)*.48*on+vein*.54+.41*rim)+.095*(z.b-.4)+.13*key;
  col+=.28*pow(veil.a,7.);
 }
 if(k>=13){
  vec3 r0=reflect(-v,g);vec4 inside=gas(p+r0*.32+z.g*.095+wobble*.032);
  float veins=pow(inside.g,2.)+z.g*.6;
  col=mix(tx*vec3(.16,.11,.41),vec3(.87,.24,.79),inside.r)+vec3(.38,.82,.94)*veins+vec3(.8,.9,1.)*pow(1.-eye,2.4)+pow(shine,55.);
 }
 col+=on*heat*max(0.,dot(g,normalize(vec3(0.,55.,0.)-work)))*.39*exp(-length(work-vec3(0.,55.,0.))*.014);
#endif
#ifdef ROCK
 vec3 light=vec3(0.,60.,0.)-work;col+=on*heat*max(0.,dot(g,normalize(light)))*min(.7,438./(dot(light,light)+12.));
#endif
#ifdef FUSION
 float phi=atan(work.z,work.x);vec3 mid=vec3(cos(phi),0.,sin(phi))*(45.+5.1*cos(3.*phi))+vec3(0.,45.+10.*sin(3.*phi),0.);
 vec3 delta=work-mid;float f1=sin(6.*phi-8.*t);float f2=sin(3.*phi-4.*t);float burst=pow(.5+.5*f1,4.);
 if(k==13){
  vec4 ion=gas(work*.037+vec3(.15*sin(3.*phi-3.*t),.092*f1,.16*f2));
  float u=smoothstep(.39,.93,.74*ion.r+ion.g*.59+.27*ion.b+burst*.12);
  col=mix(vec3(.074,.049,.33),vec3(.27,.75,1.),u)+.32*pow(eye,2.)*u+vec3(.84,.19,.026)*pow(1.-eye,2.)+.24*burst;
 }else col+=mix(vec3(.35,.69,1.),vec3(1.,.38,.062),.45+.47*f2)*(.15+.85*burst)*max(0.,dot(-g,normalize(delta)))*exp(-length(delta)*.042);
 if(Pass>1.5)col=tx*(.23+.32*z.g+.34*burst+.19*sin(3.*phi-5.*t));
#else
 if(Pass>1.5){col=tx*(.34+.38*sin(4.*t+p.y*6.+z.r*2.)+.73*z.r+.17*eye);}
#endif
#ifdef WINGS
 if(k>=12){
  float pos=length(localPos.xy);float a=.5+.5*sin(5.2*pos-3.*t+z.r*3.);
  vec3 dye=mix(vec3(.076,.19,.56),vec3(.16,.84,.97),z.r*.8+a*.17);
  dye=mix(dye,vec3(.55,.19,.98),clamp(.45-.34*localPos.y+.61*(z.b-.51),0.,1.));
  if(k==14)dye=mix(dye,vec3(.96,.28,.66),.53);
  col=dye*(.58+.55*z.b+.28*eye)+.19*z.g+vec3(.94,.84,.98)*rim+.71*pow(z.a,9.);
  col+=.39*vec3(.8,.9,1.)*pow(a,13.);
 }
 if(Pass>1.5)col=tx*(.52+.42*sin(t*6.+localPos.y*12.)+.28*z.r);
#endif
 fragColor=vec4(col*Exposure,1.);
}
