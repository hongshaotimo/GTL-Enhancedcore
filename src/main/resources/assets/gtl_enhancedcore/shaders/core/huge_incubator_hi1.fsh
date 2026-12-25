#version 330 core
uniform sampler2D BaseMap,OrmMap,GrainMap;uniform int Mode,FilmSide;
uniform vec3 LightEnv,SunVS,FilmFinish;uniform vec4 Emission,FilmColor;uniform float OpticalSurface;
in vec2 uv;in vec3 nrm,vs;flat in vec4 vTint;flat in vec3 vProps;out vec4 fragColor;
vec3 displayRgb(vec3 x){return pow(max(x,vec3(0)),vec3(.4545));}
vec4 thinFilm(vec4 tint,vec2 finish,float seam){
    vec3 v=normalize(-vs);
    vec3 n=normalize(cross(dFdx(vs),dFdy(vs)));
    float nd=abs(dot(n,v));
    float fres=pow(1.-clamp(nd,0.,1.),5.);
    // Authored alpha is one effective pane, not multiplied by front and back of its .22-thick slab.
    float a=clamp(tint.a+seam*.11*fres,0.,1.);
    float illumination=.07+.47*LightEnv.x+.42*LightEnv.y+finish.y;
    vec3 front=dot(n,v)<0. ? -n : n;
    vec3 h=normalize(v+SunVS);
    float sheen=pow(max(dot(front,h),0.),mix(128.,9.,clamp(finish.x,0.,1.)));
    vec3 rgb=displayRgb(tint.rgb*illumination + vec3(.032,.073,.088)*(fres*.75+sheen*.35));
    return vec4(rgb*a,a);
}
void main(){
    if(Mode==1){fragColor=vec4(displayRgb(Emission.xyz*Emission.w),OpticalSurface);return;}
    if(Mode==2){
        if(gl_FrontFacing!=(FilmSide>0))discard;
        fragColor=thinFilm(FilmColor,FilmFinish.xy,1.-FilmFinish.z);
        return;
    }
    if(Mode==3){
        if(vProps.z<.5){fragColor=vec4(displayRgb(vTint.rgb*vProps.y),OpticalSurface);return;}
        if(vProps.z<1.5){fragColor=thinFilm(vTint,vProps.xy,0.);return;}
        fragColor=vec4(displayRgb(vTint.rgb*vProps.y)*vTint.a*.78,0.);return;
    }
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