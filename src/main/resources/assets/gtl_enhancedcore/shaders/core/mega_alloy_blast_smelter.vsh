#version 150
in vec3 Position;
in vec2 UV0;
in vec4 Color;
in vec3 Normal;
uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform float Phase;
uniform float Turns;
out vec3 localPoint;
out vec3 localNormal;
out vec2 st;
flat out vec4 properties;
void main(){
    float a=6.28318530718*Phase*Turns;
    float c=cos(a),s=sin(a);
    mat3 rot=mat3(c,s,0., -s,c,0., 0.,0.,1.);
    vec3 pivot=vec3(0.,5.,-24.);
    localPoint=rot*(Position-pivot)+pivot;
    localNormal=rot*Normal;
    properties=Color;
    st=UV0;
    gl_Position=ProjMat*ModelViewMat*vec4(localPoint,1.);
}
