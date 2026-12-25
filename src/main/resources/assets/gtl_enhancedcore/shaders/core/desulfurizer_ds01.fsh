#version 150
uniform sampler2D Sampler0;
uniform vec3 SunVS;
uniform vec3 UpVS;
uniform vec3 AmbientRGB;
uniform vec3 DirectRGB;
uniform float EmissionGain;
uniform float Exposure;
in vec3 normalVS;
in vec3 pointVS;
in vec3 pointCell;
in vec2 meters;
flat in vec4 swatch;
out vec4 fragColor;
const vec3 finishes[23]=vec3[23](
    vec3(0.7900, 0.4300, 0.0000),
    vec3(0.7700, 0.3800, 0.0000),
    vec3(0.4800, 0.4700, 0.0000),
    vec3(0.4300, 0.5800, 0.0000),
    vec3(0.7200, 0.4700, 0.0000),
    vec3(0.8500, 0.3200, 0.0000),
    vec3(0.8700, 0.2850, 0.0000),
    vec3(0.7100, 0.3800, 0.0000),
    vec3(0.6500, 0.3500, 0.0000),
    vec3(0.6500, 0.3200, 0.0000),
    vec3(0.5300, 0.3500, 0.0000),
    vec3(0.8100, 0.3500, 0.0000),
    vec3(0.8100, 0.3200, 0.0000),
    vec3(0.7500, 0.3700, 0.0000),
    vec3(0.4900, 0.4600, 0.0000),
    vec3(0.6500, 0.4200, 0.0000),
    vec3(0.5900, 0.4300, 0.0000),
    vec3(0.2400, 0.2700, 1.6200),
    vec3(0.1400, 0.2500, 3.0400),
    vec3(0.2200, 0.2600, 1.6200),
    vec3(0.1000, 0.2500, 2.3200),
    vec3(0.1000, 0.2700, 3.5000),
    vec3(0.2200, 0.3200, 0.4000)
);
void main(){
    int code=clamp(int(swatch.a*255.0+0.5)-1,0,23-1);
    vec3 params=finishes[code];
    vec3 g=texture(Sampler0,meters).rgb-vec3(0.5);
    vec3 n=normalize(normalVS),v=normalize(-pointVS),s=normalize(SunVS);
    vec3 up=normalize(UpVS);
    float metal=params.x;
    float rough=clamp(params.y+0.17*g.x,0.23,0.62);
    float ndl=clamp(dot(n,s),0.,1.);
    float ndv=clamp(dot(n,v),0.,1.);
    float sky=clamp(0.53+dot(up,n)*0.4,0.2,1.);
    vec3 r=reflect(-v,n);
    vec3 base=pow(swatch.rgb,vec3(2.2))*(1.0+0.125*g.x+0.04*g.y);
    vec3 fresnel=mix(vec3(0.043),base,metal);
    fresnel+= (1.0-fresnel)*pow(1.0-ndv,5.)*.5;
    // The real upper beam and deck restrict the sky solid angle inside the open trench.
    // No geometry masking, screen bloom, texture projection across blocks or world-light override.
    float cavity=(1.0-smoothstep(1.37,1.52,abs(pointCell.x)))
                 *smoothstep(.60,1.00,pointCell.y)*(1.-smoothstep(2.95,3.06,pointCell.y));
    float inset=smoothstep(.31,1.40,pointCell.z)*cavity;
    float slope=dot(up,r);
    float hemitone=.099+.63*smoothstep(-.06,.27,slope)+.27*exp(-pow(abs(slope+.55)/.18,2.0));
    hemitone*=1.0-.31*inset;
    float edge=.39*exp(-pow(abs(slope+.006)/(.023+.13*rough),2.0));
    edge*=1.0+.24*g.x;
    float ndh=clamp(dot(n,normalize(s+v)),0.,1.);
    float gloss=(.16+1.9*metal)*pow(ndh,2.34/(rough*rough)+9.);
    vec3 shaded=base*(1.-.66*metal)*(AmbientRGB*(.37+.52*sky)*(1.-.41*inset)
                   +DirectRGB*(.63*ndl)*(1.-.65*inset));
    shaded+=fresnel*(AmbientRGB*(hemitone+edge)+DirectRGB*gloss*ndl*(1.-.57*inset));
    shaded+=base*params.z*max(EmissionGain,0.0);
    vec3 c=max(shaded*max(Exposure,0.),vec3(0.));
    c=c/(1.0+.24*c);
    fragColor=vec4(pow(clamp(c,0.,1.),vec3(1./2.2)),1.);
}
