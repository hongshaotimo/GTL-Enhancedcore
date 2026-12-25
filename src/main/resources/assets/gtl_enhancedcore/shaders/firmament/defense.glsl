// Local coordinates are slopes from the radiant. These same anchors drive the
// solids in shipyard.vsh and the discharges in sidereal.fsh at any projection.
vec2 quarter(vec2 v){return vec2(-v.y,v.x);}
vec2 contactSite(int i){return i==0?Sites.xy:Sites.zw;}
float hitTime(int i){return i==0?Encounter.x:Encounter.y;}
float shieldLimb(float x){return -.168-x*(.31+.98*x);}
vec2 shieldWing(int i){
    float x=i==0?-.485:.127;
    return vec2(x,shieldLimb(x))+Guard.xy*.43;
}
vec2 gunTrunnion(int i){
    float entry=1.-smoothstep(-17.,-3.,Guard.w)+smoothstep(14.,24.,Guard.w);
    vec2 dock=i==0?vec2(-.453,-.295):vec2(-.158,-.336);
    return dock+Guard.xy+(i==0?vec2(-.134,-.034):vec2(.09,-.132))*entry;
}
float gunScale(int i){return i==0?.00123:.00092;}
float recoil(int i){
    float t=Guard.w-hitTime(i)+.208;
    return smoothstep(0.,.073,t)*(1.-smoothstep(.19,1.94,t))
            +.078*sin(17.5*max(0.,t-.08))*exp2(-4.*max(0.,t-.08));
}
vec2 gunLine(int i){
    vec2 dir=normalize(contactSite(i)-gunTrunnion(i));
    float slew=1.-smoothstep(-12.+float(i),-.52,Guard.w)+smoothstep(13.,19.,Guard.w);
    return turn(-.55*slew)*dir;
}
vec2 muzzle(int i){
    return gunTrunnion(i)+gunLine(i)*(67.5-18.*recoil(i))*gunScale(i);
}
vec2 projector(int i){
    float t=Guard.w;
    float angle=TAU*float(i)/3.+.26+t*.071+.23*smoothstep(3.,10.,t);
    float focus=1.-smoothstep(-14.,1.3,t)+smoothstep(13.,21.,t);
    return Encounter.zw+Guard.xy*.41+turn(-.27)*vec2(.216*cos(angle),.146*sin(angle))*(1.+.85*focus);
}

// The visual clock is in event seconds. Parent centres just touch at t = 0.
// Keep the same tangent frame for dust, the depth pass, and the flying projectiles.
uniform vec3 LeftContact, RightContact;
vec3 rockContact(int i) { return i==0?LeftContact:RightContact; }
mat2 seamBasis(){ return turn(-.285-.236*variation); }
float parentSize(int i){ return i==0?.073:.098; }
vec2 incident(int i,float t){
    float side=i==0?-1.:1.;
    float a=max(-t,0.);
    float travel=(.017*a+.082*(1.-exp2(-a*.91)))*(i==0?1.24:.76);
    return seamBasis()*(side*vec2(travel,min(a,8.)*.0017)-rockContact(i).xy*parentSize(i));
}
float entryTime(int i){return i==0?3.13:6.42;}
float flyAngle(int i,float t){
    float u=clamp(t-entryTime(i),0.,7.24);
    // Slow approach, abrupt tidal acceleration and a free tangent on escape.
    return (i==0?1.09:.75)-.205*u-.044*u*u-.67*smoothstep(3.57,5.72,u);
}
vec2 flight(int i,float t) {
    float a=flyAngle(i,t);
    float dt=t-entryTime(i);
    vec2 dir=vec2(cos(a),sin(a));
    vec2 radius=i==0?vec2(.136,.119):vec2(.189,.157);
    float pinch=1.-.213*smoothstep(1.8,4.66,dt)*(1.-smoothstep(4.66,7.24,dt));
    return Encounter.zw+radius*(pinch*dir-.842*max(0.,dt-7.24)*quarter(dir));
}
float stoneSize(int i,float t) {
    float span=Lineage==PATH_EXPLORATION?entryTime(i)+4.7:hitTime(i);
    return (i==0?.037:.043)*(.48+.52*sq(sat(t/span)));
}
vec2 falling(int i,float t){
    float side=i==0?-1.:1.;
    vec2 start=seamBasis()*vec2(side*(i==0?.062:.076),i==0?-.006:.038);
    float stop=hitTime(i);
    if(Lineage==PATH_EXPLORATION) {
        float entry=entryTime(i);
        if(t>=entry)return flight(i,t);
        float u=sat(t/entry);
        vec2 speed=(flight(i,entry+.03)-flight(i,entry))/.03;
        return mix(start,flight(i,entry),u*u*(3.-2.*u))+u*(1.-u)
                *((1.-u)*vec2(.066*side,-.028)-u*entry*speed);
    }
    float v=sat(t/stop);
    vec2 target=contactSite(i);
    if(Lineage==PATH_SOLAR) target.y+=stoneSize(i,stop)*.77;
    vec2 pos=mix(start,target,v*(.42+.58*v));
    pos+=vec2(.021*side,.036)*v*(1.-v)*4.;
    return pos;
}
float dent(float x,int index,float t){
    float age=t-hitTime(index);
    float dx=x-contactSite(index).x;
    float h=max(0.,age);
    float compression=smoothstep(-.012,.138,age)*exp2(-h*2.91);
    float rebound=cos(8.49*max(0.,h-.104)-5.93*abs(dx));
    float amplitude=(index==0?.056:.049);
    return amplitude*compression*rebound*exp2(-sq(dx/(.054+min(h,.65)*.102)));
}
float bow(float x,float t) {
    return dent(x,0,t)+(era>=5.5?dent(x,1,t):0.);
}
