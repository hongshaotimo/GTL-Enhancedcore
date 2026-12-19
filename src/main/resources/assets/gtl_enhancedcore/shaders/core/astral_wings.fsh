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
#define WINGS
const float pitch=0.24;
const vec3 heat=vec3(0.32,0.65,1.0);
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
 if(Pass>.5) discard;
 float key=max(0.,dot(n,normalize(vec3(-.45,.71,.69))));
 float back=max(0.,dot(n,normalize(vec3(.53,.08,-.74))));
 float shine=abs(dot(g,normalize(v+vec3(.13,.29,.38))));
 float sun=.77+.27*key+.15*back;
 vec3 col=tx*sun+vec3(.07,.105,.14)*rim;
 if(k>=12){
   float u=clamp(uv.x,0.,1.),d=abs(uv.y*2.-1.),x=abs(localPos.x);
   vec4 f=texture(Sampler1,clamp(uv,.001,.999));
   float grain=mix(.48,f.r,1.-smoothstep(.001,.012,fwidth(u)));
   float silk=mix(.31,f.g,1.-smoothstep(.005,.025,fwidth(u)));
   float dusk=1.-smoothstep(.28,4.99,x+.82*localPos.y);
   float p=.5+.5*sin(5.8*u-3.7*d+3.*t-1.98*x);
   vec3 midnight=mix(vec3(.016,.067,.175),vec3(.058,.025,.20),dusk);
   vec3 cobalt=mix(vec3(.028,.30,.77),vec3(.42,.095,.69),dusk);
   vec3 azure=mix(vec3(.21,.86,1.),vec3(.98,.45,.94),dusk);
   float vspan=1.-smoothstep(.74,.99,d);
   float gloss=.68+.32*eye+.22*pow(shine,18.);
   float vane=clamp(.20+.57*u+.18*vspan+.18*f.b-.15*d+.09*p,0.,1.);
   float tip=smoothstep(.56,1.02,u-.054*d);
   if(k==13){
     col=mix(midnight,cobalt,vane)*(.68+.35*u);
     col=mix(col,azure,.78*tip+.14*pow(1.-d,2.));
   }else if(k==14 || k==15){
     col=mix(midnight*.74,cobalt,.18+.45*u+.12*vspan);
     col=mix(col,azure,.45*tip+.24*vspan*u);
   }else{
     col=mix(midnight*.76,vec3(.05,.55,.73),.08+.27*vane+.15*u);
     col+=vec3(.19,.43,.47)*tip;
   }
   float boundary=(u-.16*d+.048*d*d);
   float w=fwidth(boundary)*.9+.001;
   float band=1.-smoothstep(.013,.018+w,abs(boundary-(k==13?.642:.667)));
   float line=1.-smoothstep(.002,.006+w,abs(boundary-(k==13?.608:.64)));
   float glyph=(1.-smoothstep(.15,.26,d))*smoothstep(.62,.74,boundary)*(1.-smoothstep(.75,.89,boundary));
   float stroke=clamp((band+.81*line)*(.32+.68*smoothstep(.07,.65,d))+.46*glyph,0.,1.);
   float wave=pow(.5+.5*cos(5.5*u-2.03*d+1.35*x-4.*t),6.);
   col*=gloss*sun*(.71+.25*grain+.21*silk+.19*f.b-.35*f.a);
   col+=tx*.053+rim*azure*.23;
   col=mix(col,k==13?mix(azure,vec3(.89,.97,1.),.41):vec3(1.,.79,.44),stroke*(k==13?.49:.87));
   col+=azure*(.116*tip+.043*pow(d,7.)+.085*silk+.055*grain);
   col+=on*(.26*wave+.10*p*p)*mix(azure,vec3(.79,.96,1.),.2)*(.22+.63*tip+.55*silk+.26*vspan);
   col*=mix(Exposure,1.,.38+.31*on);
 }else if(k>=9) col=col*.69+material.rgb*(.19+.52*on);
 else {
   bool trim=k==3 || k==4;
   vec3 plate=machinePlate(tx,n,normalize(NormalToWorld*v),trim?.86:.63,trim?.3:.46,lod,machineFace(n));
   // The gilded filaments continue to pick up light from the adjacent vanes.
   if(k==3)col=mix(plate,tx*(.77+.25*sun)+vec3(1.,.8,.49)*(.065+.14*rim),.48);
   else col=mix(plate,col,.24)*Exposure;
 }
 fragColor=vec4(col,1.);
}
