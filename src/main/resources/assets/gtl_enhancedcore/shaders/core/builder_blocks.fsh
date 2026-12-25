#version 150
uniform sampler2D Atlas;
uniform float AlphaCut;
in vec2 blockUV;
in vec4 tint;
out vec4 fragColor;
void main() {
    vec4 block = texture(Atlas, blockUV) * tint;
    if (block.a < AlphaCut) discard;
    fragColor = vec4(block.rgb, AlphaCut > 0.05 ? 1.0 : block.a);
}
