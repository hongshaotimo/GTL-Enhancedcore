#version 150
uniform usampler2D faces;
uniform mat4 camera;
uniform vec3 anchor;
uniform float dusk;
out vec2 tile;
flat out int layer;
flat out int effect;
out vec3 illumination;
out float fog;

void main() {
    int index = gl_VertexID / 6;
    uvec2 data = texelFetch(faces, ivec2(index & 1023, index >> 10), 0).rg;
    uint key = data.x;
    int side = int(key >> 27u);
    int axis = side >> 1;
    float facing = (side & 1) == 1 ? 1.0 : -1.0;
    vec3 center = vec3(key & 511u, (key >> 9u) & 511u, (key >> 18u) & 511u) - anchor;
    int n = gl_VertexID % 6;
    int corner = n == 3 ? 0 : n > 3 ? n-2 : n;
    vec2 t = vec2(corner == 1 || corner == 2 ? 1.0 : 0.0, corner >= 2 ? 1.0 : 0.0);
    vec3 delta = vec3(facing, t.x*2.0-1.0, t.y*2.0-1.0);
    vec3 local = axis == 0 ? delta : axis == 1 ? delta.zxy : delta.yzx;
    tile = axis == 0 ? vec2(1.0-t.y, 1.0-t.x) : axis == 1 ? t.yx : vec2(t.x,1.0-t.y);
    if (side == 0 || side == 4) tile.x = 1.0-tile.x;
    layer = int(data.y & 255u);
    effect = int((data.y >> 8u) & 255u);
    float ao = float((data.y >> uint(16+corner*2)) & 3u);
    vec3 sun = normalize(vec3(-0.63,0.71-0.34*dusk,0.49));
    float direct = max(0.0, facing * sun[axis]);
    float sky = axis == 1 ? facing : 0.0;
    vec3 fill = vec3(0.62,0.68,0.83) + 0.12*sky;
    vec3 keyLight = mix(vec3(0.67,0.61,0.53),vec3(0.79,0.51,0.34),dusk);
    illumination = (fill + direct * keyLight) * (1.0-0.122*ao);
    gl_Position = camera * vec4(center + 0.5*local,1.0);
    fog = min(0.16,gl_Position.w*0.00032);
}
