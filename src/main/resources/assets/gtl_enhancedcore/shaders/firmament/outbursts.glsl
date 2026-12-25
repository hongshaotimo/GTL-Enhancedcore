// Local astronomical events. All motion comes from the show's own clock, so a paused
// take has a stable silhouette. No image history, screen-space noise, or extra targets.

// Track the hot head and cooling material deposited at earlier times on the same path.
vec3 fireTrail(vec2 p,float w,float lengthTail,vec3 tint,float pixel) {
    float x=max(0.,-p.x);
    float halfWidth=max(.81*pixel,w+.013*x);
    float air=exp2(-sq(p.y/(halfWidth*3.8))-x*3.5/lengthTail);
    float filament=exp2(-sq(p.y/halfWidth)-x*1.95/lengthTail);
    float boundary=1.-smoothstep(-pixel,pixel+w,p.x);
    float fade=1.-smoothstep(.56,1.,x/lengthTail);
    float beam=min(1.,w/(.72*pixel));
    return (tint*(air*.29+filament*.92)+vec3(1.13,.95,.72)*filament*exp2(-33.*x))
           *fade*boundary*beam;
}

vec3 squall(vec2 uv,float pixel) {
    vec2 p=turn(.43+variation*.49)*uv;
    float t=phaseOfEvent;
    float sec=(t-.54)*54.;
    float boom=strike(sec,.01,.083,.514);
    float r=length(p);
    vec3 cold=mix(vec3(.41,.604,.77),vec3(.401,.733,.64),variation);
    vec3 hot=mix(vec3(1.69,.612,.173),vec3(1.17,.713,.351),variation);
    vec3 color=vec3(0.);
    // The shower fans out from a vanishing point above the left horizon. Staggered
    // travel times preserve pauses. Only one bolide breaks into several pieces.
    int count=detail<.5?5:9;
    for(int i=0;i<9;i++) {
        if(i>=count)break;
        float k=float(i);
        float seed=fract(.618034*k+variation);
        float cycle=.12*t*54.+.337*k;
        float s=fract(cycle);
        float drift=fract(seed+.274*floor(cycle));
        float slide=s*(1.37+.59*seed)-.5;
        float x=slide+.29*drift-.32;
        float dy=p.y-(drift-.5)*(.72+.57*p.x)+.048*sq(p.x);
        if(abs(dy)>.048 || p.x>x+.015 || p.x<x-.39)continue;
        float streak=strike(s,.406+.096*seed,.124,.176);
        vec2 local=vec2(p.x-x,dy);
        vec3 tint=mix(cold,hot,seed*seed);
        color+=fireTrail(local,.00072+.00062*seed,.134+.184*seed,tint,pixel)*streak;
        color+=tint*exp2(-length(local)*395.)*streak*1.35;
    }
    if(abs(sec)<4.3){
        float x=.082+.255*sec+.017*sec*sec;
        vec2 q=vec2(p.x-x,p.y+.065*p.x*p.x-.017);
        float wake=max(0.,-q.x);
        vec2 air=textureLod(Field,vec2(.66*p.x,.58+.14*sec+.67*p.y),1.4).gb-.5;
        float y=q.y+wake*(.071*air.y+.012*sin(35.*p.x+3.*sec));
        float exhaust=exp2(-sq(y/(.006+.035*wake))-wake*5.7)*smoothstep(.0,.064,wake);
        color+=((cold+.36*hot)*exhaust*(.49+.45*air.x)
              +fireTrail(q,.0024,.79,hot,pixel)*1.56+jewel(q,.0034+.0018*boom,hot))*strike(sec,-.18,1.23,1.47);
        color+=hotWake(q,sec,.0038,pixel,hot*1.21,vec3(.721,.522,.394))*strike(sec,.13,1.56,1.77);
        float age=max(0.,sec+.053);
        for(int i=0;i<4;i++) {
            float k=float(i);
            float side=mod(k,2.)*2.-1.;
            float slope=side*(.019+.028*k);
            vec2 v=q+vec2(age*(.057+.029*k),age*slope+.022*age*age);
            v.y+=v.x*side*(.15+.101*k);
            float gain=smoothstep(.0,.087,age)*(1.-smoothstep(.47,1.87,age));
            color+=(fireTrail(v,.00144,.21,mix(hot,cold,.24*k),pixel)+cold*exp2(-length(v)*247.))*gain;
        }
        vec2 det=p-vec2(.082,.017);
        color+=vec3(2.31,1.62,.91)*exp2(-length(det)*31.)*boom;
        float h=max(.0,sec);
        float rr=length(det*vec2(1.,1.34));
        float vapour=exp2(-sq((rr-.012-.164*sqrt(h))/(.0037+.016*h)));
        color+=vec3(1.371,.694,.394)*vapour*boom*sq(.387+air.y)*smoothstep(.0,.07,h);
    }
    return color*(1.-smoothstep(.79,1.31,r));
}

// The jet is anchored at the pole. A moving packet re-energises the sheath
// unevenly on both sides, then rolls into a slower, broken termination shock.
vec3 lighthouse(vec2 uv,float pixel) {
    vec2 p=turn(-.41-.54*variation)*uv;
    float sec=(phaseOfEvent-.52)*66.;
    float r=length(p);
    if (r>.486)return vec3(0.);
    float flare=strike(sec,.036,.139,.577);
    float release=strike(sec,.58,.53,4.84);
    float y=abs(p.y);
    float wallTime=sec-y*(p.y>0.?2.71:4.51);
    float wave=strike(wallTime,.074,.131,.679);
    float inner=.0023+.036*y;
    float lod=clamp(log2(max(1.,pixel*734.)),.11,3.87);
    vec2 n=textureLod(Field,vec2(1.57*p.x,.84*y-.29*sec+variation),lod).ag-.49;
    vec2 grain=textureLod(Field,vec2(5.7*p.x,2.87*y-.62*sec)+.101*n,lod+1.26).gb-.46;
    float x=p.x-p.y*(.116*sin(5.*y-.34*sec)+.073*n.x+.039*grain.y);
    float distanceJet=abs(x);
    float axis=exp2(-sq(x/(.00091+.32*inner+pixel*.53))-y*8.94);
    float envelope=exp2(-sq(x/inner)-y*4.31)*sq(.77+n.y+.65*grain.x);
    float front=.132+.299*smoothstep(-.09,1.34,sec);
    float stop=1.-smoothstep(.44*front,front,y);
    vec3 gas=mix(vec3(.194,.363,.584),vec3(.297,.61,.849),variation);
    vec3 white=vec3(1.38,1.53,1.736);
    vec3 light=(gas*envelope*(.341+wave*1.58+.64*release)+white*axis*(.42+2.19*wave))*stop;
    // Slower material twists around the jets and rolls up at the ends.
    vec2 flow=vec2(x/(.21+.71*y),p.y);
    vec3 smoke=textureLod(Density,vec3(flow*.87,.069*wallTime),lod).rgr-.467;
    vec2 knots=textureLod(Density,vec3(flow*2.46+.143*smoke.xy,.108*wallTime),lod+.4).rg-.463;
    float edge=distanceJet-(.004+.161*y)*(.94+1.07*smoke.x+.33*knots.y);
    float ion=exp2(-sq(edge/(.004+.086*y)))*sq(.54+.95*smoke.y+.91*knots.x);
    float extend=1.-smoothstep(.074,.373,y);
    vec3 warm=vec3(.559,.232,.098);
    light+=mix(gas,warm,sat(.69+1.21*knots.y))*ion*(.22+.53*release+.51*wave)*extend;
    vec2 disk=p*vec2(1.,2.86+.81*variation);
    float radius=length(disk);
    if(radius<.341) {
        vec2 w=turn(-.474*sec+radius*16.)*disk/max(.004,radius);
        float taper=1.-smoothstep(.22,.337,radius);
        float stretch=clamp(log2(max(1.,pixel*(260./max(radius,.004)+3910.))),.58,5.69);
        vec2 knots=textureLod(Field,w*.194+vec2(.18,radius*1.66),stretch).ba-.472;
        vec2 a=textureLod(Field,w*.328+knots*.19+vec2(radius*2.82,.32),stretch+.37).gb-.51;
        float edge=radius+.023*knots.y+.013*a.x+.047*smoke.y;
        float shock=.051+.018*release;
        float density=sq(.47+knots.x+.84*a.y+1.03*smoke.x);
        float torus=exp2(-sq((edge-shock)*38.))*density;
        float vane=exp2(-abs(edge-shock)/(.0053+pixel*1.69))+.37*exp2(-abs(edge-.81*shock)/(.0031+pixel*1.59));
        float pressure=.049+.329*(1.-exp2(-.69*max(.0,sec)));
        float wall=exp2(-sq((edge-pressure)/.013))*smoothstep(-.07,.29,sec)*exp2(-max(.0,sec)*.726);
        vec3 shade=mix(vec3(.461,.314,.204),vec3(.53,.779,1.09),sat(.51-w.x*.34));
        light+=shade*taper*(torus*(.76+release)+(.681*vane+.931*wall)*density);
    }
    light+=jewel(p,.0022+.0021*flare,gas)*(.69+.41*release+1.31*flare);
    light+=white*exp2(-r*28.)*flare+gas*.213*exp2(-r*13.)*release;
    return light*(1.-smoothstep(.321,.486,r));
}

// Rising coronal loops remain rooted at two spots on the photosphere. The luminous
// edge of the expanding ejecta separates from those loops at maximum extension.
vec4 prominence(vec2 radial,float pixel){
    float sec=(phaseOfEvent-.49)*58.;
    vec2 p=turn(-.35-variation*1.07)*radial;
    float r=length(p);
    float burst=strike(sec,.012,.138,.87);
    float open=smoothstep(-17.,-.44,sec);
    float stretch=smoothstep(-.38,.271,sec);
    float cool=1.-smoothstep(3.,22.,sec);
    float lift=.019+.068*open+.067*stretch;
    vec3 fire=mix(vec3(1.381,.237,.041),vec3(1.62,.367,.089),variation);
    vec3 gold=vec3(2.2,1.19,.35);
    float angle=atan(p.y,p.x+1.e-7);
    float lod=clamp(log2(max(1.,pixel*611.)),.2,3.3);
    vec2 cloud=textureLod(Field,vec2(angle/PI,r*2.4-sec*.021),lod).gb;
    vec2 fine=textureLod(Field,vec2(angle*4./PI+.14*cloud.x,r*7.3-sec*.051),lod+.76).gb;
    vec2 plasma=textureLod(Density,vec3(p*3.09,sec*.053),lod).rg-.468;
    float rays=pow(sat(.59*cloud.x+.86*fine.y-.13+.47*plasma.x),2.);
    float off=abs(r-.037);
    vec3 light=fire*(.34+rays)*exp2(-off*57.)+gold*pulse(off,.0021);
    if(p.y>.002 && abs(p.x)<.246) {
        vec3 prior=light;
        float y=p.y-.026;
        float width=.024+.31*max(0.,y);
        float axis=p.x-.30*y+.13*y*sin(24.*y+sec*.48);
        for(int i=0;i<5;i++){
            if(detail<.5 && i>2)break;
            float k=float(i);
            float h=max(.015,lift*(1.-.112*k)+.007*sin(sec*.38+k*3.62));
            float x=axis/(width*(1.+.087*cos(k*3.1)))-.16*(k-1.84);
            float a=y/h;
            float line=length(vec2(x,a))-.985+.19*(fine.y-.5)+.149*plasma.x;
            float hot=exp2(-abs(line)*6.3)*(.37+.53*rays);
            float loop=pulse(line,.024+pixel/max(.032,h))*sq(.761+.91*plasma.y);
            float traveling=sq(.49+.49*sin(4.2*x+3.2*a+sec*1.6+k));
            light+=(fire*hot*.55+mix(fire,gold,traveling)*loop*(.56+traveling))*cool;
        }
        float eject=sat((sec+.45)/7.);
        float cap=length(vec2(axis*1.48,y))-(.109+.172*sqrt(eject))*(.92+.16*cloud.x);
        float arc=pulse(cap,.0019+.0039*eject)+.49*pulse(cap+.012,.009);
        float mass=smoothstep(-.45,.04,sec)*(1.-eject)*smoothstep(.03,.14,p.y);
        light+=mass*(mix(fire,gold,.316)*arc*(.29+.94*rays)+fire*burst*.788*exp2(-abs(cap)*43.));
        light+=jewel(p-vec2(.017,.048),.0023,gold)*burst*.66;
        light=mix(prior,light,smoothstep(.003,.027,p.y)*(1.-smoothstep(.19,.242,abs(p.x))));
    }
    float occult=sat(1.09*light.r);
    return vec4(light*.79,occult*.83)*smoothstep(.034,.04,r)*(1.-smoothstep(.231,.344,r));
}

// Volume of hot, crushed rock. Integrate over a bounded part of the sky in
// material coordinates; no jitter, camera-space buffers or feedback samples.
float lineProfile(float x,float width,float px){
    float w=max(width,.68*px);
    return exp2(-sq(x/w))*width/w;
}
vec3 blackBody(float k) {
    // Visible heat shifts from dull iron to orange, cream, then the white arc.
    return vec3(1.42,.226,.033)*sq(sat(k*1.31))
         + vec3(1.6,1.61,.87)*sq(sat((k-.45)*1.66))
         + vec3(1.96,2.1,2.74)*sat((k-.87)*3.21);
}
vec4 vapourCone(vec2 q,float age,float px,float salt,float split){
    if(age<0. || age>14.)return vec4(0.);
    float u=sqrt(1.+5.9*age)-1.;
    float diameter=.045+.126*u;
    vec2 plane=q/diameter;
    float r=length(plane);
    if (r>1.28)return vec4(0.);
    float fade=smoothstep(.0,.12,age)*(1.-smoothstep(4.2,13.7,age))*(1.-smoothstep(.88,1.27,r));
    float size=sat(age*.97);
    vec3 color=vec3(0.);
    float through=1.;
    float lod=clamp(log2(max(1.,px*84./diameter)),.0,3.);
    // The expanding ejecta are brightest on the inside and absorb the
    // background. The impact plane gets torn into two counter-streaming fans.
    float zExtent=sqrt(max(.0,1.7-r*r));
    float count=detail<.5?4.:detail<1.5?7.:9.;
    float dz=(1.86/count)*zExtent;
    float angle=.076*u;
    vec2 v=turn(angle)*plane;
    vec3 offset=vec3(.176+salt,.34-salt,.51+.034*u);
    vec3 swirl=textureLod(Density,vec3(.39*v,age*.027)+offset,lod).rgr-.47;
    // Once the material is optically thin, integrate the column analytically.
    // Match both representations over 1.42 seconds before retiring the volume march.
    float airy=smoothstep(2.96,4.38,age);
    vec4 cloud=vec4(0.);
    if(airy>0.){
        vec2 fine=textureLod(Density,vec3(.843*v,.11+.036*u)+offset+.13*swirl,lod+.58).rg-.45;
        float rho=r+.24*swirl.x+.167*fine.y;
        float breadth=exp2(-sq((rho-.48)*2.18));
        float vein=.44+.49*exp2(-sq((v.x+.13*swirl.y)*3.39));
        float mass=sat(.57+swirl.x+.83*fine.x+.41*fine.y);
        float mask=(.116+.71*breadth)*vein*mass*exp2(-.394*(age-4.));
        vec3 cold=vec3(.061,.056,.064)+vec3(.224,.069,.018)*exp2(-.843*(age-3.13));
        cloud=vec4(cold*mask,mask)*fade;
        if(airy>=1.)return cloud;
    }
    vec3 key=vec3(-.81,.43,.34);
    float optical=dz*(.74+.39*size)*exp2(-.38*age);
    for(int i=0;i<9;++i){
        if(float(i)>=count || through<.026)break;
        vec3 p=vec3(v,.93*zExtent-(float(i)+.5)*dz);
        vec3 samplePos=p*vec3(.41,.35,.38)+offset+.121*swirl;
        vec2 a=textureLod(Density,samplePos,lod).rg;
        vec2 b=textureLod(Density,samplePos*3.72+.137*a.x+.018*u,lod+.26).rg;
        float grit=b.y+.46*b.x+.42*a.y;
        float w=length(p+swirl*.22);
        float sheet=abs(p.x+.12*swirl.y);
        float shoulder=exp2(-sq(sheet*(2.23+split*2.77)));
        float cavity=.49+.25*size-.13*swirl.y;
        float radius=w+.53*(a.y-.5)+.21*(b.x-.44);
        float skin=exp2(-sq((radius-cavity)*5.7));
        float concentration=(.23+.75*skin+.19*shoulder)*smoothstep(.38,1.08,grit*.58+.92*a.x);
        concentration*=1.-smoothstep(.72,1.12,w);
        float tau=optical*concentration*(2.81+3.92*shoulder);
        float stepLight=1.-exp2(-tau);
        float edge=exp2(-max(.0,radius-.39)*2.95);
        float hot=(.293+1.27*edge)*(.36+.87*grit)*exp2(-age*.76);
        float overburden=sat(.47+.53*dot(p,key)+.69*(b.x-.46));
        vec3 dust=mix(vec3(.009,.012,.017),vec3(.123,.099,.068),sq(overburden))
                +vec3(.241,.072,.016)*skin*exp2(-.52*age);
        vec3 gas=blackBody(hot)*(.26+.81*skin+.59*shoulder)*(.38+.81*a.x);
        color+=through*stepLight*(dust+gas);
        through*=1.-stepLight;
    }
    return mix(vec4(color,1.-through)*fade,cloud,airy);
}

// Anisotropic, fractured edge of a pressure front. The bright rim only
// survives in the densest knots; most of the shell is optically thin.
vec3 bowShock(vec2 q, float age, float px,vec3 heat) {
    float r=length(q);
    if(age<.0 || age>3.41 || r>.68)return vec3(0.);
    float radius=.014+.29*(sqrt(1.+3.95*age)-1.);
    if(abs(r-radius)>.126)return vec3(0.);
    vec2 u=q/max(r,.0001);
    vec3 wind=textureLod(Field,.191*u+vec2(.344,variation),.84).gba;
    float streak=smoothstep(.32,.87,wind.x+.51*wind.z-.36*wind.y);
    float wall=r-radius*(.949+.106*wind.x+.033*wind.z);
    float wedge=.16+.84*sq(abs(u.y));
    float flash=exp2(-sq(wall/(.007+.028*age)))*.37;
    float ridge=lineProfile(wall,.0018+.002*age,px);
    return heat*(ridge*(.19+.91*wind.y)+flash)*streak*streak*wedge*exp2(-1.18*age)
            *(1.-smoothstep(.066,.122,abs(r-radius)))*(1.-smoothstep(.49,.68,r))*smoothstep(0.,.063,age);
}

// A continuum of small pieces projected into sectors with independent velocity,
// direction and specific heat. No lists of tiny sprites or frame-random sparks.
vec3 shrapnel(vec2 p,float age,float px,float salt,float speed) {
    float r=length(p);
    if(age<.02||age>5.28||r>.64)return vec3(0.);
    float sectors=detail<.5?51.:101.;
    float angle=(atan(p.y,p.x+1.e-7)/TAU+.5)*sectors;
    float id=floor(angle);
    vec2 seed=vec2(id,salt);
    float a=hash2(seed+.121);
    float b=hash2(seed.yx+.665);
    float c=hash2(seed+.712);
    float flight=age-(.061+.36*a);
    float range=(.059+.37*a*a+.036*c)*speed;
    float radial=range*(1.-exp2(-2.11*max(0.,flight)))+.23*age*range;
    float s=r-radial;
    float perp=(fract(angle)-mix(.21,.79,c))*r*TAU/sectors;
    float width=.00045+.00143*b*b;
    float hit=lineProfile(perp,width,px);
    float tip=lineProfile(s,.0026+.0018*b,px);
    float tail=exp2(-max(.0,-s)/(.002+.039*c*exp2(-age*.71)))*(1.-smoothstep(-.001,.002+px,s));
    float gate=smoothstep(0.,.074,flight)*smoothstep(.0,.19,fract(angle))*(1.-smoothstep(.81,1.,fract(angle)));
    vec3 tint=blackBody(.47+.53*c);
    return tint*gate*hit*(.94*tip+.76*tail)*exp2(-age*(.49+.71*a))*smoothstep(.009,.038,r)
               *(1.-smoothstep(.43,.638,r))*(1.-smoothstep(3.71,5.28,age));
}

vec4 breakup(vec2 uv,float px,out vec3 scatter) {
    scatter=vec3(0.);
    float t=(phaseOfEvent-.56)*74.;
    float r=length(uv);
    if(t< -20. || t>16. || r>.739)return vec4(0.);
    vec2 p=transpose(seamBasis())*uv;
    float age=max(.0,t);
    vec3 c=vec3(0.);
    float opacity=0.;
    // Backlit impactors intrude through their own dust stream.
    if(t<.71){
        for(int i=0;i<2;i++){
            vec2 q=transpose(seamBasis())*(uv-incident(i,t));
            float x=q.x*(i==0?-1.:1.);
            float a=parentSize(i);
            if(x< -a*1.57 || abs(q.y)>a*2.61)continue;
            vec2 n=textureLod(Field,vec2(x*.7,q.y*3.1)+vec2(t*.008,variation),.86).gb;
            float tail=exp2(-sq((q.y+.09*x*(n.x-.46))/(a+.034*x))*1.58-abs(x)*6.7);
            vec3 tint=i==0?vec3(.184,.213,.267):vec3(.224,.141,.068);
            float column=tail*sq(.33+n.y)*smoothstep(-a*1.54,.0,x);
            c+=tint*column*(.34+.19*n.x)*(1.-smoothstep(-.16,.69,t));
            opacity=max(opacity,.72*column*(1.-smoothstep(.0,.56,t)));
        }
    }
    if(t>=-.4) {
        vec2 sheet=p*vec2(1.19,.814);
        vec4 rubble=vapourCone(sheet,age,px,variation,.5);
        c=c*(1.-rubble.a)+rubble.rgb*.73;
        opacity=mix(opacity,1.,rubble.a);
        if(t>=5.28){
            float fade=1.-smoothstep(.57,.731,r);
            return vec4(c,opacity)*fade;
        }
        float flash=strike(t,.037,.051,.191);
        float sustain=strike(t,.33,.23,.98);
        vec3 hot=vec3(1.78,1.16,.646);
        vec3 peak=vec3(2.87,2.92,2.69);
        vec3 flare=(peak*flash+hot*.58*sustain)*smoothstep(-.006,.008,t);
        float jet=length(vec2(p.x*3.84,p.y));
        c+=bowShock(sheet,age,px,hot*1.17);
        vec3 fragments=shrapnel(sheet,age,px,.78+variation,1.12);
        if(detail>.5)fragments+=shrapnel(turn(.93)*sheet,age-.119,px,.16+variation,.83)*.69;
        c+=fragments*.78;
        c+=flare*(1.22*exp2(-r*22.)+.51*exp2(-jet*12.));
        float b=exp2(-r*45.);
        float plume=exp2(-jet*(21.-11.*sat(t)))*smoothstep(-.012,.072,t);
        scatter=flare*(.43*b+.33*plume+.091*exp2(-r*11.))+
                hot*.083*sustain*smoothstep(-.004,.027,t)*exp2(-abs(p.x)*98.-abs(p.y)*6.31);
        // Two hot rupture jets along the compression plane dissipate at different rates.
        float f=.08+.37*sqrt(age);
        float x=abs(p.y)/f;
        vec2 field=textureLod(Field,p*vec2(2.89,1.55)/f+vec2(.34,t*.061),.93).ga;
        float axial=exp2(-sq((p.x+.039*(field.x-.5))/(.008+.096*abs(p.y))));
        float nozzle=smoothstep(.0,.17,t)*exp2(-t*1.13)*(1.-smoothstep(.14,1.11,x));
        scatter+=hot*axial*nozzle*sq(.21+.94*field.y)*.32;
        c+=hot*axial*nozzle*sq(field.x)*1.54;
    }
    float edge=(1.-smoothstep(.57,.731,r))*smoothstep(-20.,-14.,t)*(1.-smoothstep(12.,16.,t));
    scatter*=edge;
    return vec4(c,clamp(opacity,0.,1.))*edge;
}
