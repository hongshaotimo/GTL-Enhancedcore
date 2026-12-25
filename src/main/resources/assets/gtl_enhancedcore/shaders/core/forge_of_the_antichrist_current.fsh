#version 150
uniform sampler2D Sampler0;
uniform float Seconds;
in vec2 vUV;
in vec3 light;
in float power;
flat in int shape;
flat in float seed;
out vec4 fragColor;
void main(){
 if(power<.002)discard;
 float t=clamp(vUV.x,0.,1.);
 float x=abs(vUV.y);
 float f=max(0.,1.-x);
 float sine=max(.0,sin(t*3.14159));
 float time=Seconds;
 vec3 turbulence=texture(Sampler0,vec2(1.93*t-time*(39./48.),vUV.y*.136)+seed).rgb;
 float trail=1.;
 float edge=.314;
 float fil=.132;
 if(shape==1){
  x=abs(vUV.y+.263*(turbulence.b-.5));
  trail=pow(sine,.244)*(.17+1.12*turbulence.r+.39*turbulence.g);
  edge=.576;fil=.18;
 }else if(shape==2){
  trail=(.29+turbulence.g+.45*turbulence.b)*(.61+.44*sine);
  edge=.699;fil=.31;
 }else if(shape==3){
  edge=.52;fil=.106;trail=(.54+.38*turbulence.r+.36*turbulence.g);
 }else if(shape==4){
  trail=.69+.51*turbulence.b;edge=.471;fil=.24;
 }else if(shape==5){
  trail=pow(1.-t,1.31)*1.42;fil=.32;edge=.71;
 }else if(shape==6){
  trail=.713+.42*turbulence.r+.696*pow(.5+.5*cos(6.2831853*(t*4.-time*3.+seed)),12.);
  edge=.43;fil=.193;
 }
 if(shape==7||shape==8){
  vec2 z=vec2(vUV.y*.19+seed,t*.61-time*(58./48.));
  vec3 p=texture(Sampler0,z).rgb;
  vec4 q=texture(Sampler0,vec2(z.x*.77,z.y*(34./58.))+.193*(p.rb-.5)).rgba;
  float jitter=.141+.86*pow(t,.7);
  float dr=abs(vUV.y+(p.r-.5)*jitter);
  float surface=1.74*q.r+.426*p.b+.24*q.g;
  float cloud=max(0.,surface-.71)*pow(max(0.,1.-dr),1.19);
  float beam=exp(-dr*dr*9.)*max(.0,1.-t);
  float energy=max(.0,1.-t)*(.77+q.a*.24)*power;
  vec3 hot=mix(light,vec3(1.,.984,.773),.67);
  vec3 rgb=light*cloud*(1.+.16*t)+.309*hot*beam;
  if(shape==8)rgb=mix(light,hot,.73)*(.821*beam+.76*cloud+exp(-dr*dr*29.)*.6);
  fragColor=vec4(rgb*energy,0.);return;
 }
 float peak=exp(-x*x/(fil*fil));
 float soft=exp(-3.91*x*x)*f;
 vec3 col=light*(edge*soft+.295*pow(f,1.85)) + peak*mix(light,vec3(1.,.967,.867),.406);
 col*=power*trail;
 fragColor=vec4(col,0.);
}
