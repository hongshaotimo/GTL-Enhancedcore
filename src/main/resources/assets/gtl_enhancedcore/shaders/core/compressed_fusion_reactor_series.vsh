#version 150
in vec3 Position;
out vec4 stockPoint;
out vec3 stockNormal;
out vec3 stockSurface;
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
    mat3 rot=mat3(c,0.,-s, 0.,1.,0., s,0.,c);
    vec3 pivot=vec3(0.,-2.,-24.);
    localPoint=rot*(Position-pivot)+pivot;
    localNormal=rot*Normal;
    properties=Color;
    st=UV0;
    stockPoint=vec4(Position,0.);
    stockNormal=Normal;
    stockSurface=localPoint;
    gl_Position=ProjMat*ModelViewMat*vec4(localPoint,1.);
}
