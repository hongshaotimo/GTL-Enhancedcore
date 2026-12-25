#version 150
#include "shared.glsl"
uniform vec3 Radiant;
uniform mat4 Sky;
#include "defense.glsl"

in vec3 Point;
in vec3 Normal;
in vec2 Param;
in vec4 Mark;
in vec2 Panel;
out vec3 rest;
out vec3 N;
out vec3 pos;
out vec3 fracture;
flat out vec4 thermal;
flat out vec3 keyLight;
flat out vec3 axisLight;
flat out vec3 flash;
flat out float coverage;

mat3 rotor(vec3 u, float a) {
    float s=sin(a), c=cos(a);
    return mat3(c)+mat3(0.,u.z,-u.y,-u.z,0.,u.x,u.y,-u.x,0.)*s+outerProduct(u,u)*(1.-c);
}
void main(){
    int body=int(Mark.x+.1);
    bool child=body>1;
    int i=body%2;
    float side=i==0?-1.:1.;
    float t=(phaseOfEvent-.56)*74.;
    float seed=Mark.y;
    float k=fract(7.79*seed+.19);
    float j=fract(seed*23.14);
    vec3 pivot=vec3(Panel,Param.x);
    bool wall=Mark.z>.5;
    bool tide=Lineage==PATH_EXPLORATION;
    bool mirror=Lineage==PATH_SOLAR;
    float age=t-hitTime(i);
    float dt=t-entryTime(i);
    float ttl=child?(tide?1.-smoothstep(7.4,10.33,dt):1.-smoothstep(2.92,6.8,age))
                   :1.-smoothstep(2.31+1.7*k,5.61+4.11*j,t);
    float alive=child?smoothstep(.54+.43*float(i),1.26+.47*float(i),t)*Guard.z:1.;
    coverage=alive*ttl*strength*smoothstep(-.024,.12,-Sun.y);
    rest=Point;
    N=vec3(0.,0.,1.);
    pos=vec3(0.);
    thermal=vec4(0.);
    fracture=vec3(0.);
    keyLight=vec3(0.,1.,0.);
    axisLight=vec3(1.,0.,0.);
    flash=vec3(0.);
    gl_Position=vec4(0.,0.,-3.,1.);
    if(coverage<.001 || (child&&i==1&&era<5.5))return;

    float stamp=child?(tide?entryTime(i)+4.52:hitTime(i)):0.;
    float spin=side*(child?.53:.083);
    vec3 roll=normalize(vec3(.29+.16*side,-.81,.56));
    mat3 R=rotor(roll,spin*min(t,stamp)+float(body)*2.91+(child?.28*variation:.04));
    if(!child)R=mat3(seamBasis()*turn(.316))*R;
    vec3 offset=R*pivot;
    vec2 ground=child?falling(i,t):incident(i,t);
    float scale=child?stoneSize(i,t):parentSize(i);
    float pressure=child?(tide?dt-4.52:age):t;
    // The compression wave travels through the solid before a plate separates.
    float layer=child?(mirror?offset.y:dot(offset.xy,vec2(.81,.57)))
                     :side*dot(offset.xy,seamBasis()[0]);
    float delay=(.5+.46*layer)*(child?.146:.43);
    float freeTime=max(0.,pressure-delay);
    float crush=smoothstep(.0,.109,pressure)*(1.-smoothstep(.109,.69,pressure));
    if (wall && freeTime<=0. && !(child&&tide&&dt>3.1))return;
    vec3 spinAxis=normalize(vec3(seed-.5,k-.5,.17+j));
    mat3 tumble=rotor(spinAxis,(spin+(.29+1.14*k)*side)*freeTime);
    vec3 local=tumble*(R*(Point-pivot))+offset;
    N=tumble*(R*Normal);
    float heat=0., light=0.;
    vec3 move=vec3(0.);
    vec3 energy=vec3(1.,.455,.147);
    vec2 origin=vec2(0.);
    if(!child){
        // Conservation of the incoming axial momentum, with much faster sheet
        // ejecta perpendicular to the contact normal and slower core fragments.
        vec2 u=seamBasis()[0];
        vec2 v=quarter(u);
        float a=dot(offset.xy,u);
        float b=dot(offset.xy,v);
        float speed=.51+.89*k-.27*Param.y;
        float travel=freeTime*(.009+speed*.012)+(.062+.071*j)*(1.-exp2(-freeTime*2.18));
        // Porous material pulverises faster than the few dense cores.
        float grit=.083+.66*k*k*k+.044*Param.y;
        float ablate=mix(1.,grit,smoothstep(.0,.53+.72*j,freeTime));
        ablate*=1.-.69*smoothstep(1.06,5.48,freeTime);
        local=offset+(local-offset)*ablate;
        move.xy=travel*(u*(.54*a-.148*side+.35*(seed-.38))+v*(1.18*b+.52*(j-.5)));
        move.z=travel*(offset.z+.73*(seed-.5))-scale*rockContact(i).z;
        local.xy-=.21*crush*(dot(local.xy,u)-rockContact(i).x)*u;
        ground-=u*side*(.016*smoothstep(.0,.4,t)+.003*max(t,0.));
        heat=.09*exp2(-.61*abs(t))+1.55*smoothstep(-.009,.094,pressure-delay)*exp2(-freeTime*.81);
        light=2.3*smoothstep(-.036,.019,t)*exp2(-max(0.,t)*.878);
    } else if(tide) {
        // A broken keel is pulled into successive trajectories. Each clast has
        // its own release time and leaves on the local tangent, not a closed orbit.
        float stress=smoothstep(2.5,4.74,dt);
        float driftTime=stress*(.87*offset.x+.42*(seed-.47))*(1.+.12*freeTime);
        vec2 shear=flight(i,t+driftTime)-ground;
        move.xy=shear+offset.xy*.005*stress;
        move.z=freeTime*(seed-.41)*.008;
        scale*=1.-.66*smoothstep(4.,8.94,dt);
        heat=.57*exp2(-sq((dt-4.71)/1.24))+.12;
        energy=vec3(.275,.636,1.);
        origin=Encounter.zw;
        light=.54+2.4*exp2(-sq((dt-4.68)/1.12));
    } else {
        float a=freeTime;
        local=offset+(local-offset)*mix(1.,.061+.34*j*j,smoothstep(.0,.24+.42*k,a));
        vec2 muzzleDir=normalize(contactSite(i)-gunTrunnion(i));
        vec2 perp=quarter(muzzleDir);
        float travel=.036*(1.-exp2(-6.*a))+a*(.041+.119*k);
        origin=contactSite(i);
        if(mirror) {
            float slope=-.31-1.96*origin.x;
            float eject=.039+.146*abs(offset.y)+.062*seed;
            float dx=(offset.x+.48*(seed-.5))*(.063+.088*k)*a;
            float dip=bow(origin.x,t);
            ground.y-=dip;
            move.xy=vec2(dx,a*eject*(.81+.26*j)+dx*slope-.0045*a*a);
            local.y*=1.-.37*crush;
            energy=vec3(1.,.711,.342);
        } else {
            // Blow-out cone follows the round's line of flight, leaving a
            // smaller rear spray and a long, tumbling trail of dark slag.
            move.xy=travel*(muzzleDir*(.65+.93*dot(offset.xy,muzzleDir)+.54*(seed-.54))
                                +perp*(.86*dot(offset.xy,perp)+.59*(j-.5)));
            local.xy-=.47*crush*muzzleDir*dot(local.xy,muzzleDir);
        }
        move.z=travel*.66*(offset.z+.62*(seed-.5));
        heat=1.18*exp2(-t*.54)+.09+.23*smoothstep(-.9,0.,age)+1.27*smoothstep(-.028,.032,age);
        heat*=exp2(-a*1.12);
        light=.56*smoothstep(-.68,.0,age)+4.81*smoothstep(-.023,.017,age);
        light*=exp2(-a*1.79);
    }
    vec3 centre=vec3(ground,0.)+move;
    pos=centre+local*scale;
    // Coverage depends on the cell centre, not individual vertices. This keeps
    // partial cells from ever linking to an unrelated vertex at the clip plane.
    float radial=length(centre.xy);
    coverage*=1.-smoothstep(.41,.673,radial);
    if(coverage<.001)return;
    axisLight=normalize(vec3(origin-centre.xy-scale*offset.xy,-.024-move.z)+vec3(.00002,.0,.00003));
    flash=energy*light;
    thermal=vec4(heat,seed,wall?1.:0.,child?1.:0.);
    fracture=vec3(freeTime,pressure,layer);
    vec3 east=normalize(cross(Radiant,vec3(0.,1.,0.)));
    vec3 north=cross(east,Radiant);
    vec3 key=Sun.y<-.02?-Sun:Sun;
    keyLight=normalize(vec3(dot(east,key),dot(north,key),-dot(Radiant,key))+vec3(-.079,.036,.047));
    vec3 eye=Radiant*(1.-pos.z)+east*pos.x+north*pos.y;
    gl_Position=Sky*vec4(eye*(child?4010.:4770.),1.);
}
