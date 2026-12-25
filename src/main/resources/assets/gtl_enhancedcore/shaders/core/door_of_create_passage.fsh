#version 150
// DC-1 | a refracting 2.5-D portal. All coordinates are anchored to the machine, not the screen.
// Engine: two-sided; depth test and write. Only the opacity of the in-space image changes.
uniform sampler2D Sampler0;
uniform sampler2D Sampler1;
uniform sampler2D Sampler2;
uniform float Seconds;
uniform float Drive;
uniform float Quality;
uniform float Exposure;
in vec3 localPos;
in vec3 eye;
uniform float OpticalSurface;
out vec4 fragColor;
const float tau=6.28318530718;
float sat(float x){return clamp(x,0.,1.);}
float g(float x){return exp(-x*x);}
float hash(vec2 p){
 vec3 r=fract(p.xyx*vec3(.1031,.1030,.0973));r+=dot(r,r.yzx+33.33);
 return fract((r.x+r.y)*r.z);
}
vec3 compress(vec3 c){
 vec3 hi=.80+.2*(1.-exp(-max(c-.8,vec3(0.))*5.));
 return mix(c,hi,step(vec3(.8),c));
}
void main(){
 vec3 view=normalize(eye);float y=localPos.y+120.;
 float s=fract(Seconds/32.);
 vec2 p=vec2(localPos.x*(view.z>0.?1.:-1.),y);
 vec2 uv=vec2(.5+p.x/101.,(181.-p.y)/188.+.047);
 float width=42.65*(1.-pow(max(0.,(p.y-130.)/53.),1.55));
 float border=min(width-abs(p.x),p.y-10.71);
 vec2 field=vec2(uv.x,uv.y*.84);
 vec3 noise=texture(Sampler1,field*1.5+vec2(s,2.*s)).rgb;
 vec3 gas=texture(Sampler2,field*vec2(1.1,1.9)+vec2(-s,3.*s)).rgb;
 float foam=noise.r*.55+gas.g*.45;
 float drift=smoothstep(.6,.68,uv.y);
 vec2 rayOffset=vec2(-view.x*sign(view.z),view.y);
 vec2 shift=rayOffset*vec2(.073,.036)*(1.-.56*drift);
 vec2 coord=uv+shift;
 float bank=smoothstep(.526,.868,uv.y);
 float horizon=smoothstep(.616,.636,coord.y);
 coord+=vec2(.003,.002)*(vec2(foam,noise.g)-.5)*(.15+gas.g*gas.g);
 coord.x+=.0078*horizon*sin((coord.y*810.+s*tau*9.)+foam*7.)*(noise.r-.34);
 coord.y+=horizon*.0027*bank*(noise.b-.5);
 vec3 env=texture(Sampler0,clamp(coord,.001,.999)).rgb;
 vec3 cold=vec3(.23,.84,1.),warm=vec3(1.,.64,.19);
 float ang=tau*s;
 vec3 mist=vec3(0.);
 // Draw filaments inside the silhouette of the real portal. Clock winds at integer rates.
 for(int i=0;i<4;i++){
  if(float(i)>Quality+1.1)break;
  float a=float(i);
  float h=foam+.25*sin(ang*(i%2==0?2.:3.)+p.y*.082+a*2.1);
  float ribbon=border-(.9+a*1.55+2.*h+.98*noise.g*sin(ang*4.+(p.x+p.y)*.17));
  mist+=mix(cold,warm,.45+.42*cos(a*6.+ang*3.+p.y*.082))*(.42*g(ribbon*.54)+.69*g(ribbon*3.2))*(.32+.7*gas.g);
 }
 if(Quality>.5){
  float screen=texture(Sampler2,uv*vec2(.85,.95)+vec2(.02*cos(ang),s)).b;
  float spray=texture(Sampler2,uv*vec2(1.55,.93)+vec2(.03*sin(ang),3.*s)).b;
  float stars=.63*screen+.55*spray;
  mist+=mix(warm,cold,noise.r)*stars*(1.05+2.55*g(border*.073));
  vec2 squint=(coord-vec2(.5,.532))*vec2(.625,1.);
  float arc=atan(squint.y,squint.x);
  float ray=max(0.,cos(arc*53.+2.*ang+3.*foam));
  mist+=warm*.19*g(length(squint)*4.2)*pow(ray,20.)*step(.003,length(squint));
  if(Quality>1.5){
   // Ripples travel upward from the activation pad. Short work bursts do not rewind this phase.
   float dy=fract(.85-uv.y-4.*s+.042*(gas.r-.5)+.048*abs(p.x)/42.);
   mist+=mix(cold,warm,foam)*(.18*g((dy-.48)*102.)+.08*g((dy-.48)*20.));
   mist+=.06*cold*pow(max(0.,cos(uv.y*66.+gas.r*10.+ang*3.)),8.)*smoothstep(0.,.26,uv.x)*smoothstep(0.,.26,1.-uv.x);
  }
 }
 vec3 frame=mix(cold,warm,smoothstep(.25,.62,uv.y));
 mist+=frame*(.91*g(border*1.7)+.41*exp(-.19*max(0.,border)));
 vec3 c=env*(.35+.70*Drive)+mist*(.34+.73*Drive);
 c+=vec3(.019,.043,.078)*(1.-Drive);
 c+=(hash(gl_FragCoord.xy)-.5)/255.;
 fragColor=vec4(compress(c*Exposure),OpticalSurface);
}
