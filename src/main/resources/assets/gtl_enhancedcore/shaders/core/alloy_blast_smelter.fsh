#version 150
uniform sampler2D Sampler0;
uniform vec3 KeyLocal;
uniform vec3 UpLocal;
uniform vec3 EyeLocal;
uniform vec3 LightRGB;
uniform float Phase;
uniform float Load;
uniform float Emission;
in vec2 vUV;
in vec3 vNormal;
in vec3 vPoint;
flat in vec4 vMaterial;
out vec4 fragColor;
const float tau=6.283185307;
void main(){
    vec3 n=normalize(vNormal);
    vec3 v=normalize(EyeLocal-vPoint);
    vec3 u=normalize(UpLocal);
    vec3 l=normalize(KeyLocal);
    float id=floor(vMaterial.r*255.+.5);
    float metal=vMaterial.g;
    float rough=vMaterial.b;
    float nv=max(dot(n,v),0.);
    vec3 r=reflect(-v,n);
    vec3 texel=texture(Sampler0,vUV).rgb;
    vec3 sky=mix(vec3(.58,.52,.46),vec3(.84,.91,1.0),smoothstep(-.12,.5,dot(u,r)));
    float key=max(0.,dot(n,l));
    float hemi=.50+.50*dot(n,u);
    float fres=pow(1.-nv,5.);
    float spec=pow(max(0.,dot(r,l)),mix(105.,12.,rough));
    float horizon=exp(-abs(dot(u,r)-.15)*mix(17.,4.,rough));
    vec3 reflectedColor=sky*(.39+.40*hemi+.21*key)+vec3(1.,.88,.74)*(.59*spec+.34*horizon);
    vec3 diffuse=texel*(.56+.16*hemi+.30*key);
    vec3 body=mix(diffuse,texel*reflectedColor,.83*metal);
    body+=(1.-rough)*((.29*spec+.04*horizon)+fres*(.25*sky+.08));
    vec3 color=LightRGB*body;
    if(vMaterial.a>.5 && id>=11. && id<=13.){
        vec2 uv=(fract(vUV*4.)-.016)/.968;
        float t=tau*Phase;
        float shot=sin(tau*4.*uv.y+1.5*sin(tau*(uv.x*3.+uv.y))-8.*t);
        float wave=sin(tau*8.*uv.y-13.*t+1.7*cos(3.*tau*uv.x));
        if(id==13.){
            vec2 d=uv-.5;
            float left=length(d+vec2(.231,-.044));
            float right=length(d-vec2(.231,.044));
            shot=sin(39.*left-6.*t)+.3*sin(55.*right-8.*t);
            wave=sin(34.*right-5.*t+.44*shot);
        }
        float fire=.83+.135*shot+.115*wave;
        float strength=clamp(Load,0.,1.)*clamp(Emission,0.,1.);
        vec3 hot=texel*(.85+.26*fire)+vec3(.08,.049,.019)*max(0.,fire-.53);
        hot+=vec3(.22,.153,.08)*smoothstep(.84,1.25,fire);
        color=mix(color,max(color,hot),strength);
    }
    fragColor=vec4(clamp(color,vec3(0.),vec3(1.)),1.);
}
