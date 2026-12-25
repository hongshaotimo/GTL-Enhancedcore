#version 150
#include "shared.glsl"
in vec2 uv;
in vec3 sight;
out vec4 ink;
uniform float CloudAmount;
uniform mat4 Sky;

void main() {
    vec3 d=normalize(sight);
    vec3 base=hazeSky(d);
    vec4 orbit=texture(Orbit,uv);
    if(detail>=1. && d.y>.0 && orbit.a>.003){
        float column=layerOn(LAYER_HAZE)?exp2(-max(0.,HeightRange.x-12.)/163.)/(.62+d.y):0.;
        vec2 halfTexel=(.32+.166*column)/vec2(textureSize(Orbit,0));
        vec4 box=texture(Orbit,uv+halfTexel)+texture(Orbit,uv-halfTexel)
                +texture(Orbit,uv+vec2(halfTexel.x,-halfTexel.y))
                +texture(Orbit,uv+vec2(-halfTexel.x,halfTexel.y));
        // A small tent filter on manufactured edges. Preserve the tiny sharp stars.
        float coverage=max(orbit.a,box.a*.25);
        orbit=mix(orbit,.25*box,(.083+.081*column)*smoothstep(.01,.42,coverage));
    }
    float opacity=smoothstep(-.025,.21,d.y)*(1.-rain*.945);
    vec3 color=base*(1.-orbit.a*opacity*.967)+orbit.rgb*opacity;
    if(CloudAmount>.5 && d.y>-.025) {
        vec2 curl=d.xz/(.33+d.y)*.23+Drift.xy;
        vec2 rate=vec2(.00052,.00019);
        vec2 wind=texture(Field,curl*.38+Drift.xy*.62+windAt(rate*.38)).gb;
        float high=texture(Field,curl*vec2(.52,2.)+Drift.xy*vec2(.48,-1.)+windAt(rate*vec2(.52,2.))+wind*.052).b;
        float sunset=smoothstep(-.28,-.02,Sun.y)*(1.-smoothstep(.063,.46,Sun.y));
        float veil=smoothstep(.48,.872,high)*smoothstep(.16,.75,wind.x)*(.14+.087*sunset);
        vec3 ice=mix(vec3(.071,.133,.25),vec3(1.04,.945,.93),day);
        ice=mix(ice,vec3(.615,.185,.102),sunset);
        if (SourceAxis.w>.0001) {
            vec3 lobe=skyLobe(d);
            ice=ice*shadowTint()+IncidentLight.rgb*(.061+.24*lobe.x+.33*lobe.z)*(1.-SkyFront.w);
        }
        color=mix(color,ice,veil*opacity);
        vec4 vapour=texture(Vapour,uv);
        color=color*(1.-vapour.a)+vapour.rgb;
        // Radial samples of the actual cloud transmittance, masked when the sun is off screen.
        bool celestial=Sun.y<=-.16 && SourceAxis.w>.08 && SourceAxis.y>.035;
        vec3 key=celestial?SourceAxis.xyz:Sun;
        float lightMu=dot(d,key);
        if(detail>.5 && lightMu>.66 && key.y>-.16 && d.y>.012){
            vec4 sunClip=Sky*vec4(key,0.);
            vec2 toStar=(sunClip.xy/max(.001,sunClip.w))*.5+.5-uv;
            float beam=0.;
            float offset=.042;
            for(int i=0;i<8;i++){
                vec2 p=uv+toStar*(float(i)*.106+offset);
                vec2 edge=abs(p-.5);
                float coverage=(1.-smoothstep(.366,.5,max(edge.x,edge.y)));
                beam+=(.69-textureLod(Vapour,p,0.).a)*coverage;
            }
            float gain=smoothstep(.66,.93,lightMu)*smoothstep(-.16,.01,key.y);
            gain*=smoothstep(.012,.085,d.y)*smoothstep(.14,.73,sunClip.w)*(1.-rain);
            vec3 rays=celestial?IncidentLight.rgb*smoothstep(.08,.46,SourceAxis.w)*.008
                :mix(vec3(1.,.88,.69),vec3(1.32,.406,.08),sunset)*(.010+.013*sunset)*shadowTint();
            color+=rays*gain*beam;
        }
    }
    if(d.y<0.)color=lowSky(d,base,CloudAmount);
    color+=Conditions.w*.25;
    color=pow(aces(max(color,vec3(0.))),vec3(.454545));
    // Keep only the local terrain tint near the skyline. A black clear colour must never
    // become the lower hemisphere, especially at night or with a short view distance.
    float low=1.-smoothstep(.0,.16,abs(d.y));
    color=mix(color,max(Fog,color*.86),low*.29);
    color+=(hash2(gl_FragCoord.xy)-.5)*(.55/255.);
    ink=vec4(color,1.);
}
