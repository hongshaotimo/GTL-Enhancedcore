#version 330 core
#moj_import <gtl_enhancedcore:machine_finish.glsl>
uniform sampler2D BaseMap,OrmMap,GrainMap;uniform int Mode;uniform float Glow,Light,OpticalSurface;uniform vec4 Emission;
in float worldEyeDepth;in vec2 uv;in vec3 localP,localN,eyeLocal;flat in int material;out vec4 fragColor;
vec3 srgb(vec3 c){return mix(12.92*c,1.055*pow(max(c,vec3(0)),vec3(1./2.4))-.055,greaterThan(c,vec3(.0031308)));}
vec3 lin(vec3 c){return mix(c/12.92,pow((c+.055)/1.055,vec3(2.4)),greaterThan(c,vec3(.04045)));}
uniform vec3 FogTint;uniform vec2 FogRange;
void main(){float dist=worldEyeDepth;float fog=smoothstep(FogRange.x,max(FogRange.x+.001,FogRange.y),dist);if(Mode==1){fragColor=vec4(mix(srgb(Emission.rgb*mix(.23*Light,Emission.a,Glow)),FogTint,fog),mix(1.,OpticalSurface,Glow));return;}
 if(Mode==3){float a=Emission.a;fragColor=vec4(mix(srgb(Emission.rgb*(.55+.45*Light)),FogTint,fog)*a,a);return;}if(Mode==5){fragColor=vec4((1.-fog)*srgb(Emission.rgb*Emission.a)*mix(.72,.43,smoothstep(85.,200.,dist)),0);return;}
 vec3 base=lin(texture(BaseMap,uv).rgb),aux=texture(OrmMap,uv).rgb,orm=Mode==2?vec3(1,.41,.34):aux;
 vec2 size=vec2(textureSize(BaseMap,0));float mip=max(0.,log2(max(1.,max(length(dFdx(uv)*size),length(dFdy(uv)*size)))));vec3 n=normalize(localN),v=normalize(eyeLocal),px=dFdx(localP),py=dFdy(localP);vec2 u=dFdx(uv),w=dFdy(uv);float det=u.x*w.y-u.y*w.x;
 if(Mode==0&&abs(det)>1e-9){vec3 t=(px*w.y-py*u.y)/det;t-=n*dot(n,t);if(dot(t,t)>1e-12){t=normalize(t);vec3 ts=texture(GrainMap,uv).xyz*2.-1.;n=normalize(n+(.3/(1.+mip))*(ts.x*t+ts.y*cross(n,t)*sign(det)));}}
 vec3 c=machineLight(base,n,v,orm.b,orm.g,mip,machineFace(n))*orm.r*Light;if(Mode==2)c+=Glow*lin(aux)*mix(1.,.53,smoothstep(45.,140.,dist));fragColor=vec4(mix(srgb(c),FogTint,fog),Mode==2&&Glow>.5&&max(max(aux.r,aux.g),aux.b)>.12?OpticalSurface:1.);}
