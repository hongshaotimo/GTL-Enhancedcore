// The rigid position is in tool space, before any animation. stockSurface and the
// shading normal are in the same lighting frame, even on a mirrored assembly.
uniform sampler2D AlloyEnvironment;
uniform sampler2D AlloyRelief;
uniform float FinishReady;
in vec4 stockPoint;
in vec3 stockNormal;
in vec3 stockSurface;

// Every 4x4 atlas stores a separate chain per tile alongside the top level.
// Bilinear taps wrap inside ONE material. A hardware filter on the packed
// image would pull colour from other metals and from the next mip strip.
vec3 alloyTile(sampler2D atlas, int id, int side, int level, vec2 st) {
    int w=side>>level;
    ivec2 base=ivec2(id%4,id/4)*w;
    if(level>0)base+=ivec2(4*side,4*side-8*w);
    if(w==1)return texelFetch(atlas,base,0).rgb;
    vec2 t=fract(st)*float(w)-.5;
    ivec2 lo=ivec2(floor(t)),mask=ivec2(w-1);
    ivec2 a=base+(lo&mask),b=base+((lo+ivec2(1))&mask);
    vec2 f=fract(t);
    return mix(mix(texelFetch(atlas,a,0).rgb,texelFetch(atlas,ivec2(b.x,a.y),0).rgb,f.x),
               mix(texelFetch(atlas,ivec2(a.x,b.y),0).rgb,texelFetch(atlas,b,0).rgb,f.x),f.y);
}

float alloyLod(vec2 uv,float side,float last) {
    vec2 x=dFdx(uv)*side,y=dFdy(uv)*side;
    return clamp(.5*log2(max(1.,max(dot(x,x),dot(y,y))))+.22,0.,last);
}

// Atlases with GL mipmaps use a separate half-texel inset at EACH level.
// Applying ceil(lod) to a single set of UVs makes the border jump when zooming.
vec4 casingAtlas(sampler2D atlas,int id,vec2 uv,float lod) {
    vec2 size=vec2(textureSize(atlas,0))*.25;
    vec2 origin=vec2(id%4,id/4);
    float m=floor(lod),m1=ceil(lod);
    vec2 a=min(vec2(.5),.502*exp2(m)/size);
    vec2 b=min(vec2(.5),.502*exp2(m1)/size);
    vec2 u=(origin+clamp(uv,a,1.-a))*.25;
    vec2 v=(origin+clamp(uv,b,1.-b))*.25;
    return mix(textureLod(atlas,u,m),textureLod(atlas,v,m1),fract(lod));
}

vec3 millStock(vec3 color, int slot) {
    float value=dot(color,vec3(.26,.64,.10));
    if(slot==5)return vec3(.065,.087,.116)*clamp(value/.335,.24,1.54);
    if(slot==6)return vec3(.285,.314,.359)*clamp(value/.695,.28,1.45);
    if(slot==7)return vec3(.294,.175,.081)*clamp(value/.815,.24,1.43);
    if(slot==4)return color*vec3(.78,.87,1.00)+vec3(.010,.007,.004);
    if(slot==3)return mix(color,vec3(value),.37)*.48;
    if(slot>=10)return color;
    return mix(color,vec3(value)*vec3(.74,.91,1.08),.46)+vec3(.003,.005,.008);
}

// Matched casing joints. Only flat sections large enough for a service cover
// get a rebate. Attenuate both sides of the bevel before they become subpixel.
float plateJoint(vec3 p,vec3 axis,float pixel) {
    vec3 gaps=abs(fract((p+vec3(.5,1.5,.5))*.125+.5)-.5)*8.;
    vec3 aligned=smoothstep(vec3(.956),vec3(.997),abs(axis));
    vec3 edges=min(gaps.yzx,gaps.zxy);
    float transition=.009+pixel*.64;
    vec3 joint=1.-smoothstep(vec3(.034-transition),vec3(.034+transition),edges);
    vec3 lip=1.-smoothstep(vec3(.084-transition),vec3(.084+transition),edges);
    return dot(aligned,(lip-joint)*.094-joint*.29)*(1.-smoothstep(.043,.145,pixel));
}

// Read the brushed relief at a fixed physical scale. Derivatives of the sampled
// height amplify single texels differently for each 2x2 pixel quad during motion.
// Instead differentiate one prefiltered broad field in part coordinates, then
// transform the two directional slopes. The grain itself only modulates colour.
vec3 stampedNormal(vec3 n,vec3 p,vec2 st,float lod,float pixel) {
    float pitch=exp2(lod)/float(textureSize(AlloyRelief,0).x);
    vec2 u=vec2(pitch,0.);
    float h0=textureLod(AlloyRelief,st-u,lod).r;
    float h1=textureLod(AlloyRelief,st+u,lod).r;
    float h2=textureLod(AlloyRelief,st-u.yx,lod).r;
    float h3=textureLod(AlloyRelief,st+u.yx,lod).r;
    vec2 gradient=vec2(h1-h0,h3-h2);
    vec3 g=vec3(gradient,dot(gradient,vec2(.57,.71)));
    vec3 dx=dFdx(stockSurface),dy=dFdy(stockSurface);
    vec3 tx=cross(dy,n),ty=cross(n,dx);
    float det=dot(dx,tx);
    vec3 slope=tx*dot(g,dFdx(p))+ty*dot(g,dFdy(p));
    slope*=det/(det*det+1.e-22);
    slope*=.29*(1.-smoothstep(.027,.21,pixel));
    return normalize(n-slope/(1.+13.*length(slope)));
}

vec3 alloyLight(vec3 base,vec3 n,vec3 v,float metal,float rough,float mip,float face) {
    if(FinishReady<.5 || metal<.35)return machineLight(base,n,v,metal,rough,mip,face);
    vec3 p=stockPoint.xyz;
    vec3 w=stockNormal*stockNormal;
    w*=w*w;
    w/=max(.00001,w.x+w.y+w.z);
    float pixel=max(length(dFdx(p)),length(dFdy(p)));
    float size=float(textureSize(AlloyRelief,0).x);
    float fineLod=clamp(log2(max(1.,pixel*size*.205))+.56,.83,9.);
    float plateLod=clamp(log2(max(1.,pixel*size*.041))+.48,.56,9.);
    vec3 grain=w.x*textureLod(AlloyRelief,p.zy*.205,fineLod).rgb
              +w.y*textureLod(AlloyRelief,p.xz*.205,fineLod).rgb
              +w.z*textureLod(AlloyRelief,p.xy*.205,fineLod).rgb;
    vec2 uv=vec2(p.x+.57*p.z,p.y+.71*p.z)*.041;
    vec3 stain=textureLod(AlloyRelief,uv,plateLod).rgb;
    float contact=max(0.,-stockPoint.w);
    float arris=max(0.,stockPoint.w);
    float oxide=clamp(.51*grain.g+.67*stain.g-.14+.25*contact,0.,1.);
    float worn=clamp(.73*grain.b+.32*stain.b+arris*(.086+.44*grain.b+.16*stain.r),0.,1.);
    float detail=1.-smoothstep(.032,.30,pixel);
    float mill=(grain.r-.52)*(.56+.60*detail)+(stain.r-.52)*.69;
    vec3 pigment=base*clamp(1.09+mill-.23*oxide,.52,1.46);
    pigment=mix(pigment,vec3(.104,.066,.043),.16*smoothstep(.46,.98,oxide));
    pigment=mix(pigment,vec3(.39,.412,.432),worn*.55);
    pigment*=1.+plateJoint(p,stockNormal,pixel);
    float faceWidth=max(length(dFdx(n)),length(dFdy(n)));
    float a=clamp(rough*.70+.073+.18*oxide-.094*worn+.103*(1.-detail)+.29*min(1.,faceWidth),.24,.82);
    n=stampedNormal(n,p,uv,max(1.42,plateLod),pixel);
    vec3 r=reflect(-v,n);
    vec2 envUV=vec2(.5+atan(r.z,r.x+.000001)*.159154943,.5+.493*r.y);
    vec3 env=textureLod(AlloyEnvironment,envUV,clamp(.67+a*5.65,0.,4.)).rgb;
    float edge=1.-clamp(abs(dot(n,v)),0.,1.);
    vec3 f0=mix(vec3(.035),pigment,metal);
    vec3 spec=mix(f0,vec3(.45),.27*edge*edge*edge);
    vec3 reflection=env*env*spec*(1.59-1.18*a);
    // A wide return from the skylight, with a dimmer roll-off below the horizon.
    // Even on a dark-painted rail this preserves the rounded machined edges.
    float line=machineStrip(dot(r,vec3(.26,.937,-.23))-.28,.071+.24*a);
    float bare=clamp(.22+.66*arris+.62*worn+.30*metal,0.,1.);
    reflection+=line*bare*(1.-a)*(.025+detail*.061)*vec3(.73,.84,.97);
    vec3 lit=machineLight(pigment,n,v,metal,a,mip,face);
    // Match the neighbouring GT faces on an overcast side or a downward rail.
    float occlusion=(1.-.60*contact)*(.43+.57*face);
    return (lit*.89+reflection)*occlusion;
}

vec3 alloyPlate(vec3 tex, vec3 n, vec3 v, float metal, float rough, float mip, float face) {
    vec3 color=tex*tex;
    float value=dot(color,vec3(.26,.64,.10));
    float warm=smoothstep(.055,.33,color.r-color.b);
    color=mix(color,value*vec3(.88,.94,1.01),.14+.29*warm);
    vec3 lit=alloyLight(color,n,v,metal,rough,mip,face);
    float peak=max(lit.r,max(lit.g,lit.b));
    return sqrt(max(vec3(0.),lit)/(1.+max(0.,peak-.72)));
}

vec3 alloyPanel(vec3 tex,vec3 n,vec3 v,bool trim,float mip,float face) {
    return alloyPlate(tex,n,v,trim?.89:.77,trim?.265:.39,mip,face);
}
