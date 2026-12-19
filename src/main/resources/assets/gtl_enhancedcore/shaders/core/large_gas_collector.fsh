#version 150
uniform sampler2D Sampler0;
uniform vec3 KeyLocal;
uniform vec3 UpLocal;
uniform vec3 EyeLocal;
uniform vec3 LightRGB;
uniform float Phase;
uniform float Load;
uniform float Emission;
in vec3 point;
in vec3 normal;
in vec2 texCoord;
flat in vec4 matData;
out vec4 fragColor;
const float TAU=6.28318530718;
void main(){
    vec3 n=normalize(normal),u=normalize(UpLocal),l=normalize(KeyLocal);
    vec3 v=normalize(EyeLocal-point);
    vec3 ref=reflect(-v,n);
    vec3 base=texture(Sampler0,texCoord).rgb;
    float id=floor(matData.r*255.+.5);
    float hemi=.5+.5*dot(n,u),sun=max(dot(n,l),0.0),ndv=max(dot(n,v),.0);
    float clampedLoad=clamp(Load,0.,1.);
    if(matData.a>.5 && id>=12.0 && id<=13.0){
        // Existing vertex surface stays fixed; mask travels from the detached tip toward the real intake.
        vec2 UV=clamp((fract(texCoord*4.)-.016)/.968,0.,1.);
        float edge=sin(3.14159265359*UV.y);
        float wave=sin(TAU*(3.45*UV.y-4.*Phase+.115*sin(TAU*(UV.x*.8+.53*UV.y))+(id-12.)*.16));
        float advection=pow(.5+.5*wave,3.2);
        float falloff=.74+.26*abs(dot(n,v));
        float opacity=clampedLoad*(.027+.43*advection)*pow(max(edge,0.),.77)*falloff;
        vec3 diffuse=base*(.69+.20*sun+.11*hemi)*LightRGB;
        vec3 emission=base*Emission*clampedLoad*(.22+.15*advection);
        fragColor=vec4(clamp(diffuse+emission,0.,1.),opacity);
    } else {
        float rough=matData.b,metal=matData.g;
        float spec=pow(max(dot(ref,l),0.),mix(98.,12.,rough));
        float lip=pow(1.-ndv,4.);
        float strip=exp(-abs(dot(ref,u)-.24)*mix(14.,3.,rough));
        vec3 sky=mix(vec3(.70,.66,.60),vec3(.80,.92,1.),smoothstep(-.2,.62,dot(ref,u)));
        vec3 metallic=base*sky*(.41+.36*hemi+.17*sun+.28*strip)+vec3(1.,.92,.83)*(.54*spec+.07*lip);
        vec3 diffuse=base*(.48+.23*hemi+.38*sun)+.09*spec;
        fragColor=vec4(clamp(mix(diffuse,metallic,.83*metal)*LightRGB,0.,1.),1.);
    }
}
