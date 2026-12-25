#version 150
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
out vec2 texUV;
out vec3 observer;
out vec3 rimNormal;
out vec3 surface;
out vec3 modelP;
out vec3 beamP;
flat out vec3 partO;
flat out vec4 material;
void main() {
    mat4 piece = Parts[gl_InstanceID];
    vec4 p = piece * vec4(Position, 1.0);
    mat3 toLocal = inverse(mat3(ModelViewMat));
    vec3 eye = ProjMat[3].w == 0.0 ? toLocal * (-ModelViewMat[3].xyz) - p.xyz : toLocal[2];
    observer = NormalToWorld * eye;
    rimNormal = NormalToWorld * (transpose(inverse(mat3(piece))) * Normal.xyz);
    surface = NormalToWorld * p.xyz;
    texUV = UV0;
    modelP = p.xyz;
    beamP = Position;
    partO = piece[3].xyz;
    material = Color;
    stockPoint=vec4(Position,Normal.w);
    stockNormal=Normal.xyz;
    stockSurface=NormalToWorld*p.xyz;
    gl_Position = ProjMat * ModelViewMat * p;
}


