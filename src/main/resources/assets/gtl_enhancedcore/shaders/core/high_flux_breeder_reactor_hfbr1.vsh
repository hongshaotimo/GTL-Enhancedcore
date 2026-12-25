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
uniform vec4 Weights0;
uniform vec3 Weights1;
uniform vec4 Flow0,Flow1,Flow2,Flow3,Flow4,Flow5,Flow6;
flat out int filmKind;
out vec2 uv;
out vec3 localP,localN,eyeLocal;
flat out int material;
void main(){
    vec3 p=Position;
    filmKind=0;if(Mode==3){int g=int(Delta6.x+.5);filmKind=int(Delta6.y+.5);vec4 w=g==0?Flow0:g==1?Flow1:g==2?Flow2:g==3?Flow3:g==4?Flow4:g==5?Flow5:Flow6;p+=Delta0*w.x+Delta1*w.y+Delta2*w.z+Delta3*w.w;}
    else if(Mode>=2) p+=Delta0*Weights0.x+Delta1*Weights0.y+Delta2*Weights0.z+Delta3*Weights0.w+Delta4*Weights1.x+Delta5*Weights1.y;
    gl_Position=ProjMat*ModelViewMat*vec4(p,1);
    localP=p;localN=Mode>=2?Delta6:Normal.xyz;eyeLocal=machineObserver(ModelViewMat,ProjMat,p);uv=UV0;
    material=int(Color.a*255.+.5);
}