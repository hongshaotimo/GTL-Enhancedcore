// Celestial instruments. Evaluate the optics only inside their projected aperture.
// All widths are in tangent space or in dock units, with an angular footprint for minification.
uniform vec4 PortEye;

float lacquer(float distanceToEdge,float width,float pixel){
    return (1.-smoothstep(max(0.,width-pixel*.67),width+pixel*.67,abs(distanceToEdge)))
            *min(1.,1.68*width/max(.00001,pixel));
}

// The actual solar collar is opaque 3-D geometry in the orbital pass. Only
// coronal material and photospheric scatter are evaluated on the sky here.
vec4 diadem(vec2 p,float angular){
    float age=crownSeconds();
    float r=length(p);
    float amount=strength*smoothstep(.022,.222,Sun.y);
    if(r>.378 || amount<.0001)return vec4(0.);
    vec2 q=turn(-arrayRoll())*p;
    float a=r>1.e-6?atan(q.y,q.x):0.;
    float hot=exp2(-sq(age/(age<0.?.104:.358)));
    float outburst=smoothstep(-.065,.266,age)*(1.-smoothstep(2.9,11.8,age));
    float preload=smoothstep(-19.,-1.1,age)*(1.-smoothstep(-.07,1.7,age));
    float swell=.55+.294*cos(a*2.+.21)+.13*sin(a*3.-.687);
    float lod=clamp(log2(max(.876,angular*1453.)),.0,3.67);
    float elapsed=clamp(age,-25.,23.);
    vec3 uvw=vec3(q*5.1,.23*variation+.021*age);
    vec3 wind=textureLod(Density,uvw,lod+.63).rgr-.5;
    vec3 mixGas=textureLod(Density,uvw*2.71+wind*.421,lod+.33).rgr;
    vec2 u=vec2(a/TAU,r)*vec2(3.,1.21);
    vec3 corona=textureLod(Field,u+.13*wind.xy+vec2(.003*elapsed,-.031*elapsed),lod).rgb;
    float fibers=sat(.57*mixGas.r+.43*mixGas.g+.42*corona.g-.246);
    float limb=r-.037;
    float edge=exp2(-abs(limb)/(.013+.011*preload+.013*hot));
    float deposit=exp2(-abs(limb)/(.023+.073*swell));
    vec3 white=vec3(1.47,.993,.463);
    vec3 plasma=vec3(1.43,.257,.024);
    vec3 col=white*edge*(.27+1.36*hot+.32*preload)*(.37+fibers);
    col+=mix(plasma,white,corona.g*.38)*deposit*sq(fibers)*swell*(.33+.42*hot+.5*preload);
    float radius=r/.037;
    float coverage=1.-smoothstep(.974,1.026,radius);
    float cover=0.;
    // The collectors reduce the local sky glare before lock. Preserve a shader
    // pack's own sun and exposure. Resolve limb darkening on the built-in disc.
    float dim=sat(.63*preload+.76*outburst+.31);
    if (packedSky<.5) {
        cover=.87*dim*(1.-smoothstep(.066,.356,r));
        if (coverage>.0 && layerOn(LAYER_SUN)) {
            vec3 lava=textureLod(Density,vec3(q*3.7,.09+.016*age)+.083*wind,lod+.17).rgr;
            float spicule=sat(.57*lava.g+.28*lava.b+.46*mixGas.g+.42*wind.x-.21);
            float mu=sqrt(sat(1.-sq(radius)));
            vec3 shell=mix(vec3(.997,.194,.013),vec3(2.13,1.24,.323),spicule);
            shell*=(.26+.73*mu)*(.78+.83*spicule);
            col=mix(col,shell*1.33+white*(hot*2.61+.29*outburst+.56+.42*mu),coverage);
            cover=mix(cover,1.,coverage);
        }
    }
    // Two curved magnetic arcades, rooted in different latitudes. The leading
    // edge detaches first. Clumps advect along the loop after the mirror lock.
    for(int j=0;j<2;j++){
        float k=float(j);
        vec2 arc=turn(j==0?-.41:2.73)*q;
        float flight=clamp((age-.21*k)/6.1,0.,1.);
        float lift=.48*preload+.63*outburst+.41*flight;
        float width=.023+.017*lift+.033*flight;
        float hx=.029+.022*preload+.022*outburst+flight*.079;
        float rx=(arc.x-hx)/(.018+.024*lift+.043*flight);
        float ry=(arc.y+wind.x*.014-.008*k)/width;
        float edgeR=length(vec2(rx,ry))+.207*wind.y+.102*(mixGas.x-.55);
        float dist=abs(edgeR-.89);
        float envelope=smoothstep(.014,.053,arc.x)*(.71+.29*preload);
        float knots=sat(.51+.73*wind.z+.52*(mixGas.g-.44));
        float lines=pulse(dist,.046+.19*angular/max(.005,width))+.61*pulse(dist,.21);
        float fire=lines*envelope*(.134+.88*preload+1.37*outburst)*knots*(1.-.326*k);
        col+=mix(plasma,white,sat(.1+.47*knots))*fire*(.84+.12*k);
        cover+=.55*fire;
    }
    float front=.04+.28*(1.-exp2(-.69*max(0.,age)));
    float distance=r-front*(.54+.42*swell+.107*wind.r)+.006*wind.b;
    float ridge=pulse(distance,.004+.029*sat(age*.31))+.18*pulse(distance,.038);
    float eruption=outburst*sq(swell)*ridge*(.064+.93*fibers);
    col+=mix(plasma,white,.13+.42*mixGas.g)*eruption;
    cover+=.549*eruption;
    // Plasma escapes along the two open ends before trailing into the wind.
    vec2 sheet=turn(-.243)*q;
    float lon=abs(sheet.x);
    float feather=exp2(-abs(sheet.y+.083*sheet.x+wind.x*lon*.21)/(.0046+.088*lon));
    float windUp=smoothstep(-.12,.17,age)*(1.-smoothstep(1.61,4.3,age));
    float rayLength=.045+.45*smoothstep(-.07,1.11,age);
    float connector=feather*(.42+1.64*fibers)*smoothstep(.031,.051,lon)
             *(1.-smoothstep(rayLength*.43,rayLength,lon));
    col+=mix(plasma,white,.72)*connector*(.51*hot+.73*windUp);
    float endMask=amount*(1.-smoothstep(.283,.369,r));
    if(packedSky>.5)endMask*=smoothstep(.028,.045,r);
    return vec4(col,min(1.,cover))*endMask;
}

// Intersect the physical tilted instrument plane. Both the local right vector and the
// orientation of the slit are fixed in the district, even when the player moves sideways.
vec3 aperture(vec3 d, float angular, out vec3 ray, out float veil) {
    ray=d;
    veil=0.;
    if(PortEye.w>=8192. || strength<=.0001)return vec3(0.);
    float along=dot(PortEye.xyz,d);
    vec3 closest=PortEye.xyz-along*d;
    if(along<0. || dot(closest,closest)>260.*260.)return vec3(0.);
    vec3 right=vec3(cos(-.62),0.,-sin(-.62));
    vec3 normalOfPort=foldAxis();
    float cosine=dot(d,normalOfPort);
    if(abs(cosine)<.145)return vec3(0.);
    float range=dot(PortEye.xyz,normalOfPort)/cosine;
    if(range<1.)return vec3(0.);
    vec3 offset=d*range-PortEye.xyz;
    vec2 p=vec2(dot(offset,right),dot(offset,cross(normalOfPort,right)));
    float r=max(.016,length(p));
    if(r>256.)return vec3(0.);
    float t=phaseOfEvent;
    float angle=r>.016?atan(p.y,p.x):0.;
    float footprint=max(.1,angular*range);
    float w=strength*PortFade*(1.-smoothstep(6524.,8192.,PortEye.w))*smoothstep(.145,.392,abs(cosine));
    float fade=w*(1.-smoothstep(211.,255.,r));
    vec3 ion=vec3(.068,.51,1.24);
    vec3 ultraviolet=vec3(.565,.117,1.33);
    vec3 polished=vec3(.646,1.01,1.39);
    if(Feature==SKY_BEACON){
        // The scout signal is a single thin expanding wave. The returning wave
        // splits into five paths before focusing and rebounds in a different hue.
        float local=angle+.49-variation*TAU-1.24*t;
        float axis=abs(fract(local*5./TAU+.5)-.5)*TAU*.2;
        float distanceToRay=axis*r;
        float elapsed=t-.61;
        float outgoing=r-1690.*(t-.224);
        float incoming=r+1632.*elapsed;
        float rebound=r-3380.*elapsed;
        float contact=smoothstep(-.013,0.,elapsed)*exp2(-max(0.,elapsed)/.026);
        float alignReceivers=smoothstep(.184,.329,t)*(1.-smoothstep(.77,.936,t));
        float arc=1.-smoothstep(.05,.54,axis);
        float lightUp=pulse(incoming,31.)+.6*pulse(rebound,14.);
        vec3 light=ion*(.42*lacquer(outgoing,1.39,footprint)+.15*pulse(outgoing,6.));
        light+=ultraviolet*(.44+.58*arc)*(.62*lacquer(incoming,2.,footprint)
                     +.33*pulse(incoming,8.)+.43*lacquer(incoming-9.,.73,footprint));
        float filament=lacquer(distanceToRay,1.18,footprint)+.31*pulse(distanceToRay,4.6);
        float pin=smoothstep(3.,19.,r)*(1.-smoothstep(155.,191.,r));
        light+=mix(ion,polished,contact)*filament*(lightUp+.51*contact+.093*alignReceivers)*pin;
        // An incomplete diffraction arc curls round the *individual* collectors,
        // with an air gap at each receiver. Its five axes match the 3-D motion.
        float shell=187.-38.*sq(sin(2.5*axis));
        float notch=smoothstep(.035,.132,axis)*(1.-smoothstep(.347,.585,axis));
        float halo=notch*alignReceivers*(.21+.54*contact+.66*lightUp);
        light+=mix(ultraviolet,ion,arc)*halo*(lacquer(r-shell,1.06,footprint)
                +.44*lacquer(r-shell-6.,.74,footprint)+.14*pulse(r-shell,7.));
        light+=polished*contact*exp2(-distanceToRay*.17-abs(r-175.)*.058)*.52;
        light+=mix(ion,ultraviolet,arc)*(.34+.31*arc)*(
                lacquer(rebound,1.53,footprint)+.47*pulse(rebound,8.));
        light+=polished*contact*(1.64*pulse(r,11.)+.73*pulse(p.y,1.67)*pulse(p.x,93.));
        light+=ultraviolet*(.11*alignReceivers+.47*contact)*pulse(r,36.);
        return light*fade;
    }
    if(Feature==SKY_SURVEY){
        float head=angle-TAU*t*2.-variation*TAU;
        float width=.17+.075*sin(t*8.);
        float sweep=pow(sat(.5+.5*cos(head)),18.);
        vec3 light=vec3(0.);
        for(int k=0;k<3;k++) {
            float u=fract(t*3.-float(k)/3.);
            float delta=r-u*235.;
            float weight=smoothstep(.0,.18,u)*(1.-smoothstep(.631,1.,u));
            light+=mix(ion,ultraviolet,u)*weight*(.32+sweep)
                    *(lacquer(delta,.92,footprint)+.206*pulse(delta,6.));
        }
        light+=polished*pow(sat(cos(head)),83.)*pulse(r-98.,58.)*.429;
        light+=ion*sweep*(1.-smoothstep(176.,211.,r))*width;
        float hit=t-.52;
        float scan=r-2570.*hit;
        float rebound=smoothstep(-.013,0.,hit)*exp2(-max(0.,hit)/.024);
        light+=polished*exp2(-length(p*vec2(.46,1.))*.164)*(.61+1.54*rebound);
        light+=ion*(.24+sweep)*(.21*pulse(scan,9.)+.82*lacquer(scan,1.47,footprint));
        return light*fade;
    }
    // A distant throat embedded in the tilted frame. Only the angular direction
    // used by the stars changes. The hull, local cloud layer and terrain stay rigid.
    float age=jumpSeconds();
    float pull=smoothstep(.079,.386,t)*(1.-smoothstep(1.12,4.61,age));
    if(pull<.0001)return vec3(0.);
    float horizon=1.-smoothstep(.89,2.34,age);
    float before=smoothstep(-11.,-.147,age);
    float breach=smoothstep(-.159,.004,age)*exp2(-abs(age)*1.84);
    float release=smoothstep(.49,1.19,age);
    float pinch=1.-.78*smoothstep(.57,1.26,age);
    float relay=0.;
    if(age<-.67) {
        for(int j=1;j<7;j++){
            float dt=age+flightLead(float(j));
            relay+=exp2(-sq(dt/(dt<0.?.17:.43)));
        }
    }
    float stroke=breach+.326*relay;
    float R=(6.+pull*(62.+5.*before+3.1*stroke))*pinch;
    float rho=r/max(1.,R);
    float rim=r-R;
    float skin=max(.66,footprint);
    float lens=exp2(-sq(rim/(.55*R+1.)))*pull;
    vec3 tangentFlow=cross(normalOfPort,offset);
    float cutoff=fade*pull;
    vec3 bent=d+(offset*(-.749-.814*stroke)+tangentFlow*(.241+.147*stroke))*lens/max(191.,range);
    ray=normalize(mix(d,bent,cutoff));
    float mask=1.-smoothstep(-skin,skin,rim);
    float heat=exp2(-sq((age-1.13)/.25));
    // Stretched starlight, granular arcs and differential rotation in the
    // image of the far rim. The texture repeats exactly once around the throat.
    float arc=angle/TAU+variation-.021*age-.074*log(1.+rho);
    float lod=clamp(log2(max(.94,skin*1.72)),0.,4.);
    vec3 dust=textureLod(Field,vec2(arc*2.,.006*rim-.057*age),lod+.31).rgb;
    vec3 film=textureLod(Density,vec3(.018*p+.004*tangentFlow.xy,.059*age+.15*variation),lod+.07).rgr-.5;
    float beam=sat(.406+.44*cos(angle-.69)+.24*film.y);
    float thread=sin(2.*angle-2.13+.45*film.r);
    float bend=(1.+3.74*stroke)*thread+.83*film.b;
    float distance=rim+bend;
    float warp=abs(distance);
    float flare=exp2(-.072*warp);
    float occlusion=sat(.874*mask+.22*flare);
    veil=occlusion*cutoff*horizon;
    vec3 rimLight=mix(vec3(.48,.184,.052),vec3(.134,.528,1.046),beam);
    float fine=lacquer(distance,1.22,skin);
    float secondary=lacquer(distance+3.86+2.24*film.y,.636,skin);
    float feathers=.41+.682*dust.g+.47*film.x;
    vec3 light=mix(rimLight,vec3(.924,1.041,1.11),.489*beam);
    light*=feathers*(.098*flare+.271*pulse(distance,4.7)+.93*fine+.38*secondary)
            *(.572+.557*beam+.68*stroke+.51*heat);
    // Magnified, inclined dust lane in the distant field. The centre stays
    // dark so the ship crossing the threshold is visible against the far wall.
    float fold=.632*sq(sat(rho));
    vec2 map=turn(.397)*p;
    float stripe=map.y+(.156+.38*fold)*map.x+(.7+fold*9.3)*film.r;
    float cloud=mask*exp2(-abs(stripe)*.137)*(.13+.87*sat(.37+film.x+.427*film.y));
    vec3 refraction=mix(vec3(.513,.246,.126),vec3(.177,.477,.813),sat(.59+map.x*.018));
    light+=cloud*refraction*(.59+.61*stroke);
    light+=rimLight*sat(.39+film.b)*mask*(.097*fold+.079*exp2(-abs(rim)*.044));
    light*=horizon;
    // A pressure sheet detaches from the rim on the far side, then a blue
    // line collapses along the slit a beat after the ship's tail crosses.
    float releaseAge=max(0.,age-.047);
    float pressure=r-(72.+189.*releaseAge/(1.+.74*releaseAge));
    float front=smoothstep(.0,.143,age)*(1.-smoothstep(.51,2.39,age));
    vec3 ice=vec3(.601,.939,1.31);
    light+=ice*front*(.12+.59*beam)*feathers*pulse(pressure+6.*film.r,3.4+6.*releaseAge);
    float focus=exp2(-sq((age-.08)/(age<.08?.17:.343)));
    float axis=exp2(-abs(map.y)*.314-abs(map.x)*.014);
    light+=ice*(stroke*.73+1.59*heat)*axis;
    light+=ice*exp2(-r*(.037+.016*release))*(focus*.97+.73*heat+.42*relay);
    return light*cutoff;
}
