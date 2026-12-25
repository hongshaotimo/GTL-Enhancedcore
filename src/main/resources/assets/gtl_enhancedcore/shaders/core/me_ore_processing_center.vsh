#version 150
uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform float Seconds;
uniform float Load;
uniform float Station;
uniform float Quality;
in vec3 Position;
in vec2 UV0;
in vec4 Color;
in vec3 Normal;
out vec3 eye;
out vec3 normal;
out vec3 tint;
out vec3 local;
out vec2 milling;
flat out int kind;
void main() {
    int mat=int(floor(Color.a*255.0+.5));
    kind=mat;
    vec3 q=Position;
    vec4 p=ModelViewMat*vec4(q,1.);
    normal=normalize(mat3(ModelViewMat)*Normal);
    tint=Color.rgb;
    milling=UV0;
    local=q;
    if(mat>=18 && mat<=25) {
        if(mat==22 || mat==25) {
            // Quads live in the projection plane. Move the centre in chamber space first.
            float f=UV0.x;
            float scale=UV0.y;
            float life=fract(f+Seconds*(.28+floor(f*8.)*.025));
            float a=(f*83.+.76)*6.283185307 + Seconds*(mat==25?1.04719755:-.78539816);
            float d=sin(3.14159265*life);
            if(Station<1.5) {
                q.xy*=.67+.55*life;
                q.z-=.24*d;
            } else {
                q.xz=mat2(cos(a),sin(a),-sin(a),cos(a))*q.xz;
                q.y+=scale*(life-.5)*1.46;
                q.xz*=.72+.32*d+.16*life;
            }
            p=ModelViewMat*vec4(q,1.);
            float size=max(.038,scale*(.017+.055*f*f))*d;
            if (Quality<1.5 && f>.28)size=0.;
            if (Quality<2.5 && f>.63)size=0.;
            p.xy+=Normal.xy*size*vec2(1.,mat==25?1.9:1.);
            milling=Normal.xy;
            tint=vec3(life,f,0.);
        } else {
            // Face the eye while retaining the true centreline and world-space width.
            vec3 tangent=normalize(mat3(ModelViewMat)*Normal);
            vec3 side=cross(tangent,normalize(-p.xyz));
            side=length(side)>.00001?normalize(side):vec3(1.,0.,0.);
            float u=UV0.x;
            float expand=mat==24?.96+Load*.38:.74+Load*.27;
            p.xyz+=side*UV0.y*expand;
            milling.y=sign(UV0.y);
        }
    }
    gl_Position=ProjMat*p;
    eye=-p.xyz;
}
