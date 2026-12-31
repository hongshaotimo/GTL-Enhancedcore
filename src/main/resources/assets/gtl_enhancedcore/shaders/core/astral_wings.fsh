#version 150
#moj_import <gtl_enhancedcore:machine_finish.glsl>
#moj_import <gtl_enhancedcore:industrial_metal.glsl>
uniform sampler2D Sampler0;
uniform sampler2D Sampler1;
uniform mat3 NormalToWorld;
uniform float Exposure;
uniform float Frame;
uniform float Pass;
uniform float State;
uniform vec4 FlightState; // forward load, take-off / impulse, open, thrust
in vec2 uv;
in vec3 normal;
in vec3 ray;
in vec3 side;
in vec3 localPos;
flat in vec4 material;
out vec4 fragColor;

const vec3 sky=vec3(.65,.91,1.);
const vec3 pearl=vec3(.93,.98,1.);
const vec3 ink=vec3(.037,.053,.088);

float hash(vec2 p) {
    vec3 h=fract(vec3(p.xyx)*vec3(.1031,.1030,.0973));
    h+=dot(h,h.yzx+33.33);
    return fract((h.x+h.y)*h.z);
}

// Light outside the metal is rendered with additive colour and read-only depth.
vec3 veil(int kind,float t) {
    float u=uv.x, d=abs(2.*uv.y-1.);
    float edge=max(0.,1.-d);
    float taper=smoothstep(.00,.21,u)*(1.-smoothstep(.86,1.,u));
    float rank=round(material.g*255.);
    float ripple=.59+.41*cos(10.*u-3.*t+.42*rank);
    float kick=FlightState.y;
    float amp=taper*material.r*Exposure*mix(.67,1.,step(1.5,State))*(1.+.24*kick);
    amp*=mix(.20,1.,smoothstep(.24,.78,FlightState.z));
    if(kind==10) return pearl*amp*(.39+.38*ripple)*edge*edge;
    if(kind==11){
        if(State<1.5)return vec3(0.);
        // Spark positions remain stable in fan space. Twinkle changes luminosity only.
        vec2 q=uv*vec2(82.,13.)+vec2(1.77*rank,4.92*rank);
        float seed=hash(floor(q));
        vec2 a=abs(fract(q)-vec2(.24+.51*fract(31.*seed),.25+.49*fract(17.*seed)));
        float w=min(.28,max(fwidth(q.x),fwidth(q.y))*.34);
        float fleck=1.-smoothstep(.018,.095+w,length(a));
        float wink=pow(.5+.5*sin(5.*t+86.*seed),3.);
        float star=1.-smoothstep(.014,.061+w*.32,min(a.x,a.y));
        star*=1.-smoothstep(.02,.32,max(a.x,a.y));
        float near=1.-smoothstep(.18,.62,max(fwidth(q.x),fwidth(q.y)));
        return mix(sky,pearl,seed)*amp*edge*smoothstep(.39,.98,seed)
               *(fleck*(.55+wink)+.62*star*wink*near)*(1.+.42*FlightState.w);
    }
    // A pair of narrow caustics above the softer ice-blue penumbra.
    float ridge=abs(uv.y*2.-1.+.36*sin(6.2831853*u+.4*rank));
    float fringe=1.-smoothstep(.01,.066+.45*fwidth(ridge),ridge);
    vec3 ice=mix(vec3(.32,.34,.82),vec3(.64,.94,1.),edge);
    return amp*ice*edge*((.144+.265*ripple)*edge+.235*fringe*(.22+.78*ripple));
}

// Antialias the nested contours engraved inside the lancets.
float etch(float s) {
    float dx=fwidth(s);
    return (1.-smoothstep(.045,.118+dx*.48,abs(fract(s)-.5)))*(1.-smoothstep(.17,.66,dx));
}

void main() {
    int k=int(round(material.a*255.));
    float t=6.2831853*Frame/192.;
    if (Pass>.5) {
        fragColor=vec4(veil(k,t),0.);
        return;
    }
    vec3 n=normalize(normal), v=normalize(NormalToWorld*(-normalize(ray)));
    if(dot(n,v)<0.)n=-n;
    float eye=clamp(dot(n,v),0.,1.);
    vec3 r=reflect(-v,n);
    float u=uv.x, y=uv.y*2.-1., d=abs(y);
    float size=clamp(fwidth(y),.001,.75);
    float ridge=1.-smoothstep(.002,.025+.48*size,abs(y+.12));
    float band=dot(r,normalize(vec3(-.38,.87,.32)));
    float flash=machineStrip(band-.37,.096)+.56*machineStrip(band+.51,.063);
    float key=clamp(.51+.30*n.y+.23*n.z-.12*n.x,0.,1.);
    float polish=.3+.61*key+.21*flash+.15*(1.-eye);
    float enabled=step(.5,State);
    float radius=length(localPos.xy);
    float tier=round(material.g*255.);
    float rank=round(material.b*255.);
    float travel=2.19*radius-3.*t+.29*d+.14*rank+.11*tier;
    float flow=pow(.5+.5*cos(travel),15.)*enabled;
    float charge=FlightState.y*enabled;
    float glint=pow(.5+.5*cos(1.09*radius-2.*t+.29*tier),26.)*enabled;
    vec3 gold=mix(vec3(.28,.143,.052),vec3(1.,.881,.593),clamp(.11+.66*key+.70*flash+.22*glint,0.,1.));
    float lod=alloyLod(uv,64.,6.);
    vec3 brushed=alloyTile(Sampler0,3,64,int(lod),uv);
    vec3 env=vec3(.53,.60,.72);
    if(FinishReady>.5){
        vec2 st=vec2(.5+atan(r.z,r.x+.000001)*.159154943,.5+.49*r.y);
        env=textureLod(AlloyEnvironment,st,1.5).rgb;
        polish+=.038*(textureLod(AlloyRelief,localPos.xy,clamp(lod,1.,6.)).r-.5);
    }
    vec3 col;
    if(k==1){
        vec4 field=texture(Sampler1,clamp(uv,.002,.998));
        float focus=1.-smoothstep(.03,.23,size);
        float frost=(.48*field.r+.27*field.g+.25*field.b-.39)*focus;
        float curve=sqrt(y*y+.046+pow(max(0.,u-.60)*5.,2.));
        float line=5.6*curve+3.*u+.28*sin(15.*u+3.*y);
        float runes=etch(line);
        float groove=etch(line+.20);
        float inner=.5+.5*cos(6.6*y+4.1*u+.4*rank);
        vec3 crystal=mix(vec3(.19,.32,.45),pearl,.14+.53*key+.26*flash+.08*u+.08*inner);
        col=crystal*(.85+.34*frost-.16*groove)+.133*env+sky*(.22*flow+.085*charge);
        col+=pearl*((.2+.21*flow)*runes+.10*ridge+.15*smoothstep(.72,.99,u));
        col+=sky*glint*inner*(.14+.08*FlightState.x);
        col=mix(col,gold*(.71+.51*flash+.21*glint)+.085*brushed,smoothstep(.71-size*.3,.819+size*.3,d));
        col=mix(col,ink,smoothstep(.884-.20*size,.986,d)*.87);
        col+=sky*(.12+.26*glint+.16*charge)*smoothstep(.944-size*.24,1.,d);
    }else if(k==4){
        col=gold*(.57+.56*flash+.17*ridge+.111*charge)+brushed*.088;
        col+=vec3(1.,.91,.71)*(.13*flow+.12*glint)*smoothstep(.01,.43,1.-d);
    }else if(k==5){
        col=ink*(.58+.82*key)+vec3(.084,.08,.071)*flash;
    }else if(k==7){
        // The clasp has its own faceted stone. Its internal reflection is
        // intentionally blue even when the surrounding metal reflects sunset.
        float cut=.5+.5*dot(r,normalize(vec3(-.42,.66,.62)));
        float table=pow(max(0.,1.-length(vec2(y,1.65*u-.86))),2.);
        float prism=smoothstep(.08,.95,.12+.68*cut+.42*flash+.34*table+.18*(1.-eye));
        col=mix(vec3(.016,.146,.29),vec3(.48,.91,1.),prism);
        col+=pearl*(.29*table+.26*flash+.19*flow+.36*charge+.115*glint);
    }else{
        vec3 base=k==3?vec3(.50,.57,.66):k==8?vec3(.79,.86,.93):pearl;
        float slope=.5+.5*cos(4.*y+2.7*u);
        col=base*(.34+.65*polish+.096*slope)+.21*(env-.43);
        col+=vec3(.21,.24,.27)*flash+.071*pearl*ridge+sky*(.067*flow+.064*charge);
        col+=pearl*.085*glint*(.23+.77*slope);
        float edge=smoothstep(.77-.18*size,.965,d);
        col=mix(col,ink+.071*env,edge*.91);
    }
    float light=mix(Exposure,1.,k==7?.89:k==1?.54:.16);
    fragColor=vec4(col*light*material.r,1.);
}
