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
out vec2 uv;
out vec3 stone;
out vec3 stoneN;
out vec3 localView;
flat out mat3 axisMatrix;
out vec3 normal;
out vec3 work;
out vec3 ray;
flat out vec4 material;
flat out vec3 side;
void main() {
    mat4 part = Parts[gl_InstanceID];
    uv = UV0;
    stone = Position;
    int tile = int(round(Color.w*255.));
    if ((tile == 9 || tile == 10) && Color.b > .99) {
        float z = dot(round(Color.rg*255.),vec2(256.,1.))/1024.-32.;
        stone += vec3(UV0,z);
    }
    stoneN = Normal.xyz;
    axisMatrix = mat3(normalize(part[0].xyz),normalize(part[1].xyz),normalize(part[2].xyz));
    material = Color;
    side = transpose(inverse(mat3(part))) * Normal.xyz;
    normal = normalize(NormalToWorld * side);
    vec4 p = part * vec4(Position,1.0);
    work = p.xyz;
    mat4 viewInverse = inverse(ModelViewMat);
    ray = ProjMat[3].w == 0.0 ? work-viewInverse[3].xyz : -viewInverse[2].xyz;
    localView = inverse(mat3(part))*ray;
    stockPoint=vec4(Position,Normal.w);
    stockNormal=Normal.xyz;
    stockSurface=NormalToWorld*p.xyz;
    gl_Position = ProjMat * ModelViewMat * p;
}
