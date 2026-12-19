#version 150
// FR-M1. One solid, depth-tested pass. No bloom, no scene colour lookup.
uniform sampler2D Sampler0; // brushed base pigment/tint
uniform sampler2D Sampler1; // R metal, G roughness, B tooth
uniform float State;
uniform float Frame;
uniform float Exposure;
uniform float Pass;
uniform float Daylight;
// Sky & block light [0..1], sector order north panel, rear, shoulders, crown
uniform vec4 SiteSky;
uniform vec4 SiteBlock;
in vec2 vUV;
in vec3 vToEye;
in vec3 vNormal;
in vec3 vAnchor;
flat in vec3 vTags;
out vec4 fragColor;
const float TAU=6.28318530718;
float pulse(int group,float phase) {
    float t = (Frame/192.0)*TAU;
    if(group==1) return .53+2.24*pow(max(0.0,cos(2.0*t+phase*TAU)),6.0);
    if(group==2) return .39+2.92*pow(max(0.0,cos(3.0*t-phase*TAU)),4.0);
    if(group==3) return .64+3.55*pow(max(0.0,cos(3.0*t-phase*TAU)),5.0);
    return 0.0;
}
float atSite(vec4 l) {
    float axial=smoothstep(.5,7.5,vAnchor.z);
    float side=smoothstep(5.28,5.91,abs(vAnchor.x));
    float roof=smoothstep(10.51,11.41,vAnchor.y)*smoothstep(1.15,2.4,min(vAnchor.z,8.0-vAnchor.z));
    return mix(mix(mix(l.x,l.y,axial),l.z,side),l.w,roof);
}
void main() {
    if(Pass>.5) discard;
    vec3 albedo=texture(Sampler0,vUV).rgb;
    vec3 m=texture(Sampler1,vUV).rgb;
    float metal=m.r, rough=clamp(m.g,.18,.78);
    vec3 V=normalize(vToEye);
    vec3 N=normalize(vNormal);
    // UV micro-grooves perturb response, never the surface or its contact depth.
    vec3 tangent=cross(N,abs(N.y)>.97?vec3(1,0,0):vec3(0,1,0));
    N=normalize(N+normalize(tangent)*(m.b-.50)*.32);
    vec3 R=reflect(-V,N);
    float edge=pow(1.0-clamp(dot(V,N),.0,1.0),4.0);
    float up=clamp(.5+.5*N.y,0.,1.);
    vec3 key=normalize(vec3(.43,.77,-.48));
    float sun=max(dot(N,key),.0);
    float sky=atSite(SiteSky)*min(clamp(Daylight,0.,1.),clamp(Exposure,0.,1.));
    float lamp=atSite(SiteBlock);
    vec3 room=vec3(.086,.095,.113)+vec3(.91,.90,.89)*sky;
    room=max(room,vec3(.99,.78,.56)*lamp);
    float band=exp(-abs(R.y-.43)/(rough*.34+.021));
    float soft=exp(-abs(R.y+.065)/(rough*.67+.035));
    float glint=pow(max(.0,dot(R,key)),mix(108.,8.,rough));
    vec3 reflected=mix(vec3(.43,.39,.36),vec3(.82,.92,1.03),smoothstep(-.55,.39,R.y));
    reflected+=vec3(.37,.42,.47)*band+vec3(.14,.115,.085)*soft;
    vec3 base=albedo*(.65+.22*up+.15*sun);
    vec3 conductor=albedo*(.34+reflected*.61);
    float angular=(.08+.11*metal)*edge+(.23*band+.39*glint)*(1.0-rough);
    vec3 lit=room*(mix(base,conductor,metal)+mix(vec3(1),albedo,.61*metal)*angular);
    int tag=int(255.0*vTags.r+.5);
    int group=int(255.0*vTags.b+.5);
    if(State>.5 && group>0 && (tag==10 || tag==11)) {
        vec3 lens=tag==10?vec3(.085,.81,.98):vec3(1.,.416,.068);
        float drive=1.0-exp(-.91*pulse(group,vTags.g));
        lit=mix(lit,lens,drive)+vec3(.115,.089,.061)*drive*drive;
    }
    fragColor=vec4(clamp(lit,0.,1.),1.0);
}
