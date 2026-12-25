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
uniform mat4 ModelViewMat,ProjMat;
uniform vec4 TrackA[12];
uniform vec4 TrackB[12];
uniform int Morph;uniform float Strength;
out vec2 uv;flat out int material;out vec3 nrm,vs,observer;out vec4 stockPoint;out vec3 stockNormal;
out vec3 stockSurface;
void main() {
    vec3 p=Position;
    material=0;
    if(Morph==1){
        int group=int(UV0.x);material=int(UV0.y);
        vec4 a=TrackA[group],b=TrackB[group];
        p+=Delta0*a.x + Delta1*a.y + Delta2*a.z + Delta3*a.w + Delta4*b.x + Delta5*b.y + Delta6*b.z;
    }
    stockPoint=vec4(Position,Normal.w);stockSurface=Position;stockNormal=Normal.xyz;
    vs=(ModelViewMat*vec4(p,1.)).xyz;gl_Position=ProjMat*vec4(vs,1.);
    nrm=mat3(ModelViewMat)*Normal.xyz;uv=UV0;
    observer=machineObserver(ModelViewMat,ProjMat,p);
}
