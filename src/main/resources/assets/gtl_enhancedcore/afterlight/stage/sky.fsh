#version 150
in vec2 uv;
out vec4 color;
uniform sampler2D field;
uniform mat4 inverseCamera;
uniform vec2 weather;

float noiseAt(vec2 p) {
    vec2 corner = floor(p);
    vec2 f = fract(p);
    return texture(field, (corner + f*f*(3.0-2.0*f) + 0.5) / 256.0).r;
}

float cumulus(vec2 p, float time) {
    mat2 wind = mat2(1.63, -1.31, 1.31, 1.63);
    float h = noiseAt(p);
    p = wind * p + vec2(1.5, 0.031*time);
    h += 0.51 * noiseAt(p);
    p = wind * p + 13.7;
    h += 0.27 * noiseAt(p);
    p = wind * p - 2.9;
    h += 0.15 * noiseAt(p);
    p = wind * p + 8.2;
    return h + 0.08 * noiseAt(p);
}

void main() {
    vec4 p = inverseCamera * vec4(uv*2.0-1.0, 1.0, 1.0);
    vec3 ray = normalize(p.xyz);
    float t = weather.x, dusk = weather.y;
    vec3 sun = normalize(vec3(-0.74, 0.37-0.24*dusk, -0.58));
    float mu = max(0.0, dot(ray,sun));
    vec3 low = mix(vec3(0.674,0.747,0.761), vec3(0.862,0.648,0.604), dusk);
    vec3 high = mix(vec3(0.302,0.434,0.598),vec3(0.316,0.298,0.454),dusk);
    vec3 haze = mix(vec3(0.596,0.684,0.720),vec3(0.642,0.563,0.643),dusk);
    vec3 sky = mix(low, high, smoothstep(-0.046,0.514,ray.y));
    sky = mix(sky, haze, smoothstep(0.0,0.68,-ray.y));
    vec2 drift = vec2(0.031,0.019) * t;
    if (ray.y > 0.0) {
        // The angular projection keeps distant clouds from turning into long streaks.
        vec2 axis = normalize(ray.xz+vec2(0.00001));
        vec2 deck = axis*(18.1 - 18.1*ray.y)/(1.0+0.28*ray.y)+drift;
        float cloud = cumulus(deck,t);
        float curl = noiseAt(deck*2.1 + vec2(0.0, t*0.021));
        float shade = cumulus(deck+0.26*sun.xz + vec2(0.06,-0.075)*curl,t);
        float coverage = smoothstep(0.84,1.075,cloud);
        float shadow = smoothstep(0.74,1.43,shade);
        float edge = max(0.0,cloud - shade);
        vec3 white = mix(vec3(0.892,0.852,0.787),vec3(0.94,0.786,0.673),dusk);
        vec3 grey = mix(vec3(0.411,0.423,0.509),vec3(0.388,0.298,0.386),dusk);
        vec3 clouds = mix(white,grey,shadow) + 0.22*edge;
        clouds += white*(0.073 + 0.157*pow(mu,5.0))*(1.0-coverage);
        sky = mix(sky, clouds, coverage * smoothstep(0.0,0.07,ray.y));
    } else {
        float hazeLayer = cumulus(ray.xz/(0.10-ray.y) + 0.44*drift, t);
        sky += 0.047*(hazeLayer-0.95);
    }
    sky += vec3(1.0,0.723,0.49)*(0.117*pow(mu,8.0)+0.34*pow(mu,150.0));
    color = vec4(sky,1.0);
}
