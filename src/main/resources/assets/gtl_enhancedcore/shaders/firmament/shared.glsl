// A single, tightly bounded response inside the existing shatter event.
uniform vec4 Guard;      // escort parallax xy, envelope, seconds from breakup
uniform vec4 Sites;      // the two contact points on the tangent plane
uniform vec4 Encounter;  // time of each impact and the gravity focus
uniform int Feature;
uniform int Layers;
bool layerOn(int bit) { return (Layers & bit) != 0; }
uniform int Lineage;
uniform float PortFade;
uniform vec4 Event; // local phase, palette seed, soft envelope, progress across repeated nights
#define phaseOfEvent Event.x
#define variation Event.y
#define strength Event.z
// Keep the rigid, emissive, shadow and optical passes on the same event clock.
float homeSeconds(){ return (phaseOfEvent-.72)*107.; }
float crownSeconds(){ return (phaseOfEvent-.54)*115.; }
float jumpSeconds(){ return (phaseOfEvent-.779)*98.; }
// The receiver, clip plane and wavefront use the same normal. The last flight
// is the flagship (0). Each pair of escorts crosses in succession before it.
vec3 foldAxis(){return vec3(sin(-.62)*cos(-.344),-sin(-.344),cos(-.62)*cos(-.344));}
float flightLead(float id){return id<.5?0.:9.31*ceil(id*.5)+(mod(id,2.)<1.?-1.24:1.24);}
const float SolarRange=3740.;
float arrayRoll(){ return -1.98+.35*(variation-.5); }
float focusDelay(float segment){
    return .45*(1.-cos(segment*.3926990817-.87))+.106*(1.-cos(segment*1.963495408));
}
uniform vec4 Conditions; // seconds, precipitation, thunder, flash
uniform vec4 Era; // completed stage, quality, shader pack, ceremony 0-1
uniform vec4 Drift; // observer offset, moon phase, daylight
uniform vec2 HeightRange; // camera height above the dimension horizon and render distance in blocks
uniform vec3 Sun;
uniform vec3 Fog;
uniform sampler2D Field;
uniform sampler3D Density;
uniform sampler2D Orbit;
uniform sampler2D Vapour;
const float PI=3.14159265359;
const float TAU=6.28318530718;
uniform float ClockBlocks;
// One block is 1024 seconds. Advance bounded phases instead of quantising an entire old save to float.
float advance(float rate,float period){
    float stepSize=1024.*rate;
    float phase=fract(stepSize/period);
    float a=fract(ClockBlocks*phase);
    float b=fract((ClockBlocks+1.)*phase);
    // Share both endpoints between neighbouring blocks, including tiny floating-point errors.
    float residual=fract(b-a-phase+.5)-.5;
    return period*a+(stepSize+period*residual)*(Conditions.x/1024.);
}
float angleAt(float rate){return advance(rate,TAU);}
float driftAt(float rate){return advance(rate,1.);}
vec2 windAt(vec2 rate){return vec2(driftAt(rate.x),driftAt(rate.y));}
vec3 windAt(vec3 rate){return vec3(windAt(rate.xy),driftAt(rate.z));}
#define rain Conditions.y
#define thunder Conditions.z
#define era Era.x
#define detail Era.y
#define packedSky Era.z
#define cue Era.w
#define day Drift.w
#define night (1.-smoothstep(-.16,.08,Sun.y))
#define dusk (exp2(-abs(Sun.y)*8.))
float sat(float v){return clamp(v,0.,1.);}
float sq(float v){return v*v;}
float hash2(vec2 p){
    vec3 q=fract(p.xyx*vec3(.11369,.13787,.17347));
    q+=dot(q,q.yzx+19.19);
    return fract((q.x+q.y)*q.z);
}
mat2 turn(float a){return mat2(cos(a),sin(a),-sin(a),cos(a));}
vec3 aces(vec3 c){return clamp(c*(2.51*c+.03)/(c*(2.43*c+.59)+.14),0.,1.);}
float pulse(float x, float r) { return exp2(-abs(x)/r); }
float openAir(vec3 d) {return smoothstep(-.009,.235,d.y)*(1.-.96*rain);}
// A single finite light from the active event. The wave travels through world directions,
// so moving the camera never translates the source or the atmospheric front.
uniform vec4 IncidentLight; // linear RGB, fraction of ambient skylight lost
uniform vec4 SourceAxis;    // normalised source direction and peak energy
uniform vec4 SkyFront;      // radial position, reciprocal width, amplitude, eclipse totality
vec3 skyLobe(vec3 d){
    float mu=dot(d,SourceAxis.xyz);
    float core=sq(sat(mu));
    float az=sat(dot(d.xz,SourceAxis.xz)*inversesqrt(max(.09,dot(SourceAxis.xz,SourceAxis.xz))));
    float front=SkyFront.z*exp2(-sq(((1.-mu)-SkyFront.x)*SkyFront.y));
    return vec3(core,az*az,front);
}
vec3 airLight(vec3 d,vec3 lobe){
    float belt=exp2(-abs(d.y-.035)*7.7);
    float l=1.-SkyFront.w;
    float core=sq(sq(lobe.x));
    float veil=(.00069+.0041*core+.011*sq(core)*sq(core)+.0043*lobe.z)*l;
    // During totality warm light still crosses the horizon outside the umbra.
    float edge=(.006+.089*sq(lobe.y)+.039*lobe.z)*l+.46*SkyFront.w;
    return IncidentLight.rgb*(veil+edge*belt);
}
vec3 shadowTint(){
    return 1.-vec3(.98,.955,.87)*IncidentLight.a;
}
float transitDepth(){
    if(Feature!=SKY_ECLIPSE)return 0.;
    return (1.-smoothstep(.008,.176,abs(phaseOfEvent-.5)))*strength*smoothstep(.022,.23,Sun.y);
}
vec3 hazeSky(vec3 d){
    float h=sat(d.y);
    float mu=dot(d,Sun);
    float atSun=sat(mu);
    float belt=exp2(-h*6.);
    float amber=smoothstep(-.275,-.044,Sun.y)*(1.-smoothstep(.08,.48,Sun.y));
    vec3 zenith=mix(vec3(.002,.004,.017),vec3(.018,.096,.286),day);
    vec3 mid=mix(vec3(.006,.015,.054),vec3(.089,.289,.586),day);
    vec3 base=mix(mid,zenith,smoothstep(.02,.97,pow(h,.73)));
    vec3 east=mix(vec3(.56,.141,.16),vec3(1.62,.376,.062),atSun);
    vec3 low=mix(vec3(.026,.048,.109),vec3(.68,.835,.99),day);
    low=mix(low,east,amber*.93);
    base=mix(base,low,belt);
    // Copper at the horizon, a narrow belt of vermilion, then the blue hour.
    vec3 ember=mix(vec3(.263,.082,.074),vec3(1.18,.312,.071),sq(atSun));
    vec3 violet=mix(vec3(.067,.059,.142),vec3(.208,.079,.083),atSun);
    vec3 afterglow=mix(violet,ember,exp2(-h*(3.7-1.58*atSun)));
    afterglow=mix(afterglow,vec3(.011,.029,.096),smoothstep(.14,.87,h));
    afterglow+=east*exp2(-h*8.)*(.23+.34*atSun);
    afterglow+=vec3(.4,.079,.075)*(.16+.56*atSun)*exp2(-sq((h-.155)*6.5));
    base=mix(base,afterglow,amber*.94);
    float halo=(.15+.41*dusk)*sat(day*1.6)*pow(atSun,14.);
    base+=mix(vec3(.64,.77,1.),vec3(1.41,.465,.067),amber)*halo;
    base+=vec3(.19,.39,.81)*night*pow(sat(-mu),10.)*.19;
    base=mix(base,vec3(.28,.355,.46)*(.12+.88*day)*(1.-.58*thunder)*(1.2-h*.74),rain*.89);
    if(Feature==SKY_ECLIPSE){
        float shadow=transitDepth()*smoothstep(.01,.51,h)*(1.-rain);
        base=mix(base,base*vec3(.049,.091,.183),shadow);
    }
    if(SourceAxis.w>.0001){
        // The old eclipse already attenuates the zenith. Join that attenuation to the
        // horizon, retaining the corona and the colour of the twilight belt.
        float outer=1.-SkyFront.w*smoothstep(.07,.63,h)*.76;
        base=base*mix(vec3(1.),shadowTint(),outer)+airLight(d,skyLobe(d));
    }
    return base;
}


// A second, very distant bank below the optical horizon. It never writes world depth.
// Foreshortening and wind are evaluated in world space, independent of the view frustum.
vec3 lowSky(vec3 d,vec3 edge,float enabled){
    float depth=max(0.,-d.y);
    float height=max(0.,HeightRange.x);
    float climb=smoothstep(24.,206.,height);
    float gap=smoothstep(.10,1.08,height/max(32.,HeightRange.y));
    float descent=1.-exp2(-depth*(6.9-2.3*climb));
    float mist=climb*.64+gap*.36;
    vec3 floorLight=mix(vec3(.006,.012,.032),vec3(.227,.368,.555),day);
    floorLight=mix(floorLight,vec3(.1,.071,.13),dusk*(.27+.64*day));
    floorLight=mix(floorLight,vec3(.12,.16,.21)*(.1+.8*day),rain*.79);
    vec3 color=mix(edge,floorLight,descent);
    if(enabled>.5 && mist>.002){
        float farBank=1./(.135+depth);
        vec2 p=d.xz*(.246+.00021*min(height,560.))*farBank;
        vec2 air=Drift.xy+windAt(vec2(.00041,-.00021));
        vec2 a=textureLod(Field,p*.55+air,1.).gb;
        vec2 b=textureLod(Field,p*2.11+air*4.+a*.11,1.24).bg;
        vec2 f=textureLod(Field,p*6.45+air*12.+b*.08,1.4).gb;
        float density=.52*a.x+.21*a.y+.17*b.x+.06*b.y+.04*f.y;
        float crest=smoothstep(.35,.73,density);
        vec3 stray=mix(vec3(.023,.039,.081),vec3(.44,.48,.555),day);
        float forward=sat(dot(d.xz,Sun.xz));
        stray=mix(stray,vec3(.57,.172,.063),dusk*forward);
        vec3 veil=floorLight*(.78+.35*a.x)+stray*(.63*crest+.19*b.y+.07*f.x);
        color=mix(color,veil,mist*smoothstep(.006,.32,depth)*(.48+.39*crest));
    }
    if(SourceAxis.w>.0001){
        vec3 lowLight=IncidentLight.rgb*(.018+.076*skyLobe(d).y)*(1.-SkyFront.w);
        color=mix(color,color*shadowTint()+lowLight,descent);
    }
    return color;
}
