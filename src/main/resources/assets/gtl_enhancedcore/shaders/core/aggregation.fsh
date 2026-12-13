#version 150
uniform sampler2D Sampler0;
uniform float Exposure;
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
    vec3 base = mix(sampleTile(tile, int(lod)), sampleTile(tile, min(6, int(lod)+1)), fract(lod));
    vec3 n = normalize(normal);
    float shade = 0.6 * n.x*n.x + 0.8 * n.z*n.z + (n.y < 0.0 ? 0.5 : 1.0) * n.y*n.y;
    vec3 reflected = tile == 15 ? vec3(0.0) : base * shade * Exposure;
    fragColor = vec4(reflected + material.rgb, 1.0);
}
