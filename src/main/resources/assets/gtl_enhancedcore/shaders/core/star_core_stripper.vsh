#version 150
uniform float Frame;
uniform float Pass;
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
void main(){
 mat4 part=Parts[gl_InstanceID];
 localPos=Position;uv=UV0;material=Color;
 mat3 inv=inverse(mat3(part));
 side=transpose(inv)*Normal.xyz;normal=NormalToWorld*side;
 vec3 place=Position;
 if(Pass>1.5 && Pass<2.5 && material.a*255.>3.5 && abs(material.a*255.-5.)>.4){
    float f=Frame*.0327249235;
    float q=uv.x*3.14159265;float w=sin(q)*sin(q);
    place+=w*vec3(.277*sin(q*5.-f*6.+Position.y),.242*cos(q*6.-7.*f+.51*Position.z),.37*sin(q*6.-f*5.+Position.x*.58));
 }
 vec4 p=part*vec4(place,1.);work=p.xyz;
 mat4 viewInverse=inverse(ModelViewMat);
 ray=ProjMat[3].w==0.?work-viewInverse[3].xyz:-viewInverse[2].xyz;
 localView=inv*ray;
 stockPoint=vec4(Position,Normal.w);
 stockNormal=Normal.xyz;
 stockSurface=NormalToWorld*p.xyz;
 gl_Position=ProjMat*ModelViewMat*p;
}
