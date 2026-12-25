#version 150
in vec3 Position;
in vec2 UV0;
in vec4 Color;
in vec3 Normal;
uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform float Seconds;
uniform float Drive;
uniform float Zenith;
uniform float Strike;
uniform float Sockets;
uniform float Press;
uniform float Quality;
uniform float Heat;
uniform float Kind;
uniform float Phase;
uniform float Ready;
uniform float Seals;
uniform float Rite;
uniform float Flash;
uniform vec4 Seats[16];
uniform vec4 Heart;
out vec2 vUV;
out vec3 light;
out float power;
flat out int shape;
flat out float seed;
const float tau=6.283185307;
float hash(float n){
 uint x=uint(n+8192.)*1706089193u;
 x^=x>>16u;x*=2221713035u;x^=x>>13u;x*=3266489917u;
 return float(x^ (x>>16u))/4294967296.;
}
mat2 rot(float a){return mat2(cos(a),sin(a),-sin(a),cos(a));}
float rate(float a){return fract(Seconds*a);}
vec3 pigment(int k){
 if(k==1)return vec3(1.,.165,.017);
 if(k==2)return vec3(.093,.573,1.);
 if(k==3)return vec3(.628,.154,1.);
 if(k==4)return vec3(.58,.922,1.);
 if(k==5)return vec3(1.,.659,.109);
 return vec3(1.,.397,.042);
}
vec3 altar(int k){
 if(k==0)return vec3(.62,.916,1.);
 if(k==1)return vec3(.031,.37,1.);
 if(k==2)return vec3(.66,.155,1.);
 return vec3(1.,.4,.046);
}
vec3 tap(int k){
 float x=(k%4)*19.+51.;
 return vec3(k%8<4?-x:x,k<8?-58.54:-36.54,k<8?79.:40.);
}
vec2 jetNoise(float q,float salt){
 return vec2(hash(q*9.+13.+salt),hash(q*9.+47.+salt))-.5;
}
void main(){
 ivec4 attr=ivec4(Color*255.+.5);
 int kind=attr.x;int id=attr.y+attr.z*256;
 float k=float(id);float t=UV0.x;
 float a=float(attr.a)/255.;seed=a;
 float u=Seconds*tau;
 float live=max(Drive,Zenith);
 float age=fract(Phase-.22222222);
 float hit=age*3.;
 float bundle=step(1.5,Sockets);
 float stepClock=mod(floor(Seconds*16.),768.);
 bool fusing=Rite>=0.&&Rite<140.;
 bool reset=Rite>=140.&&Rite<240.;
 vec3 P=Position;vec3 tangent=Normal;
 float w=1.;float b=1.;
 float sine=sin(3.14159265*t);
 vec3 amber=vec3(1.,.386,.038);
 vec3 whitehot=vec3(1.,.884,.451);
 vec3 cobalt=vec3(.322,.676,1.);
 vec3 tint=mix(amber,cobalt,Zenith);
 float speed=1.;
 shape=0;
 if(kind==1){
  // Three-dimensional coronal loops, irregular in height and anchored at both feet.
  float osc=.5+.5*cos(u*.5+k*13.11);
  float e=1.+(.031*osc+.072*Strike)*sine;
  mat2 go=rot(u/24.);
  P.xz=go*P.xz;tangent.xz=go*tangent.xz;
  P*=vec3(1.-.018*Press,1.-.031*Press,1.+.037*Press)*Heat*e;
  w=(.41+.23*osc+.46*a)*(.42+.59*live)*Heat;
  b=(.074+.462*live+.08*Zenith+.224*Strike)*(.45+.69*osc);
  if(Quality<1.5&&id%2==1)b=0.;
  shape=1;tint=mix(vec3(1.,.201,.026),mix(whitehot,cobalt,a),Zenith);
 }else if(kind==2){
  // Each discharge terminates at the moving face of the matching die.
  int j=id/6;int h=id%6;float signJ=j==0||j==1?1.:-1.;
  float reach=(j==1?30.25-9.*Press:(j==3?22.85:30.26-7.6*Press));
  float r=mix(17.7*Heat,reach,t);
  vec2 base=rot(float(h)*tau/6.+u*.5)*vec2((h==0?0.:2.19+1.51*t),0.);
  vec2 jitter=jetNoise(t*213.+k*31.,stepClock*51.)*sine*(.55+1.12*(1.-Press));
  vec2 z=base+jitter;
  P=j%2==0?vec3(r*signJ,z.x,z.y):vec3(z.x,r*signJ,z.y);
  w=h==0?2.27+1.5*Press:.31+.29*Press;
  b=(h==0?.897:.5)*(.136+.72*live+.68*Strike)*Heat;
  if(h!=0&&live==0.)b=0.;
  tint=mix(j==3?vec3(1.,.221,.019):amber,mix(cobalt,whitehot,float(h==0)),Zenith);
  shape=h==0?2:3;
 }else if(kind==3){
  float f=(hit-.052*k)/(.72+.036*k);
  float r=17.2+(71.-4.*k)*(1.-pow(1.-clamp(f,0.,1.),2.));
  P*=r/22.;P.y=-19.+(k-2.)*1.62+3.61*sin(t*tau*2.+k)*min(1.,f*2.)-6.*min(f,1.);
  mat2 tilt=rot((k-2.)*.086);
  P.yz=tilt*P.yz;tangent.yz=tilt*tangent.yz;
  w=(1.58+.78*Zenith)*max(.15,1.-f);
  b=live*Heat*step(.0,f)*pow(max(0.,1.-f),1.55)*(1.42-.087*k);
  tint=mix(mix(vec3(1.,.19,.015),amber,mod(k,2.)),mix(whitehot,cobalt,mod(k,2.)),Zenith);
  shape=4;
 }else if(kind==4){
  float f=(hit-.126*a)/(.43+.78*hash(k+1201.));
  vec3 dir=normalize(P);float v=hash(4917.+k);
  float r=19.15+(28.+57.*v)*(1.-pow(1.-clamp(f,0.,1.),1.69));
  P=dir*(r-t*(.52+4.96*a)*max(.08,1.-f));
  P.y-=f*(f*12.-5.)*(.8+v*.35);
  if(id%4==0)P.y*=.48;
  tangent=dir;
  w=(.18+.236*a)*max(.2,1.-f*.63);
  b=step(.0,f)*max(0.,1.-f)*2.21*live*Heat;
  tint=mix(mix(vec3(1.,.18,.015),whitehot,v),mix(cobalt,whitehot,v),Zenith);
  shape=5;
  if(Quality<1.5&&id>266)b=0.;
 }else if(kind==5){
  int s=id/3;int j=id%3;vec4 seat=Seats[s];
  float delay=float(s)*.164;
  vec3 A=tap(s);float tz=seat.x==2.?-.55:(seat.x==4.?-.41:(seat.x==3.?.08:0.));
  float ty=seat.x==1.?9.39:seat.x==2.?9.35:seat.x==3.?9.26:seat.x==4.?9.37:9.48;
  P+=vec3(0,ty-9.35,tz)*(1.-t);
  vec2 f=jetNoise(k*256.+t*43.,stepClock*17.);
  vec2 du=rot(u*1.5+tau*(t*2.+float(j)*.5+.166+delay))*vec2(1.,0.);
  vec2 jitter=f*(j==0?.53:2.61)*sine;
  if(j!=0)jitter+=du*(.869+2.12*(1.-bundle))*sine;
  P.xz+=jitter;
  tint=pigment(int(seat.x+.5));
  if(j>0)tint=mix(tint,whitehot,.41);
  float burst=pow(.5+.5*cos(t*tau*2.-u*2.+delay),8.);
  w=(j==0?1.33:.383)*mix(1.415,.703,bundle)*(1.+burst*.54+seat.w*.9);
  b=step(.5,seat.x)*(.49+.47*seat.y+.713*burst+seat.w)*mix(.84,.43,bundle)*(j==0?1.:.65);
  if(Quality<1.5&&j>0)b=0.;
  if(j>0&&bundle>.5&&seat.y<.5)b=0.;
  shape=j==0?6:3;
 }else if(kind==6){
  vec3 N=normalize(vec3(-tangent.y,tangent.x,0.));
  float ph=fract(Seconds*.5+k*.024);
  float wave=exp(-abs(t-ph)*14.);
  P+=N*sine*(.24+.89*wave);
  P.z+=wave*2.;
  w=.763+wave*.9;
  b=(1.46*wave+.183*live+.174*Strike)*(.14+.76*Zenith+.41*bundle)*Heat;
  if(id%2==1&&Zenith>.5)tint=whitehot;
  shape=4;
 }else if(kind==7){
  // Crown exhaust. Splayed lower rays pass through the open work chamber.
  float side=k-5.;
  vec2 jitter=jetNoise(k*151.+t*91.,stepClock*91.);
  P.y=mix(17.,96.18,t);P.z=31.86+19.58*sin(t*3.14159)-2.94*t;
  P.x=side*(.393+4.41*pow(t,1.21))+jitter.x*t*.94;P.z+=jitter.y*.99;
  tangent=vec3(.18*side,1.,.64*cos(t*3.14159));
  tint=(id%2==0)?whitehot:cobalt;
  w=id==5?2.42:1.14;
  b=(.114+.066*Strike+.25*Flash)*Zenith*Heat*pow(max(0.,sine),.54);
  shape=id==5?2:3;
 }else if(kind==8){
  mat2 r=rot(.126*sin(u*.25+k));
  P.xz=r*P.xz;tangent.xz=r*tangent.xz;
  float f=fract(Seconds*.5+k*.21-t*(k+3.));
  w=.195+.31*sin(tau*t*7.+u*.5)*.5+.82*pow(f,4.);
  b=Heat*(.084+.186*bundle+.413*Zenith+.492*Strike)*(.314+.686*f);
  tint=mix(amber,whitehot,Zenith);
  shape=4;
 }else if(kind==9){
  int j=id/3;int row=id%3;
  float enabled=float((int(Seals+.5)&(1<<j))!=0);
  vec2 jig=jetNoise(k*148.+t*173.,stepClock*41.);
  P.xz+=jig*sine*1.31;
  if(row>0)P.xz+=vec2(cos((135./48.)*u+tau*t*5.+float(row)*3.14),sin(u*(135./48.)+tau*t*5.+float(row)*3.14))*sine*1.08;
  b=enabled*(row==0?.93:.466);
  if(fusing)b*=float(Rite<65.);
  if(reset)b=0.;
  w=row==0?.57: .23;
  tint=altar(j);
  shape=row==0?6:3;
 }else if(kind==10){
  vec2 off=jetNoise(k*341.+t*413.,stepClock*5.);
  P.xy+=off*sine*3.;
  float pulse=fract(t-Seconds*2.+a);
  b=(fusing&&Rite<76.?1.:0.)*(.19+pow(pulse,3.));
  w=(.31+1.29*pulse)*(.41+.59*(1.-Heat));
  tint=altar(id%4);
  shape=3;

 }else if(kind==11){
  float phase=k*tau/24.+u;
  tint=pigment(int(Kind+.5));
  float v=sin(u*1.5+t*tau+a*tau);
  vec2 off=jetNoise(t*73.+k*128.,stepClock*13.);
  if(Kind<1.5){
   P.y=t*(2.943-Press*2.741);
   P.xz=rot(phase+t*2.31)*vec2((1.66+.21*v)*(.69+Press*.31),0.);
   P.xz+=off*.34*sine;
   w=.25+.082*v+.29*Strike;
  }else if(Kind<2.5){
   vec2 xy=P.xy-vec2(0.,2.655);
   P.xy=rot(t*1.86-u)*xy+vec2(0.,2.655);
   P.z=1.97+.311*sine;
   tangent.xy=rot(1.19+t*1.86-u)*tangent.xy;
   w=.12+.093*t;
  }else if(Kind<3.5){
   P.xz=rot(-u*.5-t*.61)*P.xz+.237*off*sine;
   if(id%2==1)P.y=6.51-P.y;
   w=.138;
  }else if(Kind<4.5){
   vec2 center=vec2(float(id%3-1)*2.862,id%3==1?-.41:1.03);
   P.xz=rot((t*3.-Seconds*2.)*tau)*(P.xz-center)+center+off*.093;
   w=.128;
  }else{
   P.xz=rot(t*.715+u*.25)*P.xz*(.379+2.118*sine)+off*.135;
   w=.088+.044*sin(t*14.29-u*3.);
   if(id%2==0)tint=altar(2);
  }

  b=(.22+.55*live+.332*Strike)*(.773+.214*v);
  shape=1;
 }else if(kind==12){
  vec4 seat=Seats[id];
  vec3 base=tap(id);
  P=base+(P-base)*(1.+.35*seat.w+.28*bundle);
  P.y+=seat.w*3.;
  w=.32+.333*seat.w;b=step(.5,seat.x)*(.64+.21*seat.y+.87*seat.w);
  tint=pigment(int(seat.x+.5));shape=4;
 }else if(kind==13){
  float f=fract(Seconds+19.*a);
  float dir=tau*k/32.;
  P.y+=2.85*f-t*.363;P.xz+=rot(dir+u*.5)*vec2(.18+1.61*f,0.);
  w=.066+.106*Flash;
  b=(1.-f)*(.394+.66*live+1.4*Flash);
  tint=pigment(int(Kind+.5));shape=5;
 }else if(kind==14){
  float f=fract(Seconds*.25+a);
  P=normalize(P)*(19.13+4.791*f)*Heat;
  P.y+=f*f*(14.+14.*a)-1.21*t;
  tangent=vec3(0.,1.,0.);
  w=.141+.139*(1.-f);
  b=(1.-f)*(.49+.287*live)*Heat;
  shape=5;
 }else if(kind==15){
  bool populated=false;
  int source=-1;
  for(int j=0;j<16;j++){
   if(Seats[j].x>.5&&((j%8>=4)==(id%2==1))){populated=true;source=j;}
  }
  vec2 off=jetNoise(k*87.+t*323.,stepClock*6.);
  P.yz+=sine*(off*1.21+rot(k*1.114+t*8.+u)*vec2(float(id/2),0.));
  w=id<2?1.27:.481;
  b=float(populated)*Heat*(id<2?.0+.469:.179)*(.76+.431*bundle+.471*Strike);
  tint=bundle>.5?mix(amber,whitehot,Zenith):pigment(int(Seats[max(0,source)].x+.5));
  shape=id<2?6:3;
 }else if(kind==16){
  vec3 axis=normalize(P);
  float f=fract(.5*k+a+Seconds*2.);
  P=Heart.xyz+axis*Heart.w*(.36+.96*t*(1.-f));
  b=fusing?.783*step(.09,Heart.w)*(1.-f):0.;w=.086*Heart.w;
  tint=altar(id%4);shape=5;
 }else if(kind==17){
  float f=fract(Seconds*.5+k*.051);
  P*=.93+.23*f;
  P.xy=rot(u/24.)*P.xy;
  tangent.xy=rot(u/24.)*tangent.xy;
  w=(.332+f*.468)*(.53+1.41*Strike);
  b=Zenith*(.439+.564*Strike)*(1.-f)*Heat;
  tint=id%2==0?whitehot:cobalt;
  shape=3;
 }else if(kind==18){
  vec4 seat=Seats[id];int j=max(0,int(seat.z+.5)-1);
  vec3 a0=tap(id),a1=tap(j);
  a0.y+=3.*seat.w;a1.y+=3.*Seats[j].w;
  P=mix(a0,a1,t);float rise=3.35+length(a0-a1)*.059;
  P.y+=sine*rise;P.z+=sine*2.61;
  tangent=normalize(a1-a0+vec3(.001,rise*3.14159*cos(t*3.14159),.004));
  P.yz+=jetNoise(t*61.+k*131.,stepClock*7.)*.31*sine;
  tint=mix(pigment(int(seat.x+.5)),pigment(int(Seats[j].x+.5)),t);
  float bright=pow(.5+.5*sin(tau*t-u*1.5),13.);
  w=.41+.42*bright;b=bundle*step(.5,seat.z)*(.644+.51*bright);
  shape=6;
 }else if(kind==19){
  float enabled=float((int(Seals+.5)&(1<<id))!=0);
  P.y+=.087+.341*enabled;
  float f=fract(Seconds-t*3.);
  tint=altar(id);
  float unlocked=Ready*(1.-enabled);
  w=.193+.119*unlocked+enabled*.235;
  b=(unlocked*(.603+.461*f)+enabled*(.71+.54*f))*(reset?.0:1.);
  if(enabled<.5)tint=mix(tint,vec3(1.,.88,.441),.28);
  shape=4;
 }else if(kind==20){
  float f=(Rite-140.)/(12.+26.*a);
  vec3 dir=normalize(P);
  P=vec3(0.,-75.9,83.)+dir*(.51+clamp(f,0.,1.)*(4.+a*19.)-.81*t);
  P.y-=max(0.,f*f*5.5);tangent=dir;
  w=.138;b=float(reset&&f<1.)*1.59*max(0.,1.-f);tint=altar(id%4);
  shape=5;
 }else if(kind==21||kind==23||kind==28){
  // Hot gas, shear layer and specular throat on the same nozzle.
  int j=id%3;
  int nozzle=id/3;
  bool crown=kind==23;
  bool feed=kind==28;
  vec4 slot=Seats[min(15,nozzle)];
  float rel=float(nozzle/2);
  float pulse=pow(max(0.,1.-abs(hit-.139-rel*.049)*2.632),2.);
  if(crown)pulse=pow(max(0.,1.-abs(hit-.153)*2.),2.);
  float go=Zenith*.862+pulse*.63*live;
  if(crown)go=Zenith*(.738+pulse*.39);
  if(feed)go=step(.5,slot.x)*(.212+.114*slot.y+.521*(1.-bundle)+.591*slot.w);
  if(!feed)go*=Heat;
  vec3 axis=normalize(tangent);
  float len=feed?15.65:(crown?length(vec3(4.47*(float(nozzle)-2.),19.89-3.16*abs(float(nozzle)-2.),-2.3)):(12.5+3.5*rel));
  // All three sheath layers share an exact physical origin. No history in screen space.
  P-=t*len*axis;
  float bell=.932+.159*sin(5.*u+float(nozzle)*8.1);
  P+=t*len*axis*min(1.13,go*bell)*(j==1?.728:1.);
  vec2 span=jetNoise(k*85.+floor(t*27.),stepClock*53.);
  vec2 f=span*.415+.12*vec2(sin(t*22.-5.*u),cos(t*15.-5.*u));
  P.xz+=f*(.237+1.77*t)*min(1.,t*12.);
  if(feed)P+=vec3(0.,slot.x==1.?.04:slot.x==3.?-.09:slot.x==4.?.02:slot.x==5.?.13:0.,slot.x==2.?-.55:slot.x==4.?-.41:slot.x==3.?.08:0.)*(1.-t);
  tint=feed?pigment(int(slot.x+.5)):mix(vec3(1.,.23,.028),(j==1||crown)?whitehot:cobalt,Zenith);
  if(j==2)tint=feed?mix(tint,vec3(.872,.93,1.),.38):vec3(1.,.367,.051);
  w=(j==0?3.73:(j==1?1.242:2.682))*(.19+.81*pow(max(.0,1.-t),.65)+.436*sine)*(crown?1.274:1.)*(feed?.61:1.)*min(1.,go*1.69);
  b=go*(j==0?.856:(j==1?1.12:.69));
  shape=j==1?8:7;
 }else if(kind==22||kind==24){
  bool crown=kind==24;
  float f=fract(a+Seconds*(1.+.25*mod(k,5.)));
  float delay=crown?.157:.106+.049*floor(k/64.);
  float pulse=pow(max(.0,1.-abs(hit-delay)*1.643),1.791);
  vec3 base=P-tangent*t;
  vec3 dir=normalize(tangent+(vec3(hash(k+3524.),hash(k+213.),hash(k+81.))-.5)*.481);
  P=base+dir*((9.+24.*hash(k+8577.))*f-t*(.84+1.82*a));
  P.y-=3.65*f*f;tangent=dir;
  w=.114+.119*a;
  b=Heat*pow(1.-f,.65)*(.97*Zenith+1.42*live*pulse);
  if(Quality<1.5&&id%3!=0)b=0.;
  tint=mix(vec3(1.,.366,.018),whitehot,Zenith*hash(k+413.));shape=5;
 }else if(kind==25){
  float f=hit/.745;
  float radius=17.+54.*(1.-pow(1.-clamp(f,0.,1.),2.));
  vec3 dir=normalize(Position);
  P=dir*(radius-t*(5.+17.*a));
  P.y+=-17.-6.*min(1.,f)+sine*4.5;
  vec2 m=jetNoise(k*54.+t*14.,stepClock*83.);
  P.xz+=sine*1.88*m;
  tangent=dir;
  w=.66+1.693*hash(k+442.);
  b=live*Heat*(.21+.651*a)*pow(max(0.,1.-f),1.86);
  tint=mix(amber,whitehot,Zenith);shape=7;
 }else if(kind==26){
  float age0=clamp((Rite-140.)/45.,0.,1.);
  P=vec3(0.,-75.62+.061*k,83.)+(Position-vec3(0.,-75.71,83.))*(.749+2.947*age0);
  tint=altar(id);
  w=.386+.331*age0;
  b=(fusing?smoothstep(71.,132.,Rite):0.)*.74+(reset?1.57*(1.-age0):0.);
  shape=4;
 }else if(kind==27){
  // Three pairs of seals counter-rotate around the die-cast core and converge at the landing plate.
  float h=(id%2==0?1.:-1.);
  mat2 m0=rot((float(id/2)-1.)*.84+h*.12);
  mat2 m1=rot(h*u*.5+k*1.873);
  P.xy=m0*P.xy;P.xz=m1*P.xz;tangent.xy=m0*tangent.xy;tangent.xz=m1*tangent.xz;
  P=P*(1.12+.37*mod(k,2.))*Heart.w+Heart.xyz;
  b=float(fusing&&Heart.w>.063)*(.73+.41*sin(t*tau*12.-u));
  w=.072*Heart.w;
  tint=altar(id%4);shape=4;
 }else{
  float f=fract(k*.1718+Seconds*(.25+.25*mod(k,5.)));
  vec3 dir=normalize(P);
  P=dir*(19.43+f*(11.77+30.*a)-t*(.4+2.69*hash(k+141.)))*Heat;
  tangent=dir;
  w=.17+.165*hash(k+732.);
  b=Heat*(.286*live+.587*Zenith+.726*Strike)*pow(1.-f,.57);
  if(Quality<1.5&&id%2==0)b=0.;
  tint=mix(amber,cobalt,Zenith*a);shape=5;
 }
 power=max(0.,b);light=tint;vUV=UV0;
 // Collapse the width at dead samples. Sending one end off-screen creates a diagonal streak.
 if(w<.001||b<.003){power=0.;gl_Position=ProjMat*ModelViewMat*vec4(P,1.);return;}
 mat4 inv=inverse(ModelViewMat);
 vec3 view=ProjMat[3][3]>.5?inv[2].xyz:inv[3].xyz-P;
 vec3 side=cross(tangent,view);side*=inversesqrt(max(dot(side,side),.000001));
 float px=(ProjMat[3][3]>.5?1.:length(view))*.0015/max(.001,abs(ProjMat[0].x));
 float res=max(px,w);power*=min(1.,.14+w/res);
 gl_Position=ProjMat*ModelViewMat*vec4(P+side*UV0.y*res,1.);
}
