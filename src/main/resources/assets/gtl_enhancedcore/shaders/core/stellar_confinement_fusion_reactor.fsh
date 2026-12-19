#version 150
#moj_import <gtl_enhancedcore:machine_finish.glsl>
uniform sampler2D Sampler0;
uniform mat3 NormalToWorld;
uniform sampler2D Sampler1;
uniform float Exposure;
uniform float Frame;
uniform float Pass;
uniform float State;
in vec2 uv;
in vec3 normal;
in vec3 work;
in vec3 ray;
in vec3 localView;
in vec3 localPos;
in vec3 side;
flat in vec4 material;
out vec4 fragColor;
vec3 plate(int k,int level){
 int w=64>>level;ivec2 cell=ivec2(k%4,k/4)*w;
 ivec2 p=level==0?ivec2(0):ivec2(256,256-8*w);
 return texelFetch(Sampler0,p+cell+ivec2(fract(uv)*float(w)),0).rgb;
}
vec4 clouds(vec3 p){
 return .42*texture(Sampler1,p.yz+.29*p.x)+.33*texture(Sampler1,p.zx-.27*p.y)+.25*texture(Sampler1,p.xy+.45*p.z);
}
void main(){
 float t=6.283185307*Frame/192.;int k=int(round(material.a*255.));
 vec3 n=normalize(normal),v=-normalize(ray),g=normalize(side);
 vec3 p=work-vec3(0.,56.,0.);float x=abs(p.x),r=length(p.yz);
 float facing=abs(dot(g,v));float fres=pow(clamp(1.-facing,0.,1.),2.25);
 float flow=.5+.5*cos(x*.41+6.*t);float burn=.5+.5*cos(4.*t);
 vec3 wav=vec3(sin(t),cos(2.*t),sin(3.*t));
 if(Pass>2.5){
    if(dot(ray,side)>0.)discard;
    vec3 dir=normalize(localView);vec3 q=localPos-dir*dot(dir,localPos);float rad=dot(q,q);
    if(rad>=1.)discard;
    float fog=exp(-4.5*rad)*(1.-smoothstep(.55,1.,rad));float turbulence=clouds(q*.66+.06*wav).b;
    vec3 tint=k==14?vec3(.74,.30,.071):k==15?vec3(.07,.26,.42):vec3(.042,.147,.32);
    fragColor=vec4(Exposure*fog*tint*(.34+.42*turbulence),0.);return;
 }
 vec2 dd=fwidth(uv)*61.;float lod=clamp(log2(max(max(dd.x,dd.y),1.)),0.,6.);
 vec3 albedo=mix(plate(k,int(lod)),plate(k,min(int(lod)+1,6)),fract(lod));
 if(Pass>1.5){
    vec4 gas=clouds(vec3(x*.022,p.yz*.044)+.06*wav);float w=.27+.61*gas.b+.39*flow;
    vec3 hot=k==14?vec3(.885,.101,.025):k==15?vec3(.90,.51,.17):vec3(.068,.39,.99);
    fragColor=vec4(hot*w*(.16+.36*facing)*(.47+albedo.r*.58)*max(Exposure,.85),0.);return;
 }
 if(k<12){
    // Local plasma bounce remains additive to the ambient alloy response.
    bool trim=k==3 || k==5;
    vec3 c=k<9 ? machinePanel(albedo,n,normalize(NormalToWorld*v),trim,lod,machineFace(n))
               : albedo*(.75+.19*step(.5,State))+.11*material.rgb;
    vec3 delta=vec3(clamp(p.x,-46.,46.),0.,0.)-p;
    c+=step(.5,State)*vec3(.086,.38,.62)*max(0.,dot(normalize(delta),g))*(.30+.70*flow)*exp(-length(delta)*.052);
    fragColor=vec4(Exposure*c+step(8.5,float(k))*material.rgb*(1.-Exposure)*.57,1.);return;
 }
 // Axial advection in co-rotating filament space. No UV seam at the polar singularity.
 float core=1.-smoothstep(10.,19.,x);float a=t*2.+x*.07;
 vec3 b=vec3(x*.020+.12*cos(a),localPos.yz*.035+.045*wav.yz);
 vec4 body=clouds(b);vec3 curl=vec3(body.g-body.r,body.b-body.g,body.r-body.b);
 vec4 fine=clouds(b*2.74+curl*.18+vec3(.18*sin(a),.11*cos(a),.09*sin(a)));
 vec4 eddy=clouds((b+curl*.195)*1.52+.11*wav);
 float heat=clamp((body.b*.61+fine.g*.36+eddy.r*.51-.50)*1.86+.114*flow,.0,1.);
 float ridges=1.-smoothstep(.02,.128,abs(eddy.b-.444+.33*(fine.b-.48)));
 float lens=pow(facing,2.);float pinch=core*(.12+.18*burn);
 vec3 c=mix(vec3(.037,.06,.255),vec3(.091,.487,.991),smoothstep(.15,.64,heat));
 c=mix(c,vec3(.56,.935,1.0),smoothstep(.55,.96,heat+.096*ridges));
 c+=vec3(.30,.34,.37)*ridges*(.15+.88*heat)+lens*.13;
 c+=vec3(.94,.69,.29)*pinch*(.38+.75*heat);
 c+=vec3(.97,.29,.066)*fres*(.48+.83*body.r);
 fragColor=vec4(c*(.88+.12*Exposure),1.);
}
