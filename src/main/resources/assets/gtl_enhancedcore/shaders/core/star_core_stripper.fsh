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
uniform vec4 StarBody;
uniform float StarPhase;
in vec2 uv;
in vec3 normal;
in vec3 work;
in vec3 ray;
in vec3 localView;
in vec3 localPos;
in vec3 side;
flat in vec4 material;
uniform float OpticalSurface;
out vec4 fragColor;
vec3 readPixel(int k,int level){
    return alloyTile(Sampler0,k,64,level,uv);
}
float gate(float f,float a,float b,float c,float d){return smoothstep(a,b,f)*(1.-smoothstep(c,d,f));}
// Three flow channels and one for sub-grain inclusions. Coordinates follow each part.
vec4 body(vec3 p){
    vec4 x=texture(Sampler1,p.xy+.31*p.z);
    vec4 y=texture(Sampler1,p.zy-.21*p.x);
    vec4 z=texture(Sampler1,p.xz+.47*p.y);
    return .46*x+.25*y+.29*z;
}
vec3 blackbody(float k){
    vec3 red=mix(vec3(.146,.032,.014),vec3(.984,.242,.014),smoothstep(.035,.58,k));
    return mix(red,mix(vec3(1.,.48,.033),vec3(1.,.998,.834),smoothstep(.66,1.09,k)),smoothstep(.42,.86,k));
}
// The outer two shells are the visible photosphere at rest. The exposed
// interior is hotter. Sample granules in the part's frame so the layer can split.
vec3 photosphere(int k, float eye, float burn) {
    vec3 phase=vec3(sin(StarPhase),cos(StarPhase),sin(2.*StarPhase));
    vec3 p=localPos*vec3(.030,.036,.032);
    vec4 roll=body(p*.58+.040*phase);
    vec3 flow=vec3(roll.r-.50,roll.b-.51,roll.a-.48);
    vec4 cell=body(p+.087*flow+.021*phase.zxy);
    vec4 grain=body(p*2.91+.069*flow+.027*cell.rba-.013*phase.yzx);
    float field=.46*roll.r+.36*cell.b+.18*grain.r;
    float umbra=1.-smoothstep(.245,.414,field+.061*cell.g);
    float lane=smoothstep(.14,.52,.70*cell.g+.36*grain.g+.087*roll.b);
    float spots=smoothstep(.45,.72,.6*cell.r+.4*grain.a);
    float pores=clamp(.51+1.27*(cell.r-.50)+1.24*(grain.b-.50)+.75*(roll.b-.5),0.,1.);
    float interior=k==12?0.:(k==13?.15:.34);
    float heat=.41+.39*pores+.165*spots+.19*lane-.36*umbra+interior;
    // Detached slag cools from the edges, leaving the fusion core as the hottest body.
    float peel=burn*smoothstep(9.8,21.,length(StarBody.xyz-work));
    heat+=burn*(.045+.09*lane)-.21*pow(1.-eye,2.)-.37*peel;
    vec3 sun=mix(vec3(.86,.155,.018),vec3(1.,.572,.064),smoothstep(.09,.56,heat));
    sun=mix(sun,vec3(1.,.923,.475),smoothstep(.50,.93,heat));
    sun=mix(sun,vec3(1.,.995,.855),smoothstep(.89,1.24,heat));
    vec3 slag=vec3(.27,.068,.019)*(1.17+pores);
    sun=mix(sun,slag,peel*clamp(.81-.78*lane-.71*spots-.17*pores,0.,.86));
    return sun*(1.-.23*umbra)+vec3(.111,.094,.034)*lane;
}

// The existing optical sphere is centred on the same animated transform as
// the opened core. Angular streaks advect outwards and fade before its boundary.
vec3 corona(vec3 q, float burn) {
    float r=length(q);
    float edge=mix(.517,.264,burn);
    float h=max(0.,r-edge);
    vec3 dir=q/max(r,.0005);
    vec3 drift=.039*vec3(cos(StarPhase),sin(StarPhase),sin(StarPhase*2.));
    vec4 a=body(.21*dir+drift+.07*q);
    vec4 b=body(.63*dir+drift.yzx+.032*a.rba-.18*q);
    float filaments=smoothstep(.40,.71,.61*a.b+.32*b.r+.18*b.g);
    float stream=sin(9.*a.r+13.*b.b-29.*h+4.*StarPhase);
    float active=.58+.87*filaments+.48*a.g+.14*stream;
    float thin=exp(-h*22.)*(.16+.22*active);
    float tail=exp(-h*6.9)*(.073+.21*active*active);
    float fade=smoothstep(edge-.126,edge+.018,r)*(1.-smoothstep(.78,.975,r));
    vec3 bright=vec3(1.,.664,.212)*thin+vec3(1.,.344,.053)*tail;
    return bright*fade*(.86-.23*burn);
}

void main(){
    int k=int(round(material.a*255.));float t=6.28318530718*Frame/192.;float on=step(.5,State);
    vec3 n=normalize(normal),v=-normalize(ray),g=normalize(side);float eye=clamp(abs(dot(g,v)),0.,1.);
    float rim=pow(1.-eye,3.);vec3 osc=vec3(sin(t),cos(t),sin(2.*t));
    float burn=on*gate(Frame,12.,57.,136.,167.);
    float lod=alloyLod(uv,64.,6.);
    vec3 tx=mix(readPixel(k,int(lod)),readPixel(k,min(int(lod)+1,6)),fract(lod));
    vec3 rel=work-vec3(0.,61.,0.);
    if(Pass>2.5){
        if(dot(ray,side)>0.)discard;
        vec3 d=normalize(localView);vec3 q=localPos-dot(localPos,d)*d;
        float r2=dot(q,q);if(r2>=1.)discard;
        if(k==14) {
            fragColor=vec4(corona(q,burn),0.);
            return;
        }
        vec4 z=body(q*.64+.062*osc);float fall=exp(-4.1*r2)*smoothstep(0.,.42,1.-r2);
        vec3 color=k==10?vec3(1.,.246,.022):vec3(.082,.54,.953);
        float jet=on*gate(Frame,45.,71.,133.,151.);
        vec3 scatter=color*jet*fall*(.46+.52*z.r+.12*z.g);
        if(k==13 || k==9){
            vec3 w=vec3(abs(rel.x)*.115,abs(rel.y)*.047-Frame*.012,rel.z*.11);
            vec4 a=body(w+.06*z.r);vec4 b=body(1.95*w+.031*osc);
            float cloud=smoothstep(.216,.73,.54*a.r+.27*b.b+.44*a.g);
            scatter=(k==13?vec3(1.,.33,.038):vec3(.051,.41,.91))*fall*(.22+.85*cloud)*gate(Frame,59.,84.,111.,k==13?149.:124.);
        }
        fragColor=vec4(scatter*mix(1.,Exposure,.16),0.);return;
    }
    if(Pass>1.5){
        float r=uv.x;float a=uv.y*6.283185;
        vec4 s=texture(Sampler1,vec2(r*.67-Frame/47.,.012*(work.x+work.y+work.z)+.044*cos(a)));
        float taper=smoothstep(0.,.22,r)*smoothstep(0.,.119,1.-r);
        float pulse=.5+.5*sin(28.*r-Frame*.69+3.9*s.r);
        float streak=(.117+.5*s.r+.65*s.g+.31*pulse*pulse)*smoothstep(.14,.62,s.r+.18*s.b+.17*pulse);
        vec3 lum;
        if(k==5 || k==3){
            float spark=sin(.218*Frame+dot(localPos,vec3(7.,5.,9.)));
            lum=vec3(1.15,.37,.036)*(.36+.64*spark*spark)*gate(Frame,52.,76.,116.,147.);
        }else if(k==6 || k==4){
            lum=vec3(.126,.684,1.21)*streak*taper*gate(Frame,32.,64.,119.,140.)*(k==4?.81:.46);
        }else if(k==11 || k==9){
            lum=vec3(.16,.713,1.31)*streak*taper*gate(Frame,54.,86.,105.,123.)*.744;
        }else{
            lum=blackbody(.315+.45*s.r+.15*s.g+.19*pulse)*streak*taper*gate(Frame,59.,84.,139.,150.)*(k==13?.79:.56);
        }
        fragColor=vec4(lum*on*mix(1.,Exposure,.14),0.);return;
    }
    float key=max(0.,dot(g,normalize(vec3(-.437,.83,.386))));
    if(k>=12){
        fragColor=vec4(photosphere(k,eye,burn),OpticalSurface);
        return;
    }
    float diffuse=machineFace(n);
    vec3 col;
    if(k<9 && k!=5){
        col=alloyPanel(tx,n,normalize(NormalToWorld*v),k==3,lod,diffuse);
    }else{
        float shine=pow(max(dot(g,normalize(v+normalize(vec3(-.39,.73,.69)))),0.),39.);
        col=tx*(diffuse*.9+.082+.086*key)+vec3(.83,.914,1.)*(.051*rim+.067*shine);
    }
    // Finite solid angle and a warm specular return on the actual inner tooling.
    // The star retreats and shrinks late in the cycle; do not leave a static glow.
    vec3 source=StarBody.xyz-work;
    float angular=clamp(StarBody.w*StarBody.w/(9.+dot(source,source)),0.,1.);
    vec3 L=normalize(source);
    float wrap=max(0.,.16+.84*dot(L,g));
    float glint=pow(max(0.,dot(reflect(-v,g),L)),mix(36.,5.,angular));
    vec3 bounce=vec3(1.,.402,.083)*wrap+vec3(1.,.734,.348)*glint*1.7;
    bounce*=angular*(.64+.78*burn);
    if(k>=9){
        float b=.54+.46*cos(1.1*length(rel.xy)+.36*rel.z-5.*t);
        col=mix(col,tx,.39)+material.rgb*(.147+burn*(.145+.214*b));
    }
    fragColor=vec4(col*Exposure+bounce,1.);
}
