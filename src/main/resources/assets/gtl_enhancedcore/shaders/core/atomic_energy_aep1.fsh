#version 330 core
#moj_import <gtl_enhancedcore:machine_finish.glsl>
#moj_import <gtl_enhancedcore:industrial_metal.glsl>
uniform sampler2D BaseMap,OrmMap;
uniform int Mode,ThinSide;
uniform vec3 LightEnv,SunVS;
uniform vec4 Emission;
uniform vec2 Film;
uniform float OpticalSurface;
uniform float Strength;
in vec2 uv;in vec3 filmPoint;in vec3 nrm,vs,observer;
out vec4 fragColor;
vec3 toDisplay(vec3 c){return pow(max(vec3(0.),c),vec3(.4545));}
void main(){
    if(Mode==1){fragColor=vec4(toDisplay(Emission.rgb*Emission.w),OpticalSurface);return;}
    if(Mode==2){fragColor=vec4(Emission.rgb*Emission.w*Strength,0.);return;}
    if(Mode==3){
        // Convex translucent layers around the actual chamber axis, not a screen-space mask.
        // Perspective observer is point-relative; the preview uses an orthographic direction.
        bool nearWall=dot(observer.yz,filmPoint.yz-vec2(38.,0.))>0.;
        if(nearWall!=(ThinSide>0))discard;
        vec3 v=normalize(-vs);vec3 across=cross(dFdx(vs),dFdy(vs));float n2=dot(across,across);
        float fres=n2>1e-12?pow(1.-clamp(abs(dot(across*inversesqrt(n2),v)),0.,1.),4.):0.;
        float a=clamp(Film.x*Strength,0.,1.);
        vec3 rgb=toDisplay(Emission.rgb*(Emission.w+.25*LightEnv.x+.08*fres*(1.-Film.y)));
        fragColor=vec4(rgb*a,a);return;
    }
    vec3 base=texture(BaseMap,uv).rgb,orm=texture(OrmMap,uv).rgb;
    vec3 n=normalize(nrm),v=normalize(-vs),local=normalize(stockNormal);
    float daylight=LightEnv.x,light=.045+.58*daylight+.54*LightEnv.y;
    float diffuse=orm.r*(light+.52*daylight*max(dot(n,SunVS),0.));
    float spec=pow(max(dot(n,normalize(v+SunVS)),0.),mix(89.,8.,orm.g))*(.08+.33*orm.b);
    vec3 direct=base*diffuse+mix(vec3(.1),base,orm.b)*spec*(.11+daylight+.45*LightEnv.y);
    // Preserve texture-authored pigmentation & roughness; finish is a shared tempered metal return.
    float mip=alloyLod(uv,float(textureSize(BaseMap,0).x),8.);
    vec3 reflection=alloyLight(base,local,normalize(observer),orm.b,orm.g,mip,machineFace(local));
    fragColor=vec4(toDisplay(mix(direct,reflection*orm.r*light,.22)),1.);
}
