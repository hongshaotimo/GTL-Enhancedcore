#version 150
#include "shared.glsl"
in vec2 uv;
in vec3 sight;
out vec4 ink;

// A curved weather layer. The field wraps so distant cloud banks do not slide at world borders.
float weather(vec3 p){
    vec2 st=p.xz*.058+vec2(.115,.391)+Drift.xy +windAt(vec2(.00041,-.00021));
    vec2 front=textureLod(Field,st,0.).gb;
    return .68*front.x+.32*front.y;
}
float distanceField(vec3 p, float lod){
    float y=p.y+.021*dot(p.xz,p.xz);
    float h=(y-.84)/.88;
    if(h<=0. || h>=1.) return 0.;
    float cover=weather(p);
    float mass = smoothstep(.22,.96,cover+rain*.43);
    float envelope=smoothstep(0.,.21,h)*(1.-smoothstep(.23+.26*mass,1.,h));
    vec3 st=p*.234+vec3(Drift.x,0.,Drift.y)*4.;
    vec3 breeze=vec3(.0016,-.00031,-.00084);
    vec2 n=textureLod(Density,st+windAt(breeze),lod).rg;
    float bank=(n.x-.43)*.91+n.y*.31-.015+mass*.68+envelope*.44-.938;
    // The detail field can both erode a cloud and add a small crest. Fade that crest
    // continuously through the empty-air cutoff to avoid sharp contours during a pan.
    if(bank<=-.047)return 0.;
    breeze=breeze*3.25+vec3(.00064,0.,0.);
    vec2 w=textureLod(Density,st*3.25+windAt(breeze),lod+1.18).rg;
    float erode=(.67-w.y)*.211+(.53-w.x)*.29;
    return sat((bank-erode)*2.37)*envelope*smoothstep(-.047,.062,bank);
}
void main(){
    vec3 d=normalize(sight);
    if (d.y<-.04){ink=vec4(0); return;}
    // Analytic intersections with the base and the top, including horizon curvature.
    float bend=.084*(1.-d.y*d.y);
    float climb=clamp(HeightRange.x*.00074,-.08,.42);
    float lo=2.*(.84-climb)/(d.y+sqrt(d.y*d.y+bend*(.84-climb)));
    float hi=2.*(1.72-climb)/(d.y+sqrt(d.y*d.y+bend*(1.72-climb)));
    // Pixel jitter survives bilinear enlargement as a screen-door pattern. Integrate at
    // deterministic midpoints and filter both frequency bands by the distance between samples.
    float slices=(detail==0.?14.:detail==1.?23.:34.)*(1.+.22*(1.-sat(d.y*2.)));
    float stepLen=(hi-lo)/slices;
    float lod=clamp(log2(max(1.,stepLen*23.)),0.,1.84);
    float at=lo+.5*stepLen;
    vec3 lightDir=Sun.y<-.145?-Sun:Sun;
    float mu=sat(dot(d,lightDir));
    vec3 shadow=mix(vec3(.009,.018,.044), vec3(.13,.232,.379),day);
    float sunset=smoothstep(-.255,-.024,Sun.y)*(1.-smoothstep(.081,.48,Sun.y));
    shadow=mix(shadow,vec3(.057,.038,.115),sunset*.9);
    vec3 source=mix(vec3(.055,.105,.217),vec3(1.02,.985,.89),smoothstep(-.18,.09,Sun.y));
    source=mix(source,vec3(1.71,.394,.088),sunset);
    source*=1.-rain*.76;
    // Reuse the three existing shadow taps. At night the dominant event can backlight
    // the actual cloud mass without a second volume march or stochastic samples.
    if (SourceAxis.w>.005 && day<1.) {
        float overrideLight=smoothstep(.025,.84,SourceAxis.w)*(1.-day);
        vec3 light=mix(lightDir,SourceAxis.xyz,overrideLight);
        lightDir=light*inversesqrt(max(.001,dot(light,light)));
    }
    float deep=1., lit=0., underside=0.;
    for(int i=0;i<42;++i) {
        if(at>hi || deep<.013) break;
        vec3 p=d*at+vec3(0.,climb,0.);
        float f=distanceField(p,lod);
        if(f>.001){
            float a=distanceField(p+lightDir*.112,lod+.42);
            float b=distanceField(p+lightDir*.32,lod+1.);
            float c=detail<1.?b:distanceField(p+lightDir*.64,lod+1.5);
            float vis=exp2(-3.42*a-3.1*b-2.65*c);
            float powder=.45+.64*(1.-exp2(-6.*f));
            float cover=1.-exp2(-f*stepLen*13.);
            float layer=sat((p.y+.021*dot(p.xz,p.xz)-.84)*1.5);
            lit+=deep*cover*(powder*vis+(.103+.235*layer)*(.34+.66*vis));
            underside+=deep*cover*layer;
            deep*=1.-cover;
        }
        at+=stepLen;
    }
    float alpha=1.-deep;
    float shine=(1.+(1.74-.98*sunset)*pow(mu,8.)+5.6*pow(mu,69.));
    vec3 result=shadow*(alpha*.705+underside*1.18)+lit*source*shine;
    float rim=sq(sat(1.-abs(.98-1.98*alpha)))*sat(lit*4.);
    result+=source*rim*(.075+.22*pow(mu,14.));
    result+=vec3(.18,.047,.038)*sunset*max(0.,alpha-1.4*underside)*(1.-rain);
    result*=1.-rain*(.24+.48*thunder);
    if(SourceAxis.w>.0001){
        vec3 lobe=skyLobe(d);
        float key=.024+.25*lobe.x+.148*sq(lobe.y);
        float crest=lit*(.21+.39*sq(lobe.x))+rim*(.21+.48*lobe.x);
        float bank=alpha*.033+underside*.21+max(0.,alpha-underside)*.017;
        // The leading edge catches the thinner folds first. Dense cores stay in shadow.
        float front=lobe.z*(.37*crest+.09*underside+.23*rim);
        float reflected=(key*(bank+crest)+front)*(1.-SkyFront.w);
        result=result*shadowTint()+IncidentLight.rgb*(reflected+.28*SkyFront.w*rim);
    }
    result+=Conditions.w*(.24*alpha+.68*underside);
    float distanceHaze=exp2(-.14*max(0.,lo-.83));
    result=mix(hazeSky(d)*alpha,result,distanceHaze);
    ink=vec4(result,alpha)*smoothstep(-.025,.13,d.y);
}
