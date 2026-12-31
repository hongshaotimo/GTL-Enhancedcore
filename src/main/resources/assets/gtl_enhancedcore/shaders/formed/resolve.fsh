// One program per Iris material layout. The loader supplies the version and the layout macro.
uniform sampler2D Mesh;
uniform sampler2D Depth;
uniform mat4 InverseProjection;
uniform mat3 ViewToWorld;
uniform float Day;
uniform bool LightPass;

out vec4 result0;
#if defined(DERIVATIVE) || defined(BSL)
out vec4 result1;
#endif
#ifdef DERIVATIVE
out vec4 result2;
#endif

vec2 octNormal(vec3 n) {
    n /= max(1.e-6, dot(abs(n), vec3(1.)));
    if (n.z < 0.) n.xy = (1. - abs(n.yx)) * mix(vec2(-1.), vec2(1.), step(vec2(0.), n.xy));
    return n.xy * .5 + .5;
}

float pair(float lo, float hi) {
    vec2 bytes = floor(clamp(vec2(lo, hi), 0., 1.) * 255. + .5);
    return (bytes.x + bytes.y * 256.) / 65535.;
}

vec3 position(ivec2 p) {
    ivec2 size = textureSize(Depth, 0);
    p = clamp(p, ivec2(0), size - 1);
    vec2 xy = (vec2(p) + .5) / vec2(size);
    float z = texelFetch(Depth, p, 0).r;
    vec4 view = InverseProjection * vec4(vec3(xy, z) * 2. - 1., 1.);
    return view.xyz / view.w;
}

// Keep the shorter one-sided derivative at a silhouette. A neighbouring ring can be 200 blocks away.
vec3 tangentAt(ivec2 p, ivec2 axis, vec3 center) {
    vec3 a = center - position(p - axis);
    vec3 b = position(p + axis) - center;
    return abs(a.z) < abs(b.z) ? a : b;
}

vec3 normalAt(ivec2 p) {
    vec3 v = position(p);
    vec3 n = cross(tangentAt(p, ivec2(1,0), v), tangentAt(p, ivec2(0,1), v));
    return dot(n,n) > 1.e-14 ? normalize(n) : vec3(0., 0., 1.);
}

void main() {
    ivec2 p = ivec2(gl_FragCoord.xy);
    vec4 sampleColor = texelFetch(Mesh, p, 0);
    vec3 color = max(sampleColor.rgb, vec3(0.));
    // Only opaque surfaces that supply both local light channels use [4,8).
    // Preserve alpha 1 for regular surfaces and 2 for opaque optical effects.
    bool mapped = sampleColor.a >= 4. && sampleColor.a < 8.;
    vec2 localLight = vec2(0.);
    if (mapped) {
        float code = round((sampleColor.a - 4.) * 256.);
        localLight = vec2(mod(code, 32.), floor(code / 32.)) / 30.;
#ifdef BSL
        // Forward shading consumes the material already lit.
        vec3 skyColor = vec3(.066,.078,.099) + vec3(.91,.93,.91) * localLight.y * clamp(Day,0.,1.);
        color = clamp(color * max(skyColor, vec3(.98,.79,.58) * localLight.x), 0., 1.);
#else
        // Let deferred shading light the albedo once. A bright base color
        // must not be interpreted as emissive detail during the light pass.
        if (LightPass) discard;
#endif
        sampleColor.a = 1.;
    }
    float peak = max(color.r, max(color.g, color.b));
    if (peak <= 0. && sampleColor.a == 0.) discard;
    bool solid = sampleColor.a >= .999 && texelFetch(Depth, p, 0).r < 1.;
    bool optic = sampleColor.a > 1.5;

#ifdef BSL
    // Forward lighting. deferred1 squares the prelit scene and applies distance fog.
    // Both the radiating surface and translucent material must be there before that pass.
    float opacity = solid ? 1. : clamp(sampleColor.a, 0., 1.);
    vec3 lit = color * 1.16;
    if (solid && !optic) {
        float dayLight = mix(.33, 1., Day);
        lit = color * (dayLight + .14 * smoothstep(.58, 1.1, peak));
    }
    result0 = vec4(min(lit, vec3(8.)), opacity);
    result1 = vec4(0., 0., 0., opacity);
#else
    if (LightPass) {
        // An opaque optical surface replaces its own unlit base only. An additive halo has
        // zero opacity and must leave the background, including any sky, intact.
        float opacity = solid ? float(optic) : clamp(sampleColor.a, 0., 1.);
        float energy = solid && !optic ? smoothstep(.59, 1.15, peak) * .12 : 1.;
        if (energy <= 0.) discard;
        vec3 radiance = color * max(color, vec3(.18)) * energy;
#ifdef DERIVATIVE
        radiance *= 18.;
#elif defined(PHOTON)
        radiance *= 2.8;
#endif
        result0 = vec4(min(radiance, vec3(64.)), opacity);
        return;
    }

    if (!solid) discard;
    vec3 albedo = optic ? vec3(.005) : clamp(color * 1.09, 0., 1.);
    vec3 n = normalAt(p);
    vec3 worldNormal = ViewToWorld * n;
    float sky = mix(.79, .99, .5 + .5 * worldNormal.y);
    float lamp = smoothstep(.48, .95, peak) * .46;
    if (mapped) {
        lamp = localLight.x;
        sky = localLight.y;
    }
#ifdef DERIVATIVE
    vec2 encoded = octNormal(n);
    result0 = vec4(albedo, 1.);
    result1 = vec4(lamp, sky, 0., 1.);
    result2 = vec4(encoded, pair(.53, .051), 0.);
#elif defined(PHOTON)
    vec2 encoded = octNormal(worldNormal);
    result0 = vec4(pair(albedo.r, albedo.g), pair(albedo.b, 0.),
                   pair(encoded.x, encoded.y), pair(lamp, sky));
#endif
#endif
}
