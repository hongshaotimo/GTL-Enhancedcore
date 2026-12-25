#version 150
uniform sampler2D Sampler0;
uniform vec3 SunVS, UpVS, AmbientRGB, DirectRGB;
uniform float Phase, Load, EmissionGain;
in vec3 eye,vN;
in vec2 uv;
in vec4 c;
out vec4 frag;
const vec3 finishes[16]=vec3[16](
vec3(0.7,0.47,0.0),
vec3(0.66,0.56,0.0),
vec3(0.87,0.37,0.0),
vec3(0.72,0.49,0.0),
vec3(0.7,0.5,0.0),
vec3(0.17,0.64,0.0),
vec3(0.47,0.43,0.057),
vec3(0.4,0.44,0.035),
vec3(0.58,0.47,0.0),
vec3(0.59,0.64,0.0),
vec3(0.72,0.54,0.0),
vec3(0.74,0.48,0.0),
vec3(0.84,0.38,0.0),
vec3(0.72,0.57,0.0),
vec3(0.69,0.4,0.025),
vec3(0.59,0.38,0.0)
);
float pulse(float t,float a,float b,float c,float d){return smoothstep(a,b,t)*(1.-smoothstep(c,d,t));}
void main(){
 int id=int(c.r*255.+.5);
 if(id<16) {
   vec4 texel=texture(Sampler0,uv);
   vec3 n=normalize(vN),l=normalize(SunVS),v=normalize(-eye),h=normalize(l+v);
   vec3 mr=finishes[id];
   float rough=clamp(mr.y+(texel.a-.5)*.18,.24,.78);
   float Nl=max(0.,dot(n,l)), Nh=max(0.,dot(n,h)),Nv=max(0.,dot(n,v));
   float sky=.58+.34*dot(n,normalize(UpVS));
   vec3 ir=mix(vec3(.64,.69,.74),texel.rgb,.77)*(.052+.28*mr.x);
   vec3 base=texel.rgb*(AmbientRGB*sky+DirectRGB*(.08+.45*Nl));
   base+=ir*(DirectRGB*pow(Nh,mix(72.,9.,rough))*(.45+.55*Nl)+AmbientRGB*(.18+.21*pow(1.-Nv,3.)));
   base+=texel.rgb*mr.z*EmissionGain;
   if(id==14||id==15){
    float p=pulse(Phase,.476,.565,.625,.735)*Load*EmissionGain;
    base+=vec3(.48,.73,.71)*p*.36;
   }
   frag=vec4(clamp(base,0.,.991),1.);
   return;
 }
 if(Load<=.0||EmissionGain<=.0)discard;
 float t=Phase,s=uv.x;
 float edge=pow(clamp(1.-abs(2.*uv.y-1.),0.,1.),1.08);
 float w=.0;vec3 hue=vec3(.52,.88,.90);
 if(id==16||id==17){
   hue=(id==16?vec3(.58,.90,.94):vec3(.98,.79,.49));
   float k=pulse(t,.509,.568,.625,.702);
   float track=.55+.45*sin(6.28318*(2.4*s-5.0*t+6.0*c.g));
   float jaw=smoothstep(.0,.26,s)*(1.-smoothstep(.73,1.,s));
   w=k*(.55+.43*track)*jaw;
 } else {
   float k=pulse(t,.598,.633,.683,.735);
   hue=vec3(.98,.67,.42);w=.57*k*(.30+.70*sin(s*3.14159))*edge;
 }
 float a=clamp(w*edge*Load*EmissionGain,0.,.87);
 if(a<.01)discard;
 frag=vec4(clamp(hue*(.82+.13*edge),0.,1.),a);
}