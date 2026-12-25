#version 150
uniform sampler2D Sampler0;
uniform vec3 SunVS;
uniform vec3 UpVS;
uniform vec3 AmbientRGB;
uniform vec3 DirectRGB;
uniform float EmissionGain;
uniform float Exposure;
uniform vec2 WorkTime;
in vec3 eye;
in vec3 N;
in vec3 cell;
in vec2 uv;
flat in vec4 finish;
out vec4 fragColor;
const vec3 props[16]=vec3[16](
 vec3(0.870000, 0.380000, 0.000000),
 vec3(0.890000, 0.290000, 0.000000),
 vec3(0.910000, 0.328000, 0.000000),
 vec3(0.890000, 0.365000, 0.000000),
 vec3(0.850000, 0.280000, 0.000000),
 vec3(0.780000, 0.392000, 0.000000),
 vec3(0.180000, 0.520000, 0.000000),
 vec3(0.920000, 0.274000, 0.000000),
 vec3(0.820000, 0.365000, 0.000000),
 vec3(0.530000, 0.360000, 0.320000),
 vec3(0.410000, 0.350000, 2.580000),
 vec3(0.550000, 0.330000, 1.710000),
 vec3(0.220000, 0.324000, 2.950000),
 vec3(0.120000, 0.300000, 3.150000),
 vec3(0.160000, 0.320000, 2.910000),
 vec3(0.820000, 0.390000, 0.000000)
);
float sq(float x) { return x*x; }
void main() {
    int f=clamp(int(finish.a*255.+.5),0,16-1);
    vec3 pr=props[f];
    vec3 atlas=texture(Sampler0,uv).rgb;
    vec3 n=normalize(N);
    vec3 up=normalize(UpVS);
    vec3 v=normalize(-eye);
    vec3 l=normalize(SunVS);
    vec3 h=normalize(v+l);
    float rough=clamp(pr.y+.25*(atlas.g-.5),.17,.78);
    vec3 base=pow(max(finish.rgb,vec3(0.)),vec3(2.2))*(.73+.54*atlas.r);
    float nl=clamp(dot(n,l),0.,1.);
    float nv=clamp(dot(n,v),.016,1.);
    float nh=clamp(dot(n,h),0.,1.);
    float vh=clamp(dot(v,h),0.,1.);
    float a2=sq(sq(rough));
    float D=a2/(3.14159265*sq(nh*nh*(a2-1.)+1.)+.0001);
    float k=sq(rough+1.)/8.;
    float G=(nv/(nv*(1.-k)+k))*(nl/(nl*(1.-k)+k));
    vec3 f0=mix(vec3(.048),base,pr.x);
    vec3 F=f0+(1.-f0)*pow(1.-vh,5.);
    vec3 brdf=F*D*G/(4.*nv*max(nl,.01));
    float seen=dot(reflect(-v,n),up);
    float sky=smoothstep(-.22,.44,seen);
    float horizon=exp(-sq(seen-.14)/(.004+.17*rough));
    vec3 env=AmbientRGB*(.34+vec3(.55,.63,.75)*sky+horizon*(1.-rough)*.84);
    vec3 lit=base*(1.-.78*pr.x)*(AmbientRGB*(.86+.14*dot(n,up))+DirectRGB*nl);
    lit+=env*(f0+(1.-f0)*pow(1.-nv,4.))*(.88-.39*rough)+DirectRGB*nl*min(brdf,vec3(2.7));
    float w=clamp(WorkTime.x,0.,1.);
    float glow=0.;
    if (f==9 || f==11) glow=mix(.16,1.,w);
    if (f==10 || f==12) glow=mix(.035,1.,w);
    if (f==13 || f==14) {
        if (w<=.0001 || EmissionGain<=0.) discard;
        float a=atan(cell.y-9.5,cell.x);
        float s=f==13?1.:-1.;
        glow=w*(.14+.86*pow(fract(a*.318309886-4.*WorkTime.y*s),2.8));
        lit*=w;
    }
    vec3 L=max(vec3(0.),(lit+base*pr.z*glow*max(0.,EmissionGain))*Exposure);
    fragColor=vec4(pow(L/(1.+L),vec3(1./2.2)),1.);
}
