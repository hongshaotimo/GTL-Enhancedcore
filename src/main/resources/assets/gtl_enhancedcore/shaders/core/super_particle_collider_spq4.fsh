#version 150
uniform sampler2D Sampler0;
uniform vec3 SunVS,UpVS,AmbientRGB,DirectRGB;
uniform float EmissionGain,Phase,Load;
in vec3 vView,vNormal;
in vec2 vUV;
in vec4 vColor;
out vec4 fragColor;
const float TAU=6.28318530718;
float pulse(float t,float a,float b,float c,float d) {
 return smoothstep(a,b,t)*(1.-smoothstep(c,d,t));
}
float trace(float gap,float len) {
 return (1.-smoothstep(.16,1.,gap/len))*smoothstep(-.018,.025,gap);
}
float roll(float f) {return f*f*(3.-2.*f);}
float flow(float a,float x,float b){
 float v=clamp((x-a)/(b-a),0.,1.);
 return .7*v+.3*v*v;
}
vec3 cool=vec3(.25,.87,.98);
vec3 warm=vec3(.99,.62,.24);
vec3 prism=vec3(.73,.60,.99);
vec3 shades[16]=vec3[16](
vec3(0.73,0.46,0.0),
vec3(0.63,0.59,0.0),
vec3(0.83,0.41,0.0),
vec3(0.74,0.44,0.0),
vec3(0.71,0.49,0.0),
vec3(0.13,0.64,0.0),
vec3(0.47,0.52,0.043),
vec3(0.51,0.52,0.034),
vec3(0.63,0.53,0.0),
vec3(0.53,0.7,0.0),
vec3(0.64,0.47,0.0),
vec3(0.69,0.54,0.0),
vec3(0.72,0.36,0.0),
vec3(0.08,0.74,0.0),
vec3(0.6,0.63,0.0),
vec3(0.77,0.39,0.0)
);
void main(){
 int id=int(floor(vColor.r*255.+.5));
 if(id<16) {
  vec3 N=normalize(vNormal), L=normalize(SunVS), V=normalize(-vView), H=normalize(L+V);
  vec4 pigment=texture(Sampler0,vUV);
  vec3 tex=pigment.rgb;
  vec3 mr=shades[id];
  float NoL=max(0.,dot(N,L)), NoH=max(0.,dot(N,H));
  float hemi=.50+.50*dot(N,normalize(UpVS));float fres=pow(1.-max(0.,dot(N,V)),4.);
  float rough=clamp(mr.y+(pigment.a-.5)*.27,.21,.82);
  vec3 refl=mix(vec3(.61,.60,.68),tex,.79)*(.057+.31*mr.x);
  vec3 rgb=tex*(AmbientRGB*(.57+.36*hemi)+DirectRGB*(.05+.44*NoL));
  rgb+=refl*DirectRGB*pow(NoH,mix(60.,8.,rough))*(.39+.61*NoL);
  rgb+=refl*AmbientRGB*(.20+fres*.20);
  rgb+=tex*mr.z*EmissionGain*.42;
  fragColor=vec4(clamp(rgb,0.,1.),1.);
  return;
 }
 if(Load<=.0||EmissionGain<=.0)discard;
 float p=vUV.x;float edge=clamp(1.-abs(vUV.y*2.-1.),0.,1.);
 float kin=pow(edge,.82+vColor.b*.24);
 float shade=0.;vec3 hue=cool;float t=clamp(Phase,0.,1.);
 float lane=floor(vColor.g*255.+.5);
 if(id<=17) {
   hue=id==16?cool:warm;
   float head=flow(.145,t,.645);
   float gap=fract(head-p+.018);
   float lead=trace(gap,.357);
   float mir=trace(fract(head-p-.209),.115)*.56;
   float texture=.72+.18*sin(TAU*(p*17.-head*15.)+lane)+.10*sin(TAU*p*39.+lane*.25);
   shade=(lead+mir)*pulse(t,.112,.195,.58,.675)*texture;
 } else if(id<=19) {
   hue=id==18?cool:warm;
   float head=flow(.545,t,.736)*1.08;
   float gap=head-p;
   float lead=trace(gap,.40);
   float taper=.76+.24*sin(TAU*(p*12.-head*13.)+lane);
   shade=lead*pulse(t,.545,.602,.754,.819)*taper;
 } else if(id<=21) {
   hue=id==20?prism:vec3(.47,.72,.97);
   float spread=1.16*flow(.701,t,.858);
   float g=spread-p;
   float wave=trace(g,.64);
   float ridge=max(0.,1.-abs(g-.08)*6.);
   shade=(.67*wave+.28*ridge)*pulse(t,.701,.758,.843,.934)*(.73+.27*sin(TAU*(p*6.-t*8.)+lane));
 } else if(id<=23) {
   hue=id==22?vec3(.64,.88,.97):vec3(.99,.74,.46);
   float head=flow(.779,t,.95)*1.18;
   float gap=head-p;
   shade=trace(gap,.28)*pulse(t,.791,.832,.922,.985)*(.55+.45*sin(TAU*(p*9.-t*11.)));
 } else if (id<=25) {
   hue=(id==24?cool:warm);
   float z=lane*.017;
   shade=(.48*pulse(t,.078+z,.121+z,.223+z,.298+z)+.58*pulse(t,.516+z,.567+z,.702+z,.749+z))*(.65+.35*sin(TAU*(p*4.-t*4.)+lane));
 } else {
   hue=id==26?vec3(.79,.65,.99):id==27?vec3(.48,.79,1.):vec3(.99,.63,.33);
   float reach=flow(.724,t,.869)*1.14;
   float g=reach-p;
   float env=pulse(t,.722,.786,.859,.944);
   float wave=trace(g,.86);
   float flutes=.63+.30*sin(TAU*(p*4.1+vUV.y*1.6-t*6.9))+.07*sin(TAU*p*17.5);
   float lip=.25*trace(g-.08,.26);
   shade=env*flutes*(wave+lip)*(id==28?.59:1.14);
 }
 float result=clamp(shade*kin*Load*EmissionGain,0.,1.);
 if(result<.011)discard;
 // A little stereoscopic center contrast, no full-white point or additive screen wash.
 vec3 rgb=hue*(.72+.24*kin+.15*shade);
 float a=.84*result;
 fragColor=vec4(clamp(rgb,0.,.985),a);
}