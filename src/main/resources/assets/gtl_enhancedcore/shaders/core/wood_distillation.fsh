#version 150
uniform sampler2D Sampler0;
uniform vec3 EyeLocal;
uniform vec3 UpLocal;
uniform vec3 KeyLocal;
uniform vec3 LightRGB;
uniform float Load;
uniform float Phase;
uniform float Emission;
in vec3 rootPos;
in vec3 rootN;
in vec2 tc;
flat in vec4 md;
out vec4 fragColor;
const float TAU=6.28318530718;
void main(){
    vec3 n=normalize(rootN),u=normalize(UpLocal),l=normalize(KeyLocal),v=normalize(EyeLocal-rootPos);
    vec3 ref=reflect(-v,n);
    float id=floor(md.r*255.+.5), metallic=md.g, rough=md.b;
    float ndv=max(dot(n,v),0.);
    float sun=max(dot(n,l),0.);
    float hemi=.5+.5*dot(u,n);
    vec3 diffuse=texture(Sampler0,tc).rgb;
    float hotness=clamp(Load,0.,1.);
    if(id==14. && md.a>.5){
        // Neutral quartz is a hollow separate mesh; opacity stays below .38 at grazing angles.
        float edge=pow(1.-ndv,3.4);
        vec3 glint=diffuse*LightRGB*(.36+.32*sun+.17*hemi)+.18*pow(max(dot(ref,l),0.),26.)*LightRGB;
        fragColor=vec4(clamp(glint,0.,1.),.09+.28*edge);
    } else if(id==12. || id==13.){
        vec2 s=(fract(tc*4.)-.016)/.968;
        float phase=TAU*Phase;
        float flow=sin(TAU*((id==13.?5.9:2.2)*s.y+.115*sin(s.x*TAU*3.)-3.*Phase));
        float streak=pow(.5+.5*sin(TAU*(s.y*11.7+s.x*.5)-4.*phase),2.8);
        float wave=.58+.24*flow+.15*streak;
        float alpha=1.;
        vec3 body=diffuse*(.57+.42*sun+.19*hemi)*LightRGB;
        vec3 emission=diffuse*(id==12.?.76:.44)*wave*Emission*hotness;
        vec3 flare=vec3(.12,.06,.012)*max(wave-.61,0.)*(id==12.?1.:0.);
        fragColor=vec4(clamp(body+emission+flare*Emission*hotness,0.,1.),alpha);
    } else {
        vec3 sky=mix(vec3(.69,.59,.50),vec3(.83,.93,1.),smoothstep(-.24,.53,dot(ref,u)));
        float spec=pow(max(dot(ref,l),0.),mix(103.,14.,rough));
        float ax=exp(-abs(dot(ref,u)-.18)*mix(14.,4.5,rough));
        float fres=pow(1.-ndv,4.5);
        vec3 glossy=diffuse*sky*(.35+.34*hemi+.21*sun+.31*ax)+vec3(1.,.91,.77)*(.52*spec+.069*fres);
        vec3 body=diffuse*(.49+.27*hemi+.36*sun)+.09*spec;
        fragColor=vec4(clamp(mix(body,glossy,.83*metallic)*LightRGB,0.,1.),1.);
    }
}
