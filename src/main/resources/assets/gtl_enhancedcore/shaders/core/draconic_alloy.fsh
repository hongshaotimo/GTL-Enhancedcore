#version 150
#moj_import <gtl_enhancedcore:machine_finish.glsl>

uniform sampler2D Sampler0; // bare casing
uniform sampler2D Sampler1; // packed local block and sky light
uniform sampler2D Sampler2; // Minecraft lightmap
uniform vec2 Conduit; // shared breathing envelope, traveling phase
uniform float SkyExposure;
uniform float ProbeScale;
uniform vec4 FaceShade; // x, z, up, down
in vec3 observer;
in vec2 uv;
in vec3 framePosition;
in vec3 worldOffset;
in vec4 material; // reflectance, emission strength, lens cross-section, lens coverage
flat in vec3 worldNormal;
out vec4 fragColor;

vec3 ambientLight() {
    vec2 atlasSize = vec2(textureSize(Sampler1, 0));
    float side = atlasSize.y;
    vec3 probe = clamp(worldOffset * ProbeScale + (side - 1.0) * 0.5, 0.0, side - 1.0);
    float lower = floor(probe.y);
    vec2 offset = vec2(probe.x, probe.z) + 0.5;
    vec2 a = texture(Sampler1, (offset + vec2(side * lower, 0.0)) / atlasSize).rg;
    vec2 b = texture(Sampler1, (offset + vec2(side * min(lower + 1.0, side - 1.0), 0.0)) / atlasSize).rg;
    vec2 light = mix(a, b, fract(probe.y));
    vec3 illumination = texture(Sampler2, (light * 15.0 + 0.5) / 16.0).rgb;
    float skyShare = light.y * (1.0 - smoothstep(0.05, 0.75, light.x));
    return illumination * mix(1.0, SkyExposure, skyShare);
}

void main() {
    vec3 n = normalize(worldNormal);
    float shade = dot(n * n, vec3(FaceShade.x, n.y < 0.0 ? FaceShade.w : FaceShade.z, FaceShade.y));
    vec3 metal = textureGrad(Sampler0, fract(uv), dFdx(uv), dFdy(uv)).rgb
            * mix(0.54, 2.40, material.r) * mix(vec3(0.91, 0.94, 1.0), vec3(1.0), material.r);
    float core = sin(3.141593 * material.b);
    vec3 glass = mix(vec3(0.050, 0.010, 0.017), vec3(0.116, 0.023, 0.034), core);
    float rough = mix(0.51, 0.29, material.r);
    vec2 span = max(abs(dFdx(uv)), abs(dFdy(uv))) * vec2(textureSize(Sampler0, 0));
    float mip = log2(max(1.0, max(span.x, span.y)));
    vec3 alloy = machinePlate(metal, n, normalize(observer), 0.78, rough, mip, shade);
    vec3 casing = mix(alloy, glass * shade, material.a) * ambientLight();

    // One continuous spatial wave covers the shell, all planes of the rotating rings, and the aperture streams.
    float distanceInMachine = (0.61 * length(framePosition) + dot(framePosition, vec3(0.29, 0.34, -0.24))) / 70.0;
    float crest = 0.5 - 0.5 * cos(6.283185 * (Conduit.y - distanceInMachine));
    float heat = clamp(Conduit.x * (0.48 + 0.52 * crest * crest), 0.0, 1.0);
    vec3 lamp = mix(vec3(0.66, 0.035, 0.077), vec3(1.0, 0.32, 0.19), heat * heat);
    float lens = mix(0.70, 0.64 + 0.36 * core, material.a);
    vec3 emission = lamp * (material.g * heat * lens);
    fragColor = vec4(min(casing + emission, vec3(1.0)), 1.0);
}
