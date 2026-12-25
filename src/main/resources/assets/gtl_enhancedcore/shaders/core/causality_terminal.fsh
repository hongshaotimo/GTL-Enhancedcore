#version 150
#moj_import <gtl_enhancedcore:machine_finish.glsl>
#moj_import <gtl_enhancedcore:industrial_metal.glsl>
// RGB is the encoded emission and alpha is a tile ID, not opacity. Slot 15 is real.
uniform sampler2D Sampler0;
uniform float Exposure;
in vec3 observer;
in vec2 uv;
in vec3 normal;
flat in vec4 material;
out vec4 fragColor;
vec3 readPixel(int k,int level){
    return alloyTile(Sampler0,k,64,level,uv);
}
void main(){
    int k=int(round(material.w*255.0));
    float lod=alloyLod(uv,64.,6.);
    vec3 tex=mix(readPixel(k,int(lod)),readPixel(k,min(6,int(lod)+1)),fract(lod));
    vec3 n=normalize(normal);
    float light=dot(n*n,vec3(.60,n.y>0.?1.:.50,.80));
    vec3 c=tex*light*Exposure;
    if(k==12)c=tex*(.38+material.rgb*.45)*light*Exposure+material.rgb*(.69+.42*tex.r);
    else {
        if(k<10){
            bool trim=k==5 || k==6;
            c=alloyPanel(tex,n,normalize(observer),trim,lod,light)*Exposure;
        }
        c+=material.rgb*(.4+.38*tex);
    }
    fragColor=vec4(c,1.);
}
