package com.gtl.enhancedcore.client.renderer;



import com.google.gson.*;

import com.gtl.enhancedcore.GTLEnhancedcore;

import java.io.*;

import java.nio.*;

import java.nio.charset.StandardCharsets;

import java.util.*;

import java.util.zip.GZIPInputStream;

import org.joml.Matrix4f;

import org.joml.Quaternionf;

import org.joml.Vector3f;



/** Original SHM1 geometry/tracks and authored optical morph targets. No GL calls on the decoder. */

final class Hfbr1Mesh {

    static final String ROOT="models/formed/high_flux_breeder_reactor";

    static final String[] SOLID={"Housing","Ram0","Ram1","Ram2","Ram3","Ram4","Ram5","Ram6"},FIELD={"Flux0","Flux1","Flux2","Flux3","Flux4","Flux5","Flux6"},METALS={"Pearl","Ivory","Steel","Slate","Black","Dark","Azure","Gold","Aurum","Copper","Orange"};

    static final int FRAMES=561;

    record Solid(ShmMesh mesh,int group,int mat,int first,int count){}

    record Field(ShmMesh mesh,int group,int mat,int[] ch){}

    record Sheet(int part,int first,float[] center){}

    final ArrayList<Solid> solids=new ArrayList<>();final ArrayList<Field> fields=new ArrayList<>();final ArrayList<Sheet> sheets=new ArrayList<>();

    final ShmMesh film;
    final ShmMesh[] bodies=new ShmMesh[8];

    final float[][][] positions=new float[7][FRAMES][3],rotations=new float[7][FRAMES][4],tracks=new float[7][FRAMES][20];

    final float[][][] weights=new float[1][7][20];final boolean[][] visible=new boolean[1][7],solidOn=new boolean[1][8];

    final Matrix4f[][] pose=new Matrix4f[1][8];final float[][] colors=new float[17][4]; final boolean[][] modes=new boolean[4][7];

    final Quaternionf qa=new Quaternionf(),qb=new Quaternionf();long[] sorted;int nsorted;boolean[] layout;

    private static void require(boolean b,String msg) throws IOException {if(!b) throw new IOException("HFBR-1 "+msg);}

    private static float num(JsonArray a,int i) throws IOException {

        float v=a.get(i).getAsFloat();require(Float.isFinite(v),"nonfinite timeline");return v;

    }

    static InputStream open(MachineUpload<?> in,String suffix)throws IOException{

        return ((net.minecraft.server.packs.resources.ResourceProvider)in).open(GTLEnhancedcore.id(ROOT+suffix));

    }

    Hfbr1Mesh(MachineUpload<?> in) throws IOException {

        JsonObject d;

        try(var r=new InputStreamReader(open(in,".timeline.json"),StandardCharsets.UTF_8)){d=JsonParser.parseReader(r).getAsJsonObject();}

        require("HFBR-1".equals(d.get("version").getAsString())&&d.get("fps").getAsInt()==20

             && "14eae998f5e6506eb7d86833aa2f83d3db6b2fa4f764f93fc43e43378af6985a".equals(d.get("gridSha256").getAsString()),"mismatched revision");

        JsonArray mats=d.getAsJsonArray("materialIndex");require(mats.size()==17,"material count");

        var ids=new HashMap<String,Integer>();

        for(int i=0;i<17;i++) ids.put(mats.get(i).getAsString(),i);

        for(int i=0;i<11;i++)require(Objects.equals(ids.get(METALS[i]),i),"changed metal palette");

        for(int k=0;k<7;k++){String parent=d.getAsJsonObject("effectParents").get(FIELD[k]).getAsString();require(parent.equals("Housing"),"field parent");}


        for(var a:pose)for(int j=0;j<a.length;j++)a[j]=new Matrix4f();

        for(var e:d.getAsJsonObject("film").entrySet()){var a=e.getValue().getAsJsonArray();int id=ids.get(e.getKey());for(int k=0;k<3;k++)colors[id][k]=num(a.get(0).getAsJsonArray(),k);colors[id][3]=num(a,1);}

        for(var e:d.getAsJsonObject("emissive").entrySet()){

            int i=ids.get(e.getKey());var a=e.getValue().getAsJsonArray();var rgb=a.get(0).getAsJsonArray();

            for(int j=0;j<3;j++)colors[i][j]=num(rgb,j); colors[i][3]=num(a,1);

        }

        try(var s=new DataInputStream(new BufferedInputStream(new GZIPInputStream(open(in,".bin.gz"))))){

            require(s.readInt()==0x53484d31&&s.readUnsignedShort()==8&&s.readUnsignedShort()==1&&s.readUnsignedShort()==7,"invalid SHM header");

            for(int g=0;g<8;g++){

                var mesh=bodies[g]=ShmMesh.read(s,in); var data=mesh.riftBytes().duplicate().order(ByteOrder.LITTLE_ENDIAN);

                int vertexBytes=data.limit()-4*mesh.indexCount(), nv=vertexBytes/28,end=0;

                for(var e:d.getAsJsonObject("shmRanges").getAsJsonArray(SOLID[g])){

                    var a=e.getAsJsonArray();int m=ids.get(a.get(0).getAsString()),first=a.get(1).getAsInt(),count=a.get(2).getAsInt();

                    require(first==end&&count>0&&count%3==0&&count<=mesh.indexCount()-first,"range");end+=count;

                    require(m>=0&&m<15,"fixture palette");solids.add(new Solid(mesh,g,m,first,count));

                }

                require(end==mesh.indexCount(),"unassigned physical triangles");

            }



            for(int g=0;g<7;g++){

                require(s.readShort()==-1&&s.readShort()==g+1&&s.readByte()==0&&s.readByte()==g,"pump track");

                require(s.readUnsignedShort()==FRAMES,"translation samples");floats(s,positions[g]);

                require(s.readUnsignedShort()==FRAMES,"rotation samples");floats(s,rotations[g]);

                require(s.readUnsignedShort()==1&&s.readFloat()==1&&s.readFloat()==1&&s.readFloat()==1,"scale");

            }

            require(s.read()==-1,"extra rigid payload");

        }

        var f=d.getAsJsonObject("field");var ft=f.getAsJsonObject("tracks");byte[] raw;

        try(var stream=new GZIPInputStream(open(in,".field.gz"))){raw=stream.readNBytes(3361653);require(raw.length==3361652,"field length");}

        var b=ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN);

        for(int g=0;g<7;g++){var keys=ft.getAsJsonObject(FIELD[g]).getAsJsonArray("keys");require(keys.size()==FRAMES,"optical samples");

            for(int j=0;j<FRAMES;j++){var a=keys.get(j).getAsJsonArray();require(a.size()==ft.getAsJsonObject(FIELD[g]).getAsJsonArray("channels").size()&&a.size()<=20,"optical channels");

                for(int c=0;c<a.size();c++)tracks[g][j][c]=num(a,c);}}

        int nfv=0,nft=0;for(var el:f.getAsJsonArray("arrays")){var a=el.getAsJsonObject();if(ids.get(a.get("material").getAsString())>=15){nfv+=a.get("vertices").getAsInt();nft+=a.get("triangles").getAsInt();}}
        film=ShmMesh.aep(nfv,nft*3,in);var merged=film.riftBytes();var inds=merged.duplicate().order(ByteOrder.LITTLE_ENDIAN);inds.position(nfv*104);int fv=0,fi=0;
        int triangles=0;

        for(var entry:f.getAsJsonArray("arrays")){

            in.check();var a=entry.getAsJsonObject();int g=List.of(FIELD).indexOf(a.get("group").getAsString()),mat=ids.get(a.get("material").getAsString());

            int nv=a.get("vertices").getAsInt(),nt=a.get("triangles").getAsInt();

            require(g>=0&&mat>=0&&mat<17&&nv>0&&nv<=65536&&nt>0&&nt<=65536,"field segment");

            int p=slice(a.getAsJsonArray("position3"),nv*12,b),uv=slice(a.getAsJsonArray("uv2"),nv*8,b),idx=slice(a.getAsJsonArray("indices"),nt*12,b);

            var ma=a.getAsJsonArray("morphs");int[] delta=new int[ma.size()],mask=new int[nv];

            require(delta.length==ft.getAsJsonObject(FIELD[g]).getAsJsonArray("channels").size(),"morph count");

            for(int k=0;k<delta.length;k++){delta[k]=slice(ma.get(k).getAsJsonArray(),nv*12,b);for(int v=0;v<nv;v++){int off=delta[k]+v*12;

              if(b.getFloat(off)!=0||b.getFloat(off+4)!=0||b.getFloat(off+8)!=0)mask[v]|=1<<k;}}

            if(mat>=15){require(delta.length==4,"four flux coordinates");for(int v=0;v<nv;v++){for(int j=0;j<3;j++)merged.putFloat(b.getFloat(p+12*v+4*j));for(int j=0;j<2;j++)merged.putFloat(b.getFloat(uv+8*v+4*j));for(int k=0;k<6;k++)for(int j=0;j<3;j++)merged.putFloat(k<4?b.getFloat(delta[k]+12*v+4*j):0f);
                 merged.putFloat(g).putFloat(mat-15).putFloat(0);}
               for(int it=0;it<nt;it++){float[] center=new float[15];for(int j=0;j<3;j++){int v=b.getInt(idx+4*(it*3+j));require(v>=0&&v<nv,"film index");inds.putInt(fv+v);for(int ch=-1;ch<4;ch++){int at=(ch<0?p:delta[ch])+12*v;for(int dim=0;dim<3;dim++)center[3*(ch+1)+dim]+=b.getFloat(at+4*dim)/3f;}}
                  sheets.add(new Sheet(g,fi,center));fi+=3;}fv+=nv;triangles+=nt;continue;}
            var batches=new LinkedHashMap<Integer,ArrayList<Integer>>();

            for(int t=0;t<nt;t++){int bits=0;for(int j=0;j<3;j++){int v=b.getInt(idx+(3*t+j)*4);require(v>=0&&v<nv,"index");bits|=mask[v];}

              require(Integer.bitCount(bits)<=6,"unrepresented additive channel");batches.computeIfAbsent(bits,k->new ArrayList<>()).add(t);}

            for(var en:batches.entrySet()){

               int bits=en.getKey();int[] ch=new int[Integer.bitCount(bits)];for(int j=0;bits!=0;j++){ch[j]=Integer.numberOfTrailingZeros(bits);bits&=bits-1;}

               var ts=en.getValue();var vs=new LinkedHashMap<Integer,Integer>();for(int tri:ts)for(int j=0;j<3;j++){int v=b.getInt(idx+(3*tri+j)*4);vs.computeIfAbsent(v,k->vs.size());}

               var mesh=ShmMesh.aep(vs.size(),ts.size()*3,in);var dest=mesh.riftBytes();

               for(int v:vs.keySet()){for(int j=0;j<3;j++)dest.putFloat(b.getFloat(p+12*v+4*j));for(int j=0;j<2;j++)dest.putFloat(b.getFloat(uv+8*v+4*j));

                 for(int k=0;k<6;k++)for(int j=0;j<3;j++)dest.putFloat(k<ch.length?b.getFloat(delta[ch[k]]+12*v+4*j):0);

                 for(int j=0;j<3;j++)dest.putFloat(j==1?1f:0f);}

               int first=0;for(int tri:ts){float[] center=mat<15?null:new float[3*(ch.length+1)];for(int j=0;j<3;j++){int v=b.getInt(idx+4*(3*tri+j));dest.putInt(vs.get(v));

                 if(center!=null)for(int k=-1;k<ch.length;k++){int off=(k<0?p:delta[ch[k]])+12*v;for(int ax=0;ax<3;ax++)center[3*(k+1)+ax]+=b.getFloat(off+4*ax)/3;}}

                 if(center!=null)sheets.add(new Sheet(fields.size(),first,center));first+=3;}

               dest.flip();fields.add(new Field(mesh,g,mat,ch));triangles+=ts.size();

            }

        }

        require(fv==nfv&&fi==nft*3&&merged.position()==nfv*104,"film layout");merged.position(inds.position());merged.flip();
        require(triangles==70896&&!sheets.isEmpty(),"triangle census");sorted=new long[sheets.size()];layout=new boolean[fields.size()];

    }

    private static void floats(DataInputStream in,float[][] out)throws IOException{

        for(var row:out)for(int k=0;k<row.length;k++){row[k]=in.readFloat();require(Float.isFinite(row[k]),"pump transform");}

    }

    private static int slice(JsonArray a,int len,ByteBuffer data)throws IOException{

        int off=a.get(0).getAsInt();require(off>=0&&off%4==0&&a.get(1).getAsInt()==len&&off<=data.limit()-len,"field slice");return off;

    }



    int parent(int g){return 0;}

    void sample(Matrix4f mv,com.gtl.enhancedcore.common.hfbr.Hfbr1Clock c,long t,float partial,boolean effects){

      float f=c.frame(t,partial);int a=(int)f,b=Math.min(FRAMES-1,a+1);float u=f-a;

      pose[0][0].set(mv);for(int g=0;g<7;g++){
        pose[0][g+1].set(mv).translate(positions[g][0][0], c.value(g,t,partial),positions[g][0][2]);
        float[] w=weights[0][g];for(int k=0;k<4;k++)w[k]=c.value(7+4*g+k,t,partial);
        visible[0][g]=effects && c.state()!=com.gtl.enhancedcore.common.hfbr.Hfbr1Clock.IDLE && w[0]>1e-5f;
      }
    }
    void sortFilm(){int n=0;var m=pose[0][0];for(int i=0;i<sheets.size();i++){var sh=sheets.get(i);int g=sh.part();if(!visible[0][g])continue;var a=sh.center();var w=weights[0][g];float x=a[0],y=a[1],z=a[2];for(int k=0;k<4;k++){x+=a[3*k+3]*w[k];y+=a[3*k+4]*w[k];z+=a[3*k+5]*w[k];}int raw=Float.floatToRawIntBits(x*m.m02()+y*m.m12()+z*m.m22()+m.m32());int ordered=raw^((raw>>31)&0x7fffffff);sorted[n++]=((long)ordered<<32)|i;}
     Arrays.sort(sorted,0,n);nsorted=n;}
}
