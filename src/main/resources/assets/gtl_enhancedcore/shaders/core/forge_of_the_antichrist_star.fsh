#version 150
in vec3 point;
flat in vec3 camera;
flat in vec3 gaze;
uniform sampler2D Sampler0;
uniform sampler2D Sampler1;
uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform float Seconds;
uniform float Drive;
uniform float Zenith;
uniform float Strike;
uniform float Sockets;
uniform float Press;
uniform float Quality;
uniform float Heat;
uniform float Layer;
uniform float OpticalSurface;
out vec4 fragColor;
const float PI=3.14159265359;
vec2 sphere(vec3 n){
 return vec2(atan(n.z,n.x)*.159154943+.5,asin(clamp(n.y,-1.,1.))*.318309886+.5);
}
float hash(vec2 p){vec3 q=fract(vec3(p.xyx)*vec3(.1031,.11369,.13787));q+=dot(q,q.yzx+19.19);return fract((q.x+q.y)*q.z);}
vec3 flame(float h){
 vec3 c=mix(vec3(.122,.006,.004),vec3(.819,.065,.006),smoothstep(-.12,.301,h));
 c=mix(c,vec3(1.,.254,.013),smoothstep(.259,.47,h));
 c=mix(c,vec3(1.,.582,.047),smoothstep(.39,.666,h));
 c=mix(c,vec3(1.,.878,.42),smoothstep(.62,.833,h));
 c=mix(c,vec3(1.,.991,.91),smoothstep(.798,.976,h));
 return c;
}
vec3 white(float h){
 vec3 v=mix(vec3(.088,.115,.293),vec3(.039,.202,.461),smoothstep(.0,.36,h));
 v=mix(v,vec3(.322,.702,.854),smoothstep(.245,.51,h));
 v=mix(v,vec3(.981,.751,.338),smoothstep(.384,.61,h));
 return mix(v,vec3(1.,1.,.958),smoothstep(.544,.793,h));
}
vec4 surf(vec3 n,float clock,float lod){
 vec2 x=sphere(n);
 x.x+=clock+.011*sin(n.y*9.+clock*12.56637);
 vec2 c=vec2(1.,-1.);
 vec2 a=textureLod(Sampler1,x*vec2(4.,2.)+c*clock*3.,lod+.1).rb-.5;
 vec2 b=textureLod(Sampler1,x*vec2(13.,6.)-c.yx*clock*4.,lod+.8).br-.5;
 vec2 q=x+(.016*a+.004*b)*max(.0,1.-n.y*n.y);
 q.y=clamp(q.y,.001,.999);
 return textureLod(Sampler0,q,lod);
}
void depthPoint(vec3 p){
 vec4 clip=ProjMat*ModelViewMat*vec4(p,1.);
 gl_FragDepth=.5+.5*clip.z/clip.w;
}
void main(){
 if(Heat<.006)discard;
 bool ortho=ProjMat[3][3]>.5;
 vec3 ray=normalize(ortho?gaze:point-camera);
 vec3 axis=vec3(1.-.018*Press,1.-.031*Press,1.+.037*Press);
 vec3 d=normalize(ray/axis);
 vec3 c=(ortho?point:camera)/axis;
 float b=-dot(c,d);
 vec3 closest=c+d*b;
 float h=length(closest);
 float phase=Seconds/24.;
 float size=19.59*Heat;
 float live=max(Drive,Zenith);
 float power=live*.8+min(Sockets,4.)*.026;
 float gx=max(length(dFdx(closest)),length(dFdy(closest)));
 float lod=clamp(log2(max(.00001,gx*444./max(.31,size))),0.,4.);
 if(Layer<.5){
  if(h>size*1.024)discard;
  float z=sqrt(max(0.,size*size-h*h));
  vec3 x=closest-d*z;
  vec3 N=normalize(x);
  vec4 f=surf(N,phase,lod);
  float baseRadius=size*(1.+(f.r-.55)*.0155+.007*(f.g-.5)+.0018*Strike);
  if(h>baseRadius)discard;
  z=sqrt(max(.000001,baseRadius*baseRadius-h*h));
  bool inside=length(c)<baseRadius;
  if(!ortho&&!inside&&b<=0.)discard;
  x=closest+(inside?1.:-1.)*d*z;N=normalize(x);
  depthPoint(x*axis);
  float top=clamp(abs(dot(d,N)),0.,1.);
  f=surf(N,phase,lod);
  vec2 w=sphere(N);
  vec4 micro=textureLod(Sampler1,w*vec2(21.,11.)+vec2(phase*6.,phase*2.),lod+1.);
  float band=textureLod(Sampler1,w*vec2(7.,4.)+vec2(-phase*3.,phase*2.),lod).g;
  float spots=f.a*smoothstep(.22,1.,f.a);
  float t=.526+(f.r-.5)*.919+(f.g-.5)*.36+(micro.b-.5)*.257+.072*(band-.5)-spots*.325;
  t-=.187*pow(1.-top,1.5);
  t+=.024*Strike+.043*f.b+.018*power-.023*Zenith;
  vec3 hot=mix(flame(t),white(t),Zenith);
  float shell=pow(f.b,1.62);
  float pool=smoothstep(.579,.766,f.r*.65+f.g*.35+.149*micro.r);
  float crust=.54*f.r+.18*micro.r+.22*band;
  vec3 cool=mix(vec3(.032,.011,.012),vec3(.239,.069,.027),pow(crust,1.6));
  cool+=vec3(.83,.112,.014)*pool*.6;
  cool=mix(cool,flame(.323+.57*shell+.086*micro.g),smoothstep(.058,.583,shell+.088*pool));
  cool+=vec3(.578,.104,.009)*pow(1.-top,3.5);
  vec3 fire=mix(cool,hot,live);
  float rim=pow(1.-top,6.);
  fire+=mix(vec3(1.,.337,.056),vec3(.629,.886,1.),Zenith)*rim*(.331+.436*power);
  // Local compression seams illuminate the four actual jaw contacts.
  float seam=pow(max(abs(N.x),abs(N.y)),27.);
  fire+=vec3(.6,.328,.121)*seam*(.235*Press+.89*Strike);
  fragColor=vec4(fire,OpticalSurface);
 }else{
  float reach=size*(1.28+.21*power+.134*Strike);
  if(h>reach||h<size*.975)discard;
  float z=sqrt(max(0.,reach*reach-h*h));
  float optical=0.;
  float rim=0.;
  float nearSpace=z;
  if(!ortho&&b+z<=0.)discard;
  int count=Quality>2.5?44:(Quality>1.5?24:10);
  float jitter=hash(floor(gl_FragCoord.xy));
  for(int i=0;i<44;i++){
   if(i>=count)break;
   float u=(float(i)+jitter)/float(count);
   float t=(2.*u-1.)*z;
   vec3 p=closest+d*t;
   float q=max(.0,length(p)/size-1.);
   vec3 n=normalize(p);
   vec2 uv=sphere(n);uv.x+=phase;
   vec4 gas=textureLod(Sampler1,uv*vec2(13.,6.)+vec2(q*.77,-q*.513-phase*7.),1.);
   vec4 field=textureLod(Sampler0,uv+vec2(.011,-.014)*gas.b,2.);
   vec2 unit=vec2(gas.b-.5,gas.r-.5);
   vec3 curl=textureLod(Sampler1,uv*vec2(6.,4.)+unit*.136+q*vec2(-.4,.73)-phase*2.,.72).rgb;
   float edge=.036+power*.084+.091*Strike;
   float density=exp(-q/(edge*(.231+1.33*pow(field.g,2.))));
   float f=clamp(2.613*curl.r+.613*gas.g+.722*field.r-1.51,0.,1.35);
   optical+=density*(f*f*1.31+.047);
   rim+=exp(-q*61.)*(.21+.73*gas.g);
   if(optical<.065)nearSpace=-t;
  }
  float factor=z/(size*float(count));
  vec3 tint=mix(vec3(1.,.226,.016),vec3(.421,.713,1.),Zenith);
  vec3 halo=tint*(.89+power*.426)*optical*factor*1.29;
  halo+=mix(vec3(1.,.469,.057),vec3(1.,.846,.477),Zenith)*rim*factor*3.45;
  halo*=(.382+.86*live+.15*min(Sockets,3.)+.26*Strike);
  if(max(halo.x,halo.b)<.002)discard;
  depthPoint((closest-d*max(0.,nearSpace))*axis);
  fragColor=vec4(halo,0.);
 }
}
