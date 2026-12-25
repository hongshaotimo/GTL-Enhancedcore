#version 150
in vec3 Position;in vec2 UV0;in vec4 Color;in vec3 Normal;
uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
out vec3 point;
flat out vec3 camera;
flat out vec3 gaze;
void main(){
 point=Position;
 mat4 inv=inverse(ModelViewMat);
 camera=inv[3].xyz;gaze=-inv[2].xyz;
 gl_Position=ProjMat*ModelViewMat*vec4(point,1.);
}
