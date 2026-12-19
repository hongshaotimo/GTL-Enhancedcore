#version 150
in vec3 Position;
in vec2 UV0;
in vec4 Color;
in vec3 Normal;
uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform mat3 NormalToWorld;
uniform mat4 Parts[32];
out vec3 normalWorld;
out vec3 toEye;
out vec3 cell;
out vec2 uv;
flat out vec3 tags;
void main(){
    mat4 part=Parts[gl_InstanceID];
    vec4 local=part*vec4(Position,1.);
    vec4 view=ModelViewMat*local;
    gl_Position=ProjMat*view;
    vec3 v=ProjMat[3].w>.5?vec3(0.,0.,1.):-view.xyz;
    normalWorld=normalize(NormalToWorld*mat3(part)*Normal);
    toEye=NormalToWorld*transpose(mat3(ModelViewMat))*v;
    cell=local.xyz*vec3(-1.,1.,-1.);
    uv=UV0;
    tags=Color.rgb;
}
