#version 330 core
#moj_import <gtl_enhancedcore:machine_finish.glsl>
layout(location=0) in vec3 Position;
layout(location=1) in vec2 UV0;
layout(location=2) in vec4 Color;
layout(location=3) in vec4 Normal;
layout(location=4) in vec3 Delta0;
layout(location=5) in vec3 Delta1;
uniform int Mode;
uniform mat4 ModelViewMat,ProjMat;
uniform vec4 Weights0;
uniform vec4 BoardRows0,BoardRows1,BoardRows2,BoardRows3,BoardRows4,BoardRows5,BoardRows6;
out vec2 uv;
out vec3 localP,localN,eyeLocal;
flat out int material;
void main(){
    vec3 p=Position;
    if(Mode==2 || Mode==3 || Mode==4) p+=Delta0*Weights0.x+Delta1*Weights0.y;
    if(Mode==5){vec4 rows[7]=vec4[7](BoardRows0,BoardRows1,BoardRows2,BoardRows3,BoardRows4,BoardRows5,BoardRows6);
     int r=gl_VertexID/2;float dy=rows[r/4][r%4];p+=vec3(0,dy,-.75*dy);}
    gl_Position=ProjMat*ModelViewMat*vec4(p,1);
    localP=p;localN=(Mode==4||Mode==5)?vec3(0,.6,.8):Normal.xyz;eyeLocal=machineObserver(ModelViewMat,ProjMat,p);uv=UV0;
    material=int(Color.a*255.+.5);
}