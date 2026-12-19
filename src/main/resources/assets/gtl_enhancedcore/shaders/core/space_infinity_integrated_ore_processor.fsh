#version 150
#moj_import <gtl_enhancedcore:machine_finish.glsl>
uniform sampler2D Sampler0;
uniform mat3 NormalToWorld;
uniform sampler2D Sampler1;
uniform float Exposure;
uniform float OreFrame;
uniform float GlowPass;
in vec2 uv;
in vec3 normal;
in vec3 work;
in vec3 ray;
in vec3 stone;
in vec3 stoneN;
in vec3 localView;
flat in mat3 axisMatrix;
flat in vec3 side;
flat in vec4 material;
out vec4 fragColor;
vec3 readPixel(int k,int level){
    int w=64>>level;
    ivec2 p=(level==0 ? ivec2(0) : ivec2(256,256-8*w))+ivec2(k%4,k/4)*w;
    return texelFetch(Sampler0,p+ivec2(floor(fract(uv)*float(w))),0).rgb;
}
float gate(float f,float a,float b,float c,float d){return smoothstep(a,b,f)*(1.-smoothstep(c,d,f));}

vec3 bb(float t){return vec3(1.42*t,1.05*t*t*t,.54*pow(max(0.,t),6.));}
vec3 mineral(bool interior,vec3 view,float hot,float f){
    vec3 q=stone*.0359;
    vec3 g=normalize(stoneN);vec3 w=pow(abs(g),vec3(4.));w/=w.x+w.y+w.z;
    vec4 x=texture(Sampler1,q.zy).rgba;vec4 y=texture(Sampler1,q.xz+.35).rgba;vec4 z=texture(Sampler1,q.xy+.74).rgba;
    vec4 v=x*w.x+y*w.y+z*w.z;
    vec3 d=vec3(0.,x.a-.5,x.b-.5)*w.x+vec3(y.b-.5,0.,y.a-.5)*w.y+vec3(z.b-.5,z.a-.5,0.)*w.z;
    vec3 n=normalize(axisMatrix*normalize(g-1.7*d));
    vec3 sun=normalize(vec3(-.68,.85,.25));
    float key=clamp(.14+dot(n,sun),0.,1.);float r=min(1.,abs(dot(n,view)));
    float metall=smoothstep(.05,.9,v.g);float base=.09+.72*v.r*v.r;
    vec3 rock=mix(vec3(.89,.81,.73),vec3(1.3,.82,.47),metall)*base;
    vec3 col=rock*(vec3(.28,.34,.44)+vec3(1.34,1.21,1.08)*key)*Exposure;
    col+=vec3(.25,.47,.64)*pow(1.-r,3.)*(.12+.68*v.r)*(.22+max(0.,n.y));
    float edge=pow(clamp(dot(n,normalize(sun+view)),0.,1.),20.);col+=edge*vec3(.75,.64,.37)*(.14+metall);
    float wave=.73+.27*sin(v.r*7.+.136*f+q.z*8.);float pulse=.9+.10*sin(f*.39+q.y*5.);
    float molten=interior ? (.15+.67*v.r+.26*metall+.12*wave) : (.04+.73*pow(max(0.,v.g),1.44)+.2*metall);
    float rim=pow(1.-r,2.)*mix(.24,.6,v.r);
    vec3 beam=normalize(vec3(73.,31.,-16.));vec3 radial=normalize(work-vec3(sign(work.x)*108.,12.,0.));
    float contact=exp(-5.*(1.-abs(dot(radial,beam))))*gate(f,18.,52.,125.,172.);
    col+=bb(clamp(molten*hot*pulse+contact*(.16+v.g*.77),0.,1.12));
    col+=vec3(1.,.29,.047)*(rim*.67+.02)*hot+vec3(.37,.69,.97)*contact*contact;
    if(work.x>0.)col=mix(col,col.bgr*vec3(.59,.94,1.03)+vec3(0.,.26,.035)*col.r,hot);
    vec3 high = max(col-.79,vec3(0.));
    return min(vec3(.79),col)+.21*(1.-exp(-high*4.76));
}
void main(){
    float f=OreFrame<0.?0.:mod(OreFrame+(work.x>44.?86.:0.),384.);int k=int(round(material.w*255.));vec3 view=normalize(-ray);vec3 fire=vec3(1.,.274,.038);
    float hot=gate(f,20.,119.,197.,299.);float event=gate(f,88.,120.,129.,171.);
    if(GlowPass>2.5){
        if(dot(ray,side)>=0.)discard;
        vec3 v=normalize(localView);vec3 p=stone-v*dot(stone,v);float r2=dot(p,p);if(r2>=1.)discard;
        float bloom=(exp(-r2*4.)*.24+exp(-r2*21.)*.54+1.2*exp(-r2*150.))*(1.-r2);
        float streak=exp(-abs(p.y)*56.)*exp(-r2*2.2)*(1.-r2);
        vec3 tint=mix(material.rgb,material.rgb*material.rgb,.69);
        fragColor=vec4(tint*(bloom+streak*.7)*(.9+.07*sin(.128*f)),0.);return;
    }
    if(GlowPass>1.5){
        if(dot(ray,side)>=0.)discard;
        float t=uv.x;float n=round(uv.y);
        if(n>7.) {
            float lane=n-8.;float core=lane<5.?1.:0.;
            float gain=gate(f,139.,196.,271.,320.);
            float path=t*(2.2+.24*mod(lane,4.))-.053*f-.32*lane;
            float advection=.5+.5*cos(6.283185*path+sin(path*3.6+lane)*.64);
            float pulse=pow(advection,4.)+.62*pow(.5+.5*cos(35.*path+2.*lane),6.);
            float falloff=smoothstep(.0,.35,t)*(1.-smoothstep(.94,1.,t));
            float incidence=max(0.,dot(view,normalize(side)));
            float amount=(.18+pulse*.7+.29*t*t)*gain*falloff*(incidence*incidence);
            vec3 tint=work.x<0.?vec3(1.,.26,.035):vec3(.065,.55,1.);
            fragColor=vec4(mix(tint,sqrt(tint),core*.81)*amount*(.71+.31*core),0.);return;
        }
        float ph=t*14.-(mod(n,2.)>.5?-1.:1.)*OreFrame*(14./384.)+.21*floor(n/2.);
        float wave=pow(.5+.5*cos(6.283185*ph),5.);float gain=(.24+wave*.93)*(1.-.023*n);
        float front=1.;
        fragColor=vec4(front*gain*material.rgb,0.);return;
    }
    if(k==8){
        vec3 n=normalize(side);float c=clamp(abs(dot(n,view)),0.,1.);
        vec4 a=texture(Sampler1,stone.xy*.43+.16*stone.z);
        float spec=pow(max(0.,dot(n,normalize(view+vec3(-.48,.69,.26)))),21.);
        float cut=.22+.49*max(0.,dot(n,normalize(vec3(.28,.85,.54))))+.63*a.r*a.r;
        vec3 tint=work.x<0.?vec3(.94,.49,.11):vec3(.15,.74,1.);
        vec3 gem=tint*cut*(.89+hot*.31)+sqrt(tint)*(.39*pow(1.-c,3.)+.63*a.g)+spec*vec3(.98,.91,.79);
        fragColor=vec4(gem,1.);return;
    }
    if(k==9 || k==10){fragColor=vec4(mineral(k==10,view,hot,f),1.);return;}
    vec2 a=64.*dFdx(uv),b=64.*dFdy(uv);float lod=clamp(.5*log2(max(1.,max(dot(a,a),dot(b,b)))),0.,6.);
    vec3 tex=mix(readPixel(k,int(lod)),readPixel(k,min(6,int(lod)+1)),fract(lod));
    vec3 n=normalize(normal);vec3 u=normalize(side);float lambert=dot(n*n,vec3(.61,n.y>0.?1.:.47,.8));
    if(work.x>0.)fire=vec3(.051,.65,1.);vec3 source=vec3(sign(work.x)*108.,12.,0.)-work;float d=length(source);float back=clamp(dot(normalize(source),u),.0,1.);
    vec3 col;
    if(k<8){
        bool trim=k==6 || k==7;
        col=machinePanel(tex,n,normalize(NormalToWorld*view),trim,lod,lambert)*Exposure;
    } else {
        float gloss=pow(max(dot(normalize(vec3(-.48,.84,.21)+view),u),0.),26.);
        float rim=pow(1.-abs(clamp(dot(view,u),-1.,1.)),3.);
        col=tex*(.73*lambert+.32*max(0.,dot(u,normalize(vec3(-.6,.84,.4))))+.06)*Exposure;
        col+=vec3(.8,.92,1.)*(rim*.12+gloss*.25)*(.48+tex.r);
    }
    col+=(.38+.32*tex)*material.rgb;
    col+=fire*(.32*hot+.86*event)*back*min(1.,1900./max(1.,d*d))*(.42+tex);
    if(k==12||k==13||k==14)col+=material.rgb*(.41+.22*hot);
    fragColor=vec4(col,1.);
}
