#version 150

in vec3 localPosition;
in vec2 spriteUV;
in float spriteAlpha;
uniform mat4 FieldClip;
uniform vec3 Eye;
uniform vec4 Cycle; // radius scale, power, shadow opacity, creation progress (-1 outside creation)
uniform float Clock;
uniform float Breath;
uniform int Pass;
out vec4 fragColor;

const float HORIZON = 4.0;
const vec3 CRIMSON = vec3(1.0, 0.025, 0.084);
const vec3 HOT = vec3(1.0, 0.62, 0.42);

float stripe(float r, float center, float width) {
    return exp(-abs(r - center) / width);
}

float worldDepth(vec3 point) {
    vec4 clip = FieldClip * vec4(point, 1.0);
    return clip.w > 0.0 ? clamp(0.5 + 0.5 * clip.z / clip.w, 0.0, 1.0) : 1.0;
}

vec3 accretion(vec3 p, vec3 ray, float r, float dr) {
    float angle = atan(p.z, p.x);
    float shear = dr * 8.4 - 5.0 * angle + 101.0 * Clock;
    float arms = 0.5 + 0.5 * sin(shear + 0.85 * sin(dr * 1.4 + 3.0 * angle - 19.0 * Clock));
    float threads = 0.5 + 0.5 * sin(dr * 16.8 - 9.0 * angle + 192.0 * Clock);
    float filament = 0.24 + 0.58 * arms * arms + 0.18 * threads;
    float drift = dot(vec3(-p.z, 0.0, p.x) / max(dr, 0.01), -ray);
    float heat = (1.0 - smoothstep(4.2, 9.8, dr)) * (0.52 + 0.48 * arms);
    float rim = smoothstep(4.12, 4.65, dr) * (1.0 - smoothstep(8.5, 13.25, dr));
    // A light shear at the inner edge and a brighter approaching side.
    float intensity = rim * filament * (0.65 + 0.4 * drift) * (1.0 + 0.65 * stripe(r, 4.4, 0.9));
    return mix(CRIMSON, HOT, heat * (0.70 + 0.22 * drift)) * intensity;
}

void main() {
    if (Pass == 2) {
        float r = length(spriteUV * 2.0 - 1.0);
        float a = (1.0 - smoothstep(0.0, 1.0, r)) * spriteAlpha;
        if (a < 0.008) discard;
        fragColor = vec4(mix(CRIMSON, HOT, 0.62 * (1.0 - r)) * a, a * 0.27);
        gl_FragDepth = gl_FragCoord.z;
        return;
    }

    float scale = Cycle.x;
    vec3 ray = normalize(localPosition - Eye);
    float closestT = -dot(Eye, ray);
    // Impact point via the vector triple product avoids cancellation at long range.
    vec3 impact = cross(ray, cross(Eye, ray));
    float radial = length(impact) / scale;
    float shell2 = (HORIZON * HORIZON - radial * radial) * scale * scale;
    float halfChord = sqrt(max(shell2, 0.0));
    float nearT = closestT - halfChord;
    float farT = closestT + halfChord;
    bool hitsShadow = shell2 > 0.0 && farT > 0.0;

    if (Pass == 0) {
        if (!hitsShadow) discard;
        gl_FragDepth = worldDepth(ray * (nearT > 0.0 ? nearT : farT) + Eye);
        fragColor = vec4(0.0, 0.0, 0.0, Cycle.z);
        return;
    }

    vec3 color = vec3(0.0);
    float alpha = 0.0;
    float depthT = 1e30;
    if (closestT > 0.0) {
        float aa = max(0.04, fwidth(radial) * 0.55);
        float az = atan(impact.z, impact.x);
        // The upper arc is a compact approximation of the deflected rear disk,
        // oriented by world up, not screen up. Face-on, the arc becomes a ring.
        vec3 up = vec3(0.0, 1.0, 0.0) - ray * ray.y;
        float tilt = length(up);
        float height = impact.y / (max(tilt, 0.001) * scale);
        float rear = mix(0.64, smoothstep(-0.15, 2.5, height), smoothstep(0.08, 0.52, tilt));
        float arcR = radial - 0.17 * tilt * clamp(height, -5.0, 5.0);
        float banding = 0.72 + 0.28 * sin(radial * 9.0 - height * 2.6 + 54.0 * Clock);
        float bentDisk = rear * banding * (0.86 * stripe(arcR, 4.88, 0.22 + aa)
                       + 0.27 * stripe(arcR, 5.38, 0.39 + aa));
        float photon = stripe(radial, 4.19, 0.075 + aa) * 0.98 + stripe(radial, 4.48, 0.12 + aa) * 0.24;
        float halo = stripe(radial, 4.2, 1.15) * 0.22;
        float streams = stripe(arcR, 6.3, 0.81) * rear * (0.5 + 0.5 * sin(7.0 * az + radial * 2.2 + 33.0 * Clock)) * 0.12;
        float forming = Cycle.w < 0.0 ? 1.0 : smoothstep(0.12, 0.66, Cycle.w);
        float visibility = hitsShadow ? 1.0 - Cycle.z : 1.0;
        float emission = (bentDisk + photon + halo + streams) * forming * visibility;
        if (emission > 0.006) {
            color += mix(CRIMSON, HOT, clamp(photon * 0.83 + bentDisk * 0.45, 0.0, 0.88)) * emission;
            alpha += emission * 0.29;
            depthT = closestT;
        }

        if (Cycle.w >= 0.0) {
            float p = Cycle.w;
            float r = radial * scale;
            float flash = smoothstep(0.0, 0.05, p) * (1.0 - smoothstep(0.13, 0.43, p));
            float star = exp(-r / (0.22 + 1.45 * p));
            float flare = exp(-abs(height * scale) * 3.7 - r * 1.35) * 0.45;
            float wave = stripe(r, 0.32 + p * 16.8, 0.1 + 0.3 * p);
            wave *= (0.62 + 0.38 * pow(abs(cos(2.0 * az)), 5.0)) * smoothstep(0.0, 0.09, p) * (1.0 - smoothstep(0.26, 0.93, p));
            float seed = (star * 2.7 + flare) * flash;
            float front = (seed + wave * 0.65) * visibility;
            if (front > 0.006) {
                color += (mix(HOT, vec3(1.0, 0.89, 0.79), star) * seed + CRIMSON * wave * 0.65) * visibility;
                alpha += front * 0.26;
                depthT = closestT;
            }
        }
    }

    // Intersect a thin, world-horizontal slab, with a finite radial extent for
    // edge-on views. The near portion can legitimately cross in front of the shadow.
    float bound2 = 13.25 * 13.25 * scale * scale - dot(impact, impact);
    if (bound2 > 0.0) {
        float extent = sqrt(bound2);
        float beginT = max(0.0, closestT - extent);
        float endT = closestT + extent;
        float halfThickness = 0.29 * scale;
        if (abs(ray.y) > 0.000001) {
            float a = (-halfThickness - Eye.y) / ray.y;
            float b = (halfThickness - Eye.y) / ray.y;
            beginT = max(beginT, min(a, b));
            endT = min(endT, max(a, b));
        } else if (abs(Eye.y) > halfThickness) {
            endT = beginT;
        }
        if (hitsShadow && nearT >= 0.0 && Cycle.z >= 1.0) endT = min(endT, nearT);
        if (endT > beginT) {
            // Three taps avoid a hole in the midplane when looking along the disk.
            for (int i = 0; i < 3; i++) {
                float t = mix(beginT, endT, (float(i) + 0.5) / 3.0);
                vec3 p = (impact + ray * (t - closestT)) / scale;
                float diskR = length(p.xz);
                float density = exp(-p.y * p.y * 20.0);
                float visibility = hitsShadow && t > max(0.0, nearT) ? 1.0 - Cycle.z : 1.0;
                float forming = Cycle.w < 0.0 ? 1.0 : smoothstep(0.14, 0.71, Cycle.w);
                vec3 sampleColor = accretion(p, ray, radial, diskR) * density * visibility * forming;
                if (sampleColor.r > 0.008) {
                    color += sampleColor * 0.63;
                    alpha += sampleColor.r * 0.22;
                    depthT = min(depthT, t);
                }
            }
        }
    }

    if (depthT == 1e30) discard;
    float energy = Cycle.w >= 0.0 ? max(Cycle.y, 0.80 * (1.0 - smoothstep(0.12, 0.48, Cycle.w))) : Cycle.y;
    energy *= mix(0.64, 1.0, Breath);
    color *= energy;
    fragColor = vec4(1.0 - exp(-color * 1.76), min(alpha * energy, 0.78));
    gl_FragDepth = worldDepth(impact + ray * (depthT - closestT));
}
