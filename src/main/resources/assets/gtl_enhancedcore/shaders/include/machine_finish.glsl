// Affine views: in a preview the camera is a direction, not a point at the origin.
// The inverse and the perspective test depend only on uniforms, never the part.
vec3 machineObserver(mat4 view, mat4 projection, vec3 p) {
    mat3 toLocal = inverse(mat3(view));
    return projection[3].w == 0.0 ? toLocal * (-view[3].xyz) - p : toLocal[2];
}

float machineFace(vec3 n) {
    return dot(n * n, vec3(0.60, n.y < 0.0 ? 0.50 : 1.0, 0.80));
}

// A filtered strip of sky reflected in a brushed surface. No screen samples,
// view-locked highlight, random sparkle or time input. Width is in direction space.
float machineStrip(float offset, float width) {
    float q = offset / width;
    return exp2(-q * q);
}

// Linear RGB, world-space directions. The source atlas encodes the conductor
// tint (or paint albedo), not a baked specular spot. Keep emission separate.
vec3 machineLight(vec3 base, vec3 n, vec3 v, float metal, float rough, float mip, float face) {
    float a = clamp(rough + 0.16 * clamp((mip - 1.0) * 0.18, 0.0, 1.0), 0.20, 0.90);
    float polish = 1.0 - a;
    vec3 r = reflect(-v, n);
    vec3 key = normalize(vec3(-0.52, 0.78, -0.36));
    float diffuse = face * (0.68 * face + 0.21) + 0.23 * max(dot(n, key), 0.0);
    float horizon = 0.10 + 0.53 * a;
    float sky = smoothstep(-horizon, horizon, r.y);
    vec3 env = mix(vec3(0.083, 0.075, 0.067), vec3(0.49, 0.56, 0.68), sky);

    // Broad eave, cooler return and a finite solar disc. Rougher finishes
    // spread the reflection, and lose peak strength as the footprint grows.
    float width = 0.034 + 0.22 * a;
    float eave = machineStrip(dot(r, vec3(0.29, 0.95, 0.12)) - 0.42, width);
    float fill = machineStrip(dot(r, vec3(-0.67, 0.31, 0.67)) - 0.66, width * 0.72);
    float sun = max(0.0, 1.0 - dot(r, key));
    float radius = 0.012 + 0.18 * a * a;
    float disc = radius / (radius + sun);
    env += polish * (vec3(1.12, 1.08, 0.98) * eave + vec3(0.57, 0.71, 0.92) * fill
            + vec3(2.65, 2.38, 1.96) * (disc * disc));

    // Rough-surface Fresnel. Preserve the colour in face-on brass and let
    // grazing edges pick up the environment without turning into white lines.
    float edge = 1.0 - min(abs(dot(n, v)), 1.0);
    float edge2 = edge * edge;
    vec3 f0 = mix(vec3(0.038), base, metal);
    vec3 f = f0 + max(vec3(polish) - f0, vec3(0.0)) * (0.38 * edge2 * edge2 * edge);
    return base * (diffuse * (1.0 - 0.72 * metal)) + env * f;
}

// The small tile atlases are display-referred. Compress only reflection peaks
// here; HDR and other dedicated resolve paths consume machineLight directly.
vec3 machinePlate(vec3 tex, vec3 n, vec3 v, float metal, float rough, float mip, float face) {
    vec3 c = machineLight(tex * tex, n, v, metal, rough, mip, face);
    float peak = max(c.r, max(c.g, c.b));
    return sqrt(c / (1.0 + max(peak - 0.66, 0.0)));
}

// Repeated 64 px panels use the same two finishes across all source atlases.
vec3 machinePanel(vec3 tex, vec3 n, vec3 v, bool trim, float mip, float face) {
    return machinePlate(tex, n, v, trim ? 0.88 : 0.72, trim ? 0.30 : 0.42, mip, face);
}
