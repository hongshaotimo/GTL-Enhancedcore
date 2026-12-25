#version 150
in vec3 Position;
in vec2 UV0;
in vec4 Color;
in vec3 Normal;
uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
out vec3 work;
out vec3 ray;
void main(){
 work=Position;
 mat4 iv=inverse(ModelViewMat);
 ray=ProjMat[3].w==0.?work-iv[3].xyz:-iv[2].xyz;
 gl_Position=ProjMat*ModelViewMat*vec4(work,1.);
}
