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
vec3 readPixel(int k,int level){
    int w=64>>level;
    ivec2 p=(level==0 ? ivec2(0) : ivec2(256,256-8*w))+ivec2(k%4,k/4)*w;
    return texelFetch(Sampler0,p+ivec2(floor(fract(uv)*float(w))),0).rgb;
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
void main(){
    int k=int(round(material.a*255.));float t=6.28318530718*Frame/192.;float on=step(.5,State);
    vec3 n=normalize(normal),v=-normalize(ray),g=normalize(side);float eye=clamp(abs(dot(g,v)),0.,1.);
    float rim=pow(1.-eye,3.);vec3 osc=vec3(sin(t),cos(t),sin(2.*t));
    float burn=on*gate(Frame,12.,57.,136.,167.);
    vec2 dx=fwidth(uv)*59.;float lod=clamp(log2(max(max(dx.x,dx.y),1.)),0.,6.);
    vec3 tx=mix(readPixel(k,int(lod)),readPixel(k,min(int(lod)+1,6)),fract(lod));
    vec3 rel=work-vec3(0.,61.,0.);
    if(Pass>2.5){
        if(dot(ray,side)>0.)discard;
        vec3 d=normalize(localView);vec3 q=localPos-dot(localPos,d)*d;
        float r2=dot(q,q);if(r2>=1.)discard;
        vec4 z=body(q*.64+.062*osc);float fall=exp(-4.1*r2)*smoothstep(0.,.42,1.-r2);
        vec3 color=(k==14 || k==10)?vec3(1.,.246,.022):vec3(.082,.54,.953);
        float jet=k==14?burn:on*gate(Frame,45.,71.,133.,151.);
        vec3 scatter=color*jet*fall*(.46+.52*z.r+.12*z.g);
        if(k==13 || k==9){
            vec3 w=vec3(abs(rel.x)*.115,abs(rel.y)*.047-Frame*.012,rel.z*.11);
            vec4 a=body(w+.06*z.r);vec4 b=body(1.95*w+.031*osc);
            float cloud=smoothstep(.216,.73,.54*a.r+.27*b.b+.44*a.g);
            scatter=(k==13?vec3(1.,.33,.038):vec3(.051,.41,.91))*fall*(.22+.85*cloud)*gate(Frame,59.,84.,111.,k==13?149.:124.);
        }
        fragColor=vec4(scatter*Exposure,0.);return;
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
        fragColor=vec4(lum*on*Exposure,0.);return;
    }
    float key=max(0.,dot(g,normalize(vec3(-.437,.83,.386))));
    if(k>=12){
        // Volcanic rock: an unlit fissure reads as a deep shadow even at rest.
        vec3 p=localPos*vec3(.041,.052,.039);
        vec4 crust=body(p);vec4 detail=body(p*3.27+crust.r*.049);vec4 stone=body(p*.532+.031*detail.b);
        float fold=sin(2.951*localPos.y-1.47*localPos.x+23.*stone.b+12.2*crust.r+5.1*crust.b);
        float fine=detail.b+crust.a*.51-.759;
        float fleck=smoothstep(.717,.829,detail.a+.18*crust.g);
        float vein=smoothstep(.275,.604,crust.g+.094*detail.b)*smoothstep(.28,.52,detail.r);
        float inclusion=smoothstep(.516,.712,stone.r+.055*fold+.082*crust.b);
        vec3 lith=mix(vec3(.121,.134,.163),vec3(.447,.384,.323),clamp(inclusion*.77+(crust.b-.43)*1.53+.084*fold,0.,1.));
        lith=(lith+.41*fine+.21*(tx-.26))*(.47+.56*key+.22*eye)+vec3(.47,.286,.119)*fleck;
        float seam=smoothstep(.21,.49,stone.g+.094*detail.r-.054*fold);
        vec3 lava=blackbody(.458+.924*(crust.b-.46)+.443*(detail.r-.417)+.202*fold+.25*seam);
        vec3 col;
        if(k==12){
            col=mix(lith*.977,lith*.266,vein)+vec3(1.,.356,.04)*vein*(.403+.94*burn);
            col+=vec3(.893,.269,.025)*(.31+.256*burn)*seam+vec3(.426,.386,.344)*rim;
            col+=vec3(.086,.311,.439)*smoothstep(.621,.86,detail.g+.41*crust.b)*(.79-.493*burn);
            col+=vec3(.4,.087,.009)*burn*max(0.,dot(g,-normalize(rel-vec3(0.,0.,19.5))));
        }else if(k==13){
            vec4 pool=body(p*.81+.062*osc+crust.r*.064);
            float slush=smoothstep(.34,.57,pool.r*.63+.24*crust.r+.241*detail.b-.25*vein);
            col=mix(lava+vec3(.24,.099,.008)*seam,lith*.757,slush*.943)+vec3(1.,.317,.058)*(.22*rim+.408*vein);
        }else{
            vec4 gas=body(p*1.52+vec3(.013,.056,.035)*osc+crust.r*.068);
            float flame=.683+1.29*(gas.r-.471)+.83*(detail.b-.512)+.15*gas.g+.041*fold+.107*rim;
            col=blackbody(flame)+vec3(.121,.052,.027)*burn+vec3(.79,.514,.103)*vein*.58;
        }
        fragColor=vec4(max(col,vec3(0.))*Exposure,1.);return;
    }
    float diffuse=machineFace(n);
    vec3 col;
    if(k<9 && k!=5){
        col=machinePanel(tx,n,normalize(NormalToWorld*v),k==3,lod,diffuse);
    }else{
        float shine=pow(max(dot(g,normalize(v+normalize(vec3(-.39,.73,.69)))),0.),39.);
        col=tx*(diffuse*.9+.082+.086*key)+vec3(.83,.914,1.)*(.051*rim+.067*shine);
    }
    vec3 source=vec3(0.,0.,19.5)-rel;
    float heat=burn*max(0.,dot(normalize(source),g))*min(.59,127./(9.+dot(source,source)));
    col+=vec3(1.,.364,.073)*heat;
    if(k>=9){
        float b=.54+.46*cos(1.1*length(rel.xy)+.36*rel.z-5.*t);
        col=mix(col,tx,.39)+material.rgb*(.147+burn*(.145+.214*b));
    }
    fragColor=vec4(col*Exposure,1.);
}
