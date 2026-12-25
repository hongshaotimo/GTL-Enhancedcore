package com.gtl.enhancedcore.client.renderer;
import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.common.ujf.*;
import com.google.gson.*;import java.io.*;import java.nio.*;import java.nio.charset.StandardCharsets;import java.util.*;import java.util.zip.GZIPInputStream;
import org.joml.Matrix4f;
/** Exact SHM1 solids and field key-pair meshes. Spark masks use only the active authored morph union. */
final class Ujf2Mesh{
 static final String ROOT=Ujf2Pose.ROOT;
 static final String[] METALS={"Steel","Nickel","Pearl","Slate","Oxide","Invar","Graphite","Seal","Brass","Copper","Enamel","Gun","Safety","BlackSteel","Ceramic","Navy","Iron","Flame"};
 static final String[] FIELD={"Induction","TemperL","ScaleL","TemperR","ScaleR"};
 record Solid(ShmMesh mesh,int group,int mat,int first,int count){}
 record Field(ShmMesh mesh,int group,int mat,int mask,int[] channels){}
 final ArrayList<Solid> solids=new ArrayList<>(); final ArrayList<Field> fields=new ArrayList<>();
 final float[][] colors=new float[35][4];final Matrix4f[] pose=new Matrix4f[15];final Matrix4f tmp=new Matrix4f();
 final float[][][] weights=new float[5][193][13];final int[][] masks=new int[5][193];final float[][] sampled=new float[5][13];final int[] active=new int[5];
 private static void must(boolean b,String msg)throws IOException{if(!b)throw new IOException("UJF-2 "+msg);}
 static InputStream open(MachineUpload<?> in,String suffix)throws IOException{return ((net.minecraft.server.packs.resources.ResourceProvider)in).open(GTLEnhancedcore.id(ROOT+suffix));}
 static float val(JsonArray a,int k)throws IOException{float v=a.get(k).getAsFloat();must(Float.isFinite(v),"nonfinite key");return v;}
 static int slice(JsonArray a,int len,ByteBuffer data)throws IOException{int off=a.get(0).getAsInt();must(off>=0&&off%4==0&&a.get(1).getAsInt()==len&&off<=data.limit()-len,"field slice");return off;}
 Ujf2Mesh(MachineUpload<?> in)throws IOException{
  JsonObject d;try(var r=new InputStreamReader(open(in,".timeline.json"),StandardCharsets.UTF_8)){d=JsonParser.parseReader(r).getAsJsonObject();}
  must("UJF-2".equals(d.get("version").getAsString())&&"d3a6d604d802e425a07085a91e39c9b7781f96451da94528cf016c7fff743286".equals(d.get("gridSha256").getAsString())&&d.get("fps").getAsInt()==12&&d.get("paidTicks").getAsInt()==320,"revision");
  var ids=new HashMap<String,Integer>();var mats=d.getAsJsonArray("materialIndex");must(mats.size()==35,"materials");
  for(int i=0;i<35;i++)ids.put(mats.get(i).getAsString(),i);for(int i=0;i<18;i++)must(ids.get(METALS[i])==i,"metal order");
  for(var e:d.getAsJsonObject("emissive").entrySet()){int i=ids.get(e.getKey());var a=e.getValue().getAsJsonArray();for(int k=0;k<3;k++)colors[i][k]=val(a.get(0).getAsJsonArray(),k);colors[i][3]=val(a,1);}
  for(int i=0;i<pose.length;i++)pose[i]=new Matrix4f();
  try(var s=new DataInputStream(new BufferedInputStream(new GZIPInputStream(open(in,".bin.gz"))))){
   must(s.readInt()==0x53484d31&&s.readUnsignedShort()==15&&s.readUnsignedShort()==1&&s.readUnsignedShort()==14,"solid header");
   for(int g=0;g<15;g++){var mesh=ShmMesh.read(s,in);int end=0;
    for(var v:d.getAsJsonObject("shmRanges").getAsJsonArray(Ujf2Pose.SOLID[g])){var a=v.getAsJsonArray();int m=ids.get(a.get(0).getAsString()),first=a.get(1).getAsInt(),n=a.get(2).getAsInt();
     must(m>=0&&m<35&&first==end&&n>0&&n%3==0&&n<=mesh.indexCount()-first,"solid range");solids.add(new Solid(mesh,g,m,first,n));end+=n;}
    must(end==mesh.indexCount(),"solid coverage");}
   for(int g=0;g<14;g++){must(s.readShort()==-1&&s.readShort()==g+1&&s.readByte()==0&&s.readByte()==g,"solid group id");
    var keys=d.getAsJsonObject("tracks").getAsJsonObject(Ujf2Pose.SOLID[g+1]);for(String k:List.of("translation","rotation","scale")){int dim=k.equals("rotation")?4:3;must(s.readUnsignedShort()==193,"solid samples");var a=keys.getAsJsonArray(k);for(int f=0;f<193;f++)for(int j=0;j<dim;j++)must(Math.abs(s.readFloat()-val(a.get(f).getAsJsonArray(),j))<.00001,"binary/timeline diverge");}}
   must(s.read()==-1&&solids.stream().mapToInt(Solid::count).sum()==199176*3,"solid census");
  }
  var f=d.getAsJsonObject("field");var ft=f.getAsJsonObject("tracks");byte[] raw;try(var z=new GZIPInputStream(open(in,".field.gz"))){raw=z.readNBytes(255361);must(raw.length==255360,"field length");}var b=ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN);
  for(int g=0;g<5;g++){var tr=ft.getAsJsonObject(FIELD[g]);var keys=tr.getAsJsonArray("keys");int nc=tr.getAsJsonArray("channels").size();must(nc<=13&&keys.size()==193,"field track");
   for(int j=0;j<193;j++){var row=keys.get(j).getAsJsonArray();must(row.size()==nc,"field key size");for(int k=0;k<nc;k++)weights[g][j][k]=val(row,k);}
   for(int j=0;j<193;j++){int mask=0;for(int k=0;k<nc;k++)if(weights[g][j][k]!=0||weights[g][Math.min(192,j+1)][k]!=0)mask|=1<<k;must(Integer.bitCount(mask)<=6,"active morph union");masks[g][j]=mask;}
  }
  int triangles=0;
  for(var it:f.getAsJsonArray("arrays")){in.check();var a=it.getAsJsonObject();int g=List.of(FIELD).indexOf(a.get("group").getAsString()),mat=ids.get(a.get("material").getAsString()),nv=a.get("vertices").getAsInt(),nt=a.get("triangles").getAsInt();
   must(g>=0&&mat>=32&&mat<35&&nv>0&&nv<65536&&nt>0&&nt<65536,"field segment");int p=slice(a.getAsJsonArray("position3"),nv*12,b),uv=slice(a.getAsJsonArray("uv2"),nv*8,b),idx=slice(a.getAsJsonArray("indices"),nt*12,b);
   var mo=a.getAsJsonArray("morphs");int[] delta=new int[mo.size()];must(delta.length==ft.getAsJsonObject(FIELD[g]).getAsJsonArray("channels").size(),"delta channels");
   for(int k=0;k<delta.length;k++)delta[k]=slice(mo.get(k).getAsJsonArray(),nv*12,b);
   var unique=new LinkedHashSet<Integer>();for(int mask:masks[g])unique.add(mask);
   for(int mask:unique){int[] ch=new int[Integer.bitCount(mask)];int bits=mask;for(int k=0;bits!=0;k++){ch[k]=Integer.numberOfTrailingZeros(bits);bits&=bits-1;}
    var m=ShmMesh.aep(nv,nt*3,in);var out=m.riftBytes();
    for(int v=0;v<nv;v++){for(int k=0;k<3;k++)out.putFloat(b.getFloat(p+12*v+4*k));for(int k=0;k<2;k++)out.putFloat(b.getFloat(uv+8*v+4*k));
     for(int k=0;k<6;k++)for(int x=0;x<3;x++)out.putFloat(k<ch.length?b.getFloat(delta[ch[k]]+12*v+4*x):0f);
     out.putFloat(0);out.putFloat(1);out.putFloat(0);}
    for(int j=0;j<nt*3;j++){int v=b.getInt(idx+j*4);must(v>=0&&v<nv,"field index");out.putInt(v);}out.flip();fields.add(new Field(m,g,mat,mask,ch));
   }triangles+=nt;
  }must(triangles==2624,"field census");
 }
 void sample(Matrix4f mv,float frame){for(int g=0;g<15;g++)pose[g].set(mv).mul(Ujf2Pose.sample(g,frame,tmp));
  int i=(int)Math.max(0,Math.min(192,frame)),j=Math.min(192,i+1);float u=frame-i;for(int g=0;g<5;g++){active[g]=masks[g][i];for(int k=0;k<13;k++)sampled[g][k]=Ujf2Pose.lerp(weights[g][i][k],weights[g][j][k],u);}
 }
}