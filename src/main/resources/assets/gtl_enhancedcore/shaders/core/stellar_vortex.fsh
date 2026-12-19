#version 150
#moj_import <gtl_enhancedcore:machine_finish.glsl>
uniform sampler2D Sampler0;
uniform float Exposure;
in vec3 observer;
in vec2 uv;
in vec3 normal;
flat in vec4 material;
out vec4 fragColor;

// A separate mip chain for each repeating material. Never sample across a tile boundary.
vec3 sampleTile(int tile, int level) {
    int size = 64 >> level;
    ivec2 origin = level == 0 ? ivec2(0) : ivec2(256, 256 - 8 * size);
    ivec2 pixel = (ivec2(tile % 4, tile / 4) * size) + ivec2(floor(fract(uv) * float(size)));
    return texelFetch(Sampler0, origin + pixel, 0).rgb;
}

// Repeat longitude inside each full-resolution planet, not across the whole atlas.
vec3 skyPixel(int tile, ivec2 p) {
    ivec2 texel = ivec2((p.x+1280)%1280, clamp(p.y,0,639)+256+640*(tile-10));
    return texelFetch(Sampler0, texel, 0).rgb;
}
vec3 sky(int tile) {
    vec2 p = vec2(fract(uv.x),clamp(uv.y,0.,1.))*vec2(1280,640)-.5;
    ivec2 b = ivec2(floor(p));
    vec2 a = fract(p);
    return mix(mix(skyPixel(tile,b),skyPixel(tile,b+ivec2(1,0)),a.x),
               mix(skyPixel(tile,b+ivec2(0,1)),skyPixel(tile,b+ivec2(1)),a.x),a.y);
}
void main() {
    int tile = int(round(material.a * 255.0));
    vec2 dx = dFdx(uv) * 64.0, dy = dFdy(uv) * 64.0;
    float lod = clamp(0.5 * log2(max(1.0, max(dot(dx, dx), dot(dy, dy)))), 0.0, 6.0);
    if (tile == 15) { fragColor = vec4(material.rgb,1.0); return; }
    if (tile >= 10) {
        float sunlight = max(0.,dot(normalize(normal), normalize(vec3(-.5,.4,1.))));
        fragColor = vec4(sky(tile) * min(vec3(1.15),material.rgb+vec3(.74*sunlight)),1.0);
        return;
    }
    vec3 base = mix(sampleTile(tile, int(lod)), sampleTile(tile, min(6, int(lod)+1)), fract(lod));
    vec3 n = normalize(normal);
    // Keep the optical inserts on their original diffuse/emission response.
    float shade = machineFace(n);
    bool trim = tile == 2;
    vec3 reflected = (tile == 0 || tile == 3) ? base * shade :
            machinePanel(base, n, normalize(observer), trim, lod, shade);
    fragColor = vec4(reflected * Exposure + material.rgb, 1.0);
}
