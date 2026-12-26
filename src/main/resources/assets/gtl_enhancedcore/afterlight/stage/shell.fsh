#version 150
uniform sampler2DArray surfaces;
in vec2 tile;
flat in int layer;
flat in int effect;
in vec3 illumination;
in float fog;
out vec4 color;

void main() {
    vec4 pixel = texture(surfaces,vec3(tile, float(layer)));
    if (effect == 6 && pixel.a < 0.48) discard;
    float edge = min(min(tile.x,1.0-tile.x),min(tile.y,1.0-tile.y));
    float seam = smoothstep(0.0,0.034,edge);
    vec3 c = pixel.rgb * illumination * (0.89+0.11*seam);
    if (effect != 0) {
        if (effect <= 4) {
            vec3 lamp = effect == 1 ? vec3(1.0,0.39,0.046) : effect == 2 ? vec3(1.0,0.97,0.87)
                         : effect == 3 ? vec3(0.09,0.98,1.0) : vec3(1.0,0.77,0.08);
            c = mix(0.34*c,lamp,smoothstep(0.01,0.09,edge));
        } else if (effect == 5) c += pixel.rgb * 0.30;
    }
    color = vec4(mix(c,vec3(0.52,0.56,0.69),fog),1.0);
}
