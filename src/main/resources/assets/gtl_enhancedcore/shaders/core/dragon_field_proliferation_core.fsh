#version 150
#moj_import <gtl_enhancedcore:machine_finish.glsl>
#moj_import <gtl_enhancedcore:industrial_metal.glsl>
uniform sampler2D Sampler0;
uniform mat3 NormalToWorld;
uniform sampler2D Sampler1;
uniform float Exposure;
uniform float Frame;
uniform float Pass;
uniform float State;
in vec2 uv;
in vec3 normal;
in vec3 work;
in vec3 ray;
in vec3 localView;
in vec3 localPos;
in vec3 side;
flat in vec4 material;
out vec4 fragColor;
vec3 readPixel(int k,int level,vec2 coord){
    return alloyTile(Sampler0,k,64,level,coord);
}
const float TAU = 6.28318530718;
float lobe(float a,float exponent){return pow(max(0.,.5+.5*cos(a)),exponent);}
vec4 strata(vec3 p){
    vec4 a=texture(Sampler1,p.xy+.33*p.z);
    vec4 b=texture(Sampler1,p.zy-.18*p.x);
    return mix(a,b,.38);
}
void main(){
    int k=int(round(material.a*255.));
    float t=TAU*mod(Frame,192.)/192.;
    // Both recipe states use the same formed cycle. Negative state = accessibility fallback.
    float fx=step(-.5,State);
    vec3 n=normalize(normal),v=-normalize(ray),g=normalize(side);
    float facing=abs(dot(v,g));float edge=pow(clamp(1.-facing,0.,1.),3.);
    vec3 p=vec3(abs(work.x),work.yz);
    vec3 w=p-vec3(49.,80.,-6.);
    float radial=length(w);float d=length(p-vec3(0.,48.,16.));
    float dist=p.x>42.?radial+73.:d;
    float charge=lobe(t-2.91,3.);float flow=lobe(t*2.+dist*.077-.48,7.);
    if(Pass>2.5){
        if(dot(ray,side)>0.)discard;
        vec3 dir=normalize(localView);vec3 q=localPos-dot(localPos,dir)*dir;
        float r2=dot(q,q);if(r2>=1.)discard;
        vec4 f=strata(q*.345+vec3(.067*sin(t),.045*cos(t),.05*sin(2.*t)));
        float rho=exp(-3.9*r2)*smoothstep(0.,.35,1.-r2);
        vec3 hue=k==14?vec3(.42,.137,.89):vec3(.97,.41,.072);
        fragColor=vec4(fx*hue*rho*(.21+.39*charge)*(.38+.76*f.r+.32*f.g)*Exposure,0.);return;
    }
    if(Pass>1.5){
        float twig=lobe(t*3.+d*.182,7.);
        vec4 s=texture(Sampler1,vec2(.018*(p.x+p.y)+.024*p.z+Frame/192.,.12*p.z-.024*p.y));
        vec3 tint=k==15?vec3(1.,.457,.121):(k==14?vec3(1.,.649,.28):vec3(.59,.34,.92));
        float gain=(k==13?.084:.143)+flow*.8+twig*.21;
        if(p.x<18.)gain=(.108+.46*twig+.12*charge)*(.25+.94*s.r);
        fragColor=vec4(fx*tint*gain*(.39+.62*s.b+.27*s.g)*max(Exposure,.71),0.);return;
    }
    float lod=alloyLod(uv,64.,6.);
    vec3 tx=mix(readPixel(k,int(lod),uv),readPixel(k,min(int(lod)+1,6),uv),fract(lod));
    float diffuse=dot(n*n,vec3(.60,n.y>0.?1.:.50,.80));
    vec3 sun=normalize(vec3(-.36,.76,.58));float lit=max(0.,dot(n,sun));
    float shine=pow(max(dot(g,normalize(v+sun)),0.),32.);
    vec3 col=tx*(diffuse*.87+.105+.104*lit)+vec3(1.,.91,.82)*(.064*edge+.098*shine);
    if(k==12){
        // Five tensioned collector panels per wing. The ribs are in the original
        // span/chord parameterization and stay under the physical edge clamps.
        vec2 st=clamp(uv,0.,1.);
        float u=st.x,h=st.y;
        vec2 grid=st*vec2(11.,4.);
        vec2 edgeDistance=abs(fract(grid+.5)-.5);
        vec2 footprint=max(fwidth(grid),vec2(.0001));
        vec2 fall=1.-smoothstep(vec2(.095),vec2(.52),footprint);
        vec2 gap=(1.-smoothstep(vec2(.020)-.55*footprint,vec2(.030)+.55*footprint,edgeDistance))*fall;
        vec2 rib=(1.-smoothstep(vec2(.051)-.55*footprint,vec2(.061)+.55*footprint,edgeDistance))*fall;
        float land=max(rib.x,rib.y);
        float seam=max(gap.x,gap.y);
        float border=min(min(h,1.-h)*(.24+.76*u),1.-u);
        float bevel=exp(-border*65.);
        float ribPhase=.5+.5*cos(t*3.-u*12.+h*1.4);
        vec3 tint=mix(vec3(.167,.164,.227),vec3(.337,.362,.454),.34+.25*u+.24*cos(6.283185*h));
        vec3 plate=mix(tint,vec3(.48,.473,.506),land);
        plate=mix(plate,vec3(.079,.071,.102),seam);
        vec3 faceNormal=dot(n,NormalToWorld*v)<0.?-n:n;
        vec3 alloy=alloyPanel(plate,faceNormal,normalize(NormalToWorld*v),false,lod,machineFace(faceNormal));
        // Inset violet conductors follow the main spars. The original charge clock
        // only lights the channels, so the entire membrane cannot bloom at once.
        float conductor=gap.y*(1.-gap.x)*smoothstep(.11,.37,u);
        float rush=lobe(t*2.+radial*.118-2.6*h,7.);
        vec3 bus=mix(vec3(.302,.16,.65),vec3(.504,.698,.974),rush);
        vec3 trace=bus*(.10+.54*charge+.33*ribPhase)*(conductor+.34*bevel);
        vec3 pulse=vec3(.146,.077,.278)*(.27+charge*.64)*(.2+.61*rush+.24*edge);
        vec3 returnLight=vec3(.952,.421,.132)*bevel*(.12+.23*ribPhase);
        fragColor=vec4(alloy*Exposure+fx*(trace+pulse+returnLight),1.);
        return;
    }else if(k==13){
        // Cut crystal with view-dependent internal planes, twin bands and localized inclusions.
        vec3 q=localPos*vec3(.066,.038,.066);vec3 r=normalize(localView);
        vec4 a=strata(q+.058*r);vec4 b=strata(q*2.63+.091*r+.053*a.r);
        float plane=sin(18.*q.y+12.*q.x-5.*q.z+4.*a.b);
        float inclusion=smoothstep(.36,.8,.48*a.r+.28*b.b+.36*a.g+.095*plane);
        float glint=lobe(12.*dot(g,sun)+.7,6.);float facet=.18+.66*lit+.25*facing;
        vec3 interior=mix(vec3(.19,.055,.31),vec3(.51,.201,.69),inclusion);
        col=facet*(interior+.26*tx+vec3(.15,.14,.257)*glint)+vec3(.62,.46,.69)*(.16+edge*.73);
        col+=vec3(.89,.69,.42)*smoothstep(.60,.84,a.g+.12*plane)*(.22+.41*fx*charge);
        col+=vec3(.435,.33,.67)*fx*(.15+.30*charge)*lobe(12.*q.y+3.*a.r-t*2.,5.);
    }else if(k>=9){
        vec3 base=mix(col,tx,.34)*Exposure;
        fragColor=vec4(base+fx*material.rgb*(.36+.34*flow),1.);return;
    }
    else {
        if(k!=5)col=alloyPanel(tx,n,normalize(NormalToWorld*v),k==3,lod,diffuse);
        col+=fx*vec3(.83,.278,.103)*flow*min(.12,23./(d*d+1.));
    }
    fragColor=vec4(max(col,vec3(0.))*Exposure,1.);
}
