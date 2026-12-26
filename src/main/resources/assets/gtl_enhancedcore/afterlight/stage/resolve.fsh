#version 150
in vec2 uv;
out vec4 color;
uniform sampler2D film;
uniform sampler2D morning;
uniform vec2 fit;
uniform vec4 fade;

void main() {
    vec2 p = (uv-0.5)*fit+0.5;
    if (any(lessThan(p,vec2(0))) || any(greaterThan(p,vec2(1)))) {
        color = vec4(0.0,0.0,0.0,fade.w);
        return;
    }
    vec2 px = 0.52/vec2(textureSize(film,0));
    vec3 c = textureLod(film,p,0.0).rgb;
    vec3 crossBlur = textureLod(film,p+px,0.0).rgb + textureLod(film,p-px,0.0).rgb
                   + textureLod(film,p+vec2(px.x,-px.y),0.0).rgb
                   + textureLod(film,p+vec2(-px.x,px.y),0.0).rgb;
    c = mix(c,crossBlur*0.25,0.28);
    vec3 aura = max(textureLod(film,p,2.2).rgb-0.67,0.0)*0.29
              + max(textureLod(film,p,4.7).rgb-0.55,0.0)*0.21;
    c = max((c-0.38)*1.055 + 0.38,0.0) + aura;
    c *= 1.0-0.19*dot(p-0.5,p-0.5);
    c = mix(c,vec3(0.899,0.900,0.874),fade.x);
    if (fade.y > 0.0) c = mix(c,texture(morning,vec2(p.x,1.0-p.y)).rgb,fade.y);
    color = vec4(clamp(c,0.0,1.0)*fade.z,fade.w);
}
