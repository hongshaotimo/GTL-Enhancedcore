#version 150
uniform sampler2D Sampler0;
uniform sampler2D Sampler1;
uniform float Exposure;
uniform float Daylight;
uniform float OpticalSurface;
uniform vec4 SiteSky;
uniform vec4 SiteBlock;
uniform float State, Frame, Pass;
in vec3 normalWorld;
in vec3 toEye;
in vec3 cell;
in vec2 uv;
flat in vec3 tags;
out vec4 color;
float site(vec4 v) {
    float axial=smoothstep(3.5,6.5,cell.z);
    float edge=smoothstep(2.0,4.2,abs(cell.x))*(1.-smoothstep(7.5,9.8,cell.y));
    float top=smoothstep(7.0,10.0,cell.y);
    return mix(mix(mix(v.x,v.y,axial),v.z,edge),v.w,top);
}
void main(){
    if(Pass>.5)discard;
    vec3 tone=texture(Sampler0,uv).rgb;
    vec3 track=texture(Sampler1,uv).rgb;
    float metal=track.r, rough=clamp(track.g,.17,.76);
    vec3 N=normalize(normalWorld);
    vec3 V=normalize(toEye);
    vec3 t=normalize(cross(N,abs(N.y)>.94?vec3(0.,0.,1.):vec3(0.,1.,0.)));
    N=normalize(N+t*.22*(track.b-.5));
    vec3 R=reflect(-V,N);
    vec3 sun=normalize(vec3(-.43,.76,-.48));
    float localSky=site(SiteSky);
    float sky=localSky*min(clamp(Daylight,0.,1.),clamp(Exposure,0.,1.));
    float lamp=site(SiteBlock);
    vec3 daylight=vec3(.066,.078,.099)+vec3(.91,.93,.91)*sky;
    vec3 room=max(daylight,vec3(.98,.79,.58)*lamp);
    float head=max(0.,dot(N,sun));
    float hemi=.5+.5*N.y;
    float band=exp(-abs(R.y-.24)/(.018+.45*rough));
    float lower=exp(-abs(R.y+.39)/(.024+.69*rough));
    float gleam=pow(max(dot(R,sun),0.),mix(90.,6.,rough));
    float fresnel=pow(1.-clamp(dot(N,V),0.,1.),4.0);
    vec3 env=mix(vec3(.36,.43,.48),vec3(.64,.82,.94),smoothstep(-.30,.63,R.y));
    vec3 matte=tone*(.54+.24*hemi+.22*head);
    vec3 shiny=tone*(.40+.60*env+.38*band+.105*lower);
    float line=(.26*band+.24*gleam)*(1.-rough)+.13*fresnel;
    vec3 surface=mix(matte,shiny,metal)+mix(vec3(1.),tone,.49*metal)*line;
    int kind=int(tags.b*255.+.5);
    // Only the native material target supports a lightmap. Leave the active
    // indicator pass, direct rendering and JEI on their original lighting path.
    if(OpticalSurface>1.5 && kind==0) {
        // RGBA16F represents each step of 1/256 exactly in [4,8).
        // Two five-bit samples carry block and sky light in half-level steps.
        vec2 light=floor(clamp(vec2(lamp,localSky),0.,1.)*30.+.5);
        color=vec4(surface,4.+(light.x+32.*light.y)/256.);
        return;
    }
    vec3 lit=room*surface;
    if(kind>0 && State>=0.) {
        float wave=.55+.45*pow(max(0.,cos(Frame/192.*12.5663706+tags.g*6.2831853)),4.);
        float gain=kind==1?.14:0.;
        if(State>.5)gain+=wave*(kind==3?.86:kind==4?.57:.68);
        vec3 lens=kind==1?vec3(.14,.85,.77):kind==2?vec3(1.,.58,.19):
                  kind==3?vec3(.40,.85,1.):vec3(.77,.43,.97);
        float drive=clamp(gain,0.,.93);
        lit=mix(lit,max(lit,lens),drive)+lens*.105*drive*drive;
    }
    color=vec4(clamp(lit,0.,1.),1.);
}
