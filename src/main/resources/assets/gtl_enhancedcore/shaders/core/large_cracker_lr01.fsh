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
const vec3 finishes[21]=vec3[21](
    vec3(0.7100, 0.4300, 0.0000),
    vec3(0.6000, 0.4800, 0.0000),
    vec3(0.7700, 0.4000, 0.0000),
    vec3(0.8200, 0.3400, 0.0000),
    vec3(0.8900, 0.3000, 0.0000),
    vec3(0.8600, 0.2800, 0.0000),
    vec3(0.7300, 0.4400, 0.0000),
    vec3(0.8300, 0.3700, 0.0000),
    vec3(0.7300, 0.4300, 0.0000),
    vec3(0.5300, 0.4700, 0.0000),
    vec3(0.6100, 0.4000, 0.0000),
    vec3(0.7800, 0.3800, 0.0000),
    vec3(0.7200, 0.3600, 0.0000),
    vec3(0.7400, 0.3500, 0.0000),
    vec3(0.6300, 0.4100, 0.0000),
    vec3(0.1700, 0.2600, 2.2900),
    vec3(0.1300, 0.2500, 3.2500),
    vec3(0.1000, 0.2200, 4.0300),
    vec3(0.1900, 0.2500, 2.0900),
    vec3(0.1200, 0.2500, 3.1700),
    vec3(0.2300, 0.3300, 0.4000)
);
void main(){
    int code=clamp(int(swatch.a*255.0+0.5)-1,0,21-1);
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
    // The native stainless roof shades both coil banks. The holder is dark, not the etched heat line.
    // This local approximation does not mask triangles, emit world light or project through voxels.
    float a=abs(pointCell.z-3.94);
    float cavity=(1.-smoothstep(6.93,7.91,abs(pointCell.x)))*
                smoothstep(.24,.48,pointCell.y)*(1.-smoothstep(2.25,2.70,pointCell.y));
    float inset=(1.-smoothstep(2.12,2.42,a))*cavity;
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
