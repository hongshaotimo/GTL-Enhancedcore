#version 330 core
#moj_import <gtl_enhancedcore:machine_finish.glsl>
uniform sampler2D BaseMap,OrmMap,GrainMap;
uniform int Mode;
uniform float Light,OpticalSurface,Effect;
uniform vec4 Emission;
in vec2 uv;
in vec3 localP,localN,eyeLocal;
flat in int material;
out vec4 fragColor;
vec3 displayRGB(vec3 c){return mix(12.92*c,1.055*pow(max(c,vec3(0)),vec3(1./2.4))-.055,greaterThan(c,vec3(.0031308)));}
vec3 linearRGB(vec3 c){return mix(c/12.92,pow((c+.055)/1.055,vec3(2.4)),greaterThan(c,vec3(.04045)));}
// Film and markers are the exact values from the pinned timeline. No invented colour.
uniform vec3 GasTint,FluidTint;
void main(){
    if(Mode==1){fragColor=vec4(displayRGB(Emission.rgb*Emission.a),OpticalSurface);return;}
    if(Mode>=2){
        vec3 c = material==17?GasTint:material==18?FluidTint:vec3(.68,.85,.89);
        float a = Effect*(material==17?.36:material==18?.62:.22);
        vec3 col=displayRGB(c*(.72+.28*Light+(material==17?.44:.09)));
        fragColor=vec4(col*a,a);return;
    }
    vec3 v=normalize(eyeLocal),n=normalize(localN);
    vec3 base=linearRGB(texture(BaseMap,uv).rgb),orm=texture(OrmMap,uv).rgb;
    vec2 size=vec2(textureSize(BaseMap,0));
    float mip=max(0.,log2(max(1.,max(length(dFdx(uv)*size),length(dFdy(uv)*size)))));
    // Mirrored UV tangent frame, authored 0.38 normalTexture scale.
    vec3 px=dFdx(localP),py=dFdy(localP);
    vec2 a=dFdx(uv),b=dFdy(uv);float det=a.x*b.y-a.y*b.x;
    if(abs(det)>1e-9){
        vec3 T=(px*b.y-py*a.y)/det,B=(py*a.x-px*b.x)/det;
        T-=dot(T,n)*n;B-=dot(B,n)*n;
        if(dot(T,T)>1e-12&&dot(B,B)>1e-12){
            T=normalize(T);B-=dot(B,T)*T;
            if(dot(B,B)>1e-12){
                B=normalize(B);vec3 grain=texture(GrainMap,uv).xyz*2.-1.;
                float strength=.38*(1.-smoothstep(1.,5.,mip));
                n=normalize(n*max(.0001,grain.z)+strength*(T*grain.x+B*grain.y));
            }
        }
    }
    vec3 c=machineLight(base,n,v,orm.b,orm.g,mip,machineFace(n))*orm.r*Light;
    fragColor=vec4(displayRGB(c),1.);
}
