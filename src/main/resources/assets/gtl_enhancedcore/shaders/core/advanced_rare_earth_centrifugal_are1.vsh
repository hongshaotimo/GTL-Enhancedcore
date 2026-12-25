#version 330 core
#moj_import <gtl_enhancedcore:machine_finish.glsl>
layout(location=0) in vec3 Position;
layout(location=1) in vec2 UV0;
layout(location=2) in vec4 Color;
layout(location=3) in vec4 Normal;
layout(location=4) in vec4 D4;
layout(location=5) in vec4 D5;
layout(location=6) in vec4 D6;
layout(location=7) in vec4 D7;
layout(location=8) in vec4 D8;
layout(location=9) in vec4 D9;
layout(location=10) in vec4 D10;
layout(location=11) in vec4 D11;
layout(location=12) in vec4 D12;
layout(location=13) in vec4 D13;
layout(location=14) in vec4 D14;
layout(location=15) in vec4 D15;
uniform int Mode;
uniform mat4 ModelViewMat,ProjMat;
uniform vec4 Weights0;
uniform vec4 Weights1;
uniform vec4 Weights2,Weights3;
uniform vec2 Weights4;
out vec2 uv;
out vec3 localP,localN,eyeLocal;
flat out int material;
void main(){
    vec3 p=Position;
    if(Mode==2) p+=vec3(Color.x,Color.y,Color.z)*Weights0.x+vec3(Color.w,Normal.x,Normal.y)*Weights0.y+vec3(Normal.z,Normal.w,D4.x)*Weights0.z+vec3(D4.y,D4.z,D4.w)*Weights0.w+vec3(D5.x,D5.y,D5.z)*Weights1.x+vec3(D5.w,D6.x,D6.y)*Weights1.y+vec3(D6.z,D6.w,D7.x)*Weights1.z+vec3(D7.y,D7.z,D7.w)*Weights1.w+vec3(D8.x,D8.y,D8.z)*Weights2.x+vec3(D8.w,D9.x,D9.y)*Weights2.y+vec3(D9.z,D9.w,D10.x)*Weights2.z+vec3(D10.y,D10.z,D10.w)*Weights2.w+vec3(D11.x,D11.y,D11.z)*Weights3.x+vec3(D11.w,D12.x,D12.y)*Weights3.y+vec3(D12.z,D12.w,D13.x)*Weights3.z+vec3(D13.y,D13.z,D13.w)*Weights3.w+vec3(D14.x,D14.y,D14.z)*Weights4.x+vec3(D14.w,D15.x,D15.y)*Weights4.y;
    gl_Position=ProjMat*ModelViewMat*vec4(p,1);
    localP=p;localN=Normal.xyz;eyeLocal=machineObserver(ModelViewMat,ProjMat,p);uv=UV0;
    material=int(Color.a*255.+.5);
}