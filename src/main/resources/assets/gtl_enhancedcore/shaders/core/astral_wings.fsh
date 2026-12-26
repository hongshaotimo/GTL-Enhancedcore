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
    float ripple=.59+.41*cos(11.*u-3.*t);
    float amp=taper*material.r*Exposure*mix(.60,1.,step(1.5,State));
    if(kind==10) return pearl*amp*(.32+.32*ripple)*edge*edge;
    if(kind==11){
        if(State<1.5)return vec3(0.);
        // Spark positions remain stable in fan space. Twinkle changes luminosity only.
        vec2 q=uv*vec2(69.,11.);
        float seed=hash(floor(q));
        vec2 a=abs(fract(q)-vec2(.24+.51*fract(31.*seed),.25+.49*fract(17.*seed)));
        float w=min(.28,max(fwidth(q.x),fwidth(q.y))*.34);
        float fleck=1.-smoothstep(.018,.095+w,length(a));
        float wink=pow(.5+.5*sin(6.*t+86.*seed),3.);
        return pearl*amp*edge*smoothstep(.52,.97,seed)*fleck*(.5+wink);
    }
    vec3 ice=mix(vec3(.28,.36,.74),vec3(.67,.94,1.),edge);
    return amp*ice*(.16+.29*ripple)*edge*edge;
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
    float flow=pow(.5+.5*cos(3.2*radius-4.*t+.54*d),10.)*enabled;
    vec3 gold=mix(vec3(.31,.175,.068),vec3(1.,.866,.57),clamp(.18+.56*key+.64*flash,0.,1.));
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
        float runes=etch(6.*curve+3.*u+.25*sin(15.*u+3.*y));
        vec3 crystal=mix(vec3(.29,.41,.54),pearl,.15+.50*key+.24*flash+.09*u);
        col=crystal*(.89+.32*frost)+.12*env+.23*sky*flow;
        col+=pearl*(.18*runes+.082*ridge+.10*smoothstep(.67,.99,u));
        col=mix(col,gold*(.77+.43*flash)+.08*brushed,smoothstep(.69-size*.3,.82+size*.3,d));
        col=mix(col,ink,smoothstep(.89-.24*size,.986,d)*.84);
    }else if(k==4){
        col=gold*(.64+.46*flash+.12*ridge)+brushed*.09;
    }else if(k==5){
        col=ink*(.58+.82*key)+vec3(.084,.08,.071)*flash;
    }else if(k==7){
        col=mix(vec3(.02,.52,.72),vec3(.86,1.,1.),.64+.29*(1.-d)+.18*flow);
    }else{
        vec3 base=k==3?vec3(.50,.57,.66):k==8?vec3(.79,.86,.93):pearl;
        col=base*(.45+.58*polish)+.15*(env-.43);
        col+=vec3(.20,.23,.26)*flash+.045*pearl*ridge+.07*sky*flow;
        float edge=smoothstep(.77-.18*size,.965,d);
        col=mix(col,ink+.071*env,edge*.91);
    }
    float light=mix(Exposure,1.,k==7?.89:k==1?.54:.16);
    fragColor=vec4(col*light*material.r,1.);
}
