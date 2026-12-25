#version 330 core
#moj_import <gtl_enhancedcore:machine_finish.glsl>
uniform sampler2D BaseMap,OrmMap,GrainMap;
uniform int Mode;
uniform float Light,OpticalSurface;
uniform vec4 Emission;
in vec2 uv;
in vec3 localP,localN,eyeLocal;
flat in int material;
out vec4 fragColor;
vec3 displayRGB(vec3 c){return mix(12.92*c,1.055*pow(max(c,vec3(0)),vec3(1./2.4))-.055,greaterThan(c,vec3(.0031308)));}
vec3 linearRGB(vec3 c){return mix(c/12.92,pow((c+.055)/1.055,vec3(2.4)),greaterThan(c,vec3(.04045)));}
void main(){
    if(Mode==1 || Mode==2){fragColor=vec4(displayRGB(Emission.rgb*Emission.a*(Mode==2?mix(1.0,.36,smoothstep(40.,120.,length(eyeLocal))):1.0)),OpticalSurface);return;}
    vec3 v=normalize(eyeLocal),n=normalize(localN);
    if(Mode==5){fragColor=vec4(displayRGB(Emission.rgb*Emission.a)*.65,0.);return;}
    if(Mode==3){
        float a=clamp(Emission.a,0.,1.);
        fragColor=vec4(displayRGB(Emission.rgb*(.65+.35*Light))*a,a);
        return;
    }
    vec3 base=linearRGB(texture(BaseMap,uv).rgb),orm=texture(OrmMap,uv).rgb;
    vec2 size=vec2(textureSize(BaseMap,0));
    float mip=max(0.,log2(max(1.,max(length(dFdx(uv)*size),length(dFdy(uv)*size)))));
    // Derivative tangent frame handles mirrored UVs and remains stable on subpixel geometry.
    vec3 px=dFdx(localP),py=dFdy(localP);
    if(Mode==4 && length(cross(px,py))>1e-10)n=normalize(cross(px,py))*(gl_FrontFacing?1.:-1.);
    // GLB normalTexture.scale=0.38 on every base material. Keep mirrored UV handedness.
    vec2 a=dFdx(uv),b=dFdy(uv);float det=a.x*b.y-a.y*b.x;
    if(abs(det)>1e-9){
        vec3 T=(px*b.y-py*a.y)/det,B=(py*a.x-px*b.x)/det;
        T-=dot(T,n)*n;B-=dot(B,n)*n;
        if(dot(T,T)>1e-12&&dot(B,B)>1e-12){
            T=normalize(T);
            B-=dot(B,T)*T;
            if(dot(B,B)>1e-12){
                B=normalize(B);
                vec3 grain=texture(GrainMap,uv).xyz*2.-1.;
                // Normal-map detail fades with subpixel texel footprint, not hue or bloom.
                float strength=.38*(1.-smoothstep(1.,5.,mip));
                n=normalize(n*max(.0001,grain.z)+strength*(T*grain.x+B*grain.y));
            }
        }
    }
    vec3 c=machineLight(base,n,v,orm.b,orm.g,mip,machineFace(n))*orm.r*Light+base*Emission.rgb*Emission.a;
    fragColor=vec4(displayRGB(c),1.);
}