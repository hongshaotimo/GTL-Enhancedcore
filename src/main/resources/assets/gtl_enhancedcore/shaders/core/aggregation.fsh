#version 150
#moj_import <gtl_enhancedcore:machine_finish.glsl>
#moj_import <gtl_enhancedcore:industrial_metal.glsl>
uniform sampler2D Sampler0;
uniform float Exposure;
in vec3 observer;
in vec2 uv;
in vec3 normal;
flat in vec4 material;
out vec4 fragColor;

// A separate mip chain for each repeating material. Never sample across a tile boundary.
vec3 sampleTile(int tile, int level) {
    return alloyTile(Sampler0,tile,64,level,uv);
}

void main() {
    int tile = int(round(material.a * 255.0));
    float lod = alloyLod(uv,64.,6.);
    if (tile == 15) { fragColor = vec4(material.rgb, 1.0); return; }
    vec3 base = mix(sampleTile(tile, int(lod)), sampleTile(tile, min(6, int(lod)+1)), fract(lod));
    // The pedestal is manganese steel with a violet insulator and recessed status lights.
    if(tile==1)base=mix(base,vec3(.49,.49,.54),.76);
    else if(tile==2||tile==3||tile==5||tile==6)base=mix(base,vec3(.17,.17,.249),.64);
    vec3 n = normalize(normal);
    // Keep the optical inserts on their original diffuse/emission response.
    float shade = machineFace(n);
    bool trim = tile == 1;
    vec3 reflected = (tile >= 8) ? base * shade :
            alloyPanel(base, n, normalize(observer), trim, lod, shade);
    fragColor = vec4(reflected * Exposure + material.rgb*(tile<8?.35:.74), 1.0);
}
