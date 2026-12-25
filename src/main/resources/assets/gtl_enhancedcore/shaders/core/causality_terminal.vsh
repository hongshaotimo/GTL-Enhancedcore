#version 150
#moj_import <gtl_enhancedcore:machine_finish.glsl>
in vec3 Position;
in vec2 UV0;
in vec4 Color;
in vec4 Normal;
out vec4 stockPoint;
out vec3 stockNormal;
out vec3 stockSurface;
uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform mat3 NormalToWorld;
uniform mat4 Parts[32];
out vec3 observer;
out vec2 uv;
out vec3 normal;
flat out vec4 material;
void main() {
    mat4 part = Parts[gl_InstanceID];
    uv = UV0;
    material = Color;
    normal = normalize(NormalToWorld * transpose(inverse(mat3(part))) * Normal.xyz);
    observer = NormalToWorld * machineObserver(ModelViewMat, ProjMat, (part * vec4(Position, 1.0)).xyz);
    stockPoint=vec4(Position,Normal.w);
    stockNormal=Normal.xyz;
    stockSurface=NormalToWorld*(part*vec4(Position,1.)).xyz;
    gl_Position = ProjMat * ModelViewMat * part * vec4(Position, 1.0);
}
