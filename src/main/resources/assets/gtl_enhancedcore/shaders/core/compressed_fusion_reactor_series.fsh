#version 150
uniform sampler2D Sampler0;
uniform vec3 EyeLocal;
uniform vec3 UpLocal;
uniform vec3 KeyLocal;
uniform vec3 LightRGB;
uniform float Load;
uniform float Phase;
uniform float Emission;
uniform float OpticalSurface;
in vec3 localPoint;
in vec3 localNormal;
in vec2 st;
flat in vec4 properties;
out vec4 fragColor;
const float TAU=6.28318530718;
void main(){
    vec3 n=normalize(localNormal),v=normalize(EyeLocal-localPoint);
    vec3 key=normalize(KeyLocal),up=normalize(UpLocal),r=reflect(-v,n);
    float ndv=max(0.,dot(n,v)), sun=max(0.,dot(n,key));
    float id=floor(properties.r*255.+.5),metal=properties.g,rough=properties.b;
    vec3 base=texture(Sampler0,st).rgb;
    float hemi=dot(n,up)*.5+.5;
    float horizon=dot(r,up);
    float sky=smoothstep(-.18,.18,horizon);
    float strip=exp(-abs(horizon-.21)*mix(21.,8.,rough));
    vec3 env=mix(vec3(.10,.112,.14),vec3(.55,.66,.79),sky)+vec3(.45,.48,.50)*strip;
    float gloss=pow(max(dot(r,key),0.),mix(156.,28.,rough));
    vec3 fresnel=mix(vec3(.062),base*.80,metal);
    fresnel+=(1.-fresnel)*pow(1.-ndv,4.);
    vec3 diffuse=base*(.52+.23*hemi+.37*sun)*(1.-.52*metal);
    vec3 rgb=(diffuse+env*fresnel*.84+gloss*mix(vec3(.4),base,metal)*.83)*LightRGB;
    float drive=clamp(Load,0.,1.);
    if(properties.a>.5){
        vec2 radial=vec2(localPoint.x,-(localPoint.z+24.));
        float theta=dot(radial,radial)>1e-8?atan(radial.y,radial.x):0.;
        float axial=localPoint.y+2.;
        float wave=.5+.5*cos(3.*theta+TAU*(.12*axial-3.*Phase)+id*.55);
        float pulse=.5+.5*cos(TAU*(4.*Phase)+axial*.86);
        // Indicators keep a low pilot glow. Work-only surfaces are also suppressed on the CPU.
        float gain=(id<9.5) ? (.23+.12*wave+drive*(.36+.23*pulse)) :
                   (drive*(.83+.15*wave+.15*pulse));
        vec3 core=mix(base,vec3(.85,.97,1.),(id>=9.5 ? .24 : .06)*pow(ndv,3.));
        rgb=mix(rgb,core*gain+rgb*.33,clamp(Emission,0.,1.));
    }
    fragColor=vec4(clamp(rgb,0.,1.),(properties.a>.5&&Emission>.01)?OpticalSurface:1.);
}
