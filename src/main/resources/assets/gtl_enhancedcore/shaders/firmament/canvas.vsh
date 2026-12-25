#version 150
out vec2 uv;
out vec3 sight;
uniform mat4 InverseSky;
void main() {
    vec2 p = vec2((gl_VertexID<<1)&2, gl_VertexID&2);
    uv=p;
    gl_Position=vec4(p*2.-1.,0.,1.);
    sight=(InverseSky*gl_Position).xyz;
}
