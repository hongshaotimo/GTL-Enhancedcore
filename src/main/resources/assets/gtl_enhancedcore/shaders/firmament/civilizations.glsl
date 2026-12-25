// Rigid motion in the same world frame as Dock. The shadow, colour and lamp passes all
// use this function. Local x follows the slip, local +z leads through the aperture.
const vec3 eastAxis=vec3(1.,0.,0.);
const vec3 polarAxis=vec3(0.,1.,0.);
const vec3 axial=vec3(0.,0.,1.);
mat3 districtFrame() {
    if(Lineage==PATH_INDUSTRY)
        return rotation(polarAxis,-.84)*rotation(eastAxis,-.11)*rotation(axial,.106);
    if(Lineage==PATH_SOLAR)
        return rotation(polarAxis,-.38)*rotation(axial,-.169)*rotation(eastAxis,.168);
    return rotation(polarAxis,-.62)*rotation(eastAxis,-.344)*rotation(axial,-.49);
}

float expansion() { return smoothstep(3.,7.,era-1.+cue); }
float districtSize() {
    return (Lineage==PATH_INDUSTRY?.92:.947)*(.86+.14*expansion());
}
// Freight and service craft from the common schedule also have a physical berth.
// The location is measured from the pressure hull, never from the camera.
void socket(out vec3 docked, out vec3 away) {
    vec3 pad;
    float wing=expansion();
    if(Lineage==PATH_INDUSTRY) {
        pad=vec3(164.+23.*wing+10.5*(.53+.47*wing),-16.*(.53+.47*wing),0.);
        away=eastAxis;
    } else if(Lineage==PATH_SOLAR) {
        pad=vec3(14.,-106.,0.);
        away=normalize(vec3(.866,-.5,0.));
    } else {
        pad=vec3(-165.,0.,-21.);
        away=-eastAxis;
    }
    mat3 frame=districtFrame();
    docked=Dock+frame*pad*districtSize();
    away=frame*away;
}

// Arrival is measured in dock units. The loaded mass keeps its silhouette right
// through the landing. Only the carriage follows the spring after contact.
void trafficHome(float i, float t, inout vec3 center, inout mat3 spin, inout float scale) {
    float age=homeSeconds();
    if(i>=7. && i<=10.) {
        float side=mod(i,2.)<1.?1.:-1.;
        float offset=age-(i>8.?.31:.14);
        float latch=seat(offset,0.,1.,.39);
        center.z=side*(19.*(1.-latch)+.93*max(0.,settle(offset)));
        return;
    }
    if(i>=11.) {
        float k=i-11.;
        float u=smoothstep(.05,.98,t);
        center=vec3(-923.+1209.*u-115.*k-45.*sin(4.6*k),304.+27.*k-51.*u+23.*cos(4.1*k),
                    518.+k*52.-241.*u);
        spin=rotation(polarAxis,.196)*rotation(axial,-.05);
        scale=.291+.135*mod(k,2.);
        return;
    }
    float u=smoothstep(.031,.594,t);
    float fall=smoothstep(-17.4,-.57,age);
    float finalDrop=seat(t,.72,107.,1.19);
    // There is no easing at the strike. Four feet are on y=-10 at age=0.
    float bounce=1.46*sq(settle(age));
    center=vec3(-494.*(1.-u),14.+157.*(1.-fall)+29.*(1.-finalDrop)+bounce,
                (-126.-79.*variation)*(1.-u));
    if(i==0.) {
        spin=rotation(axial,-.056*(1.-u)+.046*(1.-fall))*rotation(eastAxis,.107*(1.-u));
        return;
    }
    float group=ceil(i*.5);
    float side=mod(i,2.)<1.?1.:-1.;
    float elapsed=age+12.5-1.82*group;
    float roll=smoothstep(-6.,5.,elapsed);
    float outboard=smoothstep(-4.,13.,elapsed);
    float h=1.-smoothstep(-8.,-.65,age);
    center.y=169.+43.*h+26.*group+24.*side+46.*roll;
    center.x+=259.-131.*group+side*17.+outboard*(334.+108.*side);
    center.z+=side*(105.+24.*group+225.*outboard);
    spin=rotation(polarAxis,-side*(.17+.57*sin(PI*roll)))*rotation(eastAxis,.64*side*sin(PI*roll));
    scale=.615-.031*group;
}

void district(float i, inout vec3 p, inout vec3 base, inout mat3 orient, inout float scale) {
    mat3 frame=districtFrame();
    mat3 spin=mat3(1.);
    vec3 center=vec3(0.);
    float t=phaseOfEvent;
    float build=expansion();
    bool port=Motion<16;
    if(Lineage==PATH_INDUSTRY){
        float forging=Feature==SKY_SMELT?strength:0.;
        float slip=Feature==SKY_HOMECOMING?strength:0.;
        if(port){
            if(i==1.||i==2.){
                float reach=14.+13.*sin(angleAt(.084)+i);
                reach=mix(reach,51.-26.*sin(t*8.),forging);
                float age=homeSeconds();
                float boom=mix(reach,-43.+32.*smoothstep(.13,4.71,age)-3.8*settle(age),slip);
                if(Feature==SKY_FOUNDRY)boom=mix(boom,-26.,strength*(1.-smoothstep(.62,.81,t)));
                center.x=(i==1.?1.:-1.)*boom;
            } else if(i>=3.) {
                p.x-=(i==3.?-187.:187.);
                center.x=(i==3.?-1.:1.)*(164.+23.*build);
                scale=.53+.47*build;
            }
        } else if(Feature==SKY_FOUNDRY){
            // As the last lock disengages the ship recoils against its cradle. Turn
            // the keel into the climb before igniting the two main drives.
            float lift=smoothstep(.11,.48,t);
            float thrust=max(0.,t-.558);
            float travel=thrust*thrust/(thrust+.019);
            float climb=.23+.085*variation;
            float detach=9.8*smoothstep(.534,.552,t)*(1.-smoothstep(.558,.563,t))-4.7*settle((t-.56)*64.);
            center=vec3(-7.+2170.*travel,9.+162.*lift+2170.*travel*climb-detach,1150.*sq(travel));
            spin=rotation(polarAxis,-.91*travel)*rotation(axial,climb*lift)
                    *rotation(eastAxis,.128*sin(8.1*travel));
        } else if(Feature==SKY_HOMECOMING){
            trafficHome(i,t,center,spin,scale);
        } else {
            float contact=settle(78.*(t-.47));
            float drop=.69*smoothstep(.098,.441,t)+.31*seat(t,.47,78.,1.42)-.061*contact;
            float settle=85.-76.*drop;
            float pass=.68*smoothstep(.108,.427,t)+.32*seat(t,.47,78.,1.67)-.048*contact
                    -.76*smoothstep(.531,.85,t);
            if(i==0.){
                center.y=settle;
                scale=.8+.2*drop;
            } else {
                float lane=mod(i+1.,2.)<1.?1.:-1.;
                center=vec3(lane*(70.-66.*pass),settle+8.,-21.);
                if(i>2.){
                    float ember=fract(t*(27.+mod(i,9.))+i*.7182);
                    float a=5.47*i;
                    float blast=smoothstep(.469,.471,t)*(1.-smoothstep(.476,.513,t));
                    center+=vec3(sin(a)*53.*ember,31.*ember*cos(a*.13)-32.*sq(ember),-49.*ember)*(1.+1.74*blast);
                    scale=(1.96+2.71*blast)*(1.-ember)*smoothstep(.117,.269,t)*(1.-smoothstep(.664,.79,t));
                }
            }
        }
    } else if(Lineage==PATH_SOLAR){
        float harvest=Feature==SKY_CONVERGE?strength*sin(PI*t):0.;
        float coronation=Feature==SKY_CORONATION?strength:0.;
        if(port && i>=1. && i<=20.){
            bool inner=i>12.;
            float stepIndex=inner?i-13.:i-1.;
            float a=stepIndex*TAU/(inner?8.:12.)+angleAt(inner?-.037:.016);
            float fold=sin(angleAt(.133)+stepIndex*PI);
            float open=harvest+.6*coronation;
            if(Feature==SKY_HELIX)open=strength*(.49+.47*smoothstep(.474,.523,t)-.48*smoothstep(.556,.741,t));
            // Rotate at the root of each petal. The trellis, lip and tip lamp share the hinge.
            vec3 pivot=inner?vec3(12.,72.,0.):vec3(17.,-48.,0.);
            float angle=inner?-.11+.09*fold+.53*open:-.05-.249*build+.164*fold-.34*open;
            if(layerOn(LAYER_ORBITAL_TWILIGHT)){
                // Each petal stows about its own hinge after losing direct sunlight.
                // Avoid a pop during the solar branch ceremonies.
                float facing=dot(frame*rotation(polarAxis,a)[0],Sun);
                float sunset=horizonClearance(Dock)+.013*facing;
                float park=1.-smoothstep(-.089,.018,sunset);
                angle+=(inner?-.217:.461)*park*(1.-strength);
            }
            spin=rotation(polarAxis,a)*rotation(axial,angle);
            center=rotation(polarAxis,a)*pivot;
            p-=pivot;
            if(inner)scale=.31+.69*build;
        } else if(port && i>=21.){
            float s=i==21.?1.:-1.;
            spin=rotation(polarAxis,angleAt(s*.063))*rotation(eastAxis,.481*s)*rotation(axial,angleAt(s*.129));
        } else if(!port && Feature==SKY_HELIX){
            // Twin prominence loops rotate from edge-on into a common fan, then recoil.
            float unwind=smoothstep(.133,.496,t);
            float snap=seat(t,.52,72.,.693)-.126*settle(72.*(t-.52));
            float release=smoothstep(.545,.823,t);
            float yaw=(1.-unwind)*1.34+.143*(variation-.5)+.33*(1.-snap)-1.21*release;
            float pitch=(i-.5)*(.61+.33*variation);
            spin=rotation(polarAxis,i*PI+yaw)*rotation(axial,-.28+.243*snap-.23*release+pitch)
                    *rotation(eastAxis,.27*(1.-2.*i));
            scale=.32+.58*unwind+.25*snap-.39*release-.43*smoothstep(.802,.992,t);
        } else if(!port){
            float converge=(.684*smoothstep(.459,.512,t)+.316*seat(t,.52,87.,.671)-.115*settle(87.*(t-.52)))*(1.-smoothstep(.537,.718,t));
            float a=TAU*i/6.+4.2*t+variation*TAU+.52*smoothstep(.493,.529,t);
            spin=rotation(axial,.28)*rotation(polarAxis,a)*rotation(axial,.55*sin(a*2.+t*7.)*(1.-converge));
            scale=.77+.39*harvest-.38*converge;
        }
    } else if(Lineage==PATH_EXPLORATION){
        float transit=Feature==SKY_DEPARTURE?strength:0.;
        if(port){
            if(i==1.){
                float age=jumpSeconds();
                float run=smoothstep(-32.,-.35,age);
                float unlock=smoothstep(.73,4.98,age);
                spin=rotation(axial,angleAt(-.047)+transit*(t*4.2+run*1.73+.25*settle(age)-.62*unlock))
                        *rotation(eastAxis,.23+.064*transit*settle(age-.29));
                center.z=transit*(-23.*run+14.*unlock+6.*settle(age));
                scale=.79+.21*build;
            }else if(i==2.){
                float track=0.;
                if(layerOn(LAYER_ORBITAL_TWILIGHT))
                    track=(1.-smoothstep(-.091,.023,horizonClearance(Dock)))*(1.-transit);
                spin=rotation(axial,angleAt(.032))*rotation(polarAxis,.39*sin(angleAt(.058))+.38*track);
                if(abs(p.x)<20.&&abs(p.y)<43.) {
                    float slide=transit*smoothstep(.11,.39,t)*(1.-smoothstep(.851,.962,t));
                    center=spin*vec3(78.+22.*slide,0.,-24.*slide);
                    spin*=rotation(polarAxis,angleAt(.265));
                    scale=.55+.54*build;
                }
            }
        } else if(Feature==SKY_SURVEY){
            float a=i*TAU/3.+t*3.44+variation*TAU;
            float range=80.+130.*sin(t*PI)-114.*smoothstep(.447,.52,t)*(1.-smoothstep(.52,.574,t));
            center=vec3(range*cos(a),range*sin(a),-36.-44.*sin(a));
            spin=rotation(axial,a)*rotation(polarAxis,.38);
            scale=.382+.094*build;
        } else if(Feature==SKY_BEACON) {
            // Five receivers extend in the physical interferometer plane. The
            // local z offsets retract as the answer converges on the hub.
            float open=smoothstep(.069,.306,t)*(1.-smoothstep(.797,.98,t));
            float recoil=(seat(t,.61,68.,.574)-.18*settle(68.*(t-.61)))*(1.-smoothstep(.615,.686,t));
            float a=i*TAU/5.+variation*TAU+1.24*t;
            float reach=41.+158.*open+17.*recoil;
            spin=rotation(axial,a);
            center=spin*vec3(reach,0.,-59.+47.*open-19.*recoil);
            spin*=rotation(eastAxis,-.16+1.41*(1.-open)+.47*recoil);
            scale=.58+.42*open;
        } else {
            // Distance travelled by the rigid mass along its flight path. The ship
            // centre crosses local Z=0 at age zero with non-zero forward velocity.
            float age=jumpSeconds()+flightLead(i);
            float group=ceil(.5*i);
            float side=mod(i,2.)<1.?1.:-1.;
            float pre=max(0.,-age), post=max(0.,age);
            float range=145.*pre/(1.+.793*pre)+264.*smoothstep(1.,71.,pre)
                       -min(441.,post*(145.+132.*post));
            float bank=smoothstep(.89,12.,pre);
            float held=smoothstep(1.17,35.,pre);
            vec3 lane=vec3(.947-.156*group,.082+.223*variation+.153*group*side,-1.);
            lane+=held*vec3(.19*side,.076*side,-.053*group);
            lane=normalize(lane);
            center=lane*range;
            center.y+=held*group*side*20.;
            spin=basis(-lane,polarAxis)*rotation(eastAxis,side*(.061+.46*bank));
            scale=i==0.?1.57:.623;
        }
    }
    float size=port?districtSize():(Lineage==PATH_INDUSTRY?.92:.947);
    if(port && layerOn(LAYER_ORBITAL_TWILIGHT))yard=spin*p*scale+center;
    orient=frame*spin;
    base=Dock+frame*center*size;
    scale*=size;
}
