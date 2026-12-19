#version 150
in vec3 Position;
in vec2 UV0;
in vec4 Color;
in vec3 Normal;
uniform mat4 ModelViewMat, ProjMat;
out vec3 vView, vNormal;
out vec2 vUV;
flat out vec4 vFinish;
void main() {
    vec4 eye = ModelViewMat * vec4(Position,1.0);
    vView = eye.xyz;
    vNormal = normalize(mat3(ModelViewMat) * Normal);
    vUV = UV0;
    vFinish = Color;
    gl_Position = ProjMat * eye;
}
