#version 150
// Shared 28-byte ShmMesh layout. Position is not displaced.
in vec3 Position;
in vec2 UV0;
in vec4 Color;
in vec3 Normal;
uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform mat3 NormalToWorld;
uniform mat4 Parts[32];
out vec2 vUV;
out vec3 vToEye;
out vec3 vNormal;
out vec3 vAnchor;
flat out vec3 vTags;
void main() {
    mat4 piece = Parts[gl_InstanceID];
    vec4 p = piece * vec4(Position,1.0);
    vec4 viewPos = ModelViewMat * p;
    gl_Position = ProjMat * viewPos;
    vUV = UV0;
    vTags = Color.rgb;
    vNormal = normalize(NormalToWorld * mat3(piece) * Normal);
    vec3 eye = ProjMat[3].w > 0.5 ? vec3(0.0,0.0,1.0) : -viewPos.xyz;
    vToEye = NormalToWorld * transpose(mat3(ModelViewMat)) * eye;
    vAnchor = p.xyz * vec3(-1.0,1.0,-1.0);
}
