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

void main() {
    int tile = int(round(material.a * 255.0));
    vec2 dx = dFdx(uv) * 64.0, dy = dFdy(uv) * 64.0;
    float lod = clamp(0.5 * log2(max(1.0, max(dot(dx, dx), dot(dy, dy)))), 0.0, 6.0);
    if (tile == 15) { fragColor = vec4(material.rgb, 1.0); return; }
    vec3 base = mix(sampleTile(tile, int(lod)), sampleTile(tile, min(6, int(lod)+1)), fract(lod));
    vec3 n = normalize(normal);
    // Keep the optical inserts on their original diffuse/emission response.
    float shade = machineFace(n);
    bool trim = tile == 1;
    vec3 reflected = (tile >= 8) ? base * shade :
            machinePanel(base, n, normalize(observer), trim, lod, shade);
    fragColor = vec4(reflected * Exposure + material.rgb, 1.0);
}
