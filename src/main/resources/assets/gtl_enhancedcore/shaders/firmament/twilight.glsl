// Direct sun and sky fill are different at orbital height. The angular
// clearance is interpolated in the local planetary frame, before parallax.
in vec2 passage;
in vec3 yard;

float visibleDisc(){
    // Integral of an extended disc through a thin, refracting atmosphere.
    return smoothstep(-.0064,.0078,passage.x);
}
float nightShift(){
    return 1.-smoothstep(-.039,.019,passage.x);
}

vec3 orbitalKey(float occlusion) {
    float disc=visibleDisc();
    float warm=smoothstep(.005,.064,passage.x);
    float high=smoothstep(.057,.232,passage.x);
    // Short wavelengths vanish first in the last sliver of direct light.
    vec3 tint=mix(vec3(2.97,.359,.066),vec3(3.56,1.91,.624),warm);
    tint=mix(tint,vec3(1.92,1.769,1.541),high);
    vec3 moon=vec3(.213,.326,.553)*(.87+.13*cos(Drift.z*PI*.25));
    // Use just one local occlusion map. At handover all normal port geometry
    // is dark. Fade lunar self-shadow in only after the moon owns the map.
    float nightMap=1.-smoothstep(-.422,-.37,Sun.y);
    if(passage.x<-.007){
        return moon*mix(1.,occlusion,nightMap)*(1.-smoothstep(-.036,-.007,passage.x));
    }
    return tint*disc*mix(occlusion,1.,1.-smoothstep(-.37,-.34,Sun.y));
}

// Narrow reflection of the lit limb, plus the broader scattering lobe
// grazing the bevels. Both are filtered at the scale of the metal finish.
vec3 limbReflection(vec3 r,vec3 n,float rough,float fresnel,float visibility){
    float mu=sat(dot(n,Sun));
    float band=1.-smoothstep(.081,.266,passage.x);
    float low=1.-smoothstep(-.061,.02,Sun.y);
    float haze=band*visibleDisc()*(.47+.53*low);
    float arc=sq(sat(.5+.5*dot(r,Sun)));
    float width=.013+.395*rough*rough;
    float horizon=exp2(-abs(r.y-Sun.y+passage.x)/width);
    vec3 amber=mix(vec3(1.,.203,.047),vec3(1.,.671,.289),smoothstep(.008,.084,passage.x));
    float silver=(.081+.23*mu+.613*fresnel)*(.25+.75*visibility);
    // A long return from the grazing sky on cylindrical frame members.
    // Narrow along the metal, broad across it. It goes out with the sun.
    float hot=exp2(-sq((passage.x-.039)/.045));
    float rail=(Motion==0||Motion==3||Motion==8)?1.:.42;
    float copper=hot*rail*(.54+1.2*horizon+.94*fresnel)*(.41+.59*mu)
            *(.39+.61*visibility)*(.31+.44*key);
    return amber*haze*(silver+copper+(.31+1.47*fresnel)*horizon*arc*(1.27-rough));
}

// Light anchored to gantry shoes: the same travelling carriage offset is
// used in the solid, the kicker on the hull, and the single short weld arc.
float trolley(float side){
    return side*(82.-14.-13.*sin(angleAt(.084)+(side<0.?1.:2.)));
}
float welder(float side){
    float p=fract(driftAt(.0317)+(side<0.?.394:0.));
    float strike=1.-smoothstep(.0018,.018,abs(p-.5));
    return strike*(.77+.23*cos(angleAt(22.)))*nightShift()*(1.-strength);
}

float runLight(vec3 at){
    // Three narrow acquisitions per circuit of the moving receiver.
    float v=dot(at.xy,vec2(cos(angleAt(.157)),sin(angleAt(.157))))*inversesqrt(max(1.,dot(at.xy,at.xy)));
    return smoothstep(.94,.999,v);
}

void watchLights(int m, inout vec3 pearl, inout vec3 guide, inout vec3 amberLight, inout float glow){
    float dark=nightShift();
    // Separate breakers for glazed decks. Do not generate noise per texel.
    float delay=.003+.014*key;
    float circuit=1.-smoothstep(-.018-delay,.012-delay,passage.x);
    if(Motion==9){
        // Working slip: low tungsten galleries above a row of hot crucibles.
        float bay=exp2(-sq((yard.y+61.)/14.));
        pearl=mix(pearl,vec3(1.89,1.163,.586),dark);
        guide=mix(guide,vec3(1.32,.415,.095),dark);
        amberLight=mix(amberLight,vec3(1.81,.451,.083),dark);
        glow*=.64+.83*circuit+.41*dark*bay;
    }else if(Motion==10){
        float stem=1.-smoothstep(25.,64.,length(yard.xz));
        float conduit=.5+.5*cos(length(yard)*.103+angleAt(.81));
        pearl=mix(pearl,vec3(2.21,1.652,.827),dark);
        amberLight=mix(amberLight,vec3(1.57,.66,.093),dark);
        glow*=.67+.24*circuit+dark*(.57*stem+.48*sq(conduit));
    }else if(Motion==11){
        float scan=runLight(yard);
        pearl=mix(pearl,vec3(.799,1.232,1.719),dark);
        guide=mix(guide,vec3(.168,.499,1.184),dark);
        glow*=mix(.64,(m==8?.674:m==5?.741:.463)+1.41*scan,dark);
    }else if(Motion<=8){
        // A lighted guide rail remains readable in shadow without forming
        // an unbroken luminous outline at low viewing angles.
        glow*=m==5?.53+.86*circuit:.68+.32*dark;
    }
}

vec3 localBounce(vec3 n,vec3 r,vec3 body,float fresnel){
    float dark=nightShift();
    if(Motion==9){
        // Orange furnace mouths, hot across the recessed floor and fading
        // into cold steel. Blue-white assembly light at the moving hooks.
        float side=yard.x<0.?-1.:1.;
        float dx=yard.x-trolley(side);
        float oven=exp2(-sq((yard.y+60.)/21.)-sq((yard.z+38.)/31.)-sq(yard.x/86.));
        float pool=exp2(-sq(dx/23.)-sq((yard.y+13.)/29.)-sq(yard.z/55.));
        // Front carriage: a warm inspection spot sinks into the service galleries.
        float carriage=dx-53.*side;
        float service=exp2(-sq(carriage/20.)-sq((yard.y+26.)/43.)-sq((yard.z+56.)/16.));
        float spill=.42+.58*sat(n.y+.46);
        float flame=.86+.14*cos((.273*yard.x)+angleAt(.43));
        vec3 heat=vec3(1.17,.168,.024)*oven*flame*(.181+.749*body);
        vec3 arc=vec3(.532,.849,1.238)*pool*(.081+welder(side)*.964);
        vec3 task=vec3(1.,.703,.457)*service*(.067+.176*body+.21*fresnel);
        vec3 cold=vec3(.053,.092,.161)*(.12+fresnel)*sat(.6-.53*n.z);
        return (heat*1.175+arc+task+cold)*spill*dark;
    }
    if(Motion==10){
        float radius=length(yard);
        float bulb=exp2(-radius*.027);
        float rim=exp2(-abs(radius-50.)*.097);
        float face=sat(dot(-yard,n)/max(1.,radius));
        float petal=partId>.5&&partId<20.5?1.:0.;
        // Faceted ribs return the star in a staggered sweep above the hub.
        float mirror=sq(sat(.5+.5*dot(r,Sun)));
        float gleam=exp2(-sq((1.-mirror)/.15))*(.12+.51*fresnel);
        float sweep=petal*visibleDisc()*gleam*(1.-smoothstep(.03,.35,passage.x));
        float glaze=petal*(.035+.31*mirror)*exp2(-sq((passage.x-.053)/.059))*visibleDisc();
        sweep+=glaze*(.35+.83*key);
        return vec3(1.,.492,.163)*(bulb+.13*rim)*(.205+.72*face)*dark
                +vec3(1.,.713,.398)*sweep;
    }
    if(Motion==11){
        // A travelling patch of grazing light reveals the curved receiver.
        float conductor=exp2(-abs(length(yard.xy)-105.)*.069);
        float reveal=runLight(yard);
        float ridge=.025+.09*sq(sat(.5+.52*r.y))+.177*fresnel;
        return vec3(.167,.436,.837)*dark*(.111*conductor+.179*reveal+ridge)
                *(.417+fresnel+.294*sq(sat(1.-n.z)));
    }
    return vec3(0.);
}
