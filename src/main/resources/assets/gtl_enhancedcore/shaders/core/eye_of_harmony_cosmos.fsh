#version 150
// EH-2: a bounded volume, in optical units. One world block is 1/35.5.
uniform sampler2D Sampler0; // spiral populations and dust optical depth
uniform sampler2D Sampler1; // unresolved clusters, temperature, molecular detail
uniform sampler2D Sampler2; // periodic weather, high-frequency turbulence and stellar halo
uniform float Seconds;
uniform float Drive;
uniform float Quality;
uniform float Exposure;
in vec3 work;
in vec3 ray;
uniform float OpticalSurface;
out vec4 fragColor;
const float PI=3.14159265359, TAU=6.28318530718;
float sat(float x){return clamp(x,0.,1.);}
float sq(float x){return x*x;}
mat2 rot(float a){float c=cos(a),s=sin(a);return mat2(c,s,-s,c);}
float peak(float x){return exp(-x*x);}
vec3 detail(vec2 p){return textureLod(Sampler2,p,0.).rgb;}
float hash(vec2 x){vec3 p=fract(x.xyx*.1031);p+=dot(p,p.yzx+33.33);return fract((p.x+p.y)*p.z);}
vec2 interval(vec3 p,vec3 v,float r){
 float b=dot(p,v),h=b*b-dot(p,p)+r*r;
 if(h<0.)return vec2(4.,-4.);
 h=sqrt(h);return vec2(-b-h,-b+h);
}
vec2 ll(vec3 d){return vec2(atan(d.z,d.x)/TAU,asin(clamp(d.y,-1.,1.))/PI);}
vec3 deepSky(vec3 p,vec3 dir,float lod){
 vec3 d=normalize(p*.77+dir*.23);
 vec2 u=d.xy*.65+d.z*vec2(.21,-.13);
 vec3 a=detail(u*.5);vec3 b=detail(u*.5+.021*a.xy);
 float gas=pow(sat(.27+.95*b.r-.52*a.g+.2*b.b),3.4);
 float band=peak(3.2*(d.y-.27*d.x+.27*a.g-.1));
 vec3 w=pow(abs(d),vec3(6.));w/=dot(w,vec3(1.));
 float stellar=dot(w,vec3(textureLod(Sampler2,d.zy*1.13,lod).a,textureLod(Sampler2,d.xz*1.13,lod).a,textureLod(Sampler2,d.xy*1.13,lod).a));
 vec3 halo=mix(vec3(.006,.014,.06),vec3(.077,.022,.11),a.g)*gas*(.41+band*1.4);
 vec3 tint=mix(vec3(1.,.64,.29),vec3(.36,.67,1.),b.g);
 return vec3(.00084,.0017,.0066)+halo+tint*stellar*stellar*(.58+band*.96);
}
vec3 gasWorld(vec3 p,float time){
 vec2 uv=ll(p);uv.x+=time/12.;
 float lat=uv.y;
 vec2 zone=vec2(uv.x,uv.y*3.);
 vec3 cirrus=detail(zone+.023*detail(zone*2.).xy);
 float k=lat+(.0024*sin(100.*lat)+.0012)*(.7*cirrus.z+cirrus.x-.85);
 uv.y=k;
 uv.x+=.11*sin(k*75.)+.042*sin(k*177.);
 vec2 d=uv-vec2(.17,.094);d.x=fract(d.x+.5)-.5;
 float spot=length(d*vec2(13.,19.));d=rot(3.1*peak(spot))*d;
 vec3 v=detail(d*vec2(1.,2.9)+.075*detail(d*vec2(1.,.7)).xy);
 vec3 t=detail(d*vec2(1.,4.)+.039*v.xy);
 float ripple=sin(k*749.+cirrus.b*4.+.56*sin(uv.x*TAU*6.));
 float b=sin(uv.y*139.+.52*sin(uv.y*412.)+1.4*(t.x-.5)+v.b*1.3);
 float r=sin(uv.y*43.+1.9*sin(uv.y*11.)+.22*b);
 vec3 col=mix(vec3(.14,.048,.029),vec3(.93,.71,.47),sat(.41+.39*r+.26*b+.28*v.y));
 col=mix(col,vec3(.078,.18,.24),sat(-r-b*.46-.1)*.8);
 col*=.97+.08*ripple+.074*(cirrus.r-.5);
 col=mix(col,vec3(.82,.28,.073)*(.74+.23*t.z),peak(spot*1.6));
 col+=vec3(.15,.08,.04)*peak((spot-.67)*11.)*(.18+2.*cirrus.b);
 return mix(col*(.52+.6*t.z+.24*v.r),vec3(.31,.40,.44),smoothstep(.952,.999,abs(p.y)));
}
// Dust bands are shared by the rings and the shadows they cast on the atmosphere.
float ringDust(float h,float softness){
 float taper=smoothstep(1.2,1.54,h)*(1.-smoothstep(1.91,2.14,h));
 float striae=.57+.247*sin(h*91.)+(.137*sin(h*351.)+.058*sin(h*676.))*(1.-softness);
 float gap=smoothstep(.017,.036+.02*softness,abs(h-1.81))*smoothstep(.004,.009+.012*softness,abs(h-1.99));
 return sat(taper*striae*mix(gap,1.,.57*softness));
}
vec3 planet(vec3 pos,vec3 dir,vec3 center,float rad,int kind,float t,vec3 bg, float mid, float fog, vec3 foreground){
 vec3 prev=bg;
 vec3 x=pos-center;vec2 ab=interval(x,dir,rad);
 vec3 lit=normalize(-center);float proj=clamp(-dot(x,dir),0.,2.);
 float alt=length(x+proj*dir)/rad;
 vec3 air=kind==1?vec3(.19,.58,1.):kind==0?vec3(1.,.64,.28):vec3(1.,.22,.044);
 vec3 pole=normalize(vec3(.32,.88,.34));float q=dot(pole,dir);
 float tr=-dot(pole,x)/(abs(q)<.0001?.0001:q);vec3 rr=x+tr*dir;
 float rrlen=length(rr)/rad;float occult=1.;
 if(ab.y>0. && ab.x<2.){
  vec3 n=normalize(x+dir*(ab.x>0.?ab.x:ab.y));vec3 localLight=normalize(-center-rad*n);float l=dot(n,localLight);
  float limb=pow(sat(1.-abs(dot(n,dir))),3.);
  vec3 w=n;w.xy=rot(.38)*w.xy;vec3 col;
  if(kind==0){
   vec3 equator=normalize(cross(pole,vec3(0.,0.,1.)));
   w=vec3(dot(n,equator),dot(n,pole),dot(n,cross(equator,pole)));
   col=gasWorld(w,t);
   float inc=dot(localLight,pole);
   float ds=abs(inc)>.00001?-dot(n,pole)/inc:-1.;
   float rt=length(n+ds*localLight);
   if(ds>0. && rt<2.14)occult=exp(-ringDust(rt,.91)*1.1/max(.27,abs(inc)));
  }else{
   vec2 uv=ll(w)+vec2(t/16.,0.);
   vec3 seed=detail(uv*vec2(2.,1.6));vec3 a=detail(uv*vec2(2.,1.9)+.058*seed.rg);vec3 b=detail(uv*2.+vec2(sin(TAU*t/24.)*.048,.032)+.046*a.rg);
   float land=smoothstep(.51,.56,a.r*.72+a.g*.28);
   float ice=smoothstep(.73,.96,abs(w.y)+.14*seed.b);
   float cloud=smoothstep(.51,.78,b.r*.76+b.g*.24);
   float spec=pow(sat(dot(n,normalize(lit-dir))),98.);
   col=mix(vec3(.008,.055,.179)+spec*vec3(.63,.82,1.),mix(vec3(.09,.16,.066),vec3(.46,.32,.21),a.b),land);
   col=mix(col,vec3(.91,.96,1.),max(cloud,ice));
   if(kind==2)col=vec3(.136,.092,.069)*(.63+a.g);
   if(kind==2)col+=vec3(1.,.14,.02)*peak((a.r-.55)*48.)*(.22+b.g);
  }
  bg=col*(vec3(.036,.061,.105)+vec3(1.86,1.58,1.27)*pow(sat(l),.84)*occult);
  bg+=air*(.11+1.15*sat(l+.3))*limb;
 }
 if(kind==0 && tr>0. && tr<ab.x && rrlen>1.20 && rrlen<2.14){
  float h=rrlen;
  float dust=ringDust(h,0.);
  float opacity=1.-exp(-dust*1.01/max(abs(q),.12));
  vec3 ringLight=normalize(-center-rr);
  float penumbra=length(cross(rr,ringLight))/rad;
  float shadow=dot(rr,ringLight)<0.?mix(.072,1.,smoothstep(.955,1.047,penumbra)):1.;
  vec3 ice=mix(vec3(.58,.43,.31),vec3(1.,.86,.68),smoothstep(1.25,1.68,h));
  bg=mix(bg,ice*(.23+detail(vec2(h*.194,.3)).g)*shadow,opacity);
 }
 if(alt>=1. && alt<1.28){
  vec3 n=normalize(x+proj*dir);
  bg+=air*(.054+.65*sat(dot(n,lit)+.38))*exp(-24.*(alt-1.));
 }
 if(any(notEqual(bg,prev)) && mid>0.){
  float nearHit=(ab.y>0. && ab.x<2.)?max(0.,ab.x):proj;
  if(kind==0 && tr>0. && tr<ab.x && rrlen>1.20 && rrlen<2.14)nearHit=tr;
  float haze=smoothstep(-.065,.08,nearHit-mid)*min(.37,fog*.32);
  bg=mix(bg,foreground,haze);
 }
 return bg;
}
// Resolved point spread for luminous stars. Grid cells are anchored in lens space.
vec3 giants(vec2 g,float seed,float px){
 vec2 id=floor(g);float t=hash(id+seed);if(t<.61)return vec3(0.);
 float k=hash(id*.71-seed);
 vec2 e=fract(g)-.2-.6*vec2(k,hash(id+9.21));
 float L=length(e);
 float brightness=.19+pow(t,19.)*2.8;
 float w=.008+.009*k+.010*brightness;
 float sigma=max(w,px*.5);
 float core=peak(L/sigma)*sq(w/sigma)*6.;
 float glow=.031*peak(L/(sigma*4.))+.002*peak(L/.32);
 float rays=.09*peak(min(abs(e.x),abs(e.y))/max(px*.38,.008))*peak(L/.21);
 return mix(vec3(.39,.74,1.),vec3(1.,.62,.31),k)*(core+glow+rays*pow(t,12.))*brightness;
}
vec3 cameraSpace(vec3 p,float tick){
 p.xy=rot(-.37-.075*sin(tick))*p.xy;
 p.yz=rot(.755+.145*sin(tick-.6))*p.yz;
 p.xy=rot(-.292-tick/3.)*p.xy;
 return p;
}
vec3 resolve(vec3 x){return pow(max(vec3(0.),1.-exp(-x*Exposure)),vec3(.50));}


// Hermite near-field lensed accretion. R is projected impact parameter in sky radii.
// The optical path, Doppler colour split and two image branches are artistic approximations.
vec3 hearth(vec3 sky,vec3 eye,vec3 d,float pixel,float tick,float drive,float energy){
 float z=-dot(eye,d);vec3 cp=eye+d*max(0.,z);float R=length(cp);
 if(R>.41 || z<0.)return sky;
 float horizon=.082;
 float aa=clamp(pixel,.00018,.017);
 vec3 bx=cross(d,vec3(0.,0.,1.));
 if(dot(bx,bx)<.0001)bx=vec3(1.,0.,0.);
 bx=normalize(bx);vec3 by=normalize(cross(d,bx));
 vec2 uv=vec2(dot(cp,bx),dot(cp,by));float phi=atan(uv.y,uv.x);
 float lat=abs(d.z);
 float fall=1.-smoothstep(.24,.41,R);
 // Distort far-side star fields in the same plane as the lens.
 vec2 src=uv*(1.-.0093/max(.00012,R*R));
 vec3 stars=textureLod(Sampler1,src*1.86+.5,clamp(log2(aa*2060.),0.,4.)).rgb;
 float mu=sat(.5+.5*uv.x/max(R,.001));
 vec3 amber=mix(vec3(1.01,.072,.012),vec3(1.,.621,.323),mu);
 vec3 blue=mix(vec3(.22,.35,.84),vec3(.71,.92,1.),mu);
 float edge=smoothstep(horizon-aa,horizon+aa,R);
 float rArc=R-.0924;
 // Curl the far and near images in opposite directions. The far arc is compressed above the shadow.
 float farbranch=uv.y-.0645*exp(-sq(uv.x/.121))*(1.-lat);
 float theta=atan(farbranch/(.24+.36*lat),uv.x);
 float rr=length(vec2(uv.x,farbranch/(.24+.36*lat)));
 float radial=clamp(rr,.083,.39);
 vec2 path=rot(-tick*2.-2.77*log(.019+radial))*vec2(cos(theta),sin(theta))*radial;
 vec3 n=detail(path*1.84+vec2(0.,.193));
 float q=log(radial+.042)*14.2;
 float structure=sq(.7+.53*n.r+.28*n.b)*(.86+.14*cos(q*11.+2.4*n.g+tick*3.));
 float glow=exp(-max(.0,rArc)*14.)*.36+peak(rArc/.084)*.16;
 float direct=smoothstep(.087,.113,rr)*(1.-smoothstep(.127,.313,rr))*(.58+.87*n.r);
 float thick=peak((R-.105)/(.013+aa));
 float lensed=peak((rArc+.0028*sin(4.*phi-tick*2.)+.0017*n.r)/(.0033+aa*.78));
 float secondary=peak((R-.097-.002*sq(sin(phi*3.+tick)))/(.0016+aa));
 float boost=.43+.73*pow(mu,2.05);
 vec3 flux=amber*(glow+structure*(1.12*direct+.71*thick)+lensed*5.3+secondary*1.04)*boost;
 flux+=blue*(lensed*1.31+direct*stars.r*.83+sq(stars.r)*.61*glow);
 float power=.55+.65*drive+.21*energy;
 vec3 field=sky*(1.-fall*.77)+flux*power*fall;
 vec3 dark=vec3(.00042,.0012,.0034)+vec3(.028,.008,.001)*pow(sat(R/.085),10.);
 // An approaching stream still occludes a sliver of the shadow.
 float height=(.036+.017*lat)*peak(uv.x/.104);
 float nearbranch=uv.y+height-.008;
 float shoulder=abs(uv.x)*.016+.0045+aa*.56;
 vec3 ribbonGas=detail(vec2(uv.x*.78+.038*nearbranch,nearbranch*6.)+
                vec2(.029*cos(tick*2.),.097*sin(tick)));
 float r0=(nearbranch+.0026*(ribbonGas.x-.5))/shoulder;
 float ribbon=peak(r0)*(.21+1.62*ribbonGas.g)+.242*peak(.43*r0)*ribbonGas.r;
 ribbon+=.82*peak((r0-.97)*3.)+.63*peak((r0+.79)*2.5);
 ribbon*=pow(sat(1.-abs(uv.x)/.245),1.4)*pow(1.-lat,.49);
 float corona=peak((R-.086)/(.0012+aa*.61));
 vec3 streak=mix(amber,vec3(.76,.925,1.),mu*.44)*ribbon;
 return mix(dark,field,edge)+(streak*1.81+amber*corona*1.18)*power*boost*fall;
}
// Radiative shock fronts around two bipolar winds. Geometry is evaluated in lens space;
// angular distortion and all advection close at 960 ticks. No blur or post bloom.
vec3 aurora(vec3 farp,vec3 org,vec3 d,float R,float aa,float tick,float workNow){
 vec3 col=vec3(0.);
 vec2 uv=farp.xy+.32*farp.z*vec2(.64,-.31);
 vec3 n1=detail(uv*.49+.012*vec2(cos(tick),sin(tick)));
 vec3 n2=detail(uv*.67+.081*n1.xy);
 vec3 n3=detail(uv*1.76+.031*n2.xy);
 float cover=peak((R-.73)*4.12);
 float sheet=.57*n2.r+.33*n1.g+.12*n3.g;
 float dark=smoothstep(.36,.64,sheet);
 float arc=(sheet-.55+.073*n2.b+.075*sin(farp.x*6.+farp.y*4.7));
 float shell=peak(arc/(.023+aa*1.2))*cover;
 float blue=pow(sat(.22+.82*n1.r-.19*n3.g),2.);
 float W=workNow*(.64+.36*cos(tick*2.+farp.x*2.-farp.y*3.7));
 vec3 hue=mix(vec3(1.,.054,.121),vec3(.009,.55,1.),smoothstep(-.44,.64,farp.y+.38*farp.x+n2.r-.5));
 col+=hue*(.069+.251*W)*shell*sq(n3.g+.27)*(.34+.59*n2.r);
 col+=vec3(.06,.14,.46)*blue*dark*cover*(.19+.55*W);
 col+=vec3(.52,.17,.024)*dark*cover*pow(n2.g,3.)*(.08+.41*W);
 // Sparse, narrower ionization filaments bend towards both ends of the rotation axis.
 float dist=clamp(-dot(org.xy,d.xy)/max(.0001,dot(d.xy,d.xy)),0.,2.);
 vec3 cp=org+dist*d;
 float h=abs(cp.z);float axis=length(cp.xy);
 float u=axis/(.018+h*.118);
 vec3 gas=detail(vec2(u*.113,h*.57-tick/TAU)+.083*n3.xy);
 float phase=2.*tick-h*37.+.61*gas.b;
 float bowl=1.+.32*sin(phase)+.32*(gas.r-.5);
 float braid=peak((u-bowl)*7.3)*peak((h-.41)*3.51);
 float knots=pow(.5+.5*cos(phase*.5),6.)*peak((h-.31)*4.4)*peak(u*3.3);
 col+=workNow*mix(vec3(.058,.37,1.66),vec3(.61,.9,1.33),gas.r)*(braid*.60+knots*1.94)*sq(.19+gas.g);
 return col;
}
// Accumulate in front-to-back order; the next sample must see the updated transmittance.
void integrate(vec3 q,vec4 a,vec3 fibrils,float r,float ds,float pulse,inout vec3 energy,inout vec3 trans){
 float warp=q.z+.024*sin(6.*q.x+1.)*r*r+.026*(fibrils.r-.5);
 float disc=peak(warp*26.);float cold=peak((warp+.006)*61.);
 float thin=peak((warp-.004)*47.);float thick=peak(q.z*14.);
 vec3 blue=mix(vec3(.009,.096,.91),vec3(.23,.78,1.),sat(.17+.85*fibrils.g));
 vec3 old=vec3(1.,.39,.103)*(.09+1.9*exp(-8.*r))+.10*blue;
 vec3 j=old*(a.w*thick*6.8)+blue*(a.x*disc*(13.+3.8*Drive))+
    vec3(1.,.008,.174)*a.z*thin*(21.+7.*pulse);
 float density=cold*a.y*(109.+261.*fibrils.b);
 vec3 absorb=exp(-ds*density*vec3(.68,1.12,1.57));
 energy+=ds*trans*j*sqrt(absorb)*(.56+.75*fibrils.g);
 trans*=absorb;
}
void main(){
 vec3 v=normalize(ray);vec3 p=work/35.5;
 // Only the near surface shades. A camera within the lens is handled by the back surface.
 bool inside=dot(p,v)>0.;
 if(inside)p=(work-ray)/35.5;
 float b=dot(p,v);float h2=dot(p,p)-b*b;
 if(h2>1.)discard;
 float h=sqrt(max(0.,1.-h2));
 if(!inside)p-=v*(b+h);
 float lenRay=inside?h-b:h+h;
 float f=Seconds/16.;float tick=f*TAU;
 vec3 eye=cameraSpace(p,tick);vec3 d=cameraSpace(v,tick);
 vec3 footprint=inside?p+v*lenRay:p;
 float pix=max(length(dFdx(footprint)),length(dFdy(footprint)));
 float lod=clamp(log2(max(.001,pix)*1950.),0.,6.);
 vec3 background=deepSky(p+v*lenRay,v,lod);
 vec3 horizon=normalize(p+v*lenRay);
 vec3 weights=pow(abs(horizon),vec3(8.));weights/=dot(weights,vec3(1.));
 background+=giants(horizon.xy*23.,1.3,pix*18.)*weights.z+giants(horizon.zy*23.,1.7,pix*18.)*weights.x+giants(horizon.xz*23.,9.7,pix*18.)*weights.y;
 float pulse=Drive*(.5+.5*cos(tick*2.));
 float dz=abs(d.z)<.00001?.00001:d.z;
 float mid=-eye.z/dz;float width=.155/abs(dz);
 float start=max(0.,mid-width),end=min(lenRay,mid+width);
 vec3 energy=vec3(0.);vec3 trans=vec3(1.);
 float stepCount=Quality<.5?16.:Quality<1.5?40.:80.;
 float jitter=hash(gl_FragCoord.xy)*.75+.125;
 if(start<end){
  float ds=(end-start)/stepCount;
  // Every supported budget (16, 40, 80) is even. Issue two independent texture pairs
  // before their dependent arithmetic without changing any sample or blending order.
  for(int i=0;i<int(stepCount);i+=2){
   float z0=start+(float(i+0)+jitter)*ds;
   vec3 q0=eye+z0*d;float r0=length(q0.xy);
   vec2 uv0=q0.xy*.502+.5;
   vec4 a0=textureLod(Sampler0,uv0,max(0.,lod-.48));a0*=a0;
   vec3 fibrils0=detail(q0.xy*.54+q0.z*vec2(.35,-.54));
   float z1=start+(float(i+1)+jitter)*ds;
   vec3 q1=eye+z1*d;float r1=length(q1.xy);
   vec2 uv1=q1.xy*.502+.5;
   vec4 a1=textureLod(Sampler0,uv1,max(0.,lod-.48));a1*=a1;
   vec3 fibrils1=detail(q1.xy*.54+q1.z*vec2(.35,-.54));
   integrate(q0,a0,fibrils0,r0,ds,pulse,energy,trans);
   integrate(q1,a1,fibrils1,r1,ds,pulse,energy,trans);
  }
 }
 // Discrete sharp star layers use separate intersection distances. They move relative to dusty gas.
 for(int layer=0;layer<5;layer++){
  float u=float(layer)-2.;float t=(.016*u-eye.z)/dz;
  if(t<0. || t>lenRay)continue;
  vec3 xyz=eye+t*d;vec2 uv=xyz.xy*.502+.5;
  if(length(xyz.xy)>.988)continue;
  vec3 tex=textureLod(Sampler1,uv+.0019*vec2(u*u,-u),max(lod-.7,0.)).rgb;
  vec4 s=textureLod(Sampler0,uv,lod);
  vec3 tint=mix(vec3(1.,.66,.26),vec3(.41,.72,1.),smoothstep(.25,.74,tex.g+.25*s.r));
  vec3 gain=mix(trans,vec3(1.),sat(.16-u*sign(d.z)*.15));
  energy+=gain*tint*sq(tex.r)*(.34+.24*Drive)*peak(u*1.23)*(.58+1.29*tex.b);
 }
 float R=length(p+clamp(-dot(p,v),0.,lenRay)*v);
 float heat=.74+.32*Drive+.71*pulse;
 vec3 bulge=vec3(1.,.34,.062)*(.59*exp(-R*8.)+1.3*exp(-R*21.));
 vec3 nucleus=vec3(1.,.88,.66)*(15.*exp(-R*54.)+84.*exp(-R*210.));
 float fog=.0;
 vec3 sky=background*trans+(bulge+nucleus)*heat*(.23+.77*trans)+energy*(.75+.75*Drive);
 if(mid>0. && mid<lenRay){
  vec2 pt=(eye+mid*d).xy;
  vec2 uv=pt*.502+.5;
  vec4 s=textureLod(Sampler0,uv,max(lod-.7,0.));s*=s;
  vec3 n=textureLod(Sampler1,uv,max(lod-.76,0.)).rgb;
  float tauDust=(.47+1.5*n.b)*s.y;
  fog=sat(.64*s.x+1.4*tauDust+.16*s.w+.55*exp(-R*6.));
  vec3 f=exp(-tauDust*vec3(2.9,4.75,6.2));
  vec3 sharp=s.x*vec3(.014,.36,1.21)+s.z*vec3(.94,.018,.17)*1.23;
  sky=(sky+sharp*(.58+.81*n.b)*(.66+.86*Drive))*mix(vec3(1.),f,.898);
  sky+=giants(pt*34.,23.,pix*24.)*s.r*(1.-smoothstep(.85,.99,length(pt)))*.68;
  sky+=sq(sq(n.r))*vec3(.49,.7,1.)*mix(.27,1.7,n.g);
 }
 // Bipolar gas plume, within the same finite work volume.
 float axis=clamp(-dot(eye.xy,d.xy)/max(.0001,dot(d.xy,d.xy)),0.,lenRay);
 vec3 jet=eye+axis*d;
 float radius=length(jet.xy);
 float scatter=abs(jet.z);
 float lengthFade=1.-smoothstep(.2,.83,scatter);
 vec3 gas=detail(jet.xz*vec2(.63,.23)+vec2(0.,-f*sign(jet.z)));
 float jetLum=peak(radius/(.007+scatter*.067))*lengthFade*pow(gas.g+.3,2.);
 float waveAge=fract(2.*f);
 jetLum*=.63+1.12*peak((scatter-waveAge*.94)*10.)*smoothstep(0.,.07,waveAge)*(1.-smoothstep(.88,1.,waveAge));
 sky+=Drive*vec3(.253,.707,2.4)*jetLum*(.29+1.38*pulse);
 // Two cones of ionized gas, lit from the centre. The flow is sampled in disc space.
 float throat=radius/(.017+scatter*.189);
 vec3 veil=detail(vec2(throat*.12+gas.x*.042,scatter*.48-f*2.));
 float boundary=throat+.62*(veil.r-.5)+.18*veil.g;
 float outflow=peak((boundary-.83)*3.75)*peak((scatter-.54)*3.43);
 float rimCloud=outflow*(.08+.93*pulse)*sq(veil.r+veil.b*.43)*lengthFade;
 sky+=Drive*rimCloud*vec3(.19,.38,.96);
 // Hot gas surrounding bright OB associations. Irregular shocks, no post processing.
 vec3 ext=detail((p+v*lenRay).xy*.24+.055*gas.yz);
 float clouds=pow(sat(.28+.81*ext.r+.46*ext.g-.42*ext.b),3.4)*peak((R-.71)*5.);
 vec3 hydrogen=mix(vec3(.26,.016,.056),vec3(.021,.105,.29),smoothstep(-.25,.44,jet.z));
 sky+=Drive*clouds*hydrogen*(.56+.44*pulse)*(.55+.61*ext.b);
 vec2 rel=(p+clamp(-dot(p,v),0.,lenRay)*v).xy;
 vec2 spike=rot(-.14)*rel;
 float crossLight=peak(min(abs(spike.x),abs(spike.y))*294.)*exp(-R*10.);
 sky+=pulse*vec3(1.,.62,.18)*crossLight*2.86;
 sky+=pulse*vec3(1.,.26,.062)*.064*peak(R*4.);
 sky+=Drive*vec3(.096,.194,.61)*lengthFade*peak(radius/(.036+scatter*.174))*pow(gas.x,2.);
 // A gravitational compression front crossing the dusty arms.
 float front=peak((R-.91*waveAge)*18.)*sin(waveAge*PI);
 sky+=Drive*front*(energy*.82+vec3(.012,.026,.068))*smoothstep(.08,.26,R);
 sky+=vec3(1.,.69,.33)*.135*peak(radius/(.003+.008*scatter))*lengthFade;
 if(Quality>.5)sky+=aurora(horizon,eye,d,R,pix,tick,Drive);
 sky=hearth(sky,eye,d,pix,tick,Drive,pulse);
 // Angular velocities and disjoint orbital shells. All lighting is from the nucleus.
 vec3 jove=vec3(cos(.46+tick/3.),sin(.46+tick/3.),0.);
 jove.yz=rot(-.61)*jove.yz;
 jove.xy=rot(-.29)*jove.xy;
 vec3 terra=vec3(cos(tick*2./3.+2.65),sin(tick*2./3.+2.65),0.);
 terra.yz=rot(.87)*terra.yz;terra.xy=rot(.86)*terra.xy;
 vec3 ember=vec3(cos(-tick+1.7),sin(-tick+1.7),0.);
 ember.yz=rot(-.54)*ember.yz;
 if(Quality>.5){
  // Only the diffuse dust layer can veil a foreground planet. Distant stars stay occluded.
  vec3 layer=energy*(.37+.46*Drive)+bulge*heat*(.30+.20*trans);
  vec3 worlds[3];worlds[0]=jove*.812;worlds[1]=terra*.583;worlds[2]=ember*.364;
  float sizes[3];sizes[0]=.081;sizes[1]=.052;sizes[2]=.029;
  int order[3];order[0]=0;order[1]=1;order[2]=2;
  for(int i=0;i<2;i++)for(int j=i+1;j<3;j++){
    if(dot(worlds[order[i]]-worlds[order[j]],v)<0.){
      int old=order[i];order[i]=order[j];order[j]=old;
    }
  }
  for(int i=0;i<3;i++){
    int k=order[i];
    sky=planet(p,v,worlds[k],sizes[k],k,Seconds,sky,mid,fog,layer);
  }
 }
 float mu=inside?1.:h;
 vec3 rim=mix(vec3(.078,.32,1.),vec3(1.,.51,.13),smoothstep(-.64,.84,p.x+p.y));
 sky+=rim*(.021*exp(-4.*mu)+.87*exp(-24.*mu)+.13*peak((mu-.154)*54.));
 fragColor=vec4(resolve(sky),OpticalSurface);
}
