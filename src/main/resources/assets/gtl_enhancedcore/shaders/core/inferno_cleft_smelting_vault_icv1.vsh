#version 330 core
#moj_import <gtl_enhancedcore:machine_finish.glsl>
layout(location=0) in vec3 Position;
layout(location=1) in vec2 UV0;
layout(location=2) in vec4 Color;
layout(location=3) in vec4 Normal;
layout(location=4) in vec3 Delta4;
layout(location=5) in vec3 Delta5;
layout(location=6) in vec3 Delta6;
layout(location=7) in vec3 Delta7;
layout(location=8) in vec3 Delta8;
layout(location=9) in vec3 Delta9;
uniform vec4 W0a,W0b,W1a,W1b,W2a,W2b,W3a,W3b,W4a,W4b,W5a,W5b;
uniform int Mode;
uniform mat4 ModelViewMat,ProjMat;
uniform vec4 Weights0;
uniform vec4 Weights1;
out vec2 uv;
out vec3 localP,localN,eyeLocal;
flat out int material;
void main(){
    vec3 p=Position;
    if(Mode==2 || Mode==3){vec4 a=Weights0,b=Weights1;if(Mode==3){int g=int(UV0.x+.5);a=g==0?W0a:g==1?W1a:g==2?W2a:g==3?W3a:g==4?W4a:W5a;b=g==0?W0b:g==1?W1b:g==2?W2b:g==3?W3b:g==4?W4b:W5b;}
      p+=Color.xyz*a.x+Normal.xyz*a.y+Delta4*a.z+Delta5*a.w+Delta6*b.x+Delta7*b.y+Delta8*b.z+Delta9*b.w;}
    gl_Position=ProjMat*ModelViewMat*vec4(p,1);
    localP=p;localN=Normal.xyz;eyeLocal=machineObserver(ModelViewMat,ProjMat,p);uv=UV0;
    material=int(Color.a*255.+.5);
}