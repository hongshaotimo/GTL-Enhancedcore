#version 150
#moj_import <gtl_enhancedcore:machine_finish.glsl>
// RGB is the encoded emission and alpha is a tile ID, not opacity. Slot 15 is real.
uniform sampler2D Sampler0;
uniform mat3 NormalToWorld;
uniform float Exposure;
uniform float PressFrame;
uniform float GlowPass;
in vec2 uv;
in vec3 normal;
in vec3 work;
in vec3 ray;
flat in vec3 side;
flat in vec4 material;
out vec4 fragColor;
vec3 readPixel(int k,int level){
    int w=64>>level;
    ivec2 p=(level==0 ? ivec2(0) : ivec2(256,256-8*w))+ivec2(k%4,k/4)*w;
    return texelFetch(Sampler0,p+ivec2(floor(fract(uv)*float(w))),0).rgb;
}
float sq(float x){return x*x;}
float gate(float f,float a,float b,float c,float d){return smoothstep(a,b,f)*(1.-smoothstep(c,d,f));}
float spot(vec3 p,vec3 v,vec3 radii){
    vec3 q=p/radii;vec3 u=normalize(v/radii);
    q-=u*min(0.,dot(u,q));
    float r=dot(q,q);
    return exp2(-4.6*r)*(1.-smoothstep(.65,1.,r));
}
void main(){
    float f=PressFrame;
    float force=.5*gate(f,88.,90.,91.,102.)+gate(f,246.,248.,250.,263.);
    float pre=.64*gate(f,43.,87.,89.,93.)+gate(f,170.,244.,247.,251.);
    float hot=gate(f,245.,249.,266.,334.);
    vec3 fire=vec3(1.,.39,.084), ice=vec3(.12,.71,1.);
    if(GlowPass>2.5){
        // Render only the near surface of the volume, even for reflected placements.
        if(dot(ray,side)>=0.)discard;
        vec3 dir=normalize(ray);
        vec3 tint=mix(ice,fire,hot);
        vec3 p=work-vec3(0.,12.9*smoothstep(384.,426.,f),0.);
        float faint=gate(f,29.,51.,381.,400.);
        vec3 light=tint*.12*faint*spot(p,dir,vec3(11.,11.,11.));
        light+=ice*pre*.28*spot(work,dir,vec3(17.,14.,17.));
        light+=force*(fire*.67*spot(work,dir,vec3(18.,8.,18.))+
            vec3(1.,.88,.56)*.98*spot(work,dir,vec3(28.,1.1,28.))+
            ice*.68*spot(work,dir,vec3(1.8,14.,1.8)));
        fragColor=vec4(light,0.);return;
    }
    int k=int(round(material.w*255.0));
    vec2 a=64.0*dFdx(uv),b=64.0*dFdy(uv);
    float lod=clamp(.5*log2(max(1.,max(dot(a,a),dot(b,b)))),0.,6.);
    vec3 tex=mix(readPixel(k,int(lod)),readPixel(k,min(6,int(lod)+1)),fract(lod));
    vec3 n=normalize(normal);
    float light=dot(n*n,vec3(.60,n.y>0.?1.:.50,.80));
    vec3 c=tex*light*Exposure;
    if(k==12)c=tex*(.38+material.rgb*.45)*light*Exposure+material.rgb*(.69+.42*tex.r);
    else if(k==15){
        float crystal=dot(tex,vec3(.21,.49,.30));
        vec3 fused=mix(vec3(.22,.037,.095),vec3(1.18,.5,.051),smoothstep(.06,.51,crystal));
        fused+=vec3(.12,.42,.65)*smoothstep(.42,.9,crystal);
        c=mix(tex, fused,hot)*(light*.61+.47)*Exposure+material.rgb*.16;
        c+=(pre*ice+hot*fire)*(.055+pow(crystal,2.)*.65);
    }
    else if(k==10 || k==11){
        float facet=0.16*pow(max(0.,dot(n,normalize(vec3(.56,.29,-.63)))),7.);
        c=tex*(.33+.83*light)*Exposure+material.rgb*(.28+.33*tex)+facet*vec3(.97,.76,.55);
    }
    else {
        if(GlowPass<1.5 && k<10){
            bool trim=k==5 || k==6;
            c=machinePanel(tex,n,normalize(NormalToWorld*(-ray)),trim,lod,light)*Exposure;
        }
        c+=material.rgb*(.4+.38*tex);
    }
    if(GlowPass>1.5){
        // Interior cores remain legible against the lighter bearings. Blend ONE, ONE without depth writes.
        if(dot(ray,side)>=0.)discard;
        float plume=gate(f,86.,90.,97.,128.)+gate(f,244.,248.,258.,287.);
        float distanceGain=.62+.43*smoothstep(8.,30.,length(work.xz));
        fragColor=vec4(c*(.4+.41*plume)*distanceGain,0.);return;
    }
    float r=length(work.xz), y=abs(work.y), d=length(work);
    float outflow=gate(f,390.,413.,436.,458.)*exp2(-sq((work.y-1.7*(f-394.))*.059)-.005*r*r);
    float interior=exp2(-.0026*d*d);
    float die=exp2(-.046*y*y-.00064*r*r);
    vec3 bounce=fire*force*(.32*interior+.59*die)+ice*pre*(interior*.38+die*.23);
    bounce+=fire*hot*.25*interior;
    float wave=.48*gate(f,90.,92.,115.,124.)*exp2(-sq((d-3.94*(f-90.))*.065))
              +gate(f,248.,250.,284.,300.)*exp2(-sq((d-3.74*(f-248.))*.048));
    vec3 front=mix(fire,ice,smoothstep(32.,89.,d));
    float conduction=gate(f,174.,234.,244.,248.)*exp2(-sq((d-2.12*(248.-f))*.04));
    c+=bounce*(.28+.76*tex)+front*wave*(k==12 ? .95 : .18+.42*tex.r)*smoothstep(9.,32.,d);
    c+=ice*conduction*(k==12 ? .68 : .13+.16*tex.b)*smoothstep(15.,42.,d);
    c+=outflow*vec3(.8,.93,1.)*(k==12 ? 1.2 : .28+.45*tex.b);
    fragColor=vec4(c,1.);
}
