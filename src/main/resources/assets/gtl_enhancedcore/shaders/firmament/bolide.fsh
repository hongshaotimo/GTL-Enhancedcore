#version 150
#include "shared.glsl"
in vec3 rest;
in vec3 N;
in vec3 pos;
in vec3 fracture;
flat in vec4 thermal;
flat in vec3 keyLight;
flat in vec3 axisLight;
flat in vec3 flash;
flat in float coverage;
out vec4 ink;

void main(){
    // Derivatives are evaluated before any per-fragment branches. A weathered,
    // world-locked 3D material stays on the fragment as it turns. The 3D field
    // has no cube-face seams, and its mips filter faults below a pixel.
    vec3 p=rest+vec3(.12,.31,.57)*variation;
    vec2 mass=texture(Density,p*.327+.055,0.).rg;
    vec2 fault=texture(Density,p*1.26+vec3(.07,.16,.33)+.059*mass.x,0.).rg;
    vec2 cleft=texture(Density,p*3.41+.18*mass.x,0.).rg;
    vec2 grit=texture(Density,p*9.5+fault.x*.08,0.).rg;
    float fissure=fault.y+.184*(mass.x-.48)+.12*(cleft.y-.51)-.503;
    float edge=abs(fissure);
    float slope=.21*mass.x+.049*mass.y+.084*abs(fault.x-.34)-.063*exp2(-edge*34.)
               +.032*cleft.x+.019*abs(cleft.y-.57)+.013*grit.x;
    vec3 dx=dFdx(pos),dy=dFdy(pos);
    vec2 dh=vec2(dFdx(slope),dFdy(slope));
    float width=max(.006,fwidth(fissure)*.56);
    vec3 view=normalize(vec3(-pos.xy,1.-pos.z));
    vec3 face=normalize(N);
    if(dot(face,view)<0.)face=-face;
    vec3 u=cross(dy,face),v=cross(face,dx);
    float det=dot(u,dx);
    vec3 gradient=(dh.x*u+dh.y*v)*(thermal.w>.5?.013:.039)*sign(det)/max(1.e-10,abs(det));
    vec3 n=normalize(face-gradient*inversesqrt(.46+dot(gradient,gradient)));
    vec3 key=keyLight;
    float ndv=sat(dot(n,view));
    float rough=sat(.59+.46*(grit.y-.5)+.23*(mass.r-.48));
    float fresh=thermal.z;
    float porosity=.27+.55*smoothstep(-.16,.31,edge)+.27*(cleft.x-.4);
    float concave=.56+.44*smoothstep(.26,.88,length(rest));
    vec3 albedo=mix(vec3(.052,.048,.041),vec3(.266,.24,.209),sat(.38*mass.y+.58*fault.x+.31*cleft.x));
    albedo*=porosity*(.62+grit.x*.85)*concave;
    vec3 color=albedo*(vec3(.052,.097,.183)+vec3(.71,.851,1.032)*sat(dot(n,key))*sat(.49+.9*dot(face,key)));
    float ridge=pow(1.-ndv,3.)*sat(.29+.72*dot(n,key));
    color+=vec3(.141,.236,.347)*ridge*(.57+.31*mass.g);
    // Moonlit rim and an attenuated reflection from the hemisphere below.
    vec3 reflected=reflect(-view,n);
    float frost=pow(sat(dot(reflected,key)),11.+52.*(1.-rough));
    color+=vec3(.206,.264,.316)*frost*sat(.42+dot(face,key))*(.79+.37*fresh);
    color+=albedo*vec3(.096,.134,.213)*(.24+.87*sat(-n.y));
    float ndl=sat(dot(n,axisLight));
    float refl=sat(dot(reflected,axisLight));
    color+=flash*(albedo*(.046+1.64*ndl)+.14*pow(refl,7.+34.*(1.-rough))+.095*ridge);
    // Only the newly exposed interior and fractured veins incandesce.
    float line=exp2(-edge/width)*min(1.,.019/width);
    float inside=1.-smoothstep(.43,.96,length(rest));
    float crust=thermal.x*(.61*fresh*(.61+.63*inside)+(.71*line+.035)*(1.-.7*fresh));
    float heat=crust*(.46+.71*mass.x+.43*cleft.x+.27*(thermal.y-.5));
    vec3 interior=Lineage==PATH_EXPLORATION&&thermal.w>.5?vec3(.651,.487,.336):vec3(1.29,.211,.039);
    color+=interior*heat*heat+vec3(1.3,.91,.55)*sq(sat(heat-.83));
    // Subsurface flash falls off as the ejecta clear the incandescent cavity.
    float core=thermal.w>.5?.034:.052;
    float plume=exp2(-sq(length(pos.xy)/core)*2.7)*smoothstep(-.012,.021,fracture.y)*exp2(-max(0.,fracture.y)*2.7);
    color+=vec3(1.53,.698,.21)*plume*(1.-thermal.w);
    color*=1.-.34*smoothstep(.18,1.4,fracture.x);
    float alpha=coverage*(1.-smoothstep(.8,1.13,rain));
    ink=vec4(color*alpha*mix(1.,.52,packedSky),alpha);
}
