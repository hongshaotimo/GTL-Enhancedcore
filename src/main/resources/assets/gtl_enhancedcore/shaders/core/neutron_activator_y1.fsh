#version 150
uniform sampler2D Sampler0;
uniform vec3 SunVS;
uniform vec3 UpVS;
uniform vec3 AmbientRGB;
uniform vec3 DirectRGB;
uniform float EmissionGain;
uniform float Exposure;
uniform float ColumnHeight;
// x=stored fraction, y=charge events, z=confirmed work envelope, w=visual phase [0,1).
uniform vec4 Nva;
in vec3 N;
in vec3 eye;
in vec3 pos;
in vec2 meters;
flat in vec4 finish;
out vec4 fragColor;
const vec3 profile[17]=vec3[17](
    vec3(0.74000,0.36000,0.00000),
    vec3(0.85000,0.26800,0.00000),
    vec3(0.91000,0.21400,0.00000),
    vec3(0.78000,0.31000,0.00000),
    vec3(0.82000,0.29500,0.00000),
    vec3(0.71000,0.39000,0.00000),
    vec3(0.34000,0.53000,0.00000),
    vec3(0.59000,0.36500,0.00000),
    vec3(0.77000,0.31200,0.00000),
    vec3(0.41000,0.27600,1.26000),
    vec3(0.28000,0.22500,2.55000),
    vec3(0.31000,0.26600,2.05000),
    vec3(0.21000,0.23000,3.32000),
    vec3(0.80000,0.38000,0.00000),
    vec3(0.08000,0.34000,3.15000),
    vec3(0.13000,0.31000,3.75000),
    vec3(0.21000,0.28000,2.50000));
const float PI=3.14159265;
float sqr(float x) { return x*x; }
void main() {
    int k=clamp(int(finish.a*255.+.5),0,17-1);
    vec3 p=profile[k];
    vec3 tex=texture(Sampler0,meters).rgb;
    float m=p.x;
    float rough=clamp(p.y+.21*(tex.g-.5),.16,.78);
    vec3 base=pow(max(finish.rgb,vec3(0.)),vec3(2.2))*(.66+.68*tex.r);
    vec3 n=normalize(N);
    vec3 v=normalize(-eye);
    vec3 l=normalize(SunVS);
    vec3 up=normalize(UpVS);
    vec3 h=normalize(l+v);
    float nv=clamp(dot(n,v),.02,1.);
    float nl=clamp(dot(n,l),0.,1.);
    float nh=clamp(dot(n,h),0.,1.);
    float vh=clamp(dot(v,h),0.,1.);
    float a2=sqr(sqr(rough));
    float D=a2/(PI*sqr(nh*nh*(a2-1.)+1.)+.0001);
    float s=sqr(rough+1.)/8.;
    float G=(nv/(nv*(1.-s)+s))*(nl/(nl*(1.-s)+s));
    vec3 f0=mix(vec3(.046),base,m);
    vec3 F=f0+(1.-f0)*pow(1.-vh,5.);
    vec3 spec=F*D*G/(4.*nv*max(.01,nl));
    vec3 diffuse=base*(1.-.76*m);
    vec3 r=reflect(-v,n);
    float sky=.35+.65*smoothstep(-.27,.47,dot(r,up));
    float rim=pow(1.-nv,4.);
    float horizon=exp(-sqr(dot(r,up)-.16)/(.007+.14*rough));
    vec3 env=AmbientRGB*(sky*vec3(.83,.93,1.08)+horizon*(1.-rough)*.68);
    vec3 lit=diffuse*(AmbientRGB*(.84+.16*dot(n,up))+DirectRGB*nl);
    lit+=env*(f0+(1.-f0)*rim)*(.86-.38*rough)+DirectRGB*nl*min(spec,vec3(2.65));
    float work=clamp(Nva.z,0.,1.);
    float charge=clamp(Nva.y,0.,1.);
    float frac=clamp(Nva.x,0.,1.);
    float hgt=clamp(ColumnHeight,4.,200.);
    float y=pos.y+1.5;
    float glow=0.;
    if (k==9) {
        glow=(.066+.38*charge+.52*frac)*mix(.115,1.,step(y,3.4+(hgt-.8)*frac));
    } else if (k==11) {
        glow=.047+.62*charge+.31*work;
    } else if (k==10 || k==12) {
        glow=.029+.971*work;
    } else if (k>=14) {
        if (work<=.0001 || EmissionGain<=0.) discard;
        float q=k==14?.87:(k==15?4.:1.5);
        float speed=k==14?7.:(k==15?10.:4.);
        float duty=k==14?.756:(k==15?.305:.325);
        float wave=q*y-speed*Nva.w;
        float footprint=fwidth(wave);
        if (footprint<.68 && fract(wave)>duty) discard;
        float position=.5-.5*cos(2.*PI*Nva.w);
        float yy=pos.z>3.?hgt+6.-y:y;
        float head=4.48+(hgt-2.96)*position;
        glow=work*(.15+.85*clamp(1.-abs(yy-head),0.,1.))*(footprint>=.68?duty:1.);
        lit*=work;
    }
    vec3 radiance=max(vec3(0.),lit+base*max(0.,EmissionGain)*p.z*glow);
    vec3 value=max(vec3(.0),radiance*Exposure);
    // Soft shoulder; no extra additive pass, scene light injection, bloom or depth bias.
    fragColor=vec4(pow(value/(1.+value),vec3(1./2.2)),1.);
}
