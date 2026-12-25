// Celestial optics. Evaluate only in the cone subtended by the event, in world direction.
// No screen history or implicit texture gradients inside the non-uniform branches.
uniform vec3 Radiant;
uniform vec4 Relic;

// Asymmetric attack, followed by a longer local decay. Evaluate in seconds.
float strike(float t,float at,float before,float after) {
    float s=(t-at)/(t<at?before:after);
    return exp2(-s*s);
}

vec2 eventPlane(vec3 d, vec3 axis) {
    vec3 x=normalize(cross(axis,vec3(0.,1.,0.)));
    return vec2(dot(d,x),dot(d,cross(x,axis)))/max(.12,dot(d,axis));
}
vec3 jewel(vec2 p,float w,vec3 color){
    vec2 q=abs(p)/w;
    float r=length(q);
    float ring=exp2(-.204*r)+exp2(-.66*r)*2.9;
    float glint=exp2(-.061*q.x-2.62*q.y)+.6*exp2(-.137*q.y-3.2*q.x);
    return mix(color,vec3(dot(color,vec3(.23,.65,.12))),.164)*(.29*ring+.109*glint)+vec3(1.32,1.44,1.62)*exp2(-r*r*.49);
}

// Condensation and ablation left on the old trajectory. Bulk motion and
// turbulence have different rates; the hot spine loses coherence well before the soot.
vec3 hotWake(vec2 q,float cadence,float width,float pixel,vec3 plasma,vec3 ash) {
    float x=-q.x;
    if(x<-.017||x>.812||abs(q.y)>.163)return vec3(0.);
    float u=max(x,.0);
    float w=width+.061*u+.059*sq(u);
    vec2 st=vec2(.823*u-cadence*.124,.614+q.y*3.83);
    float lod=clamp(log2(max(1.,pixel*973.)),.12,3.4);
    vec2 wind=textureLod(Field,st,lod).gb-.486;
    vec2 knots=textureLod(Field,st*3.06+.139*wind+vec2(-.18*cadence,.017),lod+1.2).ag-.47;
    float y=q.y+.22*u*wind.y+.64*w*knots.x;
    float h=abs(y)/w;
    float skin=exp2(-sq((h-.618-.42*wind.x)*3.73));
    float spine=exp2(-sq(h*1.41)-u*8.78);
    float gas=(.338+.675*skin)*exp2(-sq(h*.69)-u*4.37);
    float cover=smoothstep(-.002,.017,x)*(1.-smoothstep(.47,.811,x))*(1.-smoothstep(.11,.162,abs(q.y)));
    float flecks=sq(.713+wind.x+.86*knots.y);
    return cover*(plasma*(spine+.46*skin*exp2(-14.*u))+ash*gas)*flecks;
}

// Silicate dust follows the orbit. Ionised gas points away from the sun.
vec3 comet(vec3 d,float pixel){
    vec3 away=Radiant*dot(Sun,Radiant)-Sun;
    vec3 x=normalize(dot(away,away)>.0001?away:cross(Radiant,vec3(0.,1.,0.)));
    vec2 p=vec2(dot(d,x),dot(d,cross(Radiant,x)))/max(.2,dot(d,Radiant));
    float signTail=variation<.5?-1.:1.;
    float approach=1.-.38*abs(2.*Event.w-1.);
    p/=approach*(.82+.32*variation);
    p.y*=signTail;
    float s=p.x;
    float r=length(p);
    float u=max(0.,s);
    float wake=smoothstep(-.012,.048,s)*(1.-smoothstep(.12,.76,s));
    float gasWidth=.0035+u*(.046+.012*variation);
    float sec=(phaseOfEvent-.46)*210.;
    float snap=strike(sec,0.,.189,1.27);
    float knot=strike(sec,5.*u,.61,1.21);
    float path=p.y+(.005+.018*knot)*sin(24.*s-angleAt(.28))*smoothstep(.02,.26,s);
    float bend=path/gasWidth;
    float flux=exp2(-.5*bend*bend);
    vec2 a=textureLod(Field,vec2(.38*s-driftAt(.011),.107*bend+.72),.85).gb;
    vec2 b=textureLod(Field,vec2(1.27*s-driftAt(.028),.42*bend+.17*a.x),1.4).bg;
    float filaments=.36*pulse(bend+.52*(a.y-.5),.121)+.27*pulse(abs(bend)-.57+.43*(b.x-.5),.099);
    float striae=(.23+.77*a.x+.49*b.y);
    vec3 ion=mix(vec3(.169,.384,.679),vec3(.188,.56,.601),variation);
    vec3 gas=ion*(.43*flux+filaments)*striae*exp2(-5.2*u);
    gas+=mix(ion,vec3(.86,1.25,1.38),.38)*knot*(flux*.64+filaments*1.59)*exp2(-2.9*u);
    float y=(p.y+.11*u+.54*u*u)/(.006+.081*u+.166*u*u);
    vec2 m=textureLod(Field,vec2(s*.554-driftAt(.007),y*.159),1.).gb;
    float filtering=clamp(log2(max(1.,pixel*117./(.021+u))),.14,4.8);
    vec2 wisps=textureLod(Field,vec2(1.03*s-driftAt(.017),y*.209)+m*.171,filtering).ag;
    float lane=sq(.124+.871*wisps.x+.381*(wisps.y-.38));
    float scattering=exp2(-1.53*sq(y+.16*(m.y-.5)))*(.46+.64*lane+.74*m.y);
    vec3 dust=mix(vec3(.93,.489,.177),vec3(.61,.593,.67),variation);
    vec3 plume=dust*scattering*exp2(-6.5*u)*(1.-smoothstep(.29,.59,u))*.39;
    float shock=exp2(-abs(r-s*.73-.010)*510.)*(1.-smoothstep(.0,.026,s));
    vec3 head=vec3(.185,.531,.749)*(.44*exp2(-r*52.)+.51*exp2(-r*131.)+.17*shock);
    head+=jewel(p,max(.00196,pixel),vec3(.527,1.12,1.64));
    // Split the head and let the fainter, copper-rich fragment drift behind.
    float lost=smoothstep(-.54,3.4,sec)*(1.-smoothstep(6.,13.,sec));
    vec2 piece=p-vec2(.024,.043)*smoothstep(-.42,6.1,sec);
    head+=jewel(piece,.00151,vec3(1.33,.49,.177))*lost*.62;
    head+=snap*(.72*head+vec3(.063,.51,.89)*exp2(-31.*r));
    // A sparse radiant: each brief crossing starts on the same side of the coma.
    if(detail>.5 && abs(Event.w-.5)<.32){
        float age=advance(.102,4.);
        float t=fract(age);
        float k=floor(age);
        vec2 q=p-vec2(.021*k-.285,.18*cos(4.31*k)+.054);
        vec2 streak=vec2(q.x+.23*t,q.y-.52*q.x);
        float tail=pulse(streak.y,max(pixel*.69,.00068))*pulse(streak.x,.034)*smoothstep(-.002,.003,streak.x);
        head+=vec3(.32,.749,.96)*tail*smoothstep(.0,.24,t)*(1.-smoothstep(.47,.94,t));
    }
    return (head+(gas+plume)*wake)*(.4+.82*approach)*(1.-smoothstep(.58,.82,r));
}

// Core collapse. A contracting photosphere goes dark just before the shock
// breaks out. The forward and reverse shocks then move through a torn shell.
// Integrate its emissivity and absorption together, including foreground dust.
vec4 ejecta(vec2 uv,float pixel) {
    vec2 p=turn(.34+.77*variation)*uv;
    float sec=(phaseOfEvent-.52)*176.;
    float r=length(p);
    float u=max(0.,sec);
    float swell=strike(sec,-2.19,11.73,1.58);
    float collapse=strike(sec,-.274,.91,.152);
    float prompt=strike(sec,.041,.075,.296);
    float hot=strike(sec,.361,.32,1.67);
    float heat=exp2(-u*.109);
    float life=smoothstep(-.018,.081,sec)*(1.-smoothstep(51.,82.,sec));
    float star=.0023+.012*swell*(1.-collapse);
    float photo=(1.-smoothstep(star-pixel,star+pixel,r));
    float focal=(.57+.92*swell)*(1.-.95*collapse)*(1.-smoothstep(.1,.415,sec));
    vec3 light=vec3(0.);
    if(sec<.42){
        vec2 corona=textureLod(Field,p*3.73+vec2(.063*sec,variation),1.14).gb;
        float core=4.31*exp2(-sq(r/star)*2.29)*photo+1.39*exp2(-r/(star*.71))+.092*exp2(-r*26.);
        core+=.673*sq(corona.y+.27)*exp2(-abs(r-star)*71.);
        light=mix(vec3(.614,.837,1.11),vec3(1.62,.75,.32),swell)*focal*core*(.67+.74*corona.x);
    }
    light+=vec3(1.21,1.342,1.57)*prompt*(5.8*exp2(-r*36.)+.28*exp2(-r*8.1));
    float extent=.016+.073*(1.-exp2(-2.03*u))+.127*(1.-exp2(-u*.046));
    float depth=0.;
    if(life>.0001 && r<extent*1.96){
        vec2 st=p/extent;
        // A bipolar flow inside a slower main body. Material coordinates are
        // advected, so hot knots do not boil independently on every frame.
        float aspect=.71+.27*variation;
        st.y/=aspect;
        float radius=length(st);
        vec2 axis=st/max(.002,radius);
        vec2 spin=turn(.062*log(1.+u))*axis;
        float lod=clamp(log2(max(1.,pixel*67./extent)),.0,3.87);
        float radialLod=clamp(log2(max(1.,pixel*149./max(r,.007))),.0,5.68);
        vec3 a=textureLod(Field,spin*.29+vec2(.33+variation,.23+.11*radius),radialLod).gab-.493;
        vec3 b=textureLod(Field,spin*.814+vec2(.18+.146*radius,.7)+.084*a.xy,radialLod+1.24).bga-.51;
        float limit=.81+.478*sq(sq(axis.x))+.87*a.x+.32*b.y;
        float decay=exp2(-max(.0,radius-limit)*4.24);
        float edge=1.-smoothstep(1.37,1.87,radius);
        vec2 swirl=textureLod(Density,vec3(st*.233,.463+variation+.041*log(1.+u)),lod).gr-.46;
        vec2 offset=.046*a.xy+.014*b.xz+.319*swirl;
        float path=sqrt(max(.0,1.-.31*radius*radius));
        float count=detail<.5?4.:detail<1.5?7.:10.;
        float dz=2.29*path/count;
        vec3 shell=vec3(0.);
        float through=1.;
        vec3 rotation=vec3(.24+variation,.49,.217+.027*log(1.+u));
        for(int i=0;i<10;i++){
            if(float(i)>=count || through<.018)break;
            float z=1.145*path-(float(i)+.5)*dz;
            vec3 v=vec3(st+offset,z);
            v.x*=.79;
            float f=length(v);
            vec3 point=v*vec3(.34,.34,.331)+rotation;
            vec2 wind=textureLod(Density,point,lod).rg-.462;
            vec2 fine=textureLod(Density,point*3.312+.193*wind.x,lod+.447).gr-.47;
            float surface=f+.589*wind.y+.21*fine.x-.87;
            float strand=exp2(-sq((surface+.085*wind.x)*18.4));
            float edgeLight=exp2(-sq(surface*6.21));
            float reverse=exp2(-sq((surface+.249)*12.6));
            float knots=smoothstep(.12,1.16,.569+wind.x+fine.y*.93+.54*b.z);
            float density=(.14+.86*knots)*(.19+.82*edgeLight+.41*reverse)
                    *(1.-smoothstep(.18,.61,surface));
            float soot=exp2(-sq((v.y-.47*v.x+.553*wind.x-.06)*4.41))*smoothstep(.0,.37,z);
            float cover=1.-exp2(-dz*density*(3.24+soot*3.41));
            vec3 core=mix(vec3(.017,.119,.237),vec3(.193,.544,.868),knots);
            vec3 wall=mix(vec3(.69,.154,.052),vec3(1.238,.621,.251),knots);
            vec3 tint=mix(core,wall,smoothstep(-.121,.137,surface+.165*wind.x));
            float incandescent=heat*exp2(-max(.0,surface)*7.43);
            tint=mix(tint,vec3(1.57,1.48,1.31),.16*heat+hot*.35);
            float glow=(.039+.59*edgeLight+1.31*reverse+1.188*strand)*(.139+1.49*knots)+incandescent*.139;
            vec3 source=tint*glow*exp2(-soot*3.54);
            shell+=through*cover*source;
            through*=1.-cover;
        }
        float columns=pow(sat(.41+.97*a.y+1.13*b.z),3.);
        float fan=smoothstep(.1,.53,radius)*decay*columns;
        float skin=exp2(-sq((radius-limit)*17.));
        vec3 thread=mix(vec3(.186,.384,.523),vec3(.971,.462,.177),sat(.43+1.4*b.y));
        vec3 eject=thread*fan*(.47+.61*skin)*(.18+1.48*heat+.76*hot);
        float outer=radius-.19-offset.y-(limit*.37+.55+swirl.x*.56);
        float tongue=exp2(-sq(outer*14.61))*(.163+.89*columns)*sat(.64+1.14*swirl.x);
        light+=life*edge*(shell*(.657+.59*heat+.77*hot)+eject*.761
                    +vec3(.91,.343,.112)*tongue*(.4+.6*heat));
        depth=life*edge*.83*(1.-through);
    }
    if(sec>0.) {
        float breakout=.017+.38*(1.-exp2(-u*.89));
        float opening=.0029+.13*abs(p.x);
        vec2 jet=textureLod(Field,p*vec2(1.7,5.51)+vec2(-.069*u,.37),.83).ga-.51;
        float sheet=exp2(-sq((p.y+abs(p.x)*.145*jet.x)/opening)-abs(p.x)*7.1);
        float strengthJet=life*sheet*(1.-smoothstep(.71,1.1,r/breakout))*sq(.63+jet.y);
        light+=strengthJet*vec3(.769,.884,1.07)*(.12*heat+1.74*hot);
        light+=vec3(1.72,1.31,.91)*hot*exp2(-r*38.);
        light+=vec3(.679,.904,1.25)*(heat+.076)*exp2(-r*241.)*life;
    }
    return vec4(light,depth)*(1.-smoothstep(.287,.401,r));
}

vec3 afterimage(vec3 d,float pixel) {
    vec2 p=eventPlane(d,Relic.xyz);
    vec2 f=turn(.63)*p*vec2(1.,1.63);
    float r=length(f);
    vec2 m=textureLod(Field,f*8.+.17,1.).gb;
    float veil=pulse(r-.031*(.55+m.x),.006)*(.11+.71*m.y);
    vec3 gas=mix(vec3(.09,.25,.826),vec3(.86,.137,.374),m.x);
    return (jewel(p,max(pixel,.00131),vec3(.41,.725,1.14))*.32+gas*veil*.21)
        *Relic.w*(1.-smoothstep(.091,.18,length(p)));
}

// A narrow folded sheet with an oxygen lower edge and longer, softer high-altitude rays.
// At grazing incidence neighbouring folds overlap. Nothing is sampled in screen space.
vec3 polarStorm(vec3 d,float pixel) {
    vec3 x=normalize(cross(Radiant,vec3(0.,1.,0.)));
    float u=atan(dot(d,x),dot(d.xz,normalize(Radiant.xz)));
    float v=asin(clamp(d.y,-1.,1.));
    float drift=angleAt(.045);
    float storm=sin(PI*phaseOfEvent);
    vec3 foot=vec3(.041,.783,.51), tip=vec3(.172,.276,.97), fringe=vec3(.72,.257,.346);
    if(variation>.33){
        foot=vec3(.144,.437,1.); tip=vec3(.951,.093,.485); fringe=vec3(.346,.88,1.);
    }
    if(variation>.66){
        foot=vec3(.351,.838,.746);tip=vec3(.942,.481,.137);fringe=vec3(.821,.694,.247);
    }
    if(variation>.923){
        foot=vec3(1.,.149,.116);tip=vec3(.576,.019,.205);fringe=vec3(.986,.471,.185);
    }
    vec3 color=vec3(0.);
    float band=1.-smoothstep(.7,1.59,abs(u));
    for(int i=0;i<3;i++){
        if(i==2 && detail<.5)break;
        float k=float(i);
        float along=u+.086*sin(2.89*u+1.34*k+drift)+.183*k+variation*6.;
        float eddy=sin(along*5.7+drift-1.32*k);
        float fold=sin(along*11.+cos(5.3*along-drift)*1.26+drift*2.);
        float wave=strike((phaseOfEvent-.48)*190.,u*4.+.46*(k-1.),.62,2.79);
        float arc=.036*wave+.245+.226*k+.085*eddy+.05*fold+.063*cos(along*2.36+.55*k);
        float y=v-arc;
        if(y<-.059||y>.648)continue;
        float s=along-.19*y+.071*fold+.036*eddy+.048*sin(3.42*along+drift);
        float flux=textureLod(Field,vec2(.32*s+driftAt(.004),.383*k),.69).g;
        float lod=clamp(log2(max(1.,pixel*880.)),.32,3.5);
        vec2 stria=textureLod(Field,vec2(s*2.35-driftAt(.008),.137*k+.062*y),lod).gb;
        vec2 threads=textureLod(Field,vec2(5.17*s+driftAt(.021),.354*k+.129*y),lod+.71).gb;
        float braid=.47+.39*stria.x+.48*stria.y+.417*threads.x+.25*threads.y;
        float crest=exp2(-abs(y)*35.);
        float rays=smoothstep(-.015,.028,y)*exp2(-max(0.,y)*(6.+4.*flux));
        float wind=smoothstep(.145,.83,flux)*(.62+.59*sq(eddy));
        float energy=wind*(.141+.58*storm)*sq(braid)*(.86-.145*k);
        vec3 c=mix(foot,tip,smoothstep(.02,.289,y+.057*fold));
        c=c*(.225*crest+.21*rays)+fringe*pulse(y+.009,.004)*.132;
        c+=wave*(foot*(.33*crest+.43*rays)+fringe*pulse(y,.0031)*.21);
        color+=c*energy*smoothstep(-.059,-.019,y)*(1.-smoothstep(.46,.648,y));
    }
    return color*band*smoothstep(.08,.23,v)*(1.-smoothstep(.911,1.43,v))*smoothstep(.049,.236,dot(d,Radiant));
}

// Thin gravitational lens: deflect the actual incoming ray used for the galactic band
// AND its stars. Restrict the map continuously to a small patch of sky.
vec3 lensRay(vec3 d) {
    vec3 q=d-Radiant*dot(d,Radiant);
    float rr=dot(q,q);
    float angle=.054+.009*variation;
    angle*=1.+.23*strike((phaseOfEvent-.47)*132.,0.,1.35,3.69);
    float power=sq(angle)*strength*(1.-smoothstep(.021,.085,rr))/max(.00032,rr);
    return normalize(d-q*power);
}
vec4 lensLight(vec3 d,float pixel) {
    vec2 p=eventPlane(d,Radiant);
    float r=length(p);
    float b=.054+.009*variation;
    float focusTime=(phaseOfEvent-.47)*132.;
    float caustic=strike(focusTime,0.,1.35,3.69);
    b*=1.+.23*caustic;
    float q=r/b;
    float a=atan(p.y,p.x+1.e-7);
    float ca=cos(a+.61+variation*.82),sa=sin(a+.61+variation*.82);
    float sweep=sin((phaseOfEvent-.47)*TAU);
    float focus=.014+.198*abs(sweep);
    float eta=q-1./max(.17,q);
    vec2 l=vec2(eta*ca-focus,eta*sa);
    float arc=exp2(-length(l)*19.)*sq(.72+.31*abs(ca));
    float w=max(.013,pixel/b);
    float thread=pulse(eta-focus*ca,w*1.44)*exp2(-abs(sa*focus)*31.);
    float current=textureLod(Field,vec2(a/PI-driftAt(.037),q*.447),1.).g;
    vec3 ring=mix(vec3(.102,.423,1.03),vec3(1.02,.494,.152),.5+.5*ca);
    float light=.98*caustic*pulse(eta,.068)*(.49+.46*current)+arc*1.24+thread*.52+.18*pulse(q-1.,.091)*(.44+current);
    // Map an inclined, dusty background spiral through both lens images. The two
    // opposing arcs reverse parity as the source passes through the caustic.
    vec2 source=turn(.42+variation*.73)*(l-vec2(.12+.41*sweep,.13));
    source.y*=2.18;
    float dist=length(source);
    vec2 churn=textureLod(Field,source*.54+vec2(.413,.262),1.35).gb;
    vec2 knots=textureLod(Field,source*1.77+.16*churn,2.17).bg;
    float spiral=atan(source.y,source.x+1.e-7)-2.83*log(.11+dist)+.8*churn.x;
    float arm=pow(sat(.52+.48*cos(spiral*2.+.5*knots.y)),3.);
    float dust=smoothstep(.28,.76,churn.y*.61+knots.y*.56);
    vec3 gas=mix(vec3(.117,.388,1.33),vec3(1.42,.514,.113),sat(.41+.53*ca+.32*churn.x));
    gas*=exp2(-2.47*dist)*(.076+arm*.59)*(.24+1.13*dust);
    gas+=vec3(1.82,1.056,.519)*exp2(-dist*12.);
    float shear=1.+.37*sin(3.*a+angleAt(.116))+.161*current;
    float limb=pulse(q-.477,max(.018,w));
    float rimLight=.142+sq(.5+.5*sa);
    vec3 rim=vec3(.513,.263,.141)*rimLight*limb;
    float gap=1.-smoothstep(.46-w,.46+w,q);
    vec3 stream=vec3(0.);
    if(q>.44 && q<2.37){
        vec2 flow=turn(-.321+variation*.29)*p/b;
        float height=flow.y-.091*sin(flow.x*2.1)*shear;
        float rho=length(vec2(flow.x,height*7.));
        float vel=atan(height*7.,flow.x+1.e-7);
        vec2 sp=textureLod(Field,vec2(vel/PI+rho*.27-driftAt(.049),rho*.41),1.32).gb;
        float glow=pulse(rho-.783,.193)*(.23+.64*sp.x)*(.88+.32*cos(vel));
        glow+=pulse(rho-.768-.09*sp.y,.036)*(.16+.76*sp.x);
        float front=smoothstep(-.047,.069,height);
        stream=mix(vec3(.183,.426,1.),vec3(1.056,.501,.161),.5-.5*ca)*glow*front;
    }
    float darkness=gap+.29*exp2(-abs(q-.46)*3.);
    return vec4(((ring*light*.79+gas)*(1.-gap)+stream+rim)*strength,sat(darkness)*strength)
        *(1.-smoothstep(.18,.292,r));
}

// Move a separate opaque, atmosphere-rimmed body across the real solar direction.
// Visibility of the photosphere, corona, and foreground disc are evaluated independently.
vec4 transit(vec2 radial,float pixel) {
    vec2 p=turn(variation*.96-.46)*radial/.037;
    float t=phaseOfEvent;
    float a=(t-.5)*8.;
    vec2 q=p-vec2(a,.028+.058*variation);
    float r=length(p), v=length(q);
    float w=clamp(pixel/.037,.004,.093);
    float deep=transitDepth();
    float body=1.-smoothstep(1.043-w,1.043+w,v);
    float angle=atan(p.y,p.x+1.e-7);
    float spin=angle/TAU;
    vec2 f=textureLod(Field,vec2(3.*spin-driftAt(.003),.138*r-driftAt(.011)),.81).gb;
    vec2 m=textureLod(Field,vec2(6.*spin+.051*f.x,r*.043-driftAt(.006)),1.44).gb;
    float streamer=pow(sat(f.x*.67+m.y*.72),3.);
    float outer=max(0.,r-1.);
    float rays=exp2(-outer*(1.72+.64*f.y))*(.29+.81*streamer);
    float braid=0.;
    for(int i=0;i<3;i++){
        float k=float(i);
        float flux=pow(sat(.5+.5*cos(angle*(4.+k)+.51*m.x+1.73*k+angleAt(.114))),5.);
        float arch=flux*(.16+.51*f.y)+.027;
        braid+=pulse(outer-arch,w*.45+.012)*smoothstep(.013,.161,arch);
    }
    float beads=pulse(r-1.035,w+.025)*(.427+1.56*sq(m.x));
    vec3 gold=vec3(1.551,.663,.18);
    vec3 plasma=mix(vec3(.571,.699,1.07),gold,exp2(-.97*outer));
    vec3 rim=plasma*(rays+.621*beads)+gold*braid*.73;
    float edge=pulse(v-1.044,w*.81+.019);
    float diamond=exp2(-abs(v-1.044)*31.-abs(r-.991)*14.);
    vec3 refraction=vec3(.145,.321,.656)*edge*(.28+.55*deep);
    refraction+=vec3(1.125,.771,.375)*(edge*.38+diamond*1.42)*deep;
    float gain=strength*(.173+.827*deep);
    // Last point of photosphere peeking past the southern limb.
    vec2 point=p-normalize(vec2(.179,-1.))*1.024;
    float contact=strike((t-.5)*244.,0.,.62,2.24);
    vec3 flare=jewel(point,.057,vec3(1.53,.74,.31))*contact;
    vec3 color=(rim*(1.+.53*contact)*gain+flare*.94)*(1.-body)+refraction*strength;
    color+=body*vec3(.001,.003,.009)*strength;
    return vec4(color*(1.-smoothstep(4.9,7.2,r)),body*strength);
}

vec4 companion(vec2 radial,float pixel) {
    vec2 p=turn(.362+.71*variation)*radial/.056;
    vec2 q=(p-vec2((phaseOfEvent-.5)*8.,.622+.244*variation))/.641;
    float r=length(q);
    float w=clamp(pixel/.036,.002,.091);
    float cover=1.-smoothstep(1.-w,1.+w,r);
    vec3 haze=vec3(.118,.51,.812)*(.13*exp2(-abs(r-1.)*11.)+.023*exp2(-r*1.29));
    float align=strike((phaseOfEvent-.51)*166.,0.,1.02,2.49);
    vec2 gleam=q-vec2(-.91,-.416);
    haze+=jewel(gleam,max(.041,w),vec3(.153,.798,1.29))*align*.73*(1.-smoothstep(1.,1.91,r));
    if(r>1.1)return vec4(haze*strength,0.);
    float z=sqrt(max(0.,1.-r*r));
    vec2 uv=q/(1.+z)*.43+vec2(.712,.234);
    float lod=clamp(log2(max(1.,w*74.)),0.,2.1);
    vec2 fissure=textureLod(Field,uv*1.43,lod).gb;
    vec2 terrain=textureLod(Field,uv+.031*fissure,lod).ag;
    float glint=pulse(fissure.x+.12*terrain.y-.52,.044);
    float ridge=.41+.56*terrain.x+.41*terrain.y;
    float mu=dot(vec3(q,z),normalize(vec3(-.59,.32,.42)));
    float lit=smoothstep(-.07,.15,mu);
    float relief=textureLod(Field,uv+.031*fissure+vec2(.0042,-.0032),lod).a-terrain.x;
    vec3 shell=mix(vec3(.054,.241,.419),vec3(.68,.95,1.06),terrain.x)*ridge*clamp(1.-2.13*relief,.46,1.42);
    vec3 face=shell*(.022+lit*(.19+.75*sat(mu)));
    face+=vec3(.139,.742,.847)*(.011+.21*lit)*glint;
    face+=vec3(.143,.711,.952)*pow(1.-z,3.)*(.21+.71*lit);
    return vec4(haze+face*cover,cover)*strength;
}

// Seen from well below the orbit, a booster follows a curved climb, detaches and
// falls behind. Evaluate its contrail at the earlier altitude of each trail element.
vec3 ascent(vec3 d, float pixel) {
    vec2 plane=eventPlane(d,Radiant);
    float t=phaseOfEvent;
    float y0=-.512;
    float y=y0+.883*pow(t,1.83);
    float x=.32*sq(y-y0)+.12*(y-y0)-.142;
    float offset=plane.y-y0;
    float delay=max(0.,y-plane.y);
    float path=.32*sq(offset)+.12*offset-.142;
    vec2 wind=textureLod(Field,vec2(offset*1.09-driftAt(.004),plane.x*.81),.91).gb-.5;
    float trail=plane.x-path+.19*wind.x*delay;
    float width=max(pixel,.002+.031*delay);
    float smoke=exp2(-sq(trail/width))*exp2(-delay*5.5)*smoothstep(.0,.038,delay);
    float flame=pulse(trail,max(pixel,.00133))*exp2(-delay*34.)*smoothstep(-.003,.003,y-plane.y);
    vec3 fire=vec3(1.41,.511,.163);
    vec3 color=mix(vec3(.121,.191,.347),vec3(.71,.552,.341),day)*smoke*(.19+.212*wind.y);
    color+=fire*flame*1.83;
    vec2 q=plane-vec2(x,y);
    color+=jewel(q,.00231,vec3(1.37,.752,.387));
    color+=hotWake(vec2(plane.y-y,trail),t*48.,.0028,pixel,fire,vec3(.417,.417,.41))*.77;
    float sec=(t-.58)*48.;
    float open=smoothstep(.37,.554,t);
    float flare=strike(sec,0.,.16,1.19);
    float shell=length(vec2(q.x,q.y*2.29))-.021-.112*sqrt(sat((sec+.19)/1.67));
    color+=vec3(.714,.814,.991)*flare*(pulse(shell+.017*wind.x,max(.003,pixel))*open*.493+.413*exp2(-length(q)*23.));
    color+=fire*flare*pulse(trail,max(.002,pixel))*exp2(-delay*9.)*smoothstep(.0,.014,y-plane.y);
    if(t>.37 && t<.764) {
        float age=(t-.37)*3.;
        for(int j=-1;j<=1;j+=2){
            vec2 sep=q+vec2(-float(j)*.071*age+.059*sq(age),.266*sq(age));
            float trail=pulse(sep.x-float(j)*.216*sep.y,.0017)*pulse(sep.y,.014);
            color+=fire*(jewel(sep,.00134,vec3(.943,.702,.43))*.24+trail)*open*(1.-smoothstep(.54,.764,t));
        }
    }
    float release=smoothstep(.671,.852,t);
    vec2 satPos=q-vec2(.253,.044)*sq(release);
    color=color*(1.-smoothstep(.753,.985,t))+vec3(.134,.451,.92)*jewel(satPos,.00154,vec3(.76,1.21,1.32))*release;
    return color;
}

vec3 reentry(vec3 d,float pixel) {
    vec2 p=turn(.48+.191*variation)*eventPlane(d,Radiant);
    float t=phaseOfEvent;
    float s=(t-.5)*1.17;
    float head=s+.19*s*s+.144*(smoothstep(.462,.507,t)-.34);
    float d0=p.x-head;
    float y=p.y+.27*p.x*p.x;
    float loss=smoothstep(.133,.724,t);
    vec3 ember=mix(vec3(1.08,.683,.274),vec3(1.33,.214,.035),loss);
    float wake=max(0.,-d0);
    vec2 distortion=textureLod(Field,vec2(.581*p.x,.23+d0*.146),1.36).gb-.5;
    float plume=y+.061*wake*distortion.y;
    float air=exp2(-sq(plume/(.008+.054*wake)))*exp2(-wake*7.)*smoothstep(.0,.064,wake);
    float line=pulse(y,max(pixel,.0017))*exp2(-wake*13.6)*(1.-smoothstep(-.001,.005,d0));
    vec3 color=ember*(air*(.17+.22*distortion.x)+.731*line);
    color+=hotWake(vec2(d0,y),37.*t,.00367,pixel,vec3(1.62,.83,.311),vec3(.523,.343,.211));
    color+=jewel(vec2(d0,y),.0027,ember)*1.29;
    float burst=strike((t-.48)*37.,0.,.107,.583);
    float slip=abs(y)-(.148+.21*distortion.x)*wake;
    color+=burst*(ember*exp2(-length(vec2(d0,y))*21.)
             +vec3(.574,.651,.816)*pulse(slip,max(.00184+.033*wake,pixel))*smoothstep(.0,.054,wake)*exp2(-wake*7.));
    if(t>.19){
        for(int i=0;i<6;i++){
            float j=float(i);
            float a=t-.426-.015*j;
            if(a<0.||a>.46)continue;
            float side=mod(j,2.)*2.-1.;
            vec2 q=vec2(d0+a*(.214+.051*j),y+side*(.081+.027*j)*a+.123*sq(a));
            float star=exp2(-length(q)*464.);
            float path=q.y+side*.167*q.x;
            float smoke=pulse(path,max(pixel,.0011))*exp2(-abs(q.x)*21.)*(1.-smoothstep(-pixel,pixel,q.x));
            color+=mix(vec3(1.38,1.16,.786),ember,.22+.131*j)*(1.75*star+.447*smoke)
                    *smoothstep(.0,.044,a)*(1.-smoothstep(.215,.455,a));
        }
    }
    return color*(1.-smoothstep(.757,.995,t))*(1.-smoothstep(.89,1.103,length(p)));
}

// Four curved trusses swing out from the sunward ring. Each carries ten
// independently hinged, gold-ribbed photovoltaic leaves and one bright latch.
vec4 unfurl(vec2 p,float pixel) {
    float t=phaseOfEvent;
    float a=atan(p.y,p.x+1.e-7);
    float sector=(a+PI)/(.5*PI);
    float lane=floor(sector);
    float sweep=smoothstep(.042+.074*lane,.546+.066*lane,t)*(1.-smoothstep(.763,1.,t));
    float u=fract(sector);
    float start=.056;
    float dx=pixel*5.;
    float reach=.094+.782*sweep;
    float opening=1.-smoothstep(reach-.036,reach+.019,u);
    float engaged=smoothstep(start-.015,start+.026,u)*opening;
    if(engaged<.001||sweep<.001)return vec4(0.);
    float curve=sqrt(sat((u-start)/.89));
    float radius=.104+.117*curve;
    float x=length(p)-radius;
    float hinge=smoothstep(.0,.192,reach-u);
    float bladeLength=(.005+.048*hinge)*(.51+.49*sin(PI*u));
    float v=x/bladeLength;
    if(abs(x)>.083)return vec4(0.);
    float px=clamp(pixel/bladeLength,.008,.42);
    float cell=(u-start)*12.;
    float across=fract(cell);
    float seam=min(across,1.-across);
    float rib=pulse(seam,max(.041,dx*3.));
    float cover=(1.-smoothstep(.81-px,1.+px,abs(v)+.24*across))*
        smoothstep(.041,.129,seam);
    float vane=smoothstep(-.08,.34,abs(v))*(1.-smoothstep(.62,.91,abs(v)));
    float wire=pulse(abs(v)+.24*across-.889,.036+px)*smoothstep(.05,.123,seam);
    float spine=pulse(x,.001+pixel);
    float bevel=rib*(1.-smoothstep(.63,.92,abs(v)));
    float light=exp2(-sq((cell+.27*v-17.*t+1.061*lane+.707)*1.16));
    float h=.53+.44*cos(3.37*floor(cell)+.8*v);
    float glint=strike((t-.64)*112.,(u-.45)*3.72+lane*.24,.37,.88);
    vec3 foil=mix(vec3(.011,.022,.059),vec3(.042,.179,.347),h)*(.59+.38*vane);
    foil+=vec3(.085,.284,.449)*pulse(abs(fract(3.*v)-.5)-.4,.09)*(1.-smoothstep(.09,.38,px));
    vec3 copper=vec3(1.04,.426,.108)*(.49*wire+.72*spine+.48*bevel);
    vec3 shine=vec3(.446,.667,.945)*light*(.18+.61*vane)*cover;
    shine+=vec3(1.54,1.037,.43)*glint*(.32+.67*vane)*cover;
    vec2 end=vec2(x,(u-reach+.042)*.226);
    vec3 lamp=jewel(end,.00133,vec3(.191,.806,1.36))*.56;
    float body=max(cover,max(spine,bevel));
    return vec4(foil*cover+copper+shine+lamp,body)*engaged*strength*smoothstep(.0,.117,sweep);
}

// Closed induction loops lift material from the newly lit companion to two small
// rotating collector heads. The line passes behind the star at the far footpoint.
vec3 collect(vec2 p,float pixel) {
    vec3 color=vec3(0.);
    float t=phaseOfEvent;
    float open=smoothstep(.06,.32,t)*(1.-smoothstep(.81,.983,t));
    for(int i=0;i<2;i++){
        float k=float(i);
        vec2 q=turn(.47+PI*k+variation*.94+t*.48)*p;
        float lengthArm=.056+.106*open;
        float x=q.x/lengthArm;
        float v=sat(x);
        float arc=sin(PI*v);
        float current=smoothstep(.191,.413,t)*(1.-smoothstep(.72,.901,t));
        vec2 link=vec2(q.x-lengthArm,q.y);
        vec2 head=abs(link)-vec2(.004,.020);
        float ship=1.-smoothstep(-pixel,pixel,max(head.x,head.y));
        float energy=pulse(link.x,.002)*pulse(abs(link.y)-.014,.005);
        float sec=(t-.56)*103.;
        float kick=strike(sec,0.,.42,1.49);
        vec3 core=vec3(.269,.663,1.21);
        color+=ship*core*(.146+.83*energy)+jewel(link,.00143,vec3(1.43,.621,.157))*.46;
        color+=jewel(link,.0027,vec3(1.52,.878,.28))*kick;
        if(x<.0||x>1.)continue;
        float lift=.61+.17*sin(angleAt(.239)+k+.536*variation);
        for(int j=-1;j<=1;j+=2) {
            float side=float(j);
            float y=q.y-side*lift*arc*lengthArm*.62;
            float tx=angleAt(-.97)+v*19.+side;
            float z=y-.0028*sin(tx)*arc;
            float stripe=pulse(z,max(pixel,.00116));
            float diffuse=pulse(y,.0066);
            float wave=pow(.5+.5*cos(tx),4.);
            wave+=2.12*strike(sec,1.76*(v-1.),.18,.37);
            float gain=smoothstep(.029,.038,length(p))*(.47+.53*smoothstep(.11,.72,v));
            color+=mix(core,vec3(1.396,.539,.188),v*v)*(stripe*(.321+wave*.941)+diffuse*.161)*current*gain;
        }
    }
    return color;
}
