#version 150
out vec2 uv;
out vec3 sight;
uniform mat4 InverseSky;
#include "shared.glsl"
#include "defense.glsl"
// Positioning and tangent evaluation cost three vertices rather than millions of fragments.
flat out vec4 DebrisA, DebrisB, Emitter;
flat out vec2 Third;
vec4 trackStone(int i){
    vec2 q=falling(i,Guard.w);
    vec2 d=q-falling(i,Guard.w-.54);
    return vec4(q,d*inversesqrt(max(1.e-8,dot(d,d))));
}
void main() {
    vec2 p = vec2((gl_VertexID<<1)&2, gl_VertexID&2);
    uv=p;
    gl_Position=vec4(p*2.-1.,0.,1.);
    DebrisA=DebrisB=Emitter=vec4(0.);
    Third=vec2(0.);
    if(Guard.z>0.) {
        DebrisA=trackStone(0);
        DebrisB=trackStone(1);
        if(Lineage==PATH_INDUSTRY)Emitter=vec4(muzzle(0),muzzle(1));
        else if(Lineage==PATH_SOLAR)Emitter=vec4(shieldWing(0),shieldWing(1));
        else {
            Emitter=vec4(projector(0),projector(1));
            Third=projector(2);
        }
    }
    sight=(InverseSky*gl_Position).xyz;
}
