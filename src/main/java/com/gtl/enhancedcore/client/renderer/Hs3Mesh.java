package com.gtl.enhancedcore.client.renderer;

import com.google.gson.*;

import com.gtl.enhancedcore.GTLEnhancedcore;

import java.io.*;

import java.nio.*;

import java.nio.charset.StandardCharsets;

import java.util.*;

import java.util.zip.GZIPInputStream;

import org.joml.Matrix4f;





/** Original SHM1 geometry/tracks and authored optical morph targets. No GL calls on the decoder. */

final class Hs3Mesh {

    static final String ROOT="models/formed/holy_separator";

    static final String[] SOLID={"Housing","East","West"},FIELD={"Rail0","Rail1","Rail2","Rail3","Charge","EastEmitter","WestEmitter","Return0","Return1","Return2","Return3","Return4","Return5","Return6","Return7","Return8","Return9","Focus","Helix0","Helix1","StockCut","ToolCut","StockTurn","ToolTurn","StockMill","ToolMill","StockSort","ToolSort"},METALS={"Gold","Aurum","Bronze","Porcelain","Pearl","Ivory","Silver","Deep","Azure","Stone"};

    static final int FRAMES=1121;

    record Solid(ShmMesh mesh,int group,int mat,int first,int count){}

    record Field(ShmMesh mesh,int group,int mat,int[] ch){}



    final ArrayList<Solid> solids=new ArrayList<>();final ArrayList<Field> fields=new ArrayList<>();

    final ShmMesh[] bodies=new ShmMesh[3];

    final float[][][] tracks=new float[28][FRAMES][20];

    final float[][][] weights=new float[1][28][20];final boolean[][] visible=new boolean[1][28];

    final Matrix4f[][] pose=new Matrix4f[1][3];final float[][] colors=new float[14][4];


    private static void require(boolean b,String msg) throws IOException {if(!b) throw new IOException("HS-3 "+msg);}

    private static float num(JsonArray a,int i) throws IOException {

        float v=a.get(i).getAsFloat();require(Float.isFinite(v),"nonfinite timeline");return v;

    }

    static InputStream open(MachineUpload<?> in,String suffix)throws IOException{

        return ((net.minecraft.server.packs.resources.ResourceProvider)in).open(GTLEnhancedcore.id(ROOT+suffix));

    }

    Hs3Mesh(MachineUpload<?> in) throws IOException {

        JsonObject d;

        try(var r=new InputStreamReader(open(in,".timeline.json"),StandardCharsets.UTF_8)){d=JsonParser.parseReader(r).getAsJsonObject();}

        require("HS-3".equals(d.get("version").getAsString())&&d.get("fps").getAsInt()==20

             && "a56464b6a83a39693d668f31e9900ce69257816323e47ad7891af88d8dc3e303".equals(d.get("gridSha256").getAsString()),"mismatched revision");

        JsonArray mats=d.getAsJsonArray("materialIndex");require(mats.size()==14,"material count");

        var ids=new HashMap<String,Integer>();

        for(int i=0;i<14;i++) ids.put(mats.get(i).getAsString(),i);

        for(int i=0;i<10;i++)require(Objects.equals(ids.get(METALS[i]),i),"changed metal palette");

        for(int k=0;k<FIELD.length;k++)require(SOLID[parent(k)].equals(d.getAsJsonObject("effectParents").get(FIELD[k]).getAsString()),"assembly parent");
        for(int i=0;i<4;i++)require(d.getAsJsonObject("modes").getAsJsonObject("gtceu:"+new String[]{"cutter","lathe","macerator","centrifuge"}[i]).get("offset").getAsInt()==280*i,"route offset");
        for(var entry:d.getAsJsonObject("emissionTint").entrySet()){
            int i=ids.get(entry.getKey());var a=entry.getValue().getAsJsonArray();for(int j=0;j<3;j++) colors[i][j]=num(a,j);colors[i][3]=1;
        }
        for(var a:pose)for(int j=0;j<a.length;j++)a[j]=new Matrix4f();

        require(d.getAsJsonObject("film").size()==0,"unexpected film material");
        for(var e:d.getAsJsonObject("emissive").entrySet()){

            int i=ids.get(e.getKey());var a=e.getValue().getAsJsonArray();var rgb=a.get(0).getAsJsonArray();

            for(int j=0;j<3;j++)colors[i][j]=num(rgb,j); colors[i][3]=num(a,1);

        }

        try(var s=new DataInputStream(new BufferedInputStream(new GZIPInputStream(open(in,".bin.gz"))))){

            require(s.readInt()==0x53484d31&&s.readUnsignedShort()==3&&s.readUnsignedShort()==1&&s.readUnsignedShort()==2,"invalid SHM header");

            for(int g=0;g<3;g++){

                var mesh=bodies[g]=ShmMesh.read(s,in); var data=mesh.riftBytes().duplicate().order(ByteOrder.LITTLE_ENDIAN);

                int vertexBytes=data.limit()-4*mesh.indexCount(), nv=vertexBytes/28,end=0;

                for(var e:d.getAsJsonObject("shmRanges").getAsJsonArray(SOLID[g])){

                    var a=e.getAsJsonArray();int m=ids.get(a.get(0).getAsString()),first=a.get(1).getAsInt(),count=a.get(2).getAsInt();

                    require(first==end&&count>0&&count%3==0&&count<=mesh.indexCount()-first,"range");end+=count;

                    require(m>=0&&m<14,"fixture palette");solids.add(new Solid(mesh,g,m,first,count));

                }

                require(end==mesh.indexCount(),"unassigned physical triangles");

            }

            for(int g=0;g<2;g++){

                require(s.readShort()==-1&&s.readShort()==g+1&&s.readByte()==0&&s.readByte()==g,"arm track");

                require(s.readUnsignedShort()==FRAMES,"translation samples");for(int i=0;i<FRAMES;i++){
                 float expected=com.gtl.enhancedcore.common.hs.Hs3Clock.authoredTravel(i)*(g==0?1f:-1f);
                 require(Math.abs(s.readFloat()-expected)<.000005f&&s.readFloat()==0f&&s.readFloat()==0f,"authored arm translation");}

                require(s.readUnsignedShort()==FRAMES,"rotation samples");for(int i=0;i<FRAMES;i++)require(s.readFloat()==0f&&s.readFloat()==0f&&s.readFloat()==0f&&Math.abs(s.readFloat())==1f,"translation-only arm");

                require(s.readUnsignedShort()==1&&s.readFloat()==1&&s.readFloat()==1&&s.readFloat()==1,"scale");

            }

            require(s.read()==-1,"extra rigid payload");

        }

        var f=d.getAsJsonObject("field");var ft=f.getAsJsonObject("tracks");byte[] raw;

        try(var stream=new GZIPInputStream(open(in,".field.gz"))){raw=stream.readNBytes(519905);require(raw.length==519904,"field length");}

        var b=ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN);

        for(int g=0;g<28;g++){var keys=ft.getAsJsonObject(FIELD[g]).getAsJsonArray("keys");require(keys.size()==FRAMES,"optical samples");

            for(int j=0;j<FRAMES;j++){var a=keys.get(j).getAsJsonArray();require(a.size()==ft.getAsJsonObject(FIELD[g]).getAsJsonArray("channels").size()&&a.size()<=20,"optical channels");

                for(int c=0;c<a.size();c++)tracks[g][j][c]=num(a,c);}}

        int triangles=0;

        for(var entry:f.getAsJsonArray("arrays")){

            in.check();var a=entry.getAsJsonObject();int g=List.of(FIELD).indexOf(a.get("group").getAsString()),mat=ids.get(a.get("material").getAsString());

            int nv=a.get("vertices").getAsInt(),nt=a.get("triangles").getAsInt();

            require(g>=0&&mat>=0&&mat<14&&nv>0&&nv<=65536&&nt>0&&nt<=65536,"field segment");

            int p=slice(a.getAsJsonArray("position3"),nv*12,b),uv=slice(a.getAsJsonArray("uv2"),nv*8,b),idx=slice(a.getAsJsonArray("indices"),nt*12,b);

            var ma=a.getAsJsonArray("morphs");int[] delta=new int[ma.size()],mask=new int[nv];

            require(delta.length==ft.getAsJsonObject(FIELD[g]).getAsJsonArray("channels").size(),"morph count");

            for(int k=0;k<delta.length;k++){delta[k]=slice(ma.get(k).getAsJsonArray(),nv*12,b);for(int v=0;v<nv;v++){int off=delta[k]+v*12;

              if(b.getFloat(off)!=0||b.getFloat(off+4)!=0||b.getFloat(off+8)!=0)mask[v]|=1<<k;}}

            if(FIELD[g].equals("StockTurn")||FIELD[g].equals("StockSort")){
              boolean turn=FIELD[g].equals("StockTurn");for(int v=0;v<nv;v++){for(int ax=0;ax<3;ax++){int s=12*v+4*ax;require(Math.abs(b.getFloat(delta[4]+s)+b.getFloat(delta[5]+s))<.000001f&&Math.abs(b.getFloat(delta[7]+s)+b.getFloat(delta[8]+s))<.000001f,"conjugate morph");
                  if(turn)require(Math.abs(b.getFloat(delta[6]+s)-2*b.getFloat(delta[1]+s)+2*b.getFloat(delta[2]+s)-b.getFloat(delta[3]+s))<.00001f,"turn basis");}mask[v]&=turn?159:31;}
              if(!turn)for(var row:tracks[g])require(row[6]==0&&row[7]==0&&row[8]==0,"sort active basis");
            }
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

               for(int tri:ts)for(int j=0;j<3;j++)dest.putInt(vs.get(b.getInt(idx+4*(3*tri+j))));
               dest.flip();fields.add(new Field(mesh,g,mat,ch));triangles+=ts.size();

            }

        }

        require(triangles==10556,"triangle census");

    }

    private static int slice(JsonArray a,int len,ByteBuffer data)throws IOException{

        int off=a.get(0).getAsInt();require(off>=0&&off%4==0&&a.get(1).getAsInt()==len&&off<=data.limit()-len,"field slice");return off;

    }

    int parent(int g){return FIELD[g].equals("EastEmitter")?1:FIELD[g].equals("WestEmitter")?2:0;}
    void sample(Matrix4f mv,com.gtl.enhancedcore.common.hs.Hs3Clock c,long t,float partial,boolean effects){
      int off=280*c.mode();float f=off+c.frame(t,partial);int a=(int)f,b=Math.min(FRAMES-1,a+1);float u=f-a;
      pose[0][0].set(mv);float ext=c.angle(t,partial);pose[0][1].set(mv).translate(ext,0,0);pose[0][2].set(mv).translate(-ext,0,0);
      for(int g=0;g<FIELD.length;g++){
        String name=FIELD[g];float[] w=weights[0][g];boolean stock=name.startsWith("Stock"),scoped=stock||name.startsWith("Tool");
        boolean modeOK=!scoped||g>=20+2*c.mode()&&g<22+2*c.mode();int j=(int)c.source()+off;float sj=c.source()-(int)c.source();
        for(int k=0;k<w.length;k++){w[k]=tracks[g][a][k]+(tracks[g][b][k]-tracks[g][a][k])*u;
          if(c.state()==com.gtl.enhancedcore.common.hs.Hs3Clock.DRAIN){
             float at=tracks[g][j][k]+(tracks[g][Math.min(FRAMES-1,j+1)][k]-tracks[g][j][k])*sj;
             w[k]+=(at-tracks[g][off+220][k])*Math.max(0f,1f-c.age(t,partial)/12f);
          }
        }
        float brightness=stock?w[1]+w[2]:name.startsWith("Helix")?w[0]+w[1]+w[2]+w[3]:w[0];
        // At a mid-process stop first retract the live workpiece and local processing light.
        // Hold the arms during this twelve-tick handoff, then use the authored 20 fps close track.
        if(c.state()==com.gtl.enhancedcore.common.hs.Hs3Clock.DRAIN&&(name.equals("Focus")||name.startsWith("Helix"))){
          float fade=Math.max(0,1f-c.age(t,partial)/12f);for(int k=0;k<w.length;k++)w[k]*=fade;brightness*=fade;
        }
        visible[0][g]=(stock||effects)&&modeOK&&c.state()!=com.gtl.enhancedcore.common.hs.Hs3Clock.IDLE&&brightness>.00001f;
        if(name.equals("StockTurn")){w[1]+=2*w[6];w[2]-=2*w[6];w[3]+=w[6];w[7]-=w[8];}
        if(name.equals("StockTurn")||name.equals("StockSort"))w[4]-=w[5];
      }
    }
}
