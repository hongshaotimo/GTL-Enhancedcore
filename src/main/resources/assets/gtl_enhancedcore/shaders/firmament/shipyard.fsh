#version 150
#include "shared.glsl"
in vec3 normal;
in vec3 eye;
in vec2 tile;
flat in float surface;
flat in vec2 panelSize;
uniform vec3 Dock;
uniform vec3 Planet;
flat in float key;
flat in float partId;
in float gate;
in vec3 shadowCoord;
out vec4 ink;
uniform int Glow;
uniform int Motion;
uniform int Lighting;
uniform vec4 Observer;
uniform sampler2DShadow Occlusion;
#include "twilight.glsl"

float directVisibility(float slope) {
    if(Lighting==0 || (Motion>12 && Motion<16) || any(greaterThan(abs(shadowCoord-.5),vec3(.498)))) return 1.;
    vec2 stepSize=1./vec2(textureSize(Occlusion,0));
    // The map is sampled in light space, without a camera-locked dither or time jitter.
    vec3 q=shadowCoord-vec3(0.,0.,stepSize.y*(.46+.97*slope));
    vec3 a=vec3(stepSize*vec2(.67,.28),0.);
    vec3 b=vec3(stepSize*vec2(-.28,.67),0.);
    return .25*(texture(Occlusion,q+a)+texture(Occlusion,q-a)
               +texture(Occlusion,q+b)+texture(Occlusion,q-b));
}

// The return of force has a much slower tail than its leading edge. Limit this
// response to the event geometry and its attached lamps, never the whole sky.
float impact(float onset, float rise, float decay) {
    float x=phaseOfEvent-onset;
    return smoothstep(-rise,0.,x)*exp2(-max(0.,x)/decay);
}

// A braided current races inwards from both emitter feet and collides at the kite.
// UV x is distance along the plasma curve. Keep the edges soft at oblique angles.
vec3 plasma() {
    float t=phaseOfEvent;
    float x=abs(tile.x-.5)*2.;
    float y=abs(tile.y);
    float aa=min(.52,fwidth(tile.y));
    float filament=1.-smoothstep(.0,.093+.72*aa,y);
    filament*=.166/(.166+aa);
    float stream=exp2(-y*5.3)*(1.-smoothstep(.6,1.,y));
    float gather=pulse(x-(.52-t)*6.3,.086);
    float cascade=pulse(x-(t-.52)*13.,.089);
    float ripple=.5+.5*cos(37.*x+87.*t-7.*key);
    float flux=.29+.32*ripple+.72*gather+1.04*cascade+.72*impact(.52,.007,.024);
    float depth=.79+.21*cos(TAU*(tile.x+key)+13.*t);
    vec3 shade=mix(vec3(1.48,.315,.047),vec3(1.28,.087,.142),key);
    vec3 core=mix(vec3(1.57,1.15,.462),vec3(1.44,.631,.27),key);
    return (core*filament+shade*stream*.83)*(1.-.33*key)*depth*flux;
}

vec3 phosphor(int m) {
    if(m==14)return plasma();
    if(Feature==SKY_HOMECOMING && Motion>=16 && m>=15){
        float t=homeSeconds()-(partId>8.?.31:.14);
        float age=t-.13*key;
        if(m==16){
            float glow=1.56*smoothstep(.0,.036,age)*(1.-smoothstep(.09,.31+.67*key,age));
            glow*=max(0.,1.-tile.y*tile.y)*sat(.54+.49*tile.x);
            return mix(vec3(2.06,.39,.046),vec3(1.49,1.24,.71),glow)*glow;
        }
        // An optically thin vent cloud. The coarse rolls advance with the steam.
        float u=.5+.5*tile.x;
        if(t<=0. || t>=3.36)return vec3(0.);
        vec3 uvw=vec3(.71*u-.27*t,.37*tile.y,key+.092*t);
        vec3 rolls=textureLod(Density,uvw*.63,1.23).rgr-.5;
        vec2 vapor=textureLod(Density,uvw+.19*rolls,1.).rg;
        float z=abs(tile.y+u*(.39*rolls.x+.31*rolls.g-.13))/
                (.067+u*(1.+.217*rolls.z));
        float plume=smoothstep(.0,.086,t)*(1.-smoothstep(.63,3.36,t));
        plume*=smoothstep(.0,.082,u)*(1.-smoothstep(.19,1.,u))*(1.-smoothstep(.43,1.,z));
        float cloud=smoothstep(.23,.79,.12+.61*vapor.r+.57*vapor.g-.186*z+.23*rolls.r);
        float core=exp2(-5.*u-3.6*z);
        vec3 steam=mix(vec3(.103,.146,.192),vec3(.833,.463,.237),exp2(-1.76*t-2.3*u));
        return (steam*cloud*.97+vec3(1.63,.74,.274)*core)*plume;
    }
    float blink=.94+.06*cos(angleAt(1.6)+key*15.);
    vec3 c=vec3(.125,.66,1.31);
    if(m==11){
        c=vec3(1.43,.53,.156);
        blink=.66+.34*pow(sat(.5+.5*sin(angleAt(1.57)+key*6.)),4.);
    }
    if(m==13){
        c=mix(vec3(.45,.72,1.24),vec3(1.2,1.06,.75),day);
        blink=.11+1.33*pow(sat(.5+.5*cos(angleAt(.64)+key*34.)),9.);
    }
    if(Lineage==PATH_INDUSTRY){
        c=m==13?vec3(1.34,.76,.48):vec3(1.71,.369,.061);
        blink*=.821;
        if(Motion>=16 && Feature==SKY_SMELT)blink*=1.23;
    }else if(Lineage==PATH_SOLAR){
        c=m==11?vec3(1.56,.695,.159):vec3(1.71,1.09,.463);
        blink*=.866+.11*day;
    }else if(Lineage==PATH_EXPLORATION) {
        c=m==13?vec3(.619,.335,1.54):vec3(.224,.722,1.71);
        if(m==12)c=vec3(.371,.218,1.28);
    }
    float g;
    if(m==12){
        g=exp2(-abs(tile.y)*4.3)*pow(sat(.5+.5*tile.x),1.8)*.63;
    }else{
        vec2 q=abs(tile);
        float r=length(q*vec2(1.69,1.));
        g=exp2(-7.*r)+.093*exp2(-5.86*q.x-q.y*58.);
        g+=2.36*exp2(-24.*r);
        if(m==13)g+=.064*exp2(-q.y*6.-q.x*64.);
        g*=1.-smoothstep(.64,1.,max(q.x,q.y));
    }
    if(Motion>=16 && Feature==SKY_FOUNDRY){
        float ignite=impact(.56,.009,.032);
        float thrust=smoothstep(.51,.563,phaseOfEvent);
        if(m==12){
            float dist=.5-.5*tile.x;
            float knots=.5+.5*cos(27.*dist);
            g=thrust*pow(sat(1.-dist),1.28)
                    *(.65*exp2(-abs(tile.y)*3.9)+(.41+.87*knots)*exp2(-abs(tile.y)*12.));
            c=mix(vec3(1.72,.247,.032),vec3(1.68,1.22,.618),sat(1.-dist*2.-1.4*abs(tile.y)));
        }else if(m==10 || m==11)g*=.21+.78*thrust;
        g*=1.+1.33*ignite;
    }
    if(Feature==SKY_FREIGHT && Motion>=16){
        float capture=smoothstep(.554,.565,phaseOfEvent)*(1.-smoothstep(.704,.773,phaseOfEvent));
        if(m==11)c=mix(c,vec3(.064,1.19,.926),capture);
        if(m==12)g*=1.-.92*capture;
        if(m==10)g*=1.+1.69*impact(.56,.009,.014);
    }
    if(Feature==SKY_HOMECOMING && Motion>=16){
        float age=homeSeconds();
        float brake=smoothstep(-16.,-3.4,age);
        if(partId==0.)g*=m==12?1.-.995*brake:1.-.57*brake;
        else if(partId>=7. && partId<11.) {
            float lock=age-(partId>8.?.31:.14);
            g*=.052+smoothstep(-.069,.01,lock)*(4.82*exp2(-3.91*abs(lock))+.19);
        } else if(partId>=11.)g*=.36;
        else g*=.56+.98*pulse(age+12.-1.82*ceil(partId*.5),2.55);
    }
    if(Feature==SKY_DEPARTURE && Motion>=16){
        float age=jumpSeconds()+flightLead(partId);
        float jump=smoothstep(-2.78,-.27,age);
        if(m==12){
            float u=.5-.5*tile.x;
            float wobble=.094*sin(32.*u-8.7*age)*u;
            float radius=abs(tile.y+wobble);
            float hot=exp2(-radius*8.2);
            float shock=sq(.5+.5*cos(41.*u-2.87*age));
            g=pow(sat(1.-u),1.39)*(.31+.76*jump)
                    *(.39*exp2(-radius*2.76)+hot*(.66+.64*shock));
            c=mix(vec3(.104,.281,.529),vec3(.614,1.22,1.6),sat(.33+hot-.73*u));
        }else{
            c=mix(c,vec3(.74,1.07,1.43),.72*jump);
            g*=.46+.66*jump;
        }
    }
    if(Feature==SKY_EXPEDITION && Motion>=16 && m==12){
        float fire=smoothstep(.465,.512,phaseOfEvent);
        c=mix(c,vec3(.315,1.09,1.67),fire);
        g*=.38+1.34*fire+1.59*impact(.51,.009,.028);
    }
    if(Motion>=16) {
        if(Feature==SKY_ASSEMBLY)g*=.29+.84*smoothstep(.52,.696,phaseOfEvent)+1.7*impact(.70,.008,.019);
        if(Feature==SKY_SERVICE)g*=.93+1.63*impact(.64,.02,.026);
        if(Feature==SKY_TRAIN)g*=1.17+1.57*impact(.50,.04,.032);
        if(Feature==SKY_VISITOR)g*=.53+1.95*impact(.50,.022,.061);
        if(Feature==SKY_SMELT)g*=.8+.84*impact(.47,.01,.018);
        if(Feature==SKY_CONVERGE)g*=.57+1.03*impact(.52,.012,.037);
        if(Feature==SKY_BEACON)g*=.41+.63*impact(.61,.015,.032);
        if(Feature==SKY_HELIX)g*=.58+1.73*impact(.52,.008,.047);
    }
    if(layerOn(LAYER_ORBITAL_TWILIGHT)) {
        float dark=nightShift();
        if(Motion==6 && m==13){
            // Sun, panel and eye must align. A tiny running light survives eclipse.
            c=mix(vec3(.63,.798,1.17),vec3(1.69,1.383,.971),visibleDisc());
            blink=.069+.117*dark+3.72*passage.y*visibleDisc();
        }else if(Motion==9 && (partId==1.||partId==2.) && yard.y<65.){
            float arc=welder(yard.x<0.?-1.:1.);
            c=mix(vec3(1.,.681,.273),vec3(.568,1.03,1.84),arc);
            blink=.27+.19*dark+2.47*arc;
        }else if(Motion==10) {
            float core=1.-smoothstep(19.,63.,length(yard));
            c=mix(c,vec3(1.54,.697,.226),dark);
            blink*=.472+.77*core-.18*dark*core;
        }else if(Motion==11) {
            c=mix(c,vec3(.412,.814,1.47),dark);
            blink*=.56+dark*(.735*runLight(yard)-.298);
        }else if(Motion<=8 && m!=12){
            blink*=.69+.179*dark;
        }
    }
    return g*blink*mix(c,vec3(dot(c,vec3(.233,.66,.107))),.191)*.797;
}

// Local industrial alloy. Reflect the sky gradient, ground bounce and the key light
// separately. Only the actual recessed apertures emit. Plate seams filter away at distance.
vec3 softEdge(vec3 n) {
    vec2 tx=dFdx(tile),ty=dFdy(tile);
    vec2 pixel=abs(tx)+abs(ty);
    vec2 width=min(vec2(.201),.26*panelSize);
    vec2 distanceInside=max(min(tile,panelSize-tile),vec2(0.));
    vec2 bevel=1.-smoothstep(vec2(0.),width+.55*pixel,distanceInside);
    bevel*=min(vec2(1.),width/max(vec2(.001),.94*pixel))*sign(tile-.5*panelSize);
    vec3 dx=dFdx(eye),dy=dFdy(eye);
    vec3 t=dx*ty.y-dy*tx.y;
    vec3 b=dy*tx.x-dx*ty.x;
    vec3 shoulder=bevel.x*t*inversesqrt(max(1.e-9,dot(t,t)))+bevel.y*b*inversesqrt(max(1.e-9,dot(b,b)));
    return normalize(n+.84*sign(tx.x*ty.y-ty.x*tx.y)*shoulder);
}

// A fitted GGX microfacet lobe for finite emitters, correlated Smith masking and
// Schlick Fresnel. Broaden small highlights instead of clipping them per pixel.
vec3 film(vec3 f0,float cosine){
    float c=1.-sat(cosine);
    return f0+(1.-f0)*sq(sq(c))*c;
}
vec3 glintGGX(vec3 n,vec3 view,vec3 source,float rough,float arc,vec3 f0){
    float nl=sat(dot(n,source));
    float nv=max(.029,dot(n,view));
    vec3 h=source+view;
    h*=inversesqrt(max(dot(h,h),1.e-5));
    float nh=sat(dot(n,h));
    float a2=max(.0019,sq(sq(rough))+sq(arc));
    float D=a2/(PI*sq(1.+sq(nh)*(a2-1.)));
    float smith=.5/max(.001,nl*sqrt(sq(nv)*(1.-a2)+a2)+nv*sqrt(sq(nl)*(1.-a2)+a2));
    vec3 spec=film(f0,dot(view,h))*D*smith*nl;
    return spec/(1.+.137*spec);
}

// Analytic environment in the same world directions as the background.
// The width of the horizon, the planet and its rings grows with material roughness.
// No history, cube-map capture or copies of the shader pack's colour/depth targets.
vec3 environment(vec3 r,float rough,float sunlit,float twilight,vec3 ground){
    float w=.033+.46*rough*rough;
    vec3 high=mix(vec3(.003,.006,.014),vec3(.041,.107,.24),sunlit);
    vec3 horizon=mix(vec3(.101,.146,.22),vec3(.472,.573,.694),sunlit);
    horizon=mix(horizon,vec3(.887,.357,.167),twilight*.81);
    float cloud=exp2(-sq((r.y+.092)/(.12+w)));
    vec3 env=mix(ground,high,smoothstep(-w,w,r.y));
    env+=horizon*(.78*exp2(-abs(r.y+.026)/w)+.21*cloud);
    if(layerOn(LAYER_PLANET)){
        vec3 p=normalize(Planet);
        float proj=dot(p,r);
        if(proj>.71){
            float scale=clamp(1006./length(Planet),.067,.14);
            vec3 east=normalize(cross(p,vec3(0.,1.,0.)));
            vec3 north=cross(east,p);
            vec2 local=turn(-.353)*vec2(dot(r,east),dot(r,north));
            float radius=length(local);
            float cone=.017+.43*rough*rough;
            float lobe=1.-smoothstep(scale-cone,scale+cone,radius);
            float foreshorten=length(local/vec2(1.,.321));
            float skirt=exp2(-sq((foreshorten-1.62*scale)/(.31*scale+cone)));
            float moonlit=sat(.34-.51*dot(p,Sun)+dot(r-p,Sun)*3.);
            float weight=1.-smoothstep(.15,.289,1.-proj);
            vec3 globe=vec3(.413,.628,.829)*lobe*moonlit;
            vec3 ring=vec3(.571,.506,.397)*(.061+.39*moonlit)*skirt;
            env+=weight*(globe+ring)*(.28/(.036+cone));
        }
    }
    return env;
}

// Staggered armour plates, recessed expansion joints, fasteners and a second
// rail of service slots. All in surface space, smoothly filtered below a pixel.
vec3 plating(vec2 st,vec2 fw,float id){
    vec2 grid=vec2(7.6,4.32);
    vec2 uv=(st+id*41.38)/grid;
    uv.x+=mod(floor(uv.y),2.)*.5;
    vec2 cell=floor(uv);
    vec2 f=fract(uv);
    vec2 inset=min(f,1.-f)*grid;
    float p=hash2(cell+id*23.);
    float across=max(fw.x,fw.y);
    float fade=1.-smoothstep(.98,4.68,across);
    float detailFade=1.-smoothstep(.213,1.65,across);
    vec2 line=1.-smoothstep(.024+fw*.06,.11+fw*.71,inset);
    line*=.189/(.189+.61*fw);
    float gap=max(line.x,line.y);
    float lip=exp2(-sq((inset.y-.235)/(.046+.53*fw.y)))*(.12/(.12+fw.y));
    float bolt=exp2(-sq(length(inset-vec2(.46,.38))/(.104+.38*across)))*detailFade;
    float vent=smoothstep(.638,.79,p)*(1.-smoothstep(.24,.31,abs(f.x-.48)))
                 *(1.-smoothstep(.107,.18,abs(f.y-.65)));
    float louver=.64+.32*cos(43.98*f.x)*detailFade;
    return vec3(fade*(.38*(p-.5)-.79*gap+.39*lip-.42*bolt-.66*vent*louver),
                fade*(.143*(p-.57)+.21*gap-.061*lip+.22*vent),
                1.-fade*(.47*gap+.24*vent));
}

vec3 alloy(int m,vec3 d,vec3 n) {
    if(m<=4 && detail>.5)n=softEdge(n);
    float light=smoothstep(-.19,.047,Sun.y);
    float solar=smoothstep(-.092,.112,Sun.y);
    float amber=smoothstep(-.245,-.045,Sun.y)*(1.-smoothstep(.055,.48,Sun.y));
    bool twilight=layerOn(LAYER_ORBITAL_TWILIGHT);
    vec3 s=(twilight?passage.x<-.007:Sun.y<-.08)?-Sun:Sun;
    float ndl=sat(dot(n,s));
    float ndv=sat(dot(n,-d));
    float visibility=directVisibility(1.-ndl);
    vec3 sunlit=mix(vec3(.423,.521,.691),vec3(1.753,1.592,1.37),solar);
    sunlit=mix(sunlit,vec3(1.93,.859,.41),amber);
    sunlit*=visibility*(.36+.64*smoothstep(.0,.17,abs(Sun.y+.08)));
    if(twilight)sunlit=orbitalKey(visibility);
    vec3 base=vec3(.69,.74,.779);
    if(m==1)base=vec3(.206,.264,.345);
    if(m==2)base=vec3(.049,.071,.113);
    if(m==3)base=vec3(.874,.472,.178);
    if(m==4)base=vec3(.032,.064,.152);
    if(Lineage==PATH_INDUSTRY){
        if(m==1)base=vec3(.182,.184,.195);
        if(m==2)base=vec3(.056,.045,.047);
        if(m==3)base=vec3(.696,.382,.181);
    } else if(Lineage==PATH_SOLAR){
        if(m==0)base=vec3(.821,.782,.679);
        if(m==1)base=vec3(.337,.218,.128);
        if(m==3)base=vec3(.879,.566,.23);
    } else if(Lineage==PATH_EXPLORATION){
        if(m==0)base=vec3(.645,.725,.809);
        if(m==1)base=vec3(.111,.154,.249);
        if(m==2)base=vec3(.038,.046,.084);
        if(m==3)base=vec3(.337,.409,.526);
    }
    vec2 fw=max(vec2(.0001),fwidth(tile));
    float across=max(fw.x,fw.y);
    float fade=1.-smoothstep(.34,1.36,across);
    float pane=hash2(floor(tile)+key*23.);
    vec2 border=abs(fract(tile)-.5);
    vec3 panel=vec3(0.,0.,1.);
    float grain=.0;
    if(m<=4 && detail>.5 && across<4.68) {
        panel=plating(tile,fw,key);
        float width=clamp(log2(max(1.,across*17.7)),.0,5.);
        vec2 wear=textureLod(Field,tile*vec2(.0056,.0431)+key,width).ga;
        grain=(wear.x-.48+.64*(wear.y-.5))*(1.-smoothstep(1.16,4.68,across));
    }
    float brushed=clamp(.811+.261*key+panel.x+.106*grain+.146*(pane-.53)*fade,.26,1.42);
    base*=brushed;
    float oxide=m==2?.34:m==0?.51:m==3?.89:m==4?.04:.67;
    float rough=m==3?.247:m==4?.179:m==0?.338:m==2?.481:.367;
    rough=clamp(rough+.172*(key-.44)+.134*grain+panel.y+.067*smoothstep(1.,5.,across),.17,.74);
    vec3 reflected=reflect(d,n);
    float fresnel=pow(1.-ndv,5.);
    vec3 ground=mix(vec3(.009,.014,.023),vec3(.038,.061,.095),light);
    vec3 sky=mix(vec3(.034,.051,.086),vec3(.154,.29,.51),light);
    vec3 bounce=mix(ground,sky,sat(.47+.49*n.y));
    vec3 env=environment(reflected,rough,light,amber,ground);
    vec3 metal=mix(vec3(.041),mix(vec3(.36,.388,.439),base,.78),oxide);
    vec3 horizon=film(metal,ndv)*env*(1.-.64*rough)*panel.z;
    vec3 sunGlint=glintGGX(n,-d,s,rough,.052,metal);
    vec3 specular=horizon+sunGlint*sunlit*(.71+.29*panel.z);
    float matte=1.-.58*oxide;
    if(twilight){
        // Cut the low atmosphere's fill in the umbra, keep the reflected limb bright.
        specular+=limbReflection(reflected,n,rough,fresnel,visibility)*(.261+metal*.982)*panel.z;
        specular*=1.-.49*nightShift();
        if(Motion==6 && m==4)specular+=vec3(1.87,1.62,1.28)*passage.y*visibleDisc();
        bounce*=1.-.33*nightShift();
    }
    vec3 diffuse=base*matte*(bounce*panel.z+sunlit*(.012+.738*ndl));
    vec3 color=diffuse+specular;
    if(layerOn(LAYER_PLANET)){
        vec3 p=normalize(Planet);
        float tilt=sat(dot(n,p));
        color+=base*vec3(.067,.112,.169)*(.27+.73*night)*tilt*panel.z;
    }
    color+=vec3(.012,.007,.004)*sat(-n.y)*(.2+.8*key)*night;
    // Reflected service light falls away from the docking cylinder and the rail.
    if(Motion<=2){
        vec3 rel=eye+Observer.xyz-Dock;
        vec3 toHub=vec3(.0,-18.,0.)-rel;
        float lamp=exp2(-length(toHub)*.031);
        float facing=sat(dot(n,toHub)*inversesqrt(max(.01,dot(toHub,toHub))));
        color+=vec3(.042,.113,.176)*lamp*(.23+.77*night)*(.13+facing);
        float nearPort=exp2(-abs(length(rel.xz)-74.)*.047-abs(rel.y+4.)*.041);
        vec3 dockLight=vec3(.92,.396,.132)*nearPort*(.12+.77*facing);
        color+=(.4+.6*night)*dockLight*.19;
        color+=vec3(.049,.023,.008)*pow(sat(dot(n,vec3(-.69,-.631,.34))),4.)*night;
    }
    vec3 amberLight=vec3(.97,.466,.139);
    vec3 pearl=vec3(.352,.705,1.27);
    vec3 guide=vec3(.074,.387,.69);
    float glow=.807-.328*light;
    if(Lineage==PATH_INDUSTRY){
        pearl=vec3(1.384,.721,.274);
        guide=vec3(.507,.206,.079);
        amberLight=vec3(.937,.354,.116);
    }else if(Lineage==PATH_SOLAR){
        pearl=vec3(1.341,1.19,.881);
        guide=vec3(.657,.404,.181);
        amberLight=vec3(1.21,.533,.115);
    }else if(Lineage==PATH_EXPLORATION){
        pearl=vec3(.597,.826,1.29);
        guide=vec3(.174,.367,.634);
        amberLight=vec3(.541,.396,.729);
    }
    if(Motion>8 && Motion<13){
        vec3 relative=eye+Observer.xyz-Dock;
        vec3 inward=-relative;
        if(Lineage==PATH_INDUSTRY)inward+=vec3(clamp(relative.x,-99.,99.),-13.,0.);
        float reach=length(inward);
        float facing=sat(dot(n,inward)/max(.01,reach));
        float falloff=exp2(-reach*(Lineage==PATH_SOLAR?.014:.024));
        float charge=Feature==SKY_SMELT||Feature==SKY_CONVERGE||Feature==SKY_DEPARTURE?strength:0.;
        color+=(Lineage==PATH_INDUSTRY?amberLight:pearl)*falloff*(.019+.243*facing)*(.61+.76*charge);
        color+=base*mix(amberLight,pearl,.414)*(.025+.03*fresnel)*night;
        if(Lineage==PATH_SOLAR) {
            float backlight=.68*sq(1.-abs(n.y))+.23;
            color+=base*vec3(.115,.084,.046)*backlight*(.75+.25*night);
            color+=specular*(.24+.27*key);
        }
        float response=0.;
        if(Feature==SKY_HOMECOMING || Feature==SKY_FOUNDRY || Feature==SKY_SMELT){
            float moment=Feature==SKY_HOMECOMING?.72:Feature==SKY_SMELT?.47:.56;
            // Backlight travels out from the keystone along both armour galleries.
            float railX=abs(dot(relative,vec3(.663,.105,.736)));
            response=pulse(railX-2620.*(phaseOfEvent-moment),22.)+.49*impact(moment,.012,.041);
        }
        if(Feature==SKY_HELIX || Feature==SKY_CONVERGE || Feature==SKY_SURVEY)
            response=impact(.52,.011,.029)+.8*pulse(reach-2960.*(phaseOfEvent-.52),29.);
        if(Feature==SKY_BEACON)response=impact(.61,.013,.024);
        if(Feature==SKY_DEPARTURE)response=impact(.779,.012,.029);
        glow+=1.24*response;
        color+=mix(guide,pearl,facing)*response*(.061+.26*facing);
    }
    if(Feature==SKY_CORONATION && (Motion==0||Motion==3)){
        vec3 rail=eye+Observer.xyz;
        float front=pulse(abs(rail.x)-3370.*(phaseOfEvent-.441),113.)*strength;
        color+=pearl*front*.614;
        glow+=1.041*front;
    }
    if(twilight){
        if(m>=5)watchLights(m,pearl,guide,amberLight,glow);
        else if(Motion>=9 && Motion<=11){
            if(Motion==11)color*=1.-.199*nightShift();
            color+=localBounce(n,reflected,base,fresnel)*(1.-.64*strength);
        }
    }
    if(Lineage!=PATH_COMMON && Motion==0)glow*=.67;
    if(m==5){
        float on=step(.31,pane)*(1.-smoothstep(.261,.411,border.x))*(1.-smoothstep(.29,.43,border.y));
        float windows=mix(.261,on,fade)*(.54+.46*key);
        color=specular*.39+ground*.66+mix(pearl,amberLight,step(.52,key))*windows*glow;
    }
    if(m==6 || m==7){
        // Recessed rails have a housing. At distance, integrate their duty cycle.
        bool wide=panelSize.x>panelSize.y;
        vec2 st=wide?tile:tile.yx;
        float lengthwise=wide?fw.x:fw.y;
        float transverse=wide?fw.y:fw.x;
        float span=max(.001,min(panelSize.x,panelSize.y));
        float throat=abs(st.y/span-.5);
        float core=1.-smoothstep(.163,.354+.31*transverse/span,throat);
        float cuts=smoothstep(.027,.126,abs(fract(.128*st.x+key)-.5));
        float vanes=mix(cuts,.863,smoothstep(.4,2.61,lengthwise));
        float guideway=mix(.468,core,1.-smoothstep(.39,1.2,transverse/span));
        float activity=(.41+.36*key)*vanes*guideway;
        color=specular*.51+ground*.69+mix(guide,amberLight,float(m==7))*glow*activity;
    }
    if(m==8)color=pearl*1.12*glow;
    if(m==9){
        vec2 middle=(tile/max(vec2(.02),panelSize)-.5);
        float core=exp2(-dot(middle,middle)*19.);
        color=specular*.51+vec3(1.34,.271,.083)*glow*mix(.27,core,1.-smoothstep(.71,2.73,across));
    }
    if(m==5 && Motion==0){
        float train=fract(atan(eye.x+Observer.x,eye.z+Observer.z)*1.91-driftAt(.057));
        color+=pearl*exp2(-22.*train)*.46;
    }
    if(Motion>=16){
        if(m<=4)color+=base*vec3(.041,.071,.132)*night;
        if(Feature==SKY_HOMECOMING){
            float age=homeSeconds();
            vec3 rel=eye+Observer.xyz-Dock;
            float longAxis=dot(rel,vec3(.655,.105,.749));
            float station=abs(abs(longAxis)-63.);
            float light=impact(.72,.0015,.007)+.63*impact(.723,.001,.01);
            if(m<=4) {
                color+=amberLight*exp2(-.042*station)*(.069+.63*light)*(.075+.226*fresnel+.37*sat(-n.y));
                if(partId==0.)color+=base*vec3(.048,.061,.102)*(.4+sat(n.y));
            } else if(partId==0. && m==7) {
                float cascade=smoothstep(.0,.16,age-.007*abs(longAxis));
                color*=.62+.43*cascade+1.31*light;
            }
        }
        if(Feature==SKY_TRAIN && m>=5)color*=1.32+.82*impact(.50,.029,.037);
        if(Feature==SKY_FOUNDRY){
            float drive=impact(.56,.01,.033);
            if(m<=4)color+=amberLight*drive*(.053+.31*fresnel);
            else color*=.69+.51*smoothstep(.368,.532,phaseOfEvent)+drive;
        }
        if(Feature==SKY_VISITOR && m>=5)color*=.78+1.51*impact(.50,.018,.047);
        if(Feature==SKY_VISITOR && m<=4)color+=base*vec3(.109,.073,.044)*(.54+.61*fresnel);
        if(Feature==SKY_SERVICE && m==8)color=pearl*(1.62+1.33*impact(.64,.023,.028));
        if(Feature==SKY_ASSEMBLY && m==6)color*=.14+1.61*smoothstep(.697,.71,phaseOfEvent);
        if(Feature==SKY_CONVERGE && m==8)color*=.51+1.31*impact(.52,.018,.032);
        if(Feature==SKY_SMELT && m>=5)color*=.69+1.24*impact(.47,.014,.028);
    }
    if(Motion==13 && m>=5) {
        float t=Guard.w;
        color*=.48+1.42*smoothstep(.0,5.59,t)*(1.-smoothstep(10.7,16.,t));
    }
    if(Motion>=13 && Motion<16) {
        // Recessed lamps run along the bore, solar feathers or inner prism. The receiver
        // metal still sees sun/moon and the shorter directional event light below.
        vec3 lamp=Lineage==PATH_INDUSTRY?amberLight:pearl;
        float readiness=smoothstep(-10.,-2.,Guard.w)*(1.-smoothstep(12.,18.,Guard.w));
        if(m<=4)color+=base*(vec3(.044,.071,.114)+lamp*(.054+.133*fresnel)*readiness);
        else color*=.22+1.44*readiness;
    }
    if(SourceAxis.w>.0001){
        // The flash is an area source at the actual contact direction. It catches the
        // bevels facing the collision; the unlit side gets only attenuated deck bounce.
        vec3 incoming=SourceAxis.xyz;
        float facing=sat(dot(n,incoming));
        float back=sat(dot(d,incoming));
        float roll=sq(1.-ndv)*smoothstep(-.041,.13,dot(n,incoming))*(.21+.79*back);
        float reach=.31+.69*sq(back);
        float arc=.058+.049*sat(SourceAxis.w);
        vec3 reflectedLight=glintGGX(n,-d,incoming,rough,arc,metal);
        float highlight=exp2((sat(dot(reflected,incoming))-1.)*15.);
        float shadow=IncidentLight.a;
        vec3 source=IncidentLight.rgb*reach;
        // The local reflection precedes the diffuse planetary echo. Use the
        // same signed event time as the core and the foreground pressure sheet.
        if(Feature==SKY_NOVA) {
            float t=(phaseOfEvent-.52)*176.;
            float flash=exp2(-sq((t-.041)/(t<.041?.088:.296)));
            source+=vec3(.92,1.03,1.21)*flash*strength;
        }
        if(Feature==SKY_SHATTER) {
            float t=(phaseOfEvent-.56)*74.;
            float pulse=smoothstep(-.009,.016,t)*exp2(-sq((t-.037)/(t<.037?.066:.141)));
            source+=vec3(.72,.641,.533)*pulse*reach*strength;
        }
        if(m<=4) {
            vec3 body=base*matte*(.018+.78*facing);
            vec3 rim=reflectedLight*1.57+(.17*roll+.127*highlight*facing)*(.51+metal);
            color*=1.-shadow*vec3(.97,.921,.808);
            color+=source*(body+rim)*panel.z;
        } else if(m==5) {
            color+=source*(reflectedLight*.59+.127*highlight*facing+.17*roll);
        } else {
            color+=source*.042*facing;
        }
    }
    if(Guard.z>0. && (Motion==0 || (Motion>8 && Motion<13))) {
        // One preparatory charge, travelling in world space along the band to its emitter.
        vec3 relative=eye+Observer.xyz;
        float lane=Motion==0?relative.x/1550.:.57+(relative.y-Dock.y)/540.;
        float sweep=pulse(lane+1.2-.155*(Guard.w+16.),.084);
        vec3 signal=Lineage==PATH_INDUSTRY?amberLight:pearl;
        color+=signal*(m<5?.111:.81)*sweep*Guard.z;
    }
    if(Feature==SKY_DEPARTURE && Motion>=16){
        float z=max(gate,0.)/.0027;
        float approach=exp2(-.018*z);
        float side=sat(dot(n,foldAxis()));
        color+=vec3(.131,.31,.521)*approach*(.09+side*side+.386*fresnel);
        color+=vec3(.68,1.18,1.46)*exp2(-z*.341);
        return color;
    }
    return color+vec3(1.31,.72,.323)*exp2(-max(gate,0.)*173.);
}
// A finite photosphere illuminates the inward-facing lips. The rear structure
// remains in eclipse. Glints broaden with the angular extent of the light.
vec3 collectorAlloy(int m,vec3 d,vec3 n) {
    float age=crownSeconds();
    float sector=floor(partId*.5);
    float delay=focusDelay(sector);
    vec3 delta=Sun*SolarRange-eye;
    vec3 star=delta*inversesqrt(max(.01,dot(delta,delta)));
    float incidence=dot(n,star);
    float nl=sat(.136+.86*incidence);
    float arc=clamp(.037*SolarRange/max(1.,length(delta)),.13,.39);
    vec2 fw=max(vec2(.0002),fwidth(tile));
    float lod=max(fw.x,fw.y);
    vec3 plate=vec3(0.,0.,1.);
    if(detail>.5 && lod<4.68)plate=plating(tile,fw,key);
    float rough=m==4?.174:m==3?.259:m==0?.32:.493;
    rough=clamp(rough+.073*(key-.5)+plate.y,.133,.71);
    vec3 base=m==0?vec3(.72,.64,.54):m==1?vec3(.29,.197,.132):m==2?vec3(.056,.043,.037)
             :m==3?vec3(.82,.37,.107):m==4?vec3(.041,.056,.082):vec3(.12,.076,.046);
    float shot=age+.22*delay;
    float blaze=exp2(-sq(shot/(shot<0.?.078:.415)));
    float sweep=pulse(age+7.6-6.61*delay,.416);
    float reflected=pulse(age-.47-3.15*delay,.431);
    float power=.67*blaze+.33*sweep+.51*reflected;
    vec3 warm=vec3(1.41,.803,.361);
    vec3 albedo=base*(.76+.38*key+plate.x);
    float die=1.-abs(dot(d,n));
    vec3 env=vec3(.012,.02,.038)+vec3(.079,.12,.198)*sq(max(.0,reflect(d,n).y));
    vec3 f0=m==4?vec3(.89,.714,.499):mix(vec3(.068),base,.63);
    vec3 spec=glintGGX(n,-d,star,rough,arc,f0);
    vec3 radiance=albedo*(.024+warm*nl*(.62+.21*key))+
                  (spec*warm*(.97+power)+env*film(f0,1.-die))*plate.z;
    if(m==4) {
        // Bevelled mirror strips catching light reflected by the opposite bank.
        float slit=abs(fract(tile.x*.475)-.5);
        float ribs=mix(smoothstep(.027,.09,slit),.89,smoothstep(.31,1.32,fw.x));
        radiance+=ribs*mix(vec3(.029,.052,.106),warm,.19+.43*nl)*(.29+.513*key);
        radiance+=ribs*warm*(.12+sweep*.29+reflected*.62+blaze*1.55)*(.14+key);
    }
    if(m==7)radiance=warm*(.37+.39*key+1.71*power);
    if(m==5)radiance=vec3(.41,.17,.042)*(.376+.26*key+.69*power);
    float reach=length(delta)/SolarRange;
    float rim=exp2(-abs(reach-.126)*57.)*(.36+.64*sq(die));
    radiance+=warm*rim*(.091+power*.619);
    return min(vec3(3.2),radiance);
}

void main(){
    if(gate<0.)discard;
    if(Lighting<0){ink=vec4(0.);return;}
    int m=int(surface+.1);
    vec3 d=normalize(eye);
    if(Feature==SKY_CORONATION && Motion>=16) {
        vec3 n=normalize(normal);
        if(dot(n,d)>0.)n=-n;
        float vis=strength*smoothstep(.022,.222,Sun.y)*smoothstep(.0,.18,d.y);
        // The back half can cross the visible photosphere while its hinges
        // unfold. It should disappear behind the disc, not cut a dark slit in it.
        if(dot(eye,Sun)>SolarRange && (layerOn(LAYER_SUN) || packedSky>.5)) {
            float size=mix(.037,.027,packedSky);
            vis*=smoothstep(size-.0013,size+.0013,length(cross(d,Sun)));
        }
        vec3 surfaceColor=collectorAlloy(m,d,n);
        surfaceColor*=mix(1.,.53,packedSky);
        ink=vec4(surfaceColor*vis,vis);
        return;
    }
    float distanceToEye=length(eye);
    float extinction=exp2(-max(0.,distanceToEye-490.)*.00034);
    float thin=smoothstep(.0,.185,d.y);
    float visibility=Observer.w*thin;
    float lampPower=1.;
    if(Motion>=16)visibility*=strength;
    if(Motion>=13 && Motion<16)visibility*=Guard.z*strength;
    if((Motion<=2 && (Motion!=0||Lineage==PATH_COMMON && length(eye+Observer.xyz-Dock)<385.))
            ||(Motion>8 && Motion<13)) visibility*=PortFade;
    if(Motion==0 && Lineage!=PATH_COMMON)lampPower*=.79;
    if(Motion>=3 && Motion<=7){
        // Only one focal point: let the usual convoy recede during a scheduled visit.
        visibility*=1.-strength*(Motion==6?.45:.87);
    }
    if(Feature==SKY_SERVICE && (Motion<=2 || (Motion>8&&Motion<16)) && (Glow>0||m>=5)){
        vec3 relative=eye+Observer.xyz-Dock;
        float sector=smoothstep(.35,.72,cos(atan(relative.z,relative.x)+phaseOfEvent*4.22+1.74));
        float repair=smoothstep(.12,.29,phaseOfEvent)*(1.-smoothstep(.635,.653,phaseOfEvent));
        lampPower=1.-.73*sector*repair*strength;
    }
    if(Glow>0){
        ink=vec4(phosphor(m)*visibility*lampPower*extinction*(1.-.55*day)*(1.-.236*packedSky),0.);
        return;
    }
    vec3 n=normalize(normal);
    if(dot(d,n)>0.)n=-n;
    vec3 color=alloy(m,d,n)*lampPower;
    // Backscatter softens the day-side silhouette without making the metal translucent.
    float airMass=sat(.122+.15*day+.17*(1.-smoothstep(.0,.44,d.y))+.26*(1.-extinction));
    if(Motion>8 && (Motion<16 || Feature>=SKY_SMELT))airMass*=1.-.47*day;
    if(layerOn(LAYER_HAZE))color=mix(color,hazeSky(d),airMass*.359);
    // Pack deferred targets are linear HDR and receive night exposure and bloom afterwards.
    float gain=mix(m<5?.421:.681,.86,day);
    color*=mix(1.,gain,packedSky);
    ink=vec4(color*visibility,visibility);
}
