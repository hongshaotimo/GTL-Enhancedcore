#version 150
#include "shared.glsl"
in vec3 Point;
in vec3 Normal;
in vec2 Param;
in vec4 Mark;
in vec2 Panel;
flat out vec2 panelSize;
uniform mat4 Sky;
uniform int Lighting;
uniform vec4 Observer;
uniform mat4 LightView;
out vec3 shadowCoord;
uniform int Motion;
uniform int Glow;
uniform vec3 Dock;
uniform vec3 Axis;
out vec3 normal;
out vec3 eye;
out vec2 tile;
flat out float surface;
flat out float key;
flat out float partId;
out float gate;
// Signed solar clearance, directional flash of a solar-cell array, and the
// moving workshop coordinates. None of them follow the camera's bob or FOV.
out vec2 passage;
out vec3 yard;

float horizonClearance(vec3 p) {
    // Tangent test against a virtual planet in the port's local coordinate
    // system. Factor the difference of squares to keep low altitudes precise.
    vec3 q=p*(1./36000.);
    return Sun.y+dot(q,Sun)+sqrt(max(0.,dot(q,q)+2.*q.y));
}

mat3 rotation(vec3 n,float a) {
    float s=sin(a),c=cos(a);
    return mat3(c)+mat3(0.,n.z,-n.y,-n.z,0.,n.x,n.y,-n.x,0.)*s+outerProduct(n,n)*(1.-c);
}
mat3 basis(vec3 forward,vec3 up){
    vec3 z=normalize(cross(forward,up));
    return mat3(forward,cross(z,forward),z);
}
float extent(){
    return era<4.5?.337*cue:era<5.5?.337+cue*.39:era<6.5?.727+cue*.496:1.25;
}
vec3 arch(float a){
    return vec3(1550.*sin(a),2460.*cos(a)-956.+160.*sin(a),700.*cos(a)+350.);
}
vec3 along(float a){
    return vec3(1550.*cos(a),-2460.*sin(a)+160.*cos(a),-700.*sin(a));
}
float railGauge(){
    return Lineage==PATH_INDUSTRY?.397:Lineage==PATH_SOLAR?.29:Lineage==PATH_EXPLORATION?.259:.445;
}
// Approach a mechanical stop with non-zero residual speed. The displacement
// of the following counterstroke is measured in event seconds. Share the same
// transform for the casing, attached lamps and the light-space depth pass.
float seat(float t,float hit,float duration,float interval) {
    float u=sat(1.+(t-hit)*duration/interval);
    return u*u*(1.63-.63*u);
}
float settle(float age) {
    float x=max(0.,age);
    return 1.51*exp2(-3.16*x)*sin(8.14*x)*(1.-smoothstep(1.25,2.21,x));
}
#include "civilizations.glsl"
#include "voyages.glsl"
uniform vec3 Radiant;
#include "defense.glsl"

void deploy(float id, inout vec3 local, out vec3 base, out mat3 orient, out float scale){
    int i=int(floor(id*.1+.01));
    float part=mod(id,10.);
    vec2 anchor,aim;
    float roll;
    float t=Guard.w;
    if(Lineage==PATH_INDUSTRY) {
        anchor=gunTrunnion(i);
        aim=gunLine(i);
        roll=.565-.11*float(i);
        float open=smoothstep(-11.3,-2.,t)*(1.-smoothstep(13.,19.,t));
        if(part==1.)local.x-=18.*recoil(i)+26.*(1.-open);
        if(part>=2.)local.y+=(part==2.?1.:-1.)*open*10.;
        scale=gunScale(i);
        if(i==1 && era<5.5)gate=-1.;
    } else if(Lineage==PATH_SOLAR) {
        anchor=shieldWing(i);
        aim=normalize(vec2(1.,-.31-1.96*anchor.x))*(i==0?1.:-1.);
        float open=smoothstep(-9.,2.,t)*(1.-smoothstep(13.,20.,t));
        if(part>0.)local=rotation(vec3(1.,0.,0.),(part==1.?1.:-1.)*(1.-open)*1.41)*local;
        float impactAge=t-Encounter.x-.49;
        float swing=settle(impactAge)+(era>5.5?.81*settle(t-Encounter.y-.57):0.);
        roll=.36+.117*swing;
        if(part>0.)local=rotation(vec3(1.,0.,0.),(part==1.?1.:-1.)*.193*swing)*local;
        scale=.00104;
    } else {
        anchor=projector(i);
        aim=normalize(Encounter.zw-anchor);
        roll=.22+.24*cos(t*.27+id)+.113*settle(t-7.65)+(era>5.5?.086*settle(t-10.94):0.);
        if(part==1.)local=rotation(vec3(1.,0.,0.),t*1.13)*local;
        scale=i==0?.00113:.00082;
    }
    vec3 east=normalize(cross(Radiant,vec3(0.,1.,0.)));
    vec3 north=cross(east,Radiant);
    mat3 axes=mat3(east,north,-Radiant);
    orient=axes*mat3(vec3(aim,0.),vec3(-aim.y,aim.x,0.),vec3(0.,0.,1.))*rotation(vec3(1.,0.,0.),roll);
    // A distant task group, in front of the far plane and beyond the local orbital ring.
    float range=3320.+233.*float(i);
    base=axes*vec3(anchor,-1.)*range;
    scale*=range;
}
// A plate's local Y is the hinge axis. The whole train orbits in one
// inclined plane. Reflected light and the pressure wake use the same clock.
void sunArray(float id,out vec3 base,out mat3 orient,out float scale) {
    float age=crownSeconds();
    float sector=floor(.5*id);
    vec3 pole=abs(Sun.z)<.999?axial:polarAxis;
    vec3 x=normalize(cross(pole,Sun));
    mat3 frame=mat3(x,cross(Sun,x),Sun)*rotation(axial,arrayRoll());
    float inclination=1.13+.068*smoothstep(-24.,-1.,age)-.098*smoothstep(.3,22.,age);
    float azimuth=sector*(TAU/32.)+.012*age+.11*variation;
    orient=frame*rotation(eastAxis,inclination)*rotation(axial,azimuth);
    scale=SolarRange*.001;
    base=Sun*SolarRange+orient[0]*(175.*scale);
    if(mod(id,2.)>.5){
        float shift=focusDelay(sector);
        float open=smoothstep(-38.+11.*shift,-13.+5.*shift,age);
        float catchTime=age+.22*shift;
        float lock=seat(catchTime,0.,1.,.76);
        float swing=1.31-.68*open-.49*lock+.078*settle(catchTime)+.79*smoothstep(4.+shift,26.,age);
        base-=orient[0]*(4.*scale);
        orient*=rotation(polarAxis,swing);
    }
}

void main(){
    float i=Mark.z;
    partId=i;
    mat3 orient=mat3(1.);
    float scale=1.;
    vec3 p=Point;
    vec3 up=vec3(0.,1.,0.);
    vec3 origin=vec3(0.);
    vec3 base=vec3(0.);
    float railAngle=0.;
    gate=1.;
    passage=vec2(1.,0.);
    yard=vec3(0.);
    if(Motion==0 && Mark.w>0.){
        float a=atan(p.x/1550.,(p.z-350.)/700.);
        vec3 tangent=along(a);
        // Correct the span for the depth of the rail before trimming the leading edge.
        a+=dot(p-arch(a),tangent)/dot(tangent,tangent);
        tangent=along(a);
        a+=dot(p-arch(a),tangent)/dot(tangent,tangent);
        railAngle=a;
        gate=extent()-abs(a);
    }
    if(Motion==1||Motion==2){
        origin=Dock;
        base=Dock;
        orient=rotation(Axis,angleAt(Motion==1?.067:-.103));
    }else if(Motion==3){
        float a=mod(advance(.016,2.7)+i*.289,2.7)-1.35;
        vec3 dir=normalize(along(a));
        base=arch(a);
        base+=vec3(0.,50.,-89.);
        orient=basis(dir,up);
        railAngle=a;
        gate=extent()-abs(a);
    }else if(Motion==4){
        float squad=mod(i,3.);
        float a=mod(angleAt(.0087)+i*.14+.53,TAU)-1.57;
        base=vec3(1000.*sin(a),335.+125.*sin(a-.962)+squad*63.,820.*cos(a));
        orient=basis(normalize(vec3(cos(a),.125*cos(a-.962),-.82*sin(a))),up);
        scale=(i==3.?1.99:.93);
    }else if(Motion==5){
        float a=angleAt(.028)+i*1.132;
        base=vec3(1250.*sin(a),335.+113.*sin(a*2.+.4),1100.*cos(a));
        orient=basis(vec3(cos(a),0.,-sin(a)),up);
        scale=.61;
    }else if(Motion==6){
        float a=angleAt(.019+mod(i*.011,.024)) + i*2.39+.52;
        float el=.59+.37*cos(a+i*6.97);
        base=vec3(sin(a)*cos(el),sin(el),cos(a)*cos(el))*1200.;
        orient=basis(vec3(cos(a),0.,-sin(a)),up)*rotation(vec3(0.,0.,1.),.43*sin(angleAt(.15)+i));
        scale=(i==0.?1.37:.58);
        gate=era>1.5||i<1.?1.:-1.;
        if(era<1.5 && i<1. && cue<1.){
            float release=smoothstep(.607,.771,cue);
            float altitude=1.35*sq(min(cue,.77));
            float course=-.035-.57*sq(altitude);
            vec3 flight=vec3(sin(course)*cos(altitude),sin(altitude),cos(course)*cos(altitude));
            base=1200.*normalize(mix(flight,normalize(base),smoothstep(.724,1.,cue)));
            scale*=release;
        }
    }else if(Motion==7) {
        float a=angleAt(.039)+i*PI*.5;
        base=Dock+vec3(320.*sin(a),69.*cos(a-.94),278.*cos(a));
        orient=basis(normalize(vec3(cos(a),-.22*sin(a-.94),-sin(a))),up);
        scale=.82;
    }else if(Motion==8){
        float a=i*extent();
        railAngle=a;
        base=arch(a);
        vec3 dir=normalize(along(a));
        vec3 crown=normalize(cross(dir,vec3(-.0294,.2846,-1.)));
        orient=mat3(dir,crown,normalize(vec3(-.0294,.2846,-1.)));
        if(Mark.x==13.){
            float cycle=fract(driftAt(.86)+Mark.y*8.8);
            p.x+=i*cycle*38.;p.y+=19.*sin(cycle*4.2+Mark.y*39.);
            scale=(1.-cycle)*(cue<1.?1.12:0.);
        }else if(era>5.5)scale=1.-smoothstep(.846,1.,cue);
        if(era<4.5)scale*=smoothstep(0.,.05,cue);
    }
    if(Feature==SKY_CORONATION && Motion>=16)sunArray(i,base,orient,scale);
    else if(Motion>12 && Motion<16)deploy(i,p,base,orient,scale);
    else if((Motion>8 && Motion<13)||(Motion>=16 && Feature>=SKY_SMELT))
        district(i,p,base,orient,scale);
    else if(Motion>=16)voyage(i,p,base,orient,scale);
    if(Motion==4 && era>7.5 && era<8.5){
        float jump=1.-smoothstep(0.,.65,cue-.043*i);
        base.y+=jump*360.;
        scale*=1.-jump;
    }
    p=orient*(p-origin)*scale+base;
    bool port=Motion<=2 && Mark.w==0.;
    if(era>1.5 && era<3.5 && cue<1. && Motion<=2 && Mark.w==0.){
        if(era<2.5){
            gate=(dot(p-Dock,Axis)+327.)/670.-1.+cue;
        } else if(Motion==2){
            p=Dock+mix(.16,1.,smoothstep(.0,.78,cue))*(p-Dock);
            gate=cue-.017;
        }
    }
    // Scale each assembly about its own centre. The railway keeps its length; the skyline,
    // cross-section, tethers, construction frames, running lights and trains recede together.
    if(port || Motion==7){
        p=Dock+(p-Dock)*.69;
        scale*=.69;
    }
    if((Motion==0 && !port)||Motion==3||Motion==8){
        vec3 center=arch(railAngle);
        float gauge=railGauge();
        p=center+(p-center)*gauge+vec3(0.,99.,143.);
        scale*=gauge;
    }
    if(Lighting>=0 && layerOn(LAYER_ORBITAL_TWILIGHT)){
        // Take the light sample at the emitter, before offsetting billboard corners.
        passage.x=horizonClearance(p);
        if(Motion==6) {
            vec3 sight=base-Observer.xyz;
            vec3 halfRay=Sun-sight*inversesqrt(max(.01,dot(sight,sight)));
            float len=dot(halfRay,halfRay);
            float mu=abs(dot(orient[2],halfRay))*inversesqrt(max(1.e-5,len));
            passage.y=smoothstep(.15,1.05,len)*exp2(-1460.*max(0.,1.-mu));
        }
    }
    shadowCoord=(LightView*vec4(p,1.)).xyz*.5+.5;
    vec3 optical=Observer.xyz;
    // A launch starts on the horizon, then rejoins the world-space satellite track.
    if(Motion==6 && era<1.5)optical*=smoothstep(.70,1.,cue);
    p-=optical;
    if(Glow==1){
        vec3 facing=normalize(p);
        vec3 s=normalize(cross(facing,abs(facing.y)>.999?vec3(0.,0.,1.):up));
        if(Feature==SKY_HOMECOMING && Motion>=16 && Mark.x>=15.) {
            // Start at the near or far hydraulic vent, not a camera-facing centre.
            float side=mod(i,2.)<1.?1.:-1.;
            float age=homeSeconds()-(i>8.?.31:.14);
            float seed=Mark.y;
            float at=max(0.,age-.13*seed);
            vec3 jet=orient*vec3(.132*sign(i-8.5),.739,.66*side);
            if(Mark.x==15.){
                float reach=(8.+102.*smoothstep(.0,1.43,at))*(1.-smoothstep(2.37,3.84,at));
                float r=.5+.5*Param.x;
                vec3 h=cross(facing,jet);
                h*=inversesqrt(max(.017,dot(h,h)));
                p+=(jet*(r*reach)+h*(Param.y*(4.+.545*reach)))*scale;
            }else {
                float phi=seed*38.51;
                vec3 v=normalize(jet+orient*vec3(sin(phi)*1.81,cos(phi)*.77,0.));
                float speed=76.+156.*seed;
                float dt=max(.0,at+.015*Param.x);
                p+=scale*(v*(speed*dt/(1.+.78*dt))+s*(Param.y*1.03));
            }
        }else if(Mark.x==14.){
            // Transport the ribbon along the real 3-D arch. Keep both ends of a
            // joint identical and shrink gracefully when looking down the tangent.
            vec3 widthAxis=cross(facing,orient*Normal);
            widthAxis*=inversesqrt(max(.018,dot(widthAxis,widthAxis)));
            p+=widthAxis*(Param.y*Panel.x*scale);
        }else if(Mark.x==12.){
            float lengthScale=1.;
            if(Feature==SKY_DEPARTURE && Motion>=16) {
                float age=jumpSeconds()+flightLead(i);
                lengthScale=(.294+.741*smoothstep(-3.6,-.34,age))*(1.-smoothstep(.12,.87,age));
            }
            if(Feature==SKY_HOMECOMING && Motion>=16 && i==0.)
                lengthScale=.055+.956*(1.-smoothstep(-17.,-4.,homeSeconds()));
            if(Feature==SKY_FOUNDRY && Motion>=16)
                lengthScale=.051+.95*smoothstep(.55,.563,phaseOfEvent);
            p+=orient*vec3((Param.x-1.)*Normal.y*.53*lengthScale,0.,0.)*scale;
            if(abs(dot(facing,orient[0]))<.999)s=normalize(cross(facing,orient[0]));
            p+=s*(Param.y*Normal.x*scale);
        }else{
            p+=scale*(s*(Param.x*Normal.y)+cross(s,facing)*(Param.y*Normal.x));
        }
        p-=facing*(scale*6.);
    }
    // Cut the real solid and the transported exhaust at the same physical
    // plane. Interpolation clips triangles and the light-space depth pass alike.
    if(Feature==SKY_DEPARTURE && Motion>=16)
        gate=dot(Dock-(p+optical),foldAxis())*.0027;
    eye=p;
    normal=orient*Normal;
    tile=Param;
    panelSize=Panel;
    surface=Mark.x;
    key=Mark.y;
    gl_Position=Lighting<0?vec4(shadowCoord*2.-1.,1.):Sky*vec4(p,1.);
}
