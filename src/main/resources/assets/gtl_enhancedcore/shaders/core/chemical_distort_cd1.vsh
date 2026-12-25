#version 330 core
#moj_import <gtl_enhancedcore:machine_finish.glsl>
layout(location=0) in vec3 Position;
layout(location=1) in vec2 UV0;
layout(location=2) in vec4 Color;
layout(location=3) in vec4 Normal;
layout(location=4) in vec3 Delta0;
layout(location=5) in vec3 Delta1;
layout(location=6) in vec3 Delta2;
layout(location=7) in vec3 Delta3;
layout(location=8) in vec3 Delta4;
layout(location=9) in vec3 Delta5;
layout(location=10) in vec3 Delta6;
uniform int Mode;
uniform mat4 ModelViewMat,ProjMat;
uniform vec4 Weights0,Weights1,Weights2;
uniform vec2 Weights3;
vec2 mulC(vec2 v,vec2 w){return vec2(v.x*w.x-v.y*w.y,v.x*w.y+v.y*w.x);}
out vec2 uv;
out vec3 localP,localN,eyeLocal;
flat out int material;
void main(){
    vec3 p=Position;
    if((Mode>=2 && Mode!=6)) p.yz+=mulC(Delta0.xy,Weights0.xy)+mulC(vec2(Delta0.z,Delta1.x),Weights0.zw)+mulC(Delta1.yz,Weights1.xy)+mulC(Delta2.xy,Weights1.zw)+mulC(vec2(Delta2.z,Delta3.x),Weights2.xy)+mulC(Delta3.yz,Weights2.zw)+mulC(Delta4.xy,Weights3);
    gl_Position=ProjMat*ModelViewMat*vec4(p,1);
    localP=p;localN=(Mode>=2 && Mode!=6)?Delta6:Normal.xyz;eyeLocal=machineObserver(ModelViewMat,ProjMat,p);uv=UV0;
    material=int(Color.a*255.+.5);
}