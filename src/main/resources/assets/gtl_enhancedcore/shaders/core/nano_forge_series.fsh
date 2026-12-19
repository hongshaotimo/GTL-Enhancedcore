#version 150
uniform sampler2D Sampler0;
uniform vec3 SunVS, UpVS, AmbientRGB, DirectRGB;
uniform float Cycle, Load, Stage, Pilot;
in vec3 vView, vNormal;
in vec2 vUV;
flat in vec4 vFinish;
out vec4 fragColor;
vec3 linear(vec3 c) {
    return mix(c/12.92, pow((c+.055)/1.055, vec3(2.4)), step(.04045,c));
}
vec3 screenRGB(vec3 c) {
    return mix(c*12.92, 1.055*pow(max(c,vec3(0)),vec3(1.0/2.4))-.055, step(.0031308,c));
}
float wave(float path, float cycle, float r) {
    float d=fract(cycle-path);
    return (1.0-smoothstep(.023,r,d))*smoothstep(0.0,.018,d);
}
void main() {
    vec3 n=normalize(vNormal), v=normalize(-vView), sun=normalize(SunVS), up=normalize(UpVS);
    float metal=vFinish.g, rough=clamp(vFinish.b,.16,.76), route=vFinish.a;
    int mat=int(floor(vFinish.r*255.0+.5));
    vec3 albedo=linear(texture(Sampler0,vUV).rgb);
    float nL=max(dot(n,sun),0.0), nV=max(dot(n,v),.035);
    vec3 halfV=normalize(sun+v);
    float nH=max(dot(n,halfV),0.0), vH=max(dot(halfV,v),.001);
    float a=rough*rough, a2=a*a;
    float ggx=a2/(3.14159*pow(max(.001,nH*nH*(a2-1.0)+1.0),2.0));
    float k=pow(rough+1.0,2.0)*.125;
    float G=(nL/(nL*(1.0-k)+k+1e-4))*(nV/(nV*(1.0-k)+k+1e-4));
    vec3 F0=mix(vec3(.036),albedo,metal);
    vec3 F=F0+(1.0-F0)*pow(1.0-vH,5.0);
    vec3 reflected=reflect(-v,n);
    float sky=.19+.81*smoothstep(-.18,.78,dot(reflected,up));
    float card=.30+.62*pow(max(0.0,dot(reflected,normalize(sun+up*.45))),8.5);
    vec3 ambient=(albedo*(1.0-metal)*(.45+.38*nL)+F0*(.44*sky+card*.61))*AmbientRGB;
    vec3 direct=(albedo*(1.0-metal)*nL*.36+min(vec3(1.6),F*ggx*G/(max(.12,4.0*nV))))*DirectRGB;
    vec3 color=ambient+direct;
    if(mat>=10) {
        int ch=mat-9;
        float early=wave(route,Cycle,.125);
        float late=wave(route,fract(Cycle+.32),.077)*step(.54,route);
        float iris=pow(early,2.1);
        float held=floor(route*9.0)/9.0;
        float gate=wave(held,fract(Cycle-.095),.115);
        float sparkle=pow(max(0.0,cos(6.28318*(Cycle*2.0-route*5.0))),8.0);
        vec3 tint=vec3(.20,.64,1.0);
        float e=.023;
        if(ch==1){ tint=vec3(.054,.45,.62); e=.16*Pilot+Load*.16*gate; }
        if(ch==2){ tint=vec3(.13,.69,.95); e=.022+Load*(.21+1.17*early+.40*late); }
        if(ch==3){ tint=vec3(.34,.15,.86); e=.016+Load*(.12+.97*gate)*smoothstep(.37,.68,route+.26); }
        if(ch==4){ tint=vec3(.47,.83,.99); e=.045+Load*(.16+1.75*iris+.38*late*sparkle); }
        if(ch==5){ tint=vec3(.75,.88,1.0); e=.018+Load*(1.31*late+.22*gate); }
        if(ch==6){ tint=vec3(.62,.18,.67); e=.021+Load*(.14+1.12*early)*clamp(.48+Stage*.13,0.0,1.0); }
        color+=tint*(1.0-exp(-e*1.13))*(.73+.27*nV);
    }
    fragColor=vec4(clamp(screenRGB(1.0-exp(-color*1.16)),0.0,1.0),1.0);
}
