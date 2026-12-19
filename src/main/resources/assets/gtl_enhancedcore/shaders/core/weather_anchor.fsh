#version 150
#moj_import <gtl_enhancedcore:machine_finish.glsl>
uniform sampler2D Sampler0;
uniform mat3 NormalToWorld;
uniform sampler2D Sampler1;
uniform float Exposure;
uniform float WeatherFrame;
uniform float WeatherPass;
uniform float WeatherMask;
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
vec3 sliceAt(vec2 uv,float s){
 vec2 index=vec2(mod(s,8.),floor(s*.125));
 return texture(Sampler1,(index*192.+.5+uv*191.)/1536.).rgb;
}
vec3 weather(vec3 p){
 vec3 q=clamp(.5+.5*p,0.,1.);float f=q.y*63.;float k=floor(f);
 return mix(sliceAt(q.xz,k),sliceAt(q.xz,min(k+1.,63.)),fract(f));
}
vec4 cloud(float storm,float flash){
 // Integrate the baked density from the eye-facing edge of the control ellipsoid.
 vec3 size=vec3(7.12,2.64,7.12);vec3 v=normalize(localView/size);vec3 p=localPos/size;
 float lengthV=-2.*dot(p,v);if(lengthV<=0.)discard;
 vec3 stepV=v*lengthV/42.;float l=lengthV*.68;
 p+=stepV*.5;vec4 outCol=vec4(0.);
 for(int i=0;i<42;i++){
  vec3 field=weather(p);
  float a=(1.-exp(-field.r*l))*(1.-outCol.a);
  vec3 shade=mix(vec3(.17,.32,.49),vec3(.061,.106,.245),storm);
  vec3 bright=mix(vec3(1.,.99,.98),vec3(.62,.72,.99),storm);
  vec3 col=mix(shade,bright,field.g*field.g*.74+field.b*.28);
  col+=vec3(.41,.68,1.)*flash*exp(-3.2*length(p.xz))*(1.3-p.y);
  outCol+=vec4(col,1.)*a;
  if(outCol.a>.989)break;
  p+=stepV;
 }
 if(outCol.a<.002)discard;
 return vec4(outCol.rgb/outCol.a,outCol.a*.972);
}
float hash3(vec3 p){p=fract(p*.1031);p+=dot(p,p.yxz+19.19);return fract((p.x+p.y)*p.z);}
float field3(vec3 p){
 vec3 q=floor(p);vec3 t=fract(p);t=t*t*(3.-2.*t);vec3 a=vec3(1.,0.,0.);vec3 b=a.yxz;vec3 c=a.yzx;
 return mix(mix(mix(hash3(q),hash3(q+a),t.x),mix(hash3(q+b),hash3(q+a+b),t.x),t.y),mix(mix(hash3(q+c),hash3(q+c+a),t.x),mix(hash3(q+b+c),hash3(q+a+b+c),t.x),t.y),t.z);
}
void main(){
 int k=int(round(material.w*255.));int tag=int(round(WeatherPass));int mode=int(round(WeatherMask));
 bool on=mode!=0;float f=WeatherFrame;float storm=(mode & 16)!=0 ? 1.:0.;float sun=(mode & 1)!=0 ? 1.:0.;
 float flash0=gate(f,43.,51.,114.,125.)+gate(f,154.,156.,158.,166.);
 float flash1=gate(f,5.,12.,15.,27.)+gate(f,52.,57.,115.,134.);
 float flash2=gate(f,55.,61.,118.,128.)+gate(f,171.,174.,180.,188.);
 float flash=(flash0+.72*flash1+.72*flash2)*.5*storm;
 if(tag==1){fragColor=cloud(storm,flash);return;}
 if(tag>0&&dot(ray,side)>=0.)discard;
 if(tag==3){
   vec3 s=k==14 ? (work.y<8. ? vec3(1.4,1.42,1.4) : work.y>17. ? vec3(1.2,1.4,1.2):vec3(2.32,3.62,2.32)) : vec3(3.7);
   vec3 d=normalize(localView/s);vec3 v=localPos/s;vec3 q=v-dot(d,v)*d;
   float a=dot(q,q);float halo=exp(-a*4.6)*.54+exp(-a*20.)*.67+exp(-a*139.)*.7;
   float glint=exp(-abs(q.y)*67.)*.52*exp(-a*2.);
   vec3 col=k==10?vec3(1.,.47,.08):vec3(.08,.61,1.);
   fragColor=vec4(col*(halo+glint)*clamp(1.-a,0.,1.)*(k==14?.6:.42),1.);return;
 }
 if(tag>=5){
   float hit=tag==5?flash0:tag==6?flash1:flash2;
   if(k==14){float e=abs(dot(normalize(ray),normalize(side)));fragColor=vec4(vec3(.114,.128,.31)*pow(e,3.)*hit,1.);return;}
   fragColor=vec4(vec3(.875,.807,1.38)*hit,1.);return;
 }
 if(tag==4){fragColor=vec4(mix(vec3(.03,.061,.11),vec3(.118,.074,.024),sun)*gate(work.y,4.65,8.,17.,20.82),1.);return;}
 if(tag==2){
   vec3 col=k==11?vec3(.067,.57,.965):k==10?vec3(1.,.5,.132):k==15?vec3(.511,.731,1.):vec3(.45,.73,.95);
   if(k==12)col*=.69;
   if(k==11)col*=mix(.83,.64,storm);
   fragColor=vec4(col,1.);return;
 }
 vec2 a=64.*dFdx(uv),b=64.*dFdy(uv);float lod=clamp(.5*log2(max(1.,max(dot(a,a),dot(b,b)))),0.,6.);
 vec3 tex=mix(readPixel(k,int(lod)),readPixel(k,min(6,int(lod)+1)),fract(lod));
 vec3 n=normalize(normal);vec3 u=normalize(side);vec3 v=normalize(-ray);
 float lambert=dot(n*n,vec3(.61,n.y>0.?1.:.47,.8));
 vec3 l=normalize(vec3(-.59,.73,.45));vec3 h=normalize(v+l);
 float rim=pow(1.-abs(clamp(dot(v,u),-1.,1.)),3.);
 vec3 col;
 if(k<9){
   bool trim=k==3 || k==5;
   col=machinePlate(tex,n,normalize(NormalToWorld*v),trim?.86:.69,trim?.3:.45,lod,lambert)*Exposure;
 }else{
   float gloss=pow(max(dot(u,h),0.),34.);
   col=tex*(.68*lambert+.321*max(0.,dot(u,l))+.066)*Exposure;
   col+=vec3(.89,.91,1.)*(rim*.141+gloss*.32)*(.4+tex.r);
 }
 float ambientOcclusion=.95-.165*exp(-pow(abs(work.y-4.06)*1.78,2.0))-.18*exp(-pow(abs(work.y-2.52)*2.6,2.0));
 col*=ambientOcclusion;
 col+=(.21+.26*tex)*material.rgb;
 if(on){
   vec3 source=vec3(0.,13.4,0.)-work;float gain=clamp(dot(normalize(source),u),.0,1.)*min(1.,52./max(1.,dot(source,source)));
   col+=vec3(.105,.53,.98)*(.38+.64*flash)*gain;
   if(k==11)col+=vec3(.036,.281,.46);
   if(k==14)col+=vec3(.08,.46,.83)*(.85+.29*rim);
   if(work.z< -3.9 && length(work.xy-vec2(0.,14.68))<7.52)col*=.57;
   if(k==10 && work.y>17. && work.x< -1.6){
     float haze=field3(localPos*4.)*.42+field3(localPos*12.)*.34+field3(localPos*30.)*.24;
     col=mix(vec3(1.,.291,.044),vec3(1.,.938,.56),smoothstep(.174,.8,haze+.16*abs(dot(v,u))-.21*rim));
   }
   if(work.x>2.23 && work.y>17.96 && k==12){
     float sea=field3(localPos*3.)*.67+field3(localPos*16.)*.33;
     col=mix(vec3(.409,.571,.832),vec3(.978,.984,1.),smoothstep(.27,.65,sea+.22*dot(v,u)));
   }
 }
 fragColor=vec4(col,1.);
}
