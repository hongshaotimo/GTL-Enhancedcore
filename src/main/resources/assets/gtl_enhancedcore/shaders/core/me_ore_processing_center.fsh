#version 150
uniform sampler2D Sampler0;
uniform sampler2D Sampler1;
uniform vec3 SunVS;
uniform vec3 UpVS;
uniform vec3 EastVS;
uniform vec3 AmbientRGB;
uniform vec3 DirectRGB;
uniform float Load;
uniform float Seconds;
uniform float Station;
uniform float Quality;
uniform float Actor;
in vec3 eye;
in vec3 normal;
in vec3 tint;
in vec3 local;
in vec2 milling;
flat in int kind;
out vec4 fragColor;

vec3 reflectance(vec3 r,float rough) {
    vec3 e=normalize(EastVS),u=normalize(UpVS),z=cross(e,u);
    vec2 uv=vec2(.5+atan(dot(r,z),dot(r,e))*.159155,.5+.5*dot(r,u));
    vec2 pad=vec2(.003,.013)*rough;
    // The environment is prefiltered independently of the fine milling normals.
    // A rougher surface reflects a wider cone, even at point-blank range.
    float lod=clamp(.55+rough*5.8,0.,4.);
    return textureLod(Sampler0,uv,lod).rgb*.5+.25*(textureLod(Sampler0,uv+pad,lod).rgb+textureLod(Sampler0,uv-pad,lod).rgb);
}
float hash3(vec3 p){
    p=fract(p*vec3(.1031,.11369,.13787));p+=dot(p,p.yzx+19.19);
    return fract((p.x+p.y)*p.z);
}
float noise3(vec3 q){
    vec3 p=floor(q),u=fract(q);u=u*u*(3.-2.*u);
    return mix(mix(mix(hash3(p),hash3(p+vec3(1,0,0)),u.x),
                   mix(hash3(p+vec3(0,1,0)),hash3(p+vec3(1,1,0)),u.x),u.y),
               mix(mix(hash3(p+vec3(0,0,1)),hash3(p+vec3(1,0,1)),u.x),
                   mix(hash3(p+vec3(0,1,1)),hash3(p+vec3(1,1,1)),u.x),u.y),u.z);
}
float pulse(float q){float p=fract(q);return exp(-35.*p)+.28*exp(-9.*p);}
vec4 ions(){
    float u=milling.x,d=abs(milling.y);
    if(kind==22 || kind==25) {
        float r2=dot(milling,milling);
        float star=exp(-r2*4.)+.55*exp(-57.*abs(milling.y*milling.x)-r2*3.);
        vec3 color=kind==22?mix(vec3(.07,.57,1.),vec3(.8,.97,1.),star)
                          :mix(vec3(1.,.35,.05),vec3(1.,.98,.67),star);
        return vec4(color,clamp(star*sin(3.14159*tint.r)*(.09+1.4*Load),0.,1.));
    }
    float time=Seconds;
    float f=pulse(time*1.25-u*2.5+Station*.28);
    float wave=.5+.5*cos(6.283185*(u*4.-time*.75+Station*.22));
    vec3 color=vec3(.018,.75,1.);
    if(kind==19||kind==23)color=vec3(1.,.45,.044);
    if(kind==20)color=vec3(.16,.25,1.);
    if(kind==21)color=vec3(.71,.14,1.);
    float center=exp(-d*d*77.);
    float halo=pow(max(0.,1.-d),2.)*.8;
    float hot=(.5+.38*wave+f);
    float opacity=Load;
    if(kind==23)opacity*=smoothstep(.19,.68,hot-.46);
    if(kind==24)opacity=.18+.82*Load;
    if(Station>1.5&&kind!=24&&Quality>1.5)opacity+=.028;
    vec3 rgb=mix(color,vec3(1.,.992,.972),clamp(center*hot,0.,1.));
    return vec4(rgb,clamp(opacity*(halo*(1.+f)+center*hot),0.,.98));
}
void main(){
    if(kind>=18 && kind<=25){fragColor=ions();return;}
    vec3 N=normalize(normal),V=normalize(eye),L=normalize(SunVS);
    if(dot(N,V)<0.)N=-N;
    // One tile in tool space is four blocks. The offline UVs follow each lathe or milled rail.
    vec2 uv=milling*.25+vec2(.372,.151)*float(kind);
    vec2 ux=dFdx(uv),uy=dFdy(uv);
    vec3 dx=-dFdx(eye),dy=-dFdy(eye);
    float footprint=max(length(ux),length(uy));
    vec3 plate=texture(Sampler1,uv).rgb;
    float lacquer=(kind==0||kind==2||kind==7||kind==11)?1.:0.;
    float brass=(kind==3||kind==4)?1.:0.;
    float nickel=(kind==1||kind==9)?1.:0.;
    float seal=kind==5?1.:0.;
    float bare=plate.b;
    float height=plate.r-.52;
    // Stamped seams break the long plates into serviceable lengths. Fade them before subpixel aliasing.
    float u=milling.x+float(kind)*.671;
    float span=brass>.5?2.54:3.31;
    float cut=(fract(u/span+.5)-.5)*span;
    float cutAA=max(.002,4.*footprint);
    float visible=(1.-smoothstep(.009,.026,footprint))*(Actor==0.?1.:0.);
    float seam=(1.-smoothstep(.007,.009+cutAA,abs(cut)))*visible;
    float lip=(1.-smoothstep(.002,.004+cutAA,abs(cut+.019)))*visible;
    float dust=(1.-smoothstep(.012,.124,abs(cut)))*visible;
    float patina=smoothstep(.39,.96,plate.g);
    vec3 pigment=mix(tint,vec3(.515,.512,.487),clamp(bare*(.28+lacquer*.72),0.,1.));
    pigment*=clamp(1.+height*1.26-.22*patina-.18*dust,.34,1.32);
    pigment=mix(pigment,vec3(.19,.15,.105),patina*(.067+.17*brass));
    float metal=mix(.88,.51,lacquer)*(1.-.82*seal);
    float rough=clamp(.235+.19*lacquer-.07*nickel+.085*seal+plate.g*.29-bare*.17,.155,.77);
    if(Actor==2.) {pigment=tint;rough=.21;metal=.82;seam=0.;lip=0.;}
    // Recover the tangent frame including mirrored faces. The height gradient is fixed to the part.
    vec3 T=dx*uy.y-dy*ux.y,B=dy*ux.x-dx*uy.x;
    float det=ux.x*uy.y-ux.y*uy.x;
    float stable=(1.-smoothstep(.006,.020,footprint))*(Actor==2.?0.:1.);
    if(stable>0. && abs(det)>1.e-14 && dot(T,T)>1.e-22 && dot(B,B)>1.e-22){
        T=normalize(T)*sign(det);B=normalize(B)*sign(det);
        float texel=1./1024.;
        float su=textureGrad(Sampler1,uv+vec2(texel,0.),ux,uy).r-plate.r;
        float sv=textureGrad(Sampler1,uv+vec2(0.,texel),ux,uy).r-plate.r;
        N=normalize(N-stable*(T*(su*.43+lip*.048)+B*sv*.45));
    }
    float edge=pow(1.-clamp(dot(N,V),0.,1.),3.);
    vec3 R=reflect(-V,N);
    vec3 env=reflectance(R,rough);
    float NoL=max(0.,dot(N,L));
    vec3 spec=mix(vec3(.24),pigment,metal);
    vec3 body=pigment*(AmbientRGB*(.85-.32*metal)+DirectRGB*NoL*.41);
    vec3 reflection=env*mix(spec,vec3(.90),edge)*(.97+.45*nickel+.51*edge)*(1.-rough*.83);
    vec3 h=normalize(V+L);
    vec3 glint=DirectRGB*mix(vec3(.84),pigment,.60)*pow(max(.0,dot(h,N)),mix(222.,28.,rough))*(1.-rough)*1.38;
    vec3 rgb=body+reflection*(AmbientRGB+.18*DirectRGB)+glint;
    rgb=mix(rgb,vec3(.065,.072,.08)*AmbientRGB,seam*.84);
    rgb+=lip*vec3(.23,.22,.20)*AmbientRGB;
    float along=local.y+.18*local.z+.076*abs(local.x);
    float wave=pulse(Seconds*.92-along*.064+Station*.14);
    if(Actor==2.) {
        // Refraction, metal veins and inclusions live in mineral coordinates, not screen space.
        vec3 q=local*(Station>4.5?.18:Station>3.5?.32:.62);
        float field=noise3(q*2.3+R*.71)+.48*noise3(q*5.32-R*1.1)+.2*noise3(q*13.+R);
        float fault=exp(-42.*abs(field-.85));
        float mote=pow(noise3(q*30.),15.);
        float line=exp(-28.*abs(fract(q.y*.21-Seconds*.40)-.5))*Load;
        vec3 spark=Station<3.5?vec3(1.,.37,.04):vec3(.115,.85,1.);
        float exposure=.58+.45*AmbientRGB.g+.21*Load;
        if(Station>2.5&&Station<3.5){
            rgb=rgb*(.31+field*.81)+spark*(fault*(.69+.7*Load)+line+mote*1.47);
        } else {
            vec3 gemColor=mix(tint*.34,spark,.25+.21*field);
            vec3 spectrum=mix(vec3(.12,.025,.46),gemColor,clamp(field*.72+.3*R.y,0.,1.));
            rgb=(spectrum*(.85+field*.44)+.45*reflection+glint+vec3(.4,.5,.9)*edge)*exposure;
            rgb+=(spark*.72+.28)*(mote*1.35+.27*fault+.38*line+pow(.5+.5*cos(5.*field+R.z*2.+Seconds),12.)*.28*Load);
        }
        if(kind==26||kind==17)rgb+=tint*(.65+.74*Load*wave);
    }
    vec3 peak=max(vec3(0.),rgb-.66);
    rgb=min(vec3(.66),rgb)+.34*(1.-exp(-peak/.34));
    if(kind==6||kind==8) {
        float base=Quality==0.?.23:.57;
        rgb=mix(body,tint*(base+Load*(.34+.68*wave)),.9);
        // Cast diffusing glass with a metal divider and opaque joints instead of a solid neon strip.
        float ribs=1.-smoothstep(.008,.019+cutAA,abs(fract(milling.x*2.+.5)-.5));
        float facing=clamp(dot(N,V),0.,1.);
        rgb*=.80+.18*facing+.44*height;
        rgb+=env*.13*(.3+edge)+glint*.32;
        if(Quality>0.)rgb+=vec3(.28,.51,.54)*wave*Load;
        rgb=mix(rgb,vec3(.064,.091,.108),.79*ribs*visible);
    }
    fragColor=vec4(clamp(rgb,vec3(.008),vec3(1.)),1.);
}
