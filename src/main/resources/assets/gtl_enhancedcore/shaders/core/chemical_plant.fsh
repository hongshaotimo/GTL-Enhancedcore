#version 150
// Satin steel and masked sight channels. All output is depth-tested on the actual assembly.
uniform sampler2D Sampler0;
uniform sampler2D Sampler1;
uniform float Frame;
uniform float State;
uniform float Pass;
uniform float Exposure;
uniform float Daylight;
uniform vec4 SiteSky;
uniform vec4 SiteBlock;
in vec2 T;
in vec3 N;
in vec3 V;
in vec3 A;
flat in vec3 Q;
out vec4 fragColor;
const float TAU=6.28318530718;
float zone(vec4 L){
 float frontRear=mix(L.x,L.y,smoothstep(.55,7.5,A.z));
 float span=mix(L.z,L.w,smoothstep(-3.,3.,A.x));
 return mix(frontRear,span,smoothstep(6.55,8.61,A.y));
}
float pulse(int g,float ph){
 float t=Frame/192.0;
 if(g==1)return .35+2.25*pow(max(0.,cos(TAU*(2.*t+ph))),6.);
 if(g==2)return .71+2.62*pow(max(0.,cos(TAU*(2.*t+ph))),7.);
 if(g==3)return .46+2.43*pow(max(0.,cos(TAU*(3.*t-ph))),5.);
 return 0.;
}
void main(){
 if(Pass>.5)discard;
 vec3 p=texture(Sampler0,T).rgb;
 vec3 k=texture(Sampler1,T).rgb;
 vec3 n=normalize(N), v=normalize(V);
 vec3 thread=normalize(cross(n,abs(n.y)>.95?vec3(1.,0.,0.):vec3(0.,1.,0.)));
 n=normalize(n+thread*(k.b-.5)*.36);
 vec3 r=reflect(-v,n);
 float pol=clamp(k.g,.18,.71),metal=k.r;
 float edge=pow(1.-clamp(dot(n,v),0.,1.),4.);
 vec3 key=normalize(vec3(.31,.74,-.6));
 float downfill=clamp(.45+.55*n.y,0.,1.);
 float sun=max(0.,dot(n,key));float spec=pow(max(.0,dot(r,key)),mix(129.,11.,pol));
 float bank=exp(-abs(r.y-.312)/(.038+pol*.43));
 float mild=exp(-abs(r.y+.49)/(.075+pol*.44));
 vec3 ambient=max(vec3(.074,.086,.105)+vec3(.91,.91,.88)*zone(SiteSky)*min(Daylight,Exposure),
                  vec3(.98,.76,.51)*zone(SiteBlock));
 vec3 brdf=vec3(.22,.232,.258)*(.41*bank+.31*mild+.89*spec+.30*edge)*(1.-pol);
 vec3 sat=p*(.51+.35*sun+.34*bank+.13*edge) + brdf;
 vec3 diffuse=p*(.53+.23*sun+.2*downfill);
 vec3 rgb=ambient*mix(diffuse,sat,metal);
 int tag=int(255.*Q.x+.5);int g=int(255.*Q.b+.5);
 if(State>.5 && (tag==10 || tag==11) && g>0){
  float drive=1.-exp(-.81*pulse(g,Q.y));
  vec3 signal=tag==10?vec3(.99,.405,.103):vec3(.12,.69,.89);
  rgb=mix(rgb,signal,drive*.91)+drive*drive*.05;
 }
 fragColor=vec4(clamp(rgb,0.,1.),1.);
}
