#version 150
in vec3 Position;
in vec2 UV0;
in vec4 Color;
in vec3 Normal;
uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform mat4 Parts[32];
uniform mat3 Normals[32];
out vec2 uv;
out vec3 normal;
flat out vec4 material;
void main() {
    uv = UV0;
    material = Color;
    normal = normalize(Normals[gl_InstanceID] * Normal);
    gl_Position = ProjMat * ModelViewMat * (Parts[gl_InstanceID] * vec4(Position, 1.0));
}
