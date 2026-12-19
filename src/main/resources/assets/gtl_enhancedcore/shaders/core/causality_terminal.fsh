#version 150
#moj_import <gtl_enhancedcore:machine_finish.glsl>
// RGB is the encoded emission and alpha is a tile ID, not opacity. Slot 15 is real.
uniform sampler2D Sampler0;
uniform float Exposure;
in vec3 observer;
in vec2 uv;
in vec3 normal;
flat in vec4 material;
out vec4 fragColor;
vec3 readPixel(int k,int level){
    int w=64>>level;
    ivec2 p=(level==0 ? ivec2(0) : ivec2(256,256-8*w))+ivec2(k%4,k/4)*w;
    return texelFetch(Sampler0,p+ivec2(floor(fract(uv)*float(w))),0).rgb;
}
void main(){
    int k=int(round(material.w*255.0));
    vec2 a=64.0*dFdx(uv),b=64.0*dFdy(uv);
    float lod=clamp(.5*log2(max(1.,max(dot(a,a),dot(b,b)))),0.,6.);
    vec3 tex=mix(readPixel(k,int(lod)),readPixel(k,min(6,int(lod)+1)),fract(lod));
    vec3 n=normalize(normal);
    float light=dot(n*n,vec3(.60,n.y>0.?1.:.50,.80));
    vec3 c=tex*light*Exposure;
    if(k==12)c=tex*(.38+material.rgb*.45)*light*Exposure+material.rgb*(.69+.42*tex.r);
    else {
        if(k<10){
            bool trim=k==5 || k==6;
            c=machinePanel(tex,n,normalize(observer),trim,lod,light)*Exposure;
        }
        c+=material.rgb*(.4+.38*tex);
    }
    fragColor=vec4(c,1.);
}
