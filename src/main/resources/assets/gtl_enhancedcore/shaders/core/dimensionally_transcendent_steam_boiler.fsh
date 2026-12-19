#version 150
#moj_import <gtl_enhancedcore:machine_finish.glsl>
uniform sampler2D Sampler0;
uniform sampler2D Sampler1;
uniform float State;
uniform float PhaseGain;
uniform float Age;
uniform float Frame;
uniform float Exposure;
uniform float Pass;
in vec2 texUV;
in vec3 observer;
in vec3 rimNormal;
in vec3 surface;
in vec3 modelP;
in vec3 beamP;
flat in vec3 partO;
flat in vec4 material;
out vec4 fragColor;

vec2 tileUV(int k, float lod) {
    vec2 f = (k == 10) ? clamp(texUV, 0.0, 1.0) : fract(texUV);
    float b = 0.505 * exp2(ceil(lod)) / 512.0;
    return 0.25 * (vec2(k % 4, k / 4) + clamp(vec2(f.x, 1.0-f.y), b, 1.0-b));
}

float rectangleLobe(vec3 r, vec3 pole, float widthA, float widthB, float burr) {
    vec3 z = normalize(pole);
    vec3 u = normalize(cross(vec3(0.0, 1.0, 0.0), z));
    vec3 v = normalize(cross(z, u));
    vec2 q = vec2(dot(r,u), dot(r,v))/vec2(widthA, widthB);
    return smoothstep(0.15, 0.55, dot(r,z)) * exp(-dot(q,q)*burr);
}

// Broad, warm horizon on the same front-left side as the scene key; low
// chroma side fill; falloff in undersides. No fixed highlght in the atlas.
vec3 metalBody(vec3 base, vec3 n, vec3 eye, float metal, float rough, float lod) {
    float pr = clamp(rough + 0.015*max(0.0,lod-2.5), .12, .76);
    vec3 r = reflect(-eye,n);
    float aa = min(.10,.22*length(fwidth(r)));
    float w = .075 + pr*pr*.64 + aa;
    vec3 horizon = mix(vec3(.119,.125,.133), vec3(.442,.482,.532), smoothstep(-.25,.78,r.y));
    // Finite subtended areas with graduated shoulders, saturation reserved for
    // the process light. Twin bands give large flat stock direction and weight.
    vec3 ene = horizon +
        vec3(1.66,1.51,1.31)*rectangleLobe(r,vec3(-.52,.48,-.71),w+.16,w+.08,.89) +
        vec3(.59,.72,.82)*rectangleLobe(r,vec3(.59,.28,-.73),w+.11,w*.64,1.0) +
        vec3(1.87,1.86,1.75)*rectangleLobe(r,vec3(-.06,.96,-.22),w+.14,w*.84,.94) +
        vec3(.46,.35,.26)*rectangleLobe(r,vec3(-.23,-.36,.90),w+.37,w*.9,.85) +
        vec3(1.38,1.224,1.027)*rectangleLobe(r,vec3(.32,-.28,-.905),w+.278,w+.21,.88) +
        vec3(.68,.912,1.14)*rectangleLobe(r,vec3(-.29,-.18,-.94),w+.20,w+.174,1.0);
    ene *= 1.0-.24*machineStrip(r.y+.01-r.x*.22,w*1.8);
    float fres = pow(1.0-max(0.0,dot(n,eye)),5.0);
    vec3 albedo = pow(base, vec3(2.08));
    vec3 f0 = mix(vec3(.042),albedo,metal);
    vec3 fr = f0+(vec3(1.0)-f0)*fres*.64;
    vec3 orient = normalize(vec3(-.52,.48,-.71));
    float hemi = .28 + .18*n.y + .37*max(0.0,dot(n,orient));
    vec3 direct = vec3(1.03,.99,.94)*albedo*(1.0-metal)*hemi;
    return max(direct + ene*fr,vec3(0.0));
}

float station(vec3 p) {
    return floor(clamp((p.y-8.0)/8.0, 0.0, 4.0));
}
float cadence(float phase, float level) {
    return .28 + .72*max(0.0,cos((phase-85.0-14.0*level)*.043));
}
void main() {
    int k = clamp(int(round(255.0 * material.a)), 0, 15);
    vec3 face = normalize(rimNormal);
    vec3 eye = normalize(observer);
    float standby = step(-.5,State)*(1.0-step(.5,State));
    float running = step(.5,State)*clamp(PhaseGain,0.0,1.0);
    float lev=station(modelP);
    float th=cadence(Frame,lev);
    if (Pass>0.5) {
        if(k!=14 || Pass<1.5 || Pass>2.5 || running<=0.0005 || dot(face,eye)<.0) discard;
        // Solid depth writes happened in pass 0. The visual-only closed shell
        // has no collision. Tick movement changes only its length via Parts.
        float u=clamp(.5-beamP.x/4.36,0.,1.);
        float d=length(beamP.yz);
        float tail=smoothstep(0.0,.115,u)*(1.0-smoothstep(.887,1.,u));
        float fronts=pow(max(0.,cos(6.283185*(u*2.76-Frame*.024-lev*.217))),10.);
        float twist=.52+.48*cos(24.1*beamP.y-18.1*beamP.z+u*10.4);
        float rail=.215+.632*fronts;
        float alpha=1.0-smoothstep(.089,.395,d);
        vec3 plasma=mix(vec3(.69,.255,.072),vec3(.98,.75,.42),.16+.65*fronts);
        vec3 l=plasma*running*th*tail*(.46+.54*alpha)*(rail+.091*twist)*.99;
        fragColor=vec4(l,0.);
        return;
    }
    if(k==14) discard;
    vec2 dd = max(abs(dFdx(texUV)), abs(dFdy(texUV))) * 512.0;
    float lod = clamp(log2(max(max(dd.x,dd.y), 1.0)), 0.0, 7.0);
    vec2 at = tileUV(k, lod);
    vec3 base = textureLod(Sampler0, at, lod).rgb;
    vec3 rmh = textureLod(Sampler1, at, lod).rgb;
    vec3 sx = dFdx(surface), sy = dFdy(surface);
    vec3 gx = cross(sy, face), gy = cross(face, sx);
    float det = dot(sx, gx);
    vec3 slope=(dFdx(rmh.b)*gx+dFdy(rmh.b)*gy)*sign(det)/max(abs(det),1.0e-8);
    float grainStrength=rmh.g*.003*(1.0-smoothstep(1.3,5.2,lod));
    vec3 n=normalize(face-clamp(slope*grainStrength,-.075,.075));
    vec3 radiance=metalBody(base,n,eye,rmh.g,rmh.r,lod)*max(Exposure,0.0);
    // Finite, local light coupling around the real metal ends. This does not
    // illuminate the surrounding world blocks or change occupied volume.
    if(k<12 && running>0.0) {
        float y=11.36+lev*8.0+(lev==4.0?.39:0.0);
        float x=(lev==0.0?-2.0:lev==1.0?-5.0:lev==2.0?2.0:lev==3.0?0.0:-1.0);
        vec2 a=vec2(modelP.x-x,modelP.y-y);
        vec3 ray=vec3(-a.x,.20-a.y,0.0);
        float highlight=max(0.0,dot(n,normalize(ray)))*exp(-dot(a,a)/38.0);
        radiance+=vec3(.28,.108,.031)*highlight*rmh.g*running*th;
    }
    float scan=pow(max(0.0,cos( .063*Age-modelP.y*.295+modelP.x*.06)),6.0);
    if(k==12 || k==13) {
        float idle=standby*(.205+.69*scan)*(k==13?.60:1.);
        vec3 cstep=vec3(.025,.32,.59)*idle+vec3(.68,.207,.046)*running*th*(k==13?.62:.18);
        radiance+=cstep;
    }
    // Luminance shoulder retains trans-material colour rather than whitening
    // the whole silver panel or letting dim copper turn to dull plastic.
    float lum = dot(radiance,vec3(.2126,.7152,.0722));
    vec3 c=pow(clamp(radiance/(1.0+.38*max(lum-.45,0.0)),0.0,.984),vec3(.475));
    fragColor=vec4(c,1.);
}
