#version 150
in vec3 Position;
in vec4 Color;
in vec2 UV0;
layout(std140) uniform Slots { vec4 slots[1024]; };
uniform int First;
uniform mat4 ViewProjection;
uniform sampler2D LightMap;
out vec2 blockUV;
out vec4 tint;
void main() {
    vec4 instance = slots[First + gl_InstanceID];
    int packedBlock = int(instance.w);
    float scale = float(packedBlock >> 8) / 4096.0;
    gl_Position = ViewProjection * vec4(instance.xyz + Position * scale, 1.0);
    int light = packedBlock & 255;
    vec3 illumination = texelFetch(LightMap, ivec2(light & 15, (light >> 4) & 15), 0).rgb;
    blockUV = UV0;
    tint = vec4(Color.rgb * illumination, Color.a);
}
