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
    if(Mode==4){vec3 tex=linearRGB(texture(BaseMap,uv).rgb);fragColor=vec4(displayRGB(tex*Emission.rgb*Emission.a),OpticalSurface);return;}
    if(Mode==1 || Mode==2){fragColor=vec4(displayRGB(Emission.rgb*Emission.a),OpticalSurface);return;}
    vec3 v=normalize(eyeLocal),n=normalize(localN);
    if(Mode==3){
        vec4 film=material==18?vec4(1,.074,.001,.34):material==19?vec4(1,.165,.009,.56):vec4(.95,.022,.002,.14);
        float rough=material==18?.78:material==19?.65:.68,power=material==18?.92:material==19?.97:.98;
        vec3 normal=normalize(cross(dFdx(localP),dFdy(localP)));if(dot(normal,v)<0)normal=-normal;
        vec3 lit=machineLight(film.rgb,normal,v,0.,rough,0.,machineFace(normal))*Light+film.rgb*power;
        fragColor=vec4(displayRGB(lit)*film.a,film.a);
        return;
    }
    vec3 base=linearRGB(texture(BaseMap,uv).rgb),orm=texture(OrmMap,uv).rgb;
    vec2 size=vec2(textureSize(BaseMap,0));
    float mip=max(0.,log2(max(1.,max(length(dFdx(uv)*size),length(dFdy(uv)*size)))));
    // Derivative tangent frame handles mirrored UVs and remains stable on subpixel geometry.
    vec3 px=dFdx(localP),py=dFdy(localP);if(Mode==4){n=normalize(cross(px,py));if(dot(n,v)<0.)n=-n;}
    vec2 a=dFdx(uv),b=dFdy(uv);float det=a.x*b.y-a.y*b.x;
    if(abs(det)>1e-9){
        vec3 T=(px*b.y-py*a.y)/det, B=(py*a.x-px*b.x)/det;
        T-=dot(T,n)*n;B-=dot(B,n)*n;
        if(dot(T,T)>1e-12&&dot(B,B)>1e-12){
            vec3 grain=texture(GrainMap,uv).xyz*2.-1.;
            float strength=.38*(1.-smoothstep(1.,5.,mip));
            n=normalize(n+strength*(normalize(T)*grain.x+normalize(B)*grain.y));
        }
    }
    vec3 c=machineLight(base,n,v,orm.b,orm.g,mip,machineFace(n))*orm.r*Light;
    fragColor=vec4(displayRGB(c),1.);
}