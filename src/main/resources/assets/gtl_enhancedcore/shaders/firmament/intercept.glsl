flat in vec4 DebrisA, DebrisB, Emitter;
flat in vec2 Third;
// Shared tangent frame with the depth pass. The flash scatters in front of the
// rocks, the debris plume extinguishes stars behind them. Both use linear colour.
vec3 arcLight(vec2 q,vec3 color,float size) {
    float d=length(q)/size;
    return color*(1.93*exp2(-d*1.8)+.27*exp2(-.38*d))+
           vec3(1.59,1.58,1.42)*exp2(-d*d*1.36);
}
vec4 barrage(vec2 p,int i,float px,inout vec3 veil) {
    vec2 hit=contactSite(i), origin=i==0?Emitter.xy:Emitter.zw;
    vec2 delta=hit-origin;
    float age=Guard.w-hitTime(i);
    float firing=age+.208;
    if(firing< -4.3 || age>6.9)return vec4(0.);
    float gain=i==0?1.:.79;
    vec3 ignition=vec3(1.61,.61,.19), tungsten=vec3(2.03,1.74,1.38);
    float dist=length(delta);
    vec2 dir=delta/dist;
    vec2 a=p-origin;
    float x=dot(a,dir), y=dot(a,quarter(dir));
    vec3 light=vec3(0.);
    float soot=0.;
    if(dot(a,a)<.028 && firing<3.61) {
        float bang=strike(firing,.025,.038,.154);
        float load=strike(firing,-.09,1.28,1.57);
        float r=length(a);
        float exhaust=max(.0,firing);
        float throat=.004+.33*max(.0,-x);
        float plume=exp2(-sq(y/throat)-abs(x)*28.);
        float edge=1.-smoothstep(.11,.165,r);
        vec2 wind=textureLod(Field,vec2(x*3.+.91*exhaust,y*6.34),1.1).gb;
        light+=(arcLight(a,ignition,.002+.004*bang)*(.68*load+1.48*bang)
              +tungsten*exp2(-r*46.)*.71*bang)*edge;
        veil+=edge*(tungsten*.47*bang*exp2(-r*39.)+ignition*.19*load*plume*wind.y);
        float thrust=exp2(-5.*exhaust)*smoothstep(-.02,.08,firing);
        light+=edge*thrust*ignition*plume*sq(.43+wind.x)*2.11;
        // Two transient pressure lobes released by the split muzzle.
        float lobes=lineProfile(x+.24*abs(y)-.026*exhaust,.002+.015*exhaust,px);
        light+=edge*lobes*thrust*tungsten*exp2(-abs(y)*18.)*wind.y;
    }
    // The slug reaches the rock exactly when the first fracture propagates.
    if(x>-.02&&x<dist+.026&&abs(y)<.071&&firing>.0&&age<1.1) {
        float local=firing-.208*sat(x/dist);
        float pass=smoothstep(-.006,.0,local)*smoothstep(-.02,.014,x)*(1.-smoothstep(dist,dist+.026,x));
        float travel=max(0.,local);
        vec2 n=textureLod(Field,vec2(2.8*x+.11*travel,y*11.6+variation),.88).ga-.5;
        float wake=y-.047*travel*n.x;
        float sheath=lineProfile(wake,.0018+.015*travel,px);
        float rod=lineProfile(y,.00169,px);
        float bullet=exp2(-abs(local)*72.);
        float steam=exp2(-sq(wake/(.006+.032*travel)));
        light+=pass*(tungsten*rod*(.85+bullet*3.4)*exp2(-travel*24.)
                +ignition*(.53*sheath+.124*steam)*exp2(-travel*7.6)*(.83+n.y));
        veil+=tungsten*bullet*exp2(-abs(y)*171.)*.536*pass;
    }
    vec2 q=p-hit;
    float r=length(q);
    if(age>-.24 && r<.34){
        float t=max(age,0.);
        float flash=strike(age,.023,.041,.143);
        float melt=strike(age,.17,.17,.68);
        vec2 local=vec2(dot(q,dir),dot(q,quarter(dir)));
        float fade=1.-smoothstep(.241,.338,r);
        vec3 outflow=arcLight(q,tungsten,.017)*flash*2.12;
        outflow+=ignition*exp2(-r*23.)*melt*.81;
        vec2 plume=vec2(local.y*3.17,(local.x-.106*(1.-exp2(-3.11*t))-.014*t)*1.61);
        if(t>0.) {
            vec4 ash=vapourCone(plume,t*1.47,px*2.38,.417+float(i)*.27,.8);
            soot=ash.a*fade*.87;
            outflow+=ash.rgb*.74;
            vec2 cone=vec2(local.y*2.89,local.x*(local.x<.0?3.71:1.19));
            outflow+=shrapnel(cone,t*1.46,px*1.64,variation+.24,.84)*1.51;
            outflow+=bowShock(vec2(local.x*3.71,local.y*1.89),t*1.83,px*2.,tungsten*.96);
        }
        float jet=exp2(-abs(local.y)*121.-abs(local.x)*12.)*smoothstep(-.022,.02,local.x);
        veil+=fade*(tungsten*flash*exp2(-r*48.)*1.29+jet*ignition*melt*.53);
        light+=outflow*fade;
    }
    return vec4(light,soot)*gain*(1.-smoothstep(4.32,6.89,age));
}

// The limb is a moving surface shared by the solid fragments. Energy first
// bends it, then exits sideways as two grazing caustics. No screen-space grid.
vec4 shield(vec2 p,float px,inout vec3 veil) {
    float t=Guard.w;
    float x=p.x;
    float y=p.y-shieldLimb(x);
    float end=abs(x+.179);
    if(end>.446||y<-.313||y>.369)return vec4(0.);
    float stage=smoothstep(-5.2,3.2,t)*(1.-smoothstep(12.98,18.8,t));
    float sides=1.-smoothstep(.287,.339,end);
    float fade=(1.-smoothstep(.312,.444,end))*(1.-smoothstep(.215,.312,-y))*(1.-smoothstep(.249,.367,y));
    vec3 gold=vec3(1.29,.829,.36), pearl=vec3(1.52,1.437,1.18);
    vec3 amber=vec3(.662,.212,.069);
    float offset=bow(x,t);
    y+=offset;
    float reach=0.,stress=0.,focus=0.,mask=0.;
    vec3 light=vec3(0.);
    vec3 glint=vec3(0.);
    float density=strike(t,5.97,3.79,2.44);
    for(int i=0;i<2;++i){
        vec2 d=p-(i==0?Emitter.xy:Emitter.zw);
        if(dot(d,d)<.009)light+=arcLight(d,gold,.0034)*(.29+.69*stage)*stage;
        if(i==1 && era<5.5)break;
        float age=t-hitTime(i);
        float u=max(.0,age);
        vec2 q=p-contactSite(i);
        float dx=abs(q.x);
        float load=strike(age,.165,.86,2.31);
        float gain=i==0?1.:.86;
        focus+=gain*load*exp2(-dx*9.);
        if(age<-.74||age>6.71)continue;
        float flash=strike(age,.046,.066,.219)*gain;
        float grow=.014+.273*(sqrt(1.+3.89*u)-1.);
        float h=max(.0,-y);
        float rho=length(vec2(q.x,h*(2.73+h)));
        float ring=rho-grow;
        float skin=exp2(-sq(ring/(.034+.037*u)));
        float line=lineProfile(ring,.0031+.004*u,px*1.7);
        float power=load*smoothstep(-.04,.11,age)*gain;
        float secondary=lineProfile(rho-grow*.81,.006+.008*u,px*1.59);
        float edge=1.-smoothstep(.0,.012,y);
        reach+=power*(.34*skin+.76*exp2(-rho*6.61))*edge;
        stress+=power*(.94*line+.17*secondary+.41*skin)*edge;
        float travel=exp2(-abs(dx-grow)*56.-abs(y)*131.);
        glint+=pearl*travel*power*2.67;
        vec2 spot=vec2(q.x,y);
        float r=length(spot);
        if(r>.361)continue;
        float hero=1.-smoothstep(.253,.359,r);
        light+=arcLight(spot,pearl,.016)*flash*hero;
        light+=gold*.61*load*exp2(-r*27.)*hero;
        glint+=pearl*exp2(-r*55.)*flash*1.97;
        // The ablated side is swept up and out, stopping precisely on the glass.
        if(y>-.012 && u>.0) {
            float expel=.083*(1.-exp2(-2.98*u))+.029*u;
            vec2 flow=vec2(q.x*1.93,(y-expel)*2.69);
            vec4 ash=vapourCone(flow,u*1.77,px*2.21,.74+float(i)*.161,.12);
            float exitLight=smoothstep(-.012,.014,y)*hero*gain;
            light+=(ash.rgb*vec3(.64,.78,.86)+shrapnel(spot*vec2(1.36,1.69),u*1.27,px*1.5,.76,.89))*exitLight;
            mask+=ash.a*exitLight*.74;
        }
    }
    if(stage>.0001 && sides>.0){
        float facing=smoothstep(-.206,-.019,y)*(1.-smoothstep(.0,.016,y));
        float axis=x+.179;
        float rim=lineProfile(y,.00117+.0016*focus,px);
        float rim2=lineProfile(y+.0068+.048*axis*axis+.15*offset,.00092,px);
        float glass=exp2(-abs(y)*43.);
        float energy=.137+.13*density+.43*focus+.37*reach;
        vec3 fresnel=pearl*rim+gold*(.218*rim2+.21*glass);
        float transmit=.052*glass+.031*facing;
        mask+=transmit*sides*stage;
        light+=stage*sides*energy*fresnel;
        if(facing>.0 && (focus+reach)>.002){
            // Long involute bands, broken by micro-strain at the stress front.
            vec2 uv=vec2(x*(1.-.36*y),y*1.72+1.35*y*y);
            vec2 striae=textureLod(Field,uv*vec2(.66,5.1)+vec2(.19,.004*t),1.07).ga;
            float crease=uv.y+.143*sq(axis+.13)+.221*offset+.012*(striae.x-.51);
            float folded=exp2(-abs(crease+.064+.11*axis)*136.);
            float reflection=exp2(-sq((axis+.147-.12*offset-.39*y)*7.23));
            vec3 tint=mix(vec3(.198,.31,.419),gold,sat(.28+.61*reflection+.34*reach));
            float grain=sq(.19+striae.y);
            light+=sides*stage*facing*(tint*(folded*.48+.061+.124*reflection)*focus*grain
                    +pearl*stress*(.061+.55*grain)*(.21+.96*glass)+amber*.18*reach);
        }
    }
    veil+=glint*stage*fade;
    return vec4(light,min(mask,.92))*fade;
}

float wellIntensity(float t){
    return smoothstep(-3.74,5.17,t)*(1.-smoothstep(12.77,18.9,t));
}
vec3 refractStars(vec3 d,vec2 p) {
    vec2 q=p-Encounter.zw;
    float r=length(q);
    float m=Guard.z*wellIntensity(Guard.w)*(1.-smoothstep(.161,.325,r));
    if(m<.0001)return d;
    vec3 east=normalize(cross(Radiant,vec3(0.,1.,0.)));
    vec3 north=cross(east,Radiant);
    vec2 slope=p-m*(q*.0092/(.0017+r*r)+.265*quarter(q)*exp2(-9.5*r));
    return normalize(Radiant+east*slope.x+north*slope.y);
}
// A thin, oblique accretion sheet. Differential rotation shears density along
// streamlines. Receding dust is dimmer and cooler than the approaching limb.
vec3 infall(vec2 uv, float t,float px,float fold) {
    float r=length(uv);
    if(r<.064||r>.293)return vec3(0.);
    float shear=t*.83-12.4*r-3.96*log(.03+r);
    vec2 d=turn(shear)*uv/r;
    vec2 v=turn(.23*t-63.*r)*d;
    float lod=clamp(log2(max(1.,px*1608.)),.35,3.72);
    vec2 a=textureLod(Field,.093*d+vec2(.613,1.06*r),lod).ga;
    vec2 b=textureLod(Field,.216*v+vec2(.19,2.17*r),lod+.36).bg;
    float lane=r+.038*(a.x-.46)+.009*(b.x-.53);
    float body=smoothstep(.071,.098,lane)*(1.-smoothstep(.131,.267,lane));
    float lace=lineProfile(lane-.103,.0068,px)+.56*lineProfile(lane-.119,.0024,px);
    float exposure=sat(.47-.54*uv.x/r);
    vec3 light=mix(vec3(.319,.316,.401),vec3(.756,1.131,1.478),exposure);
    light=mix(light,vec3(1.71,1.61,1.43),.61*lace);
    float density=sq(.084+1.01*a.y+.86*(b.x-.421))*(.51+.93*b.y);
    return light*body*(.23+.91*exposure)*density*(.61+1.77*lace)*fold;
}
vec4 tidalWell(vec2 p,float px,inout vec3 veil) {
    float t=Guard.w;
    float appear=wellIntensity(t);
    vec2 q=p-Encounter.zw;
    float r=length(q);
    vec3 ice=vec3(.491,.832,1.22);
    vec3 sum=vec3(0.);
    for(int i=0;i<3;++i){
        vec2 delta=p-(i==0?Emitter.xy:i==1?Emitter.zw:Third);
        if(dot(delta,delta)<.0076)sum+=arcLight(delta,ice,.00278)*(.29+.58*appear);
    }
    if(appear<.0001 || r>.331)return vec4(sum,0.);
    float pull=strike(t,7.65,.62,1.4)+(era>=5.5?.71*strike(t,10.94,.66,1.41):.0);
    float fade=1.-smoothstep(.263,.328,r);
    float close=smoothstep(12.61,18.94,t);
    float focus=strike(t,14.68,.73,.81);
    float scale=.51+.49*appear+.063*pull-.19*close;
    vec2 z=turn(.296)*q/scale;
    float radius=length(z);
    float dark=1.-smoothstep(.069-px,.069+px,radius);
    float annulus=radius-.071;
    float nearLimb=sat(.55-5.7*z.x+4.1*z.y);
    float razor=lineProfile(annulus,.00112,px/scale);
    float corona=exp2(-abs(annulus)*89.);
    vec3 dust=vec3(0.);
    vec2 belt=vec2(z.x,(z.y+.022*exp2(-abs(z.x)*7.9))*5.32);
    if(abs(belt.y)<.296) {
        float front=smoothstep(.002,.021,-belt.y);
        dust+=infall(belt,t,px*3.11,.98+.71*pull)*(1.-dark*(1.-front));
    }
    // Image of the far side above the shadow, with a second attenuated image below.
    if(radius<.189){
        float magnify=exp2(-abs(z.x)*6.7);
        float projected=abs(z.y)+.052*sq(sat(abs(z.x)*7.1));
        float imageOffset=projected-.077-.004*magnify;
        vec2 farside=vec2(z.x*1.14,.109+2.87*imageOffset);
        float incidentImage=exp2(-sq(imageOffset*44.))*smoothstep(.0,.026,abs(z.y));
        float farEnergy=(z.y>.0?1.62:.58)*(1.-dark)*incidentImage*(1.-smoothstep(.141,.188,radius));
        dust+=infall(farside,-.83*t,px*2.57,farEnergy);
    }
    vec3 limb=mix(vec3(.341,.412,.681),vec3(1.41,1.51,1.58),nearLimb);
    vec3 fold=limb*(.84*razor+.21*corona)*(.19+1.13*nearLimb)*(.76+.97*pull);
    vec3 flows=vec3(0.);
    for(int i=0;i<2;++i) {
        if(i==1&&era<5.5)break;
        float dt=t-entryTime(i);
        if(dt<.0||dt>10.42)continue;
        vec2 local=q/(i==0?vec2(.136,.119):vec2(.189,.157));
        float dist=length(local);
        float track=mod(atan(local.y,local.x+1.e-7)-flyAngle(i,t)+.094,TAU)-.094;
        if(track>2.12 || dist<.5 || dist>1.39)continue;
        float u=dt-track/(.49+.14*sat(dt*.19));
        float taper=smoothstep(-.094,.27,track)*(1.-smoothstep(.72,2.11,track));
        float pinch=.213*smoothstep(1.8,4.66,u)*(1.-smoothstep(4.66,7.24,u));
        float offset=dist-1.+pinch;
        vec2 swirl=textureLod(Field,local*.29+vec2(.17,track*.18),1.17).gb;
        float heat=smoothstep(.0,3.37,u)*(1.-smoothstep(7.,10.41,dt));
        float strand=lineProfile(offset+.098*(swirl.x-.51),.028+.029*track,px*8.);
        float wake=exp2(-sq(offset*6.31))*.61;
        flows+=mix(ice,vec3(1.49,1.1,.78),swirl.y)*heat*taper*(strand+ wake)*sq(.28+swirl.y);
    }
    vec3 jet=ice*focus*exp2(-abs(z.x)*220.-abs(z.y)*13.)*smoothstep(.061,.118,abs(z.y));
    vec3 light=dust+fold+flows+jet;
    float gain=appear*fade;
    veil+=(.174*dust+.08*fold)*gain*pull;
    return vec4(sum+light*gain,dark*.978*gain);
}

vec4 answer(vec2 p,float px,inout vec3 fallout) {
    float t=Guard.w;
    vec3 veil=vec3(0.);
    vec4 result=vec4(0.);
    float gate=Guard.z*(1.-smoothstep(.571,.731,length(p)));
    if(gate<.0001)return result;
    if(Lineage==PATH_INDUSTRY){
        if(p.x>.372||p.y>.239||p.y<-.576)return result;
        result=barrage(p,0,px,veil);
        if(era>=5.5)result+=barrage(p,1,px,veil);
    } else if(Lineage==PATH_SOLAR) {
        if(p.x>.314||p.y>.235||p.y<-.56)return result;
        result=shield(p,px,veil);
    } else {
        result=tidalWell(p,px,veil);
    }
    if(t>.16)for(int i=0;i<2;i++){
        if(i==1 && era<5.5)break;
        float age=t-hitTime(i);
        bool swing=Lineage==PATH_EXPLORATION;
        float alive=smoothstep(.26,1.49,t)*(swing?1.-smoothstep(2.,5.6,t-entryTime(i)):1.-smoothstep(-.08,.0,age));
        if(alive<=0.)continue;
        vec4 body=i==0?DebrisA:DebrisB;
        vec2 d=p-body.xy;
        float r=length(d);
        if(r>.193)continue;
        float a=stoneSize(i,t);
        vec2 tangent=body.zw;
        float s=dot(d,tangent);
        float y=dot(d,quarter(tangent));
        vec2 n=textureLod(Field,vec2(s*2.41+t*.16,9.1*y+variation),1.09).ag;
        float width=a*.72+max(0.,-s)*.21;
        float tail=exp2(-sq((y+n.x*.008-.004)/(px+width))+min(0.,s)*19.)*smoothstep(.0,.037,-s);
        vec3 glow=swing?vec3(.29,.41,.61):vec3(.62,.241,.083);
        result.rgb+=glow*tail*alive*(1.-smoothstep(.113,.192,r))*sq(.28+n.y);
    }
    fallout+=veil*gate;
    return vec4(result.rgb,min(result.a,1.))*gate;
}
