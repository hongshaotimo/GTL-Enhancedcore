#version 150
#moj_import <gtl_enhancedcore:machine_finish.glsl>
in vec3 n;
in vec3 pos;
in vec3 sight;
in vec2 st;
in vec4 m;
out vec4 fragColor;
uniform sampler2D Sampler0;
uniform mat3 NormalToWorld;
uniform float Day;
uniform float Seconds;
uniform float Drive;
uniform float Zenith;
uniform float Strike;
uniform float Effects;
uniform float Kind;
uniform float Sockets;
uniform float Isolate;
uniform float Heat;
const float PI=3.1415926536;
const float rough[16]=float[16](.41,.32,.38,.33,.39,.37,.285,.28,.18,.24,.30,.32,.25,.24,.21,.2);
const float metal[16]=float[16](.71,.90,.66,.55,.75,.79,.81,.71,.42,.24,.21,.63,.27,.29,.35,.06);
vec4 readTile(int id,vec2 q){
 vec2 base=vec2(id%4,id/4);
 vec2 uv=(base+clamp(fract(q),vec2(.0012),vec2(.9988)))*.25;
 vec2 dx=dFdx(q)*.25,dy=dFdy(q)*.25;
 return textureGrad(Sampler0,uv,dx,dy);
}
vec3 coat(vec3 N,vec3 V,vec3 L,vec3 col,float r,float m){
 vec3 H=normalize(V+L);
 float nv=max(.091,dot(N,V)),nl=max(0.,dot(N,L)),nh=max(0.,dot(N,H));
 float a=r*r,a2=a*a;float den=nh*nh*(a2-1.)+1.;
 float D=a2/max(.00001,PI*den*den);
 vec3 F=mix(vec3(.056),col,m)+(.81-.52*m)*pow(1.-clamp(dot(H,V),0.,1.),5.);
 float k=pow(r+1.,2.)*.125;
 float G=nl*nv/((nl*(1.-k)+k)*(nv*(1.-k)+k));
 return F*min(5.,D)*G/(4.*nv+.01)+col*nl*(.86-.34*m);
}
void main(){
 int id=int(m.a*255.+.5);
 vec4 a=readTile(id,st);
 float r=rough[id],mt=metal[id];
 vec3 V=normalize(sight);
 vec3 N=normalize(n);
 // Screen-space surface gradient of micro scratches. No prebaked directional light in the texture.
 vec3 pt=NormalToWorld*pos;
 vec3 dpdx=dFdx(pt),dpdy=dFdy(pt),tx=cross(dpdy,N),ty=cross(N,dpdx);
 float h=a.a,d=dot(dpdx,tx);
 vec3 pert=(tx*dFdx(h)+ty*dFdy(h))*sign(d)/max(1e-7,abs(d));
 N=normalize(N-.0081*pert/(1.+.012*length(pert)));
 r=clamp(r+.17*(.55-h),.18,.64);
 vec3 R=reflect(-V,N);
 vec3 col=pow(max(a.rgb,.001),vec3(2.12));
 float fres=pow(1.-clamp(dot(V,N),0.,1.),4.);
 float footprint=max(length(dFdx(st)),length(dFdy(st)));
 float mip=max(0.,log2(max(1.,footprint*float(textureSize(Sampler0,0).x)*.25)));
 vec3 lit=machineLight(col,N,V,mt,r,mip,machineFace(N));
 float radius=length(pos);
 float host=1.-step(.5,Kind);
 vec3 light=normalize(-pt+vec3(.0001,.0002,.0003));
 float intensity=host*Heat*Effects*(.161+.525*Drive+.26*Zenith+.94*Strike)*min(1.,1210./max(22.,radius*radius));
 vec3 hot=mix(vec3(1.,.317,.065),vec3(.88,.81,1.),Zenith);
 vec3 fire=coat(N,V,light,col,r+.045,mt)*hot*intensity;
 float back=pow(max(0.,dot(R,light)),5.);
 fire+=mix(col,vec3(1.),fres*.53)*hot*(back*.69+.22)*intensity;
 float cavity=.386+.614*pow(max(m.g,0.),.81);
 vec3 rad=lit*(Day*Day)*cavity*cavity+fire*(.21+.79*m.b)*cavity;
 rad=rad/(1.+max(rad-vec3(.62),vec3(0.))*.71);
 vec3 base=pow(max(vec3(0.),rad),vec3(.4717));
 float value=m.r;
 float coil=.54+.46*cos(Seconds*6.2831853-pos.y*.164-.086*abs(pos.x));
 float pulse=.215*Drive+.29*Zenith+.264*Strike+.14*min(1.,Sockets*.5);
 vec3 shine=a.rgb;
 if(id==9||id==10)shine=mix(a.rgb,mix(vec3(1.,.791,.245),vec3(1.,.981,.818),float(id==10)),Zenith*.79);
 if(id==8)shine*=vec3(1.68,1.,1.);
 if(id==11||id==12||id==13)shine=pow(shine,vec3(.78));
 float q=Effects*value;
 base=mix(base,max(base,shine*(.9+.17*coil+pulse)),min(1.,q*1.7));
 base+=q*(.101+.211*pulse)*shine;
 if(Isolate>-.5&&id!=int(Isolate+.5))base=vec3(0.);
 fragColor=vec4(max(base,0.),1.);
}
