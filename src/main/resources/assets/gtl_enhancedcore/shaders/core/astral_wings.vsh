#version 150
in vec3 Position;
in vec2 UV0;
in vec4 Color;
in vec4 Normal;
out vec4 stockPoint;
out vec3 stockNormal;
out vec3 stockSurface;
uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform mat3 NormalToWorld;
uniform mat4 Parts[32];
out vec2 uv;
out vec3 localPos;
out vec3 localView;
out vec3 normal;
out vec3 work;
out vec3 ray;
out vec3 side;
flat out vec4 material;
uniform vec4 FlightL;
uniform vec4 FlightR;
uniform vec4 SparL;
uniform vec4 SparR;
uniform vec4 TailL;
uniform vec4 TailR;
uniform vec4 FlightState;

// x=elbow hinge, y=wrist hinge, z=separation of the individual quills.
// Both positions and the tangent map must follow AstralFlightRig.Curve.
vec3 bend(vec3 h, vec4 c, vec2 axis, float sg, float q){
    float fan=c.w*q*h.z;
    float shorten=.5*(c.x*c.x*h.x+(c.y*(2.*c.x+c.y)+c.z*c.z)*h.y);
    float lift=c.z*h.y+fan;
    return vec3(-sg*(axis.x*shorten+axis.y*lift),-axis.y*shorten+axis.x*lift,
                dot(c.xy,h.xy)-.52*fan);
}

void main(){
 mat4 part=Parts[gl_InstanceID];
 localPos=Position;uv=UV0;material=Color;
 vec3 p0=Position;mat3 jac=mat3(1.);
 int fan=int(round(Color.g*255.));
 if(fan!=0){
  bool left=part[3].x<0.;
  vec4 c=fan==1?(left?FlightL:FlightR):fan==2?(left?SparL:SparR):(left?TailL:TailR);
  vec2 axis=fan==1?vec2(.56,.8284926071):fan==2?vec2(.875,.4841229183):vec2(.985,-.1725543393);
  float sg=sign(p0.x), q=round(Color.b*255.)*.25;
  vec3 x=vec3(dot(axis,vec2(abs(p0.x),p0.y)))-vec3(.32,1.48,.88);
  vec3 d=clamp(x/.9,0.,1.);
  p0+=bend(d*(x-.45*d),c,axis,sg,q);
  vec3 tangent=bend(d,c,axis,sg,q);
  jac[0]+=tangent*(axis.x*sg);
  jac[1]+=tangent*axis.y;
 }else if(int(round(Color.b*255.))==5){
  // As the torso tips, sweep the dorsal vanes clear of the back of the head.
  vec2 root=vec2(-94.,214.)/340.;
  float pitch=FlightState.x*.98;
  float sn=sin(pitch), cs=cos(pitch);
  mat2 fold=mat2(cs,sn,-sn,cs);
  p0.yz=root+fold*(p0.yz-root);
  jac[1].yz=fold[0];
  jac[2].yz=fold[1];
 }
 mat3 inv=inverse(mat3(part)*jac);
 side=transpose(inv)*Normal.xyz;normal=NormalToWorld*side;
 vec4 p=part*vec4(p0,1.);work=p.xyz;
 mat4 viewInverse=inverse(ModelViewMat);
 ray=ProjMat[3].w==0.?work-viewInverse[3].xyz:-viewInverse[2].xyz;
 localView=inv*ray;
 stockPoint=vec4(Position,Normal.w);
 stockNormal=Normal.xyz;
 stockSurface=NormalToWorld*p.xyz;
 gl_Position=ProjMat*ModelViewMat*p;
}
