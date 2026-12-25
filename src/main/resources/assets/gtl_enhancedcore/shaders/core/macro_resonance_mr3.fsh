#version 330 core
uniform sampler2D BaseMap,OrmMap,GrainMap,EmissionMap;uniform int Mode;uniform vec3 LightEnv,SunVS;uniform vec4 Emission;uniform float OpticalSurface;
in vec2 uv;in vec3 nrm;in vec3 vs;in vec3 localPos;out vec4 fragColor;
void main(){
 if(Mode==4){
   vec3 core=texture(EmissionMap,uv).rgb;
   vec3 ambient=Emission.xyz*min(2.1,sqrt(Emission.w));
   fragColor=vec4((.07+core)*mix(vec3(.85),ambient,.55),OpticalSurface);
   return;
 }

 if(Mode==2){float a=.65;fragColor=vec4(a*sqrt(max(Emission.xyz,vec3(0)))*clamp(sqrt(Emission.w),.40,1.1),a);return;}
 if(Mode==3){fragColor=vec4(Emission.xyz*min(2.,sqrt(Emission.w))*(LightEnv.z>.5?.83:.38),0.);return;}
 if(Mode==1){vec3 e=Emission.xyz*(LightEnv.z>0.?min(3.,sqrt(Emission.w)):.48);fragColor=vec4(e,OpticalSurface);return;}
 vec3 albedo=texture(BaseMap,uv).rgb;vec3 orm=texture(OrmMap,uv).rgb;
 vec3 n=normalize(nrm),dp1=dFdx(vs),dp2=dFdy(vs);vec2 du=dFdx(uv),dv=dFdy(uv);
 vec3 T=dp1*dv.y-dp2*du.y, B=dp2*du.x-dp1*dv.x;float L=max(dot(T,T),dot(B,B));
 if(L>1e-9){vec2 gr=texture(GrainMap,uv).rg*2.-1.;n=normalize(n+(T*gr.x+B*gr.y)*inversesqrt(L)*.23/(1.+length(vs)*.012));}
 vec3 V=normalize(-vs),H=normalize(V+SunVS);
 float nd=max(dot(n,SunVS),0.),r=clamp(orm.g,.16,.9),metal=orm.b;
 float fres=pow(1.-clamp(dot(n,V),0.,1.),5.);float spec=pow(max(dot(n,H),0.),mix(112.,8.,r))*mix(.15,.72,metal);
 float amt=.045+.47*LightEnv.x+.48*LightEnv.y;float diff=orm.r*(amt+nd*LightEnv.x*.66);
 vec3 rgb=albedo*diff+mix(vec3(.14),albedo,metal)*(spec+.19*fres)*(.1+LightEnv.x+.4*LightEnv.y);
 fragColor=vec4(pow(max(rgb,vec3(0)),vec3(.4545)),1.);}