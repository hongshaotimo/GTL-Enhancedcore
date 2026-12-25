#version 150
#include "shared.glsl"
in vec3 sight;
in vec2 uv;
uniform vec3 Planet;
out vec4 ink;

vec3 spectral(float h) {
    return mix(vec3(1.,.61,.29),vec3(.33,.64,1.),h)*1.21;
}
vec3 stars(vec2 p, float seed, float density, float size, float scale) {
    vec2 cell=floor(p);
    vec2 f=fract(p)-.5;
    float h=hash2(cell+seed);
    if(h>=density)return vec3(0.);
    float j=hash2(cell+seed+11.33);
    f+=.74*(vec2(j,hash2(cell+seed+15.43))-.5);
    float luminosity=.12+.88*pow(sat(1.-h/density),5.);
    float radius=.026+luminosity*.039;
    float w=max(size*radius,scale*.67);
    float r=dot(f,f);
    float s=exp2(-1.5*r/(w*w));
    if(luminosity>.82) {
        vec2 l=abs(f);
        s+=.27*exp2(-8.*min(l.x,l.y)/w)*exp2(-3.*r/(w*.76));
        s+=.09*exp2(-.16*r/(w*w));
    }
    float flicker=.941+.059*cos(angleAt(.7+j*1.89)+310.*j);
    return spectral(j)*min(1.,sq(size*radius/w))*luminosity*s*flicker;
}
vec3 galaxy(vec3 rd) {
    // A rotating inclined disc, with a warped lane of dark dust down the centre.
    vec3 p=rd;
    p.xy=turn(.46+angleAt(.00105))*p.xy;
    p.yz=turn(-.44)*p.yz;
    float latitude=p.y;
    vec2 eq=vec2(atan(p.z,p.x)/TAU,asin(clamp(p.y,-1.,1.))/PI);
    vec2 q=eq*vec2(2.,1.);
    vec2 a=textureLod(Field,q,0.).gb;
    vec2 b=textureLod(Field,q*3.+a*.084,0.).bg;
    vec2 u=textureLod(Field,q*8.+b*.038,0.).bg;
    float y=latitude+(a.x-.5)*.24+(b.x-.5)*.091;
    float band=exp2(-11.*abs(y));
    float dust=exp2(-30.*abs(y+(u.y-.5)*.07))*(.45+.65*b.y);
    float arms=band*pow(.22+.56*a.y+.45*b.x+.21*u.x,3.)*(1.-.95*dust);
    vec3 gas=mix(vec3(.065,.18,.335),vec3(.215,.073,.357),a.x);
    gas=mix(gas,vec3(.34,.16,.087),smoothstep(.56,.88,b.y)*.8);
    vec3 nebula=gas*(arms*.98+.21*band+.064*sq(a.x))+.056*band*max(0.,u.y-.32);
    vec3 ar=abs(p);
    vec2 axis=ar.z>max(ar.y,ar.x)?p.xy/ar.z:ar.y>ar.x?p.xz/ar.y:p.zy/ar.x;
    float w=max(length(dFdx(rd)),length(dFdy(rd)))/max(max(ar.x,ar.y),ar.z);
    vec3 field=stars(axis*45.,41.,.061,.895,w*45.)*2.4
              +stars(axis*117.,73.,.136,.87,w*117.)*1.0;
    if(detail>.5) field+=stars(axis*263.,16.,.118+band*.341,.79,w*263.)*(.28+band*.45);
    return (layerOn(LAYER_GALAXY)?nebula*(.731-.172*packedSky):vec3(0.))
         + (layerOn(LAYER_STARS)?field*(.824-.405*packedSky):vec3(0.));
}
vec2 tangent(vec3 p, vec3 n){
    vec3 pole=abs(n.z)<.999?vec3(0.,0.,1.):vec3(0.,1.,0.);
    vec3 x=normalize(cross(pole,n));
    return vec2(dot(x,p),dot(cross(n,x),p));
}
// The same finite sphere and plane intersections drive occlusion, limb light, city
// visibility and both kinds of shadow. Filter the sub-pixel striations analytically.
// Advection in a rotating 3D frame keeps the poles and longitude seam continuous.
// Belts have different zonal winds. An anticyclone entrains material from its rim.
vec3 stormDeck(vec3 n,vec3 pole, float tilt, float pixel,out float cities){
    vec2 plane=vec2(n.x,dot(n,vec3(0.,-pole.z,pole.y)));
    vec2 frame=turn(angleAt(.0074))*plane;
    vec3 point=vec3(frame.x,tilt,frame.y);
    vec2 xy=vec2(dot(frame,vec2(.949,-.315)),tilt-.013)*vec2(4.76,9.16);
    float front=smoothstep(.0,.72,dot(frame,vec2(.315,.949)));
    float vortex=length(xy);
    float roll=front*exp2(-sq(vortex*.719));
    vec2 jet=turn(-3.89*roll)*xy-xy;
    point.xy+=jet*vec2(.191,.106);
    float lod=clamp(log2(max(1.,pixel*117.)),.0,4.1);
    vec3 noisePos=point*vec3(.19,.612,.19)+vec3(.38,.53,.63);
    vec2 a=textureLod(Density,noisePos,lod).rg-.467;
    vec2 b=textureLod(Density,noisePos*vec3(3.7,3.35,4.2)+.216*a.x,lod+.51).gr-.477;
    vec2 c=textureLod(Density,noisePos*vec3(9.4,11.7,9.2)+.217*b.y+.119*a.y,lod+1.38).rg-.466;
    float belt=point.y+.126*a.x+.061*b.x+.026*c.x;
    float zonal=dot(frame,vec2(.16,.083))+.4*a.y;
    vec3 layers=textureLod(Field,vec2(.316+.11*zonal,.427+belt*.511),lod).gab;
    vec3 detailBand=textureLod(Field,vec2(zonal*.38+b.x*.11,belt*1.9+.14*c.y),lod+.8).abg;
    // A broad occluded bank with thin advected ice clouds, away from the poles.
    float base=sat(.53+1.51*(layers.x-.51)+.76*(layers.z-.46)+.43*(detailBand.x-.51));
    float abyss=exp2(-sq((belt+.337)*7.61))+.72*exp2(-sq((belt-.431)*9.34));
    float mist=smoothstep(.357,.811,layers.y+.18*b.x+.22*(detailBand.y-.51));
    float breakUp=1.-smoothstep(.659,.91,abs(tilt));
    vec3 ocean=mix(vec3(.029,.071,.116),vec3(.192,.385,.456),base);
    vec3 bank=mix(vec3(.122,.194,.257),vec3(.473,.593,.606),base);
    vec3 air=mix(ocean,bank,.76*exp2(-sq((belt+.098)*5.2)));
    air*=1.-.46*abyss;
    float cream=smoothstep(.628,.842,layers.x+.54*b.y-.54*a.y);
    vec3 frost=mix(vec3(.618,.701,.713),vec3(.88,.706,.499),cream*.73);
    air=mix(air,frost,mist*mix(.35,.85,breakUp));
    float cyclone=vortex+.29*a.x+.141*b.y;
    air=mix(air,vec3(.751,.71,.594),.59*front*exp2(-sq((cyclone-.804)*2.91)));
    air*=1.-front*.77*exp2(-sq(cyclone*2.63));
    float eddies=.84+.31*detailBand.z+.21*c.y+.091*c.x;
    air*=eddies;
    // Local clusters in the penumbra, filtered before becoming sub-pixel.
    cities=.0;
    if(era>=3.) {
        vec2 uv=point.xy*vec2(62.,39.)+a*.22;
        vec2 q=fract(uv)-.5;
        float seed=hash2(floor(uv));
        float w=.089+min(.34,pixel*23.);
        float pin=smoothstep(.601,.937,seed)*exp2(-dot(q,q)/sq(w));
        float settlements=smoothstep(.42,.789,layers.y)*exp2(-sq((b.y+.31*c.x)*4.71));
        cities=(pin*min(1.,sq(.117/w))+.012)*settlements*(1.-smoothstep(.74,.98,abs(tilt)));
    }
    return air;
}

float strata(float r,float width) {
    float w=max(.002,min(.12,width));
    float lod=clamp(log2(max(1.,w*419.)),.0,5.);
    vec2 noise=textureLod(Field,vec2(.86*r,.338),lod).ga;
    float gaps=smoothstep(.024,.035+w,abs(r-1.701));
    float clear=1.-.81*exp2(-sq((r-1.924)/(.009+w)))*.011/(.009+w);
    float fine=.097*cos(146.*r+.46)*exp2(-sq(w*79.))+.061*cos(298.*r)*exp2(-sq(w*173.));
    float bank=smoothstep(1.174,1.475,r)*(1.-smoothstep(1.878,2.044,r));
    float dense=smoothstep(1.374,1.464,r)*(1.-smoothstep(1.607,1.727,r));
    float mid=mix(.164,.419,smoothstep(1.194,1.422,r))+.302*dense;
    float rim=.079*pulse(r-2.093,.016+w)+.22*pulse(r-1.876,.016+w*.49);
    float depth=mid+fine+.61*(noise.x-.491)+.24*(noise.y-.476);
    return sat(bank*clear*depth*mix(.187,1.,gaps)+rim*min(1.,.018/w));
}

vec4 pelagos(vec3 d, vec3 axis,float size,float angular) {
    vec3 x=normalize(cross(axis,vec3(0.,1.,0.)));
    vec3 y=cross(x,axis);
    float forward=dot(d,axis);
    vec2 p=turn(-.353)*vec2(dot(d,x),dot(d,y))/size;
    vec3 key=vec3(turn(-.353)*vec2(dot(Sun,x),dot(Sun,y)),-dot(Sun,axis));
    float r=length(p);
    float edge=clamp(angular/size,.001,.083);
    float sphere=1.-smoothstep(1.-edge*.67,1.+edge*.67,r);
    float limb=sat(.49+.56*dot(key.xy,p));
    float rim=exp2(-abs(r-1.)*17.)*.25+exp2(-abs(r-1.)*76.)*.59;
    vec3 radiance=vec3(.195,.413,.668)*rim*(.046+.694*sq(limb));
    float opacity=0.;
    float entry=forward-size*sqrt(max(0.,1.-r*r));
    const float slope=.324;
    vec3 pole=normalize(vec3(0.,1.,slope));
    if (r<1.+edge) {
        vec3 n=normalize(vec3(p*entry,(1.-forward*entry)/size));
        float mu=dot(key,n);
        float noon=smoothstep(-.109,.176,mu);
        float tilt=dot(n,pole);
        float cities;
        vec3 band=stormDeck(n,pole,tilt,edge*(1.+.76*(1.-n.z)),cities);
        float slopeSun=dot(pole,key);
        float shade=1.;
        if(tilt*slopeSun<0. && abs(slopeSun)>.002){
            vec3 point=n-key*(tilt/slopeSun);
            shade=1.-strata(length(point),max(.023,edge))*.68;
        }
        // Atmospheric path length colours the limb and the receding terminator.
        float lit=pow(sat((mu+.034)/1.034),.872);
        float tangentPath=pow(sat(1.-n.z),2.69);
        float twilight=smoothstep(-.253,.077,mu);
        vec3 face=band*(.017+1.267*shade*lit);
        face+=vec3(.142,.301,.527)*tangentPath*(.024+1.076*twilight);
        face+=vec3(.046,.077,.119)*exp2(-abs(mu)*15.8)*(.17+.29*noon);
        face+=vec3(.696,.286,.074)*cities*(.18+.78*night)*(1.-noon);
        radiance+=(face+vec3(.002,.006,.018))*sphere;
        opacity=sphere*.949;
    }
    float planeT=1./max(.057,forward-size*p.y/slope);
    vec3 ring=vec3(p,-p.y/slope)*planeT;
    float radius=length(ring);
    if(radius>1.1 && radius<2.35){
        float dust=strata(radius,edge*(1.+1.2*abs(ring.z)));
        float behind=dot(key,ring);
        float shadow=smoothstep(.932,1.109,length(ring-min(0.,behind)*key));
        float front=mix(1.,1.-sphere,smoothstep(-.002,.002,planeT-entry));
        vec3 sediment=mix(vec3(.399,.478,.579),vec3(.871,.754,.537),smoothstep(1.44,1.94,radius));
        float local=.193+sqrt(abs(dot(pole,key)))*.821;
        vec3 deposit=sediment*mix(.091,local,shadow)*(.72+.19*sat(-ring.x));
        float transmission=dust*front*(1.-smoothstep(2.124,2.327,radius));
        radiance=mix(radiance,deposit,transmission);
        opacity=mix(opacity,1.,transmission);
    }
    return vec4(radiance*(.965-.49*day)*(1.-packedSky*(.354-.16*day)),opacity*(1.-.692*day));
}
vec3 solar(vec2 p, float scale) {
    float r=length(p)/scale;
    float angle=atan(p.y,p.x);
    float arc=textureLod(Field,vec2(angle/TAU*3.-driftAt(.004),r*.07-driftAt(.008)),0.).g;
    float surface=textureLod(Field,p*.48+driftAt(.001),0.).b;
    float sun=(1.-smoothstep(.971,1.024,r))*(4.+surface*1.7);
    float flare=.52*exp2(-max(0.,r-.91)*4.)+(arc+.28)*.35*exp2(-abs(1.-r)*2.);
    return vec3(1.18,.85,.50)*(sun+flare)+vec3(1.,.47,.16)*(.65*exp2(-.76*r));
}
vec4 moon(vec2 p){
    float r=length(p);
    vec3 hl=vec3(.21,.45,1.)*exp2(-r*1.75)*.24;
    if(r>1.04)return vec4(hl,0.);
    float phase=Drift.z*PI*.25;
    vec3 n=vec3(p,sqrt(max(0.,1.-r*r)));
    vec3 l=vec3(-sin(phase),.16,cos(phase));
    vec2 xz=n.xy*(.257+.205*(1.-n.z))+vec2(.57,.4);
    float terrain=textureLod(Field,xz,0.).a;
    float slope=textureLod(Field,xz+l.xy*.0032,0.).a-terrain;
    float land=.47+.79*terrain+.69*sq(terrain);
    float lit=smoothstep(-.07,.22,dot(n,l)-slope*.25)*(.83+.17*n.z);
    float rim=pow(1.-n.z,3.);
    vec3 moonlight=vec3(.55,.78,1.24)*(land*.62-slope*.6)*lit;
    moonlight+=vec3(.021,.044,.086)*land+vec3(.22,.5,1.)*rim*(.18+lit*.39);
    float coverage=1.-smoothstep(.977,1.008,r);
    return vec4(hl+moonlight*coverage,coverage);
}
vec4 sails(vec2 p, float amount){
    // Each tilted swarm is made of individual dark vanes and a narrow, lit collection edge.
    float radius=length(p);
    vec4 swarm=vec4(0.);
    for(int i=0;i<3;i++){
        float k=float(i);
        float tilt=.49+k*.19;
        vec2 f=turn(k*1.126+.28)*p;
        f.y*=1.83+tilt;
        float angle=atan(f.y,f.x)/TAU+.5;
        float t=angle+driftAt(.003+.0014*k)*(i==1?-1.:1.);
        float v=length(f)-.716-.113*k;
        float slots=42.+k*18.;
        float segment=t*slots;
        float panel=abs(fract(segment)-.5);
        float fade=1.-smoothstep(amount-.002,amount+.002,fract(t+k*.39));
        float foundry=step(mod(floor(segment),6.),.51);
        float width=.069+.023*foundry;
        float s=(1.-smoothstep(width-.033,width,abs(v)))*(1.-smoothstep(.33,.45,panel));
        float brace=pulse(abs(v)-width,.006);
        float wire=pulse(v-width-.032,.008)*.87+.37*pulse(v+width+.019,.005);
        float edge=pulse(panel-.31,.047)*sat(s*1.21);
        float relay=pulse(v,.032)*foundry*s;
        float glint=pow(max(0.,cos(angle*TAU*3.+k*1.17+angleAt(.48))),44.);
        vec3 panelColor=mix(vec3(.012,.031,.073),vec3(.049,.227,.428),.5+.5*sin(segment*PI*2.));
        panelColor+=glint*vec3(.6,.67,.71);
        vec3 metal=vec3(1.78,.632,.137)*(.34*brace+.72*wire+.51*edge);
        vec3 reflection=vec3(.041,.56,1.44)*relay*(.67+.33*sin(angleAt(1.)+.53*mod(floor(segment),slots)));
        float back=1.-smoothstep(.071,.27,radius);
        float trans=(1.-back*step(f.y,0.))*fade;
        float cover=max(max(s,brace*.64),wire)*trans;
        vec3 color=(s*panelColor+metal+reflection)*trans;
        swarm.rgb=swarm.rgb*(1.-cover)+color;
        swarm.a=max(swarm.a,cover);
    }
    return swarm;
}
vec4 newborn(vec3 d){
    vec3 center=normalize(vec3(-.978,.812,.55));
    float t=era<9.5?cue:1.;
    float r=length(center-d)/.036;
    vec3 u=normalize(cross(center,vec3(0,1,0)));
    vec2 p=vec2(dot(d,u),dot(d,cross(center,u)))/.036;
    float k=.043+.96*smoothstep(.24,.654,t);
    float theta=atan(p.y,p.x);
    float spin=theta/TAU;
    vec2 noise=textureLod(Field,vec2(spin*3.-driftAt(.019),(r-t)*.172-driftAt(.022)),0.).gb;
    float crest=exp2(-sq((t-.635)*11.));
    float shockRadius=21.*max(t-.615,0.);
    float surge=(1.-smoothstep(.708,.965,t))*smoothstep(.603,.687,t);
    float wave=abs(r-shockRadius*(.993+.014*noise.y));
    float shock=(pulse(wave,.047)+.33*pulse(wave,.24))*surge*(.35+noise.y);
    float rays=exp2(-abs(r-k)*3.62)*(noise.x+.08)*.92;
    float ir=exp2(-abs(r-k)*1.22)*(.31+noise.y);
    float flash=exp2(-abs(p.x)*.31-abs(p.y+p.x*.18)*39.)*sat(1.-.135*r);
    vec3 fusion=vec3(.081,.332,1.39)*(rays+ir+flash*.76+shock*1.51);
    if(t<.864){
        // The last filaments fall inward on a tilted, differentially rotating disc.
        vec2 f=turn(-.26+.51*t)*p;
        f.y*=3.42;
        float phase=atan(f.y,f.x);
        float dist=length(f);
        float depth=dist-.43-4.92*sq(1.-t);
        float material=exp2(-abs(depth)*1.98)*smoothstep(-.15,.28,depth);
        float spiral=sin(5.*phase+depth*5.-angleAt(.83));
        vec2 vapor=textureLod(Field,vec2(phase*2./TAU+dist*.086-driftAt(.068),depth*.24+spiral*.038),0.).gb;
        float disc=.43*pulse(depth,.065)+material*sq(vapor.x+.34*vapor.y)*(.91+.52*spiral);
        float collapse=smoothstep(0.,.155,t)*(1.-smoothstep(.55,.856,t));
        fusion+=mix(vec3(.232,.532,2.41),vec3(1.72,.535,.125),vapor.x)*disc*3.83*collapse;
        float jet=pulse(f.x-.012*sin(1.53*f.y),.064)*exp2(-.194*abs(f.y));
        fusion+=vec3(.16,.74,1.52)*jet*collapse*1.34;
    }
    float shell=1.-smoothstep(k-.021,k+.011,r+.032*(noise.y-.5));
    vec2 n=p/max(.01,k);
    if(r<k+.04){
        float z=sqrt(max(0.,1.-dot(n,n)));
        vec2 grid=n*(.28+.19*(1.-z));
        vec2 flow=textureLod(Field,grid*.84+driftAt(.008),0.).gb;
        vec2 fine=textureLod(Field,grid*2.64+.15*flow-driftAt(.0065),0.).gb;
        float gas=sat(.72*flow.x+.86*fine.x+.72*fine.y-.71);
        vec3 surface=mix(vec3(.032,.38,1.31),vec3(.865,1.56,3.74),gas);
        surface+=vec3(.61,.822,1.12)*z*z;
        fusion=mix(fusion,surface+vec3(.163,.546,.97)*pulse(r-k,.028),shell);
    }
    // Animated arches of magnetised plasma and a hot rim, visible after ignition.
    if(r>k-.011 && r<k+.88){
        float flame=0.;
        for(int j=0;j<3;j++){
            float i=float(j);
            float twist=theta*(3.+i)+i*10.+angleAt(.176+i*.092)+noise.x*.72;
            float width=pow(.5+.5*cos(twist),3.)*(.12+noise.y*.42);
            flame+=pulse(r-k-width,.016)*smoothstep(.0,.16,width);
        }
        fusion+=vec3(.069,.463,1.36)*flame*(.35+.58*noise.y)*smoothstep(.09,.61,t);
    }
    fusion+=crest*exp2(-r*.53)*vec3(.394,1.31,3.8);
    return vec4(fusion,shell)*smoothstep(.0,.094,t);
}
// Oblique folds of polar light. Kept to the northern side so the south port stays legible.
vec3 aurora(vec3 d){
    if(d.z>.54 || d.y<.015 || detail==0.)return vec3(0.);
    float facing=smoothstep(-.52,.52,-d.z);
    float phase=.58+.42*sin(angleAt(.013)-.8);
    float t=driftAt(.0021);
    vec2 screen=d.xz/(d.y+.12);
    vec2 v=turn(.426)*screen;
    vec3 curtain=vec3(0.);
    for(int i=0;i<3;++i){
        float k=float(i);
        vec2 point=vec2(v.x,.43*v.y)/(2.3+1.17*k)+vec2(.43*k,0.);
        float bend=textureLod(Field,point*.32+vec2(0.,driftAt(.0021*.32)),0.).g-.5;
        float wave=sin(v.x*(2.23-k*.47)+1.8*k+4.*bend-angleAt(.0021*9.));
        float arc=.34+.195*k+.085*wave+.145*bend;
        float width=.19+.13*wave;
        float y=d.y-arc;
        float folds=textureLod(Field,vec2(point.x*1.8-y*.25,k*.27+t),.12).b;
        float rays=textureLod(Field,vec2(point.x*4.-.62*y,k*.6+t),0.).b;
        float trace=.42+.66*rays+.89*folds;
        float lower=exp2(-abs(y)*31.)*(.73+.27*wave);
        float plume=exp2(-max(0.,y)*9.5)*smoothstep(-.065,.0,y);
        float phaseColor=.5-.5*cos(Drift.z*PI*.25);
        vec3 silk=mix(vec3(.016,.68,.482),vec3(.049,.32,.969),phaseColor);
        vec3 tip=mix(vec3(.245,.07,.914),vec3(.88,.119,.42),phaseColor);
        vec3 color=mix(silk,tip,sat(y*5.+.13+.31*k));
        curtain+=color*(.16*lower+.26*plume)*trace*sq(folds+.04);
    }
    return curtain*facing*(.33+.54*phase)*smoothstep(.016,.2,d.y)*(1.-smoothstep(.83,.995,d.y))*(era>9.5?.28:1.);
}
// The gate leaves a view of another spiral galaxy. Column density through its tilted
// disc, illuminated dust lanes and a warm bulge replace the permanent glowing border.
vec3 beyond(vec3 d,float angular) {
    vec3 axis=normalize(vec3(.404,.723,-1.));
    vec3 right=normalize(cross(axis,vec3(0.,1.,0.)));
    vec2 screen=vec2(dot(d,right),dot(d,cross(right,axis)))/max(.1,dot(d,axis));
    float appear=smoothstep(.015,.53,cue);
    float open=smoothstep(.08,.83,cue);
    float breathe=1.+.115*sin(PI*open);
    vec2 local=turn(-.513)*screen/(.156*breathe);
    float r0=length(local);
    if(r0>2.41)return vec3(0.);
    vec2 p=local*vec2(1.,2.061);
    float r=length(p);
    float fade=1.-smoothstep(1.32,2.39,r);
    float angle=atan(p.y,p.x);
    float spin=angle-2.47*log(.154+r)+angleAt(.0048)+1.796*(1.-open);
    vec2 flow=vec2(cos(angle),sin(angle))*r;
    vec2 core=textureLod(Field,flow*.318+vec2(.235,.417),1.05).gb-.5;
    vec2 lanes=textureLod(Field,flow*1.036+core*.174,1.311).gb;
    vec2 gas=textureLod(Field,flow*2.86+lanes*.065,1.59).bg;
    float arm=2.*spin+.221*sin(3.*angle+r*3.7)+1.021*core.x+.76*(lanes.y-.5);
    float rolling=sat(sin(arm)*.5+.5);
    float wisps=sat(cos(arm*2.+.74+core.y*3.)*.5+.5);
    float spiral=sq(rolling)*(.56+.62*wisps);
    float dust=pow(sat(.5+.5*sin(arm+.973+.32*core.x)),5.)*(.57+.49*lanes.x);
    float distanceFade=exp2(-2.57*r)*fade;
    float starsInArm=sat((.041+spiral)*(.57+gas.y)*(.48+lanes.y));
    float limit=.08+open*2.14;
    float reveal=1.-smoothstep(limit-.25,limit+.154,r);
    float centerR=length(local*vec2(1.,1.38));
    vec3 outer=mix(vec3(.072,.181,.479),vec3(.467,.69,1.15),lanes.x);
    vec3 cluster=mix(outer,vec3(.891,.342,.431),smoothstep(.54,.83,gas.x)*.86);
    vec3 scatter=cluster*(.082+starsInArm*2.13)*distanceFade;
    scatter+=vec3(.393,.154,.112)*exp2(-5.661*r);
    vec3 coreLight=vec3(1.87,1.19,.618)*exp2(-16.*centerR)+vec3(.412,.251,.114)*exp2(-5.624*centerR);
    float occult=sat((.83+.28*sin(arm))*dust)*smoothstep(.034,.217,r);
    vec3 disc=(coreLight+scatter)*(1.-occult*.84);
    vec3 field=stars(local*23.,27.2,.39,.81,angular*150.)*(.15+1.44*starsInArm);
    disc+=field*distanceFade*3.18;
    // One inside-out sweep on arrival. Only the distant galaxy remains afterwards.
    float glow=exp2(-sq((cue-.335)*7.36));
    float front=pulse(r-1.975*open,.073)*glow;
    disc+=vec3(.179,.487,1.12)*front*starsInArm*2.18;
    disc+=vec3(1.313,.882,.612)*glow*exp2(-10.4*r0);
    return disc*appear*reveal*(1.-.855*day)*(1.-.296*packedSky);
}

#include "defense.glsl"
#include "phenomena.glsl"
#include "intercept.glsl"
#include "wonders.glsl"
void main(){
    vec3 d=normalize(sight);
    float angular=max(length(dFdx(d)),length(dFdy(d)));
    // Optical depth of the column above the camera. The finite horizon term models
    // grazing rays. No camera translation, screen noise or data from world depth.
    float density=layerOn(LAYER_HAZE)?exp2(-max(0.,HeightRange.x-12.)/163.):0.;
    float elevation=max(0.,d.y);
    float column=density*inversesqrt(.088+elevation*elevation);
    float mist=1.-exp2(-column*(.287+.041*day+.222*rain));
    if (d.y<-.038){
        vec3 lower=lowSky(d,hazeSky(d),1.);
        ink=packedSky>.5?vec4(lower*.465,-1.):vec4(0.);
        return;
    }
    float starsUp=max(1.-smoothstep(-.18,.024,Sun.y),.77*smoothstep(.63,.99,SkyFront.w));
    vec3 col=vec3(0.);
    float alpha=0.;
    float towards=dot(d,Radiant);
    float showNight=smoothstep(.0,.51,starsUp)*strength;
    float packedLight=mix(1.,.46,packedSky);
    vec3 ray=d;
    float foldCover=0.;
    vec3 instrument=vec3(0.);
    vec3 fallout=vec3(0.);
    if(Feature==SKY_DEPARTURE||Feature==SKY_SURVEY||Feature==SKY_BEACON)
        instrument=aperture(d,angular,ray,foldCover);
    if (starsUp>.002) {
        if(Feature==SKY_LENS && towards>.951)ray=lensRay(d);
        if(Guard.z>0. && Lineage==PATH_EXPLORATION && towards>.86)
            ray=refractStars(d,eventPlane(d,Radiant));
        float quiet=Feature==SKY_AURORA?1.-strength:1.-strength*.73;
        if(layerOn(LAYER_GALAXY|LAYER_STARS))col=galaxy(ray)*starsUp;
        if(layerOn(LAYER_AURORA)&&quiet>.004)col+=aurora(d)*(packedSky>.5?.37:1.)*quiet*starsUp;
        if(Relic.w>.001 && dot(d,Relic.xyz)>.981)
            col+=afterimage(d,angular)*starsUp*packedLight*(1.-.86*strength);
        if(Feature==SKY_LENS && towards>.957){
            vec4 rings=lensLight(d,angular);
            alpha=rings.a*starsUp;
            col=col*(1.-alpha)+rings.rgb*starsUp*packedLight;
        }
        if(Feature==SKY_AURORA && d.y>.035 && towards>.044)
            col+=polarStorm(d,angular)*showNight*packedLight;
        if(Feature==SKY_METEORS && towards>.562)
            col+=squall(eventPlane(d,Radiant),angular)*showNight*packedLight;
        if(Feature==SKY_PULSAR && towards>.864)
            col+=lighthouse(eventPlane(d,Radiant),angular)*showNight*packedLight;
        if(Feature==SKY_SHATTER && towards>.789) {
            vec4 shards=breakup(eventPlane(d,Radiant),angular,fallout)*showNight;
            col=col*(1.-shards.a)+shards.rgb*packedLight;
            alpha=max(alpha,shards.a);
        }
        if(Feature==SKY_COMET && towards>.711)
            col+=comet(d,angular)*showNight*packedLight;
    }
    if(Feature==SKY_NOVA && towards>.924){
        vec4 burst=ejecta(eventPlane(d,Radiant),angular)*strength*mix(1.,.67,day);
        col=col*(1.-burst.a)+burst.rgb*packedLight;
        alpha=mix(alpha,1.,burst.a);
    }
    vec3 planet=normalize(Planet);
    float size=clamp(1006./length(Planet),.067,.14);
    if(layerOn(LAYER_PLANET)&&dot(d,planet)>.911){
        vec4 globe=pelagos(d,planet,size,angular);
        col=col*(1.-globe.a)+globe.rgb;
        alpha=mix(alpha,1.,globe.a);
    }
    float align=dot(d,Sun);
    vec2 radial=tangent(d,Sun);
    if(packedSky<.5){
        if(layerOn(LAYER_SUN)&&align>.70) col+=solar(radial,.037);
        if(layerOn(LAYER_MOON)&&align<-.82){
            vec4 orb=moon(radial/.056);
            col=col*(1.-orb.a)+orb.rgb;
            alpha=mix(alpha,1.,orb.a);
        }
    }
    float occult=0.;
    if(Feature==SKY_ECLIPSE && align>.958){
        vec4 eclipse=transit(radial,angular);
        col=col*(1.-eclipse.a)+eclipse.rgb*mix(1.,.38,packedSky);
        alpha=mix(alpha,1.,eclipse.a);
        occult=eclipse.a;
    }
    if(Feature==SKY_CONJUNCTION && align<-.879) {
        vec4 ice=companion(radial,angular);
        col=col*(1.-ice.a)+ice.rgb*packedLight;
        alpha=mix(alpha,1.,ice.a);
    }
    if(layerOn(LAYER_SAILS)&&era>6.5 && align>.961){
        vec4 swarm=sails(radial/.154,era>7.5?1.:.61*cue);
        if(Feature==SKY_ECLIPSE)swarm*=1.-.95*strength;
        if(Feature==SKY_CORONATION||Feature==SKY_PROMINENCE||Feature==SKY_SAIL)swarm*=1.-strength;
        col=col*(1.-swarm.a)+swarm.rgb;
        alpha=max(swarm.a,alpha);
    }
    if(Feature==SKY_PROMINENCE && align>.925) {
        vec4 eruption=prominence(radial,angular)*strength*smoothstep(.03,.24,Sun.y);
        col=col*(1.-eruption.a)+eruption.rgb*mix(1.,.54,packedSky);
        alpha=max(alpha,eruption.a);
    }
    if(Feature==SKY_CORONATION && align>.927){
        vec4 collectors=diadem(radial,angular);
        col=col*(1.-collectors.a)+collectors.rgb*mix(1.,.639,packedSky);
        alpha=max(alpha,collectors.a);
    }
    if(Feature==SKY_SAIL && align>.942){
        vec4 vanes=unfurl(radial,angular);
        col=col*(1.-vanes.a)+vanes.rgb;
        alpha=mix(alpha,1.,vanes.a);
    }
    if(layerOn(LAYER_IGNITION)&&era>8.5 && dot(d,normalize(vec3(-.978,.812,.55)))>.74){
        vec4 star=newborn(d);
        if(Feature==SKY_CORONATION){
            float conjunction=smoothstep(.679,.928,dot(Sun,normalize(vec3(-.978,.812,.55))));
            star*=1.-strength*conjunction;
        }
        col=col*(1.-star.a)+star.rgb;
        alpha=max(star.a,alpha);
    }
    if(Feature==SKY_HARVEST && towards>.962)
        col+=collect(eventPlane(d,Radiant),angular)*strength*packedLight;
    if(Feature==SKY_LAUNCH && towards>.754)
        col+=ascent(d,angular)*strength*mix(1.,.64,packedSky);
    if(Feature==SKY_REENTRY && towards>.657)
        col+=reentry(d,angular)*strength*mix(1.,.64,packedSky);
    if(layerOn(LAYER_GATE)&&era>9.5 && dot(d,normalize(vec3(.404,.723,-1.)))>.926){
        col+=beyond(d,angular)*(1.-.57*strength);
    }
    // At first launch the departing ship climbs into orbit from the southern horizon.
    if(layerOn(LAYER_SATELLITES)&&era>.5 && era<1.5 && cue<1. && d.z>.05){
        float t=cue;
        float path=atan(d.x,d.z);
        float altitude=asin(clamp(d.y,-1.,1.));
        float rise=t*t*1.35;
        float dist=altitude-rise;
        float chord=path+.035+.57*sq(altitude);
        float tail=exp2(-abs(chord)*240.)*step(dist,0.)*exp2(dist*9.);
        float head=length(vec2(chord,dist));
        float fire=exp2(-159.*head)*2.86+exp2(-abs(chord)*20.-abs(dist)*510.);
        col+=vec3(2.,.71,.125)*(tail+fire)*(1.-smoothstep(.64,.96,t));
    }
    // A darker moon reveals more of each brief meteor shower.
    float epoch=advance(1./26.,128.);
    float t=fract(epoch)*15.;
    if (layerOn(LAYER_METEORS) && t<2.76 && starsUp>.01 && strength<.98){
        vec3 r=d;
        float sector=mod(floor(epoch),128.);
        r.xz=turn(sector*2.37)*r.xz;
        bool shower=Drift.z>=3. && Drift.z<=5. && mod(sector,3.)<1.;
        if(r.z>0.)for(int j=0;j<6;j++){
            if(!shower&&j>0)break;
            float i=float(j);
            float age=t-i*.249;
            float seed=hash2(vec2(sector,i));
            float x=r.x+age-.72;
            float track=r.y-.39-.31*seed-(.343+.13*seed)*r.x;
            float fall=exp2(-abs(track)*456.)*exp2(-abs(x)*12.8)*step(0.,x);
            fall+=.61*exp2(-length(vec2(track,x))*508.);
            vec3 metal=mix(vec3(.58,.85,1.54),vec3(1.44,.69,.21),step(.82,seed));
            col+=metal*fall*starsUp*(1.-strength)*smoothstep(0.,.23,age)*(1.-smoothstep(.64,1.48,age));
        }
    }
    if(Guard.z>0. && towards>.80){
        vec4 engagement=answer(eventPlane(d,Radiant),angular,fallout)*showNight;
        col=col*(1.-engagement.a)+engagement.rgb*packedLight;
        alpha=mix(alpha,1.,engagement.a);
    }
    if(era>.5 || Feature==SKY_SHATTER){
        col=col*(1.-foldCover)+instrument*packedLight;
        alpha=mix(alpha,1.,foldCover);
        vec4 structure=textureLod(Orbit,uv,0.);
        // Small optical bloom, limited to navigation lamps and the brightest windows.
        if(detail>.5 && max(structure.a,dot(structure.rgb,vec3(.333)))>.004){
            vec2 pixel=1./vec2(textureSize(Orbit,0));
            vec4 a=textureLod(Orbit,uv+pixel*vec2(1.35,.61),0.);
            vec4 b=textureLod(Orbit,uv+pixel*vec2(-.61,1.35),0.);
            vec4 c=textureLod(Orbit,uv+pixel*vec2(-1.35,-.61),0.);
            vec4 e=textureLod(Orbit,uv+pixel*vec2(.61,-1.35),0.);
            vec4 scatter=(a+b+c+e)*.25;
            vec3 halo=max(vec3(0.),scatter.rgb-.119);
            // Premultiplied coverage and flux travel together. Do not spread the
            // silhouette into the terrain or brighten a transparent space between beams.
            structure=mix(structure,scatter,min(.157,.296*mist));
            structure.rgb+=halo*(.107*night+.19*mist);
        }
        col=col*(1.-structure.a)+structure.rgb;
        alpha=alpha*(1.-structure.a)+structure.a;
    }
    if(Feature==SKY_SHATTER)col+=fallout*packedLight*showNight;
    if(mist>.001){
        // The same coefficient attenuates emitted light and occultation: underlying
        // daylight (or the shader pack's sky) supplies the actual in-scattered colour.
        float transmission=1.-mist;
        float luminance=dot(col,vec3(.213,.715,.072));
        float bright=smoothstep(.43,2.36,luminance);
        float angularHaze=mist*(1.-.46*bright);
        vec3 tint=mix(vec3(.007,.017,.043),vec3(.085,.163,.274),day);
        float amber=dusk*sat(.35+.65*dot(d,Sun));
        tint=mix(tint,vec3(.27,.079,.035),amber*.74);
        vec3 scattered=tint*(.15+.69*alpha)*mix(1.,.36,packedSky);
        col=mix(col,vec3(luminance),angularHaze*.49)*(1.-angularHaze)+scattered*mist;
        // A true eclipse must still occult the pack's sun. Lifting its disk exposes
        // the original photosphere through the middle of the silhouette.
        alpha=mix(alpha*transmission,alpha,occult);
    }
    if(packedSky>.5){
        float through=openAir(d);
        float horizon=1.-smoothstep(-.038,.114,d.y);
        vec3 lower=lowSky(d,hazeSky(d),1.)*.465;
        col=col*through+lower*horizon;
        // Stay in the existing sky texture. Do not write to a pack's clouds, world
        // lightmap, shadow pass or auto-exposure. Its own transmittance applies next.
        if(SourceAxis.w>.0001){
            float open=through*(1.-sat(alpha));
            col+=min(airLight(d,skyLobe(d)),vec3(.31))*(.39*open);
            alpha+=.59*IncidentLight.a*open;
        }
        // A reserved second unit of alpha requests full occultation of a pack's HDR sun.
        alpha=(alpha+occult)*through-horizon;
    }
    // Prevent a non-finite colour from spreading across a bloom pyramid.
    ink=all(lessThan(abs(col),vec3(64.)))?vec4(clamp(col,0.,8.),clamp(alpha,-1.,2.)):vec4(0.);
}
