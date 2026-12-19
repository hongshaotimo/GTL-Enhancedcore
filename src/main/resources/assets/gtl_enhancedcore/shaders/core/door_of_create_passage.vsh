#version 150
in vec3 Position;
uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
out vec3 localPos;
out vec3 eye;
void main(){
 mat4 iv=inverse(ModelViewMat);
 localPos=Position;
 eye=ProjMat[3].w==0.?iv[3].xyz-Position:iv[2].xyz;
 gl_Position=ProjMat*ModelViewMat*vec4(Position,1.);
}
