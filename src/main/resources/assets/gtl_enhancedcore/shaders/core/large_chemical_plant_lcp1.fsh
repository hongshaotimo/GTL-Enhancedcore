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
vec4 opticalColor(int m){
    switch(m){
      case 13:return vec4(.9,1.,1.,1.34);
      case 14:return vec4(1.,.56,.048,1.27);
      case 15:return vec4(.32,.96,1.,1.54);
      case 20:return vec4(.005,.81,.88,1.17);
      case 21:return vec4(1.,.215,.02,1.42);
      case 25:return vec4(1.,.38,.026,1.05);
      case 26:return vec4(.024,1.,.78,1.08);
      case 27:return vec4(.59,.77,.8,.09);
      case 28:return vec4(.012,.61,.64,.34);
      case 29:return vec4(.94,.248,.018,.33);
      default:return vec4(0.);
    }
}
void main(){
    if(Mode==1){fragColor=vec4(displayRGB(Emission.rgb*Emission.a),OpticalSurface);return;}
    if(Mode>=2){
        vec4 c=opticalColor(material);
        if(material<27){
            vec3 col=displayRGB(c.rgb*c.a);
            if(Mode==2)fragColor=vec4(col,OpticalSurface);
            else fragColor=vec4(col*Effect,Effect);
        }else{
            float a=c.a*(material==27?1.:Effect);
            float em=material==27?.022:material==28?.5:.53;
            // Preserve authored alpha/emissive proportions and local light.
            vec3 col=displayRGB(c.rgb*(.65+.35*Light+em));
            fragColor=vec4(col*a,a);
        }
        return;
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
