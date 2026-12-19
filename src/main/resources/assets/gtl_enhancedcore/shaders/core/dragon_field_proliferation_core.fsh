#version 150
#moj_import <gtl_enhancedcore:machine_finish.glsl>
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
    int w=64>>level;
    ivec2 p=(level==0 ? ivec2(0) : ivec2(256,256-8*w))+ivec2(k%4,k/4)*w;
    return texelFetch(Sampler0,p+ivec2(floor(fract(coord)*float(w))),0).rgb;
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
    vec2 dx=fwidth(uv)*64.;float lod=clamp(log2(max(max(dx.x,dx.y),1.)),0.,6.);
    vec3 tx=mix(readPixel(k,int(lod),uv),readPixel(k,min(int(lod)+1,6),uv),fract(lod));
    float diffuse=dot(n*n,vec3(.60,n.y>0.?1.:.50,.80));
    vec3 sun=normalize(vec3(-.36,.76,.58));float lit=max(0.,dot(n,sun));
    float shine=pow(max(dot(g,normalize(v+sun)),0.),32.);
    vec3 col=tx*(diffuse*.87+.105+.104*lit)+vec3(1.,.91,.82)*(.064*edge+.098*shine);
    if(k==12){
        // Unit (span, chord) per sail, both sides. Pigment follows the world scale of the metal.
        vec2 st=clamp(uv,0.,1.);float u=st.x;float h=st.y;
        vec3 q=w*vec3(.018,.021,.019);
        vec4 silk=strata(q);vec4 grain=strata(3.71*q+.065*silk.r);
        vec4 flake=strata(10.31*q+.037*grain.r);
        vec2 stone=vec2(p.x+.61*p.z,p.y-.35*p.z)*.32;
        float mip=clamp(log2(max(1.,64.*length(fwidth(stone)))),0.,6.);
        vec3 mineral=mix(readPixel(k,int(mip),stone),readPixel(k,min(int(mip)+1,6),stone),fract(mip));
        float seam=min(h,1.-h);float ridge=min(seam*(.22+.78*u),1.-u);
        float rim=exp(-ridge*78.);float halo=exp(-ridge*15.);
        float band=sin(13.*h+u*2.+silk.r*2.+.42*grain.r);
        float cloud=clamp(.58*silk.r+.30*grain.b+.21*flake.r+.11*band,0.,1.);
        float heated=smoothstep(.28,.79,.57*cloud+.34*silk.b+.15*grain.g+.07*sin(radial*.18+6.*h));
        vec3 nebula=mix(vec3(.113,.047,.28),vec3(.67,.117,.368),heated);
        vec3 skin=(nebula*.60+.28*mineral+vec3(.044,.02,.062)*grain.r)*(.85+.15*diffuse);
        // Backlighting does not inherit the scene exposure; the power crest only strengthens it.
        float pulse=lobe(2.*t+radial*.108+silk.r*1.37,4.);
        float arc=lobe(t*3.+radial*.164-.73*h,5.);
        float depth=.12+.38*cloud+.24*pulse+.16*edge;
        vec3 fire=mix(vec3(.302,.195,.932),vec3(.98,.32,.39),heated);
        vec3 subsurface=fire*depth+vec3(.081,.027,.183)+.21*material.rgb;
        // Branching veins and their halos share a single, non-overdrawn surface with the membrane.
        float v=h*5.+.246*sin(4.81*u+h*3.)+.087*sin(u*12.+2.8*h)+.046*(grain.r-.5);
        float a=abs(fract(v)-.5);float dv=max(.005,fwidth(v));
        float taper=1.-.65*smoothstep(.39,1.,u);
        float longVein=1.-smoothstep(.004*taper,.018*taper+dv*.52,a);
        float hair=abs(fract(8.*u+.81*a+.074*silk.r)-.5);
        float branch=(1.-smoothstep(.002,.012+.62*fwidth(8.*u),hair))*(1.-smoothstep(.15,.47,a));
        float spark=smoothstep(.54,.87,grain.g*.68+flake.g*.35+.26*silk.g);
        float dust=smoothstep(.74,.97,flake.a)*smoothstep(.51,.8,grain.r);
        vec3 vein=mix(vec3(.558,.226,1.),vec3(1.,.668,.368),.26+.59*arc);
        vec3 light=vein*(.135*exp(-a*9.)+.207*halo+.54*rim+.42*longVein+.224*branch)*(.66+.54*arc);
        light+=vec3(.98,.75,.70)*(.57*spark+.58*dust)*(.74+.48*pulse);
        fragColor=vec4(skin*Exposure+fx*(subsurface+light),1.);return;
    }else if(k==13){
        // Cut crystal with view-dependent internal planes, twin bands and localized inclusions.
        vec3 q=localPos*vec3(.066,.038,.066);vec3 r=normalize(localView);
        vec4 a=strata(q+.058*r);vec4 b=strata(q*2.63+.091*r+.053*a.r);
        float plane=sin(18.*q.y+12.*q.x-5.*q.z+4.*a.b);
        float inclusion=smoothstep(.36,.8,.48*a.r+.28*b.b+.36*a.g+.095*plane);
        float glint=lobe(12.*dot(g,sun)+.7,6.);float facet=.18+.66*lit+.25*facing;
        vec3 interior=mix(vec3(.19,.055,.31),vec3(.91,.306,.72),inclusion);
        col=facet*(interior+.26*tx+vec3(.15,.14,.257)*glint)+vec3(.62,.46,.69)*(.16+edge*.73);
        col+=vec3(.89,.69,.42)*smoothstep(.60,.84,a.g+.12*plane)*(.22+.41*fx*charge);
        col+=vec3(.684,.31,.56)*fx*(.15+.30*charge)*lobe(12.*q.y+3.*a.r-t*2.,5.);
    }else if(k>=9){
        vec3 base=mix(col,tx,.34)*Exposure;
        fragColor=vec4(base+fx*material.rgb*(.36+.34*flow),1.);return;
    }
    else {
        if(k!=5)col=machinePanel(tx,n,normalize(NormalToWorld*v),k==3,lod,diffuse);
        col+=fx*vec3(.83,.278,.103)*flow*min(.12,23./(d*d+1.));
    }
    fragColor=vec4(max(col,vec3(0.))*Exposure,1.);
}
