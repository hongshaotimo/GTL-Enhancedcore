#version 150
// AA-1. Six stratified milky-way layers, pressure filaments, five optical worlds and celestial atlas.
// Output: linear HDR; solid pass then premultiplied transparency, then additive light. Depth stays on.
uniform sampler2D Sampler0;
uniform sampler2D Sampler1;
uniform sampler2D Sampler2;
uniform float Seconds;
uniform float Drive;
uniform float Compression;
uniform float Population;
uniform float Quality;
uniform float Exposure;
uniform float OpticalSurface;
in vec3 pos;
in vec3 anchor;
in vec3 eye;
in vec3 face;
in vec2 st;
flat in int tag;
out vec4 fragColor;
const float T=6.283185307;
const vec3 warm=vec3(1.,.495,.133);
const vec3 cold=vec3(.109,.69,1.);
const vec3 white=vec3(1.,.892,.61);
float sat(float t){return clamp(t,0.,1.);}
float sq(float t){return t*t;}
float G(float x){return exp(-x*x);}
mat2 rot(float a){float c=cos(a),s=sin(a);return mat2(c,s,-s,c);}
float rnd(vec2 p){vec3 q=fract(p.xyx*vec3(.1031,.11369,.13787));q+=dot(q,q.yzx+19.19);return fract((q.x+q.y)*q.z);}
float noise(vec2 p){vec2 u=fract(p);u=u*u*(3.-2.*u);vec2 i=floor(p);return mix(mix(rnd(i),rnd(i+vec2(1,0)),u.x),mix(rnd(i+vec2(0,1)),rnd(i+1.),u.x),u.y);}
float fbm(vec2 p){float f=0.,k=.56;for(int i=0;i<5;i++){f+=noise(p)*k;p=mat2(1.92,.91,-.91,1.92)*p+.05;k*=.54;}return f;}
float L(float x,float w){float s=max(fwidth(x),1.e-5);return (1.-smoothstep(max(0.,w-.62*s),w+.62*s,abs(x)))*min(1.,1.65*w/s);}
vec3 stellar(vec2 q,float flow,bool secondary){
 float r=length(q),theta=atan(q.y,q.x);
 vec2 v=rot(-flow)*q;float k=.15*Drive*sin(Seconds*T/24.-r*6.);
 v=rot(k+(Compression*.41)/(r+.34))*v/(1.-.36*Compression);
 v=.5+.5*vec2(v.x,-v.y);
 float cut=1.-smoothstep(.87,.99,length(v-.5)*2.);
 vec4 d=secondary?texture(Sampler1,v):texture(Sampler0,v);
 vec3 gas=4.*d.rgb*d.rgb;
 float intensity=dot(gas,vec3(.28,.45,.27));float rr=length(v-.5)*2.;
 float temp=smoothstep(.12,.56,rr);
 vec3 young=mix(vec3(.204,.38,1.19),vec3(.081,.82,1.44),.44+.46*cos(theta*4.+rr*7.));
 if(secondary)young=mix(vec3(.76,.137,.81),vec3(.33,.30,1.1),.58+.41*cos(theta*3.+rr*7.));
 vec3 hue=mix(secondary?vec3(1.1,.67,.58):vec3(1.5,.66,.21),young,temp);
 float dust=pow(sat(1.21*d.a),1.45);
 float dif=max(0.,gas.r-.5*gas.g-.55*gas.b);
 vec3 c=pow(max(gas,vec3(0.)),vec3(1.54))*hue;
 c+=pow(intensity,2.3)*vec3(.053,.067,.084);
 c+=vec3(1.1,.086,.20)*dif*1.6;
 c+=warm*.17*G(rr*5.);
 return c*cut*dust*(.175+.26*smoothstep(.104,.565,rr));
}
vec3 sphere(){
 vec3 n=normalize(face),v=normalize(eye),l=normalize(vec3(-9,22,0)-pos);
 float r=max(0.,dot(n,l)),mu=max(0.,dot(v,n));float t=Seconds/72.;
 vec2 uv=vec2(st.x+t*(tag==4?2.:-3.),1.-st.y);
 if(tag==6||tag==8)uv=uv.yx*vec2(1.3,.6);
 vec4 sampleA=texture(Sampler2,uv);
 vec3 a=pow(sampleA.rgb,vec3(2.1));
 if(tag==5)a=vec3(.014,.068,.21)+vec3(.12,.51,.89)*sq(sampleA.a)+vec3(.45,.6,1.)*smoothstep(.5,.81,sampleA.a);
 if(tag==6||tag==8)a=vec3(dot(a,vec3(.23,.54,.23)))*vec3(.66,.73,.81);
 if(tag==7)a*=vec3(1.,.36,.14);
 float disk=1.;
 if(tag==4){
  vec3 ray=pos-vec3(56,-7,34);vec3 rn=normalize(vec3(.256,.963,.081));float t0=-dot(ray,rn)/dot(l,rn);
  float rd=length(ray+l*t0)/13.9;
  if(t0>0.)disk=1.-.61*smoothstep(1.34,1.4,rd)*(1.-smoothstep(2.12,2.22,rd));
 }
 vec3 c=a*(vec3(.031,.064,.125)+disk*pow(r,.78)*1.98*vec3(1.05,.88,.74));
 float rim=pow(1.-mu,4.1);vec3 atmo=tag==5?vec3(.005,.49,1.):vec3(.92,.45,.21);
 c+=atmo*(pow(1.-mu,2.2)*(.05+.27*r)+rim*(.42+1.18*r));
 c+=vec3(.24,.37,.63)*pow(max(0.,dot(n,normalize(v+l))),37.)*(tag==5?.71:.155);
 return c;
}
void main(){
 int k=tag;float time=T*Seconds/72.;
 vec2 q=st*2.-1.;float r=length(q);
 float beat=.5+.5*sin(time*6.);float lit=.72+.28*Drive;float budget=Quality;
 vec3 col=vec3(0.);float alpha=0.;
 if(k>=4 && k<=8){
  col=sphere();alpha=OpticalSurface;
 }else if(k==9){
  float zone=st.y;
  float f=.65+.165*sin(zone*146.)+.09*sin(zone*396.)+.125*sin(zone*743.);
  float density=f*(.63+.37*smoothstep(.04,.79,zone))*(.5+.5*smoothstep(.04,.08,abs(zone-.485)));
  vec3 ray=pos-vec3(56,-7,34);vec3 l=normalize(vec3(-9,22,0)-pos);
  float shade=dot(ray,l)<0. ? smoothstep(13.,14.2,length(cross(ray,l))):1.;
  alpha=sat(density*1.26);
  col=alpha*mix(vec3(.32,.315,.344),vec3(1.23,.872,.458),f*f)*(.098+shade*.97);
 }else if(k==0||k==1||k==10||k==11||k==20||k==21){
  bool secondary=(k%10)==1;
  float shift=float(k/10-1);
  float spin=(secondary?-2.:1.)*time+shift*.028;
  float depth=shift==0.?.98:.113;
  if(budget<1.5&&shift!=0.)discard;
  col=stellar(q,spin,secondary)*depth*(secondary?.72:1.)*lit*(.78+.28*Population);
  col+=vec3(.004,.011,.026)*G(1.71*r)*depth;
 }else if(k>=30&&k<38){
  float id=float(k-30);float ar=atan(q.y,q.x);
  vec2 p=q*vec2(1.10,1.);
  float b=fbm(p*2.61+id*4.);
  vec3 base=mix(vec3(.002,.009,.046),vec3(.017,.094,.27),b);
  float n=rnd(floor((st+id)*150.));
  float stars=G(length(fract((st+id)*150.)-.5)*5.)*step(.989,n);
  vec2 cc=rot(id*.73)*p;
  float grid=L(fract(cc.x*4.0+.5)-.5,.009)+L(fract(cc.y*4.0+.5)-.5,.009);
  float arc=L(fract(length(cc)*6.+.5)-.5,.013);
  float compass=L(sin(ar*8.+id),.033);
  float sweep=G(sin(.5*(ar-time*3.-.48*id))*12.);
  alpha=.47;
  col=base+vec3(.029,.23,.42)*(.33*arc+.14*grid+.15*compass)+white*stars*.76+cold*sweep*(.15+.26*Drive)*G((r-.7)*2.);
 }else if(k>=40 && k<=43){
  float u=st.x;float v=q.y;
  float gas=fbm(vec2(u*14.-.5*cos(time*6.),v*2.+sin(time*6.)));
  float pulse=pow(.5+.5*cos(u*37.699-time*24.+pos.x*.053),4.);
  float line=G((v+.28*(gas-.5))*6.);
  if(k==43){
   line=G((v+.10*(gas-.5))*28.);
   col=(cold*G(v*3.9)*.38+white*line*1.65+vec3(.51,.13,.72)*G(v*1.72)*.14)*(.38+gas*1.53)*(1.+Compression*1.6);
  }else{
   vec3 hue=(k==41||pos.x< -10.)?warm:cold;
   col=(hue*(.21*G(v*2.)+.85*line)+.39*white*line)*(.67+1.6*pulse)*(.55+.92*gas);
  }
  col*=smoothstep(0.,.036,u)*(1.-smoothstep(.92,1.,u))*(.115+.885*Drive+.54*Compression);
 }else if(k>=44 && k<=49){
  float phi=st.x*T;float v=q.y;
  vec3 dye=k<=45?vec3(1.,.562,.216):k==48?vec3(.23,.56,1.):vec3(.13,.82,.98);
  float streak=pow(.5+.5*cos(phi*4.-time*8.),55.);
  float span=(k==49?.78:.21+.77*streak);
  float power=.54+.50*Drive;
  col=dye*span*(k==49?1.:.32*G(v*1.8)+1.1*G(v*5.))*power;
 }else if(k==50||k==51){
  float f=.162*G(r*2.2)+.36*G(r*5.3)+3.4*G(r*21.)+21.*G(r*60.);
  float spike=G(q.y*141.)*G(q.x*2.43)+.34*G(q.x*165.)*G(q.y*4.28);
  col=(k==50?vec3(1.,.60,.22):vec3(.29,.63,1.))*f*(1.+Drive+.13*beat)+white*.69*spike;
 }else if(k==52){
  float v=q.y;float u=st.x;
  float beam=G(v*2.8)*fbm(vec2(v*7.,u*26.-2.*sin(time*12.)));
  col=(cold*beam*(.48+.35*beat)+G(v*18.)*vec3(.71,.88,1.))*sq(1.-u)*(.24+1.18*Drive);
 }else if(k==53||k==54){
  float src=rnd(floor(anchor.xy*2.));
  vec3 color=mix(vec3(.19,.46,1.),vec3(1.,.75,.39),src);
  float phi=dot(pos,vec3(.21,.27,.07));
  float light=G(r*4.)+.14*G(r*1.9)+.09*(G(q.x*18.)+G(q.y*18.))*G(r*2.4);
  col=color*light*(1.1+.72*sin(time*16.+phi))*(.59+1.49*Population)*lit;
 }
 fragColor=vec4(min(col*Exposure,vec3(48.)),alpha);
}