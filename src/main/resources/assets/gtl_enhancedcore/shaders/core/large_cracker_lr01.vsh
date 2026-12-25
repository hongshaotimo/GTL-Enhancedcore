#version 150
in vec3 Position;
in vec2 UV0;
in vec4 Color;
in vec3 Normal;
uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
// Parts is set directly by the SHM instance batcher, not ShaderInstance's JSON uniform loader.
uniform mat4 Parts[32];
out vec3 normalVS;
out vec3 pointVS;
out vec3 pointCell;
out vec2 meters;
flat out vec4 swatch;
void main(){
    mat4 m=ModelViewMat*Parts[gl_InstanceID];
    vec4 p=m*vec4(Position,1.0);
    gl_Position=ProjMat*p;
    pointVS=p.xyz;
    pointCell=(Parts[gl_InstanceID]*vec4(Position,1.)).xyz;
    normalVS=normalize(transpose(inverse(mat3(m)))*Normal);
    swatch=Color;
    meters=UV0;
}
