package com.gtl.enhancedcore.client.renderer;
import com.google.gson.*;import com.gtl.enhancedcore.GTLEnhancedcore;
import java.io.*;import java.nio.*;import java.nio.charset.StandardCharsets;import java.security.*;import java.util.*;import java.util.zip.GZIPInputStream;
import org.joml.Matrix4f;
final class NanoForgeSeriesMesh{
 static final String NAME="nano_forge_series",ATLAS="textures/formed/"+NAME+".png";
 static final String[] METALS={"Steel","Nickel","Pearl","Slate","Oxide","Invar","Graphite","Seal","Brass","Copper","Enamel","Gun"}; static final int[] KEYS={0,12,35,57,72,84,100,116,130,145,161,178,190,208,224,232};
 private static final String[] META={"9050455649a321c9fb8584a892effce96a65e8f0c3040c25933ff17fa68e3a09","fdb0696d0a9fd67d3dcf19531ae5d9ab8d7930ee4e1ef28ee00f862e5057fcd5","aa753557ddf195479f05ce990d4376c66e58f4cd856dd4b27d0fa36dd1894309","63453bf131babc7caf86a852bb51ba7b00c7acb233962c382ea3d5e994c7943f"}; final int[][] lamps; private static final String[][] HASH={{"b4f2cd58af1bcf1ab217e14732f8609601e8a980144673d42a3a9d99bb5074f8","a2336ad1588afb5b3296ca6a57ac6ff24a3623435dc107adb29837bcbdb06ab8","9172631d8b2f142523a864507b219656abc0d29beacde176ef2163cf4279dccd"},{"e61e58b97818c80bb03bb696e1a99a53144be2ecfe021835e688769735070974","36c60e1f9f7a6957aade030aecf00b5ffb69e9c52515b3b3bc59307258f29874","bf09f41aa550fa1045ccf85c71d5cd2a5f1eb900104bdc1c59b907c2189a6c8d"},{"e4491c8a2c81d1e4999ef38990c9409499edf39045a5f4a62fa9909fb30a53ca","ecc20da4c649fde6992c60c9b63b1ce93d678899e277fffcc0f3f9271624e4cb","a98e15b1a8133a27a50b56a61cb178c552f1bb16a6b2f782c58101cb2ab74f30"},{"cc7825af6fb2a4f120a3cbfa4dd769abf64869e8c4be8439954fe1ef2c850fe2","bacf9d3281b08d01f96cd62119d7dd66e314e22847d32030725574689f2f2ad9","d665f3c52047022d9386cd904fd5fc85659ffa096ebb1fdd894649fffe65087b"}};private static final int[][] SIZE={{259288,580415,214420,689344},{418595,758351,299538,1198624},{927081,1899484,727349,2577312},{1009891,3812905,904396,3007200}};
 record Solid(ShmMesh mesh,int group,int mat,int first,int count){}
 record Field(ShmMesh mesh,int group,int mat,int segment){}
 final ArrayList<Solid> solids=new ArrayList<>();final ArrayList<Field> fields=new ArrayList<>();
 final float[][] colors=new float[24][4]; final int[] groupIndex;final Matrix4f[] pose;
 private static void check(boolean b,String reason)throws IOException{if(!b)throw new IOException("NFS-1 "+reason);}
 private static byte[] bytes(MachineUpload<?> u,String root,int index,int tier)throws IOException{
  int n=SIZE[tier-1][index];try(var r=((net.minecraft.server.packs.resources.ResourceProvider)u).open(GTLEnhancedcore.id("models/formed/"+root+new String[]{".timeline.json",".bin.gz",".field.gz"}[index]))){
   byte[] b=r.readNBytes(n+1);check(b.length==n&&HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(b)).equals(HASH[tier-1][index]),"asset signature "+root);return b;
  }catch(NoSuchAlgorithmException e){throw new IOException(e);}}
 private static int addr(JsonArray a,int size,ByteBuffer b)throws IOException{int off=a.get(0).getAsInt();check(off>=0&&off%4==0&&size==a.get(1).getAsInt()&&off<=b.limit()-size,"field range");return off;}
 NanoForgeSeriesMesh(MachineUpload<?> u,int tier)throws IOException{
  String root=NAME+"_"+tier;var t=JsonParser.parseString(new String(bytes(u,root,0,tier),StandardCharsets.UTF_8)).getAsJsonObject();
  check(t.get("tier").getAsInt()==tier&&t.get("version").getAsString().equals("NFS-1")&&t.get("paidTicks").getAsInt()==116,"revision");
  var mats=t.getAsJsonArray("materialIndex");var ids=new HashMap<String,Integer>();for(int i=0;i<mats.size();i++)ids.put(mats.get(i).getAsString(),i);
  for(var e:t.getAsJsonObject("emissive").entrySet()){var a=e.getValue().getAsJsonArray();var rgb=a.get(0).getAsJsonArray();int k=ids.get(e.getKey());for(int j=0;j<3;j++) colors[k][j]=rgb.get(j).getAsFloat(); colors[k][3]=a.get(1).getAsFloat();}
  var slices=t.getAsJsonObject("shmRanges");var groups=slices.keySet().toArray(String[]::new);try(var rr=((net.minecraft.server.packs.resources.ResourceProvider)u).open(GTLEnhancedcore.id("formed_metadata/"+root+".json"))){
  byte[] mb=rr.readNBytes(262145);check(mb.length<262145&&HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(mb)).equals(META[tier-1]),"zone signature");
  var meta=JsonParser.parseString(new String(mb,StandardCharsets.UTF_8)).getAsJsonObject();check(meta.get("stage").getAsInt()==tier&&meta.get("revision").getAsString().equals("NFS-1"),"zone tier");var zones=meta.getAsJsonArray("zones");check(groups.length==zones.size(),"partitions");lamps=new int[groups.length][3];
  for(int i=0;i<groups.length;i++){var z=zones.get(i).getAsJsonObject();check(groups[i].equals(z.get("name").getAsString()),"zone identity");for(int j=0;j<3;j++)lamps[i][j]=z.getAsJsonArray("lighting").get(j).getAsInt();}}
  catch(NoSuchAlgorithmException ex){throw new IOException(ex);}groupIndex=new int[groups.length];pose=new Matrix4f[groups.length];
  try(var in=new DataInputStream(new BufferedInputStream(new GZIPInputStream(new ByteArrayInputStream(bytes(u,root,1,tier)))))){
   check(in.readInt()==0x53484d31&&in.readUnsignedShort()==groups.length&&in.readUnsignedShort()==1&&in.readUnsignedShort()==groups.length-1,"SHM header");
   for(int i=0;i<groups.length;i++){pose[i]=new Matrix4f();groupIndex[i]=com.gtl.enhancedcore.common.structure.Nfs1Motion.index(groups[i]);check(groupIndex[i]>=0,"group");var m=ShmMesh.read(in,u);int at=0;
    for(var e:slices.getAsJsonArray(groups[i])){var a=e.getAsJsonArray();int f=a.get(1).getAsInt(),n=a.get(2).getAsInt();check(f==at&&n>0&&n%3==0&&f<=m.indexCount()-n,"mesh partition");at+=n;solids.add(new Solid(m,i,ids.get(a.get(0).getAsString()),f,n));}check(at==m.indexCount(),"unassigned face");}
   for(int i=1;i<groups.length;i++){check(in.readShort()==-1&&in.readShort()==i&&in.readUnsignedByte()==0&&in.readUnsignedByte()==i-1,"track binding");for(int k=0;k<3;k++){int n=in.readUnsignedShort();check(n==(k==2?1:233),"track count");in.skipNBytes((long)n*(k==1?4:3)*4);}}check(in.read()==-1,"SHM trailing");}
  var f=t.getAsJsonObject("field");try(var stream=new GZIPInputStream(new ByteArrayInputStream(bytes(u,root,2,tier)))){
   byte[] raw=stream.readNBytes(SIZE[tier-1][3]+1);check(raw.length==SIZE[tier-1][3],"field length");var b=ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN);
   for(var entry:f.getAsJsonArray("arrays")){var a=entry.getAsJsonObject();int mat=ids.get(a.get("material").getAsString()),nv=a.get("vertices").getAsInt(),nt=a.get("triangles").getAsInt();check(nv>0&&nv<=65536&&nt>0&&nt<=65536,"field mesh");
    int p=addr(a.getAsJsonArray("position3"),nv*12,b),uv=addr(a.getAsJsonArray("uv2"),nv*8,b),ix=addr(a.getAsJsonArray("indices"),nt*12,b);var morph=a.getAsJsonArray("morphs");check(morph.size()==16,"morph keys");
    // Adjacent pairs are exact, piecewise-linear poses. Three GPU pages cover 15 intervals at six channels per page.
    for(int seg=0;seg<3;seg++){int[] delta=new int[6];for(int k=0;k<6;k++)delta[k]=addr(morph.get(seg*5+k).getAsJsonArray(),nv*12,b);
     var m=ShmMesh.aep(nv,nt*3,u);var dest=m.riftBytes();for(int v=0;v<nv;v++){for(int j=0;j<3;j++)dest.putFloat(b.getFloat(p+12*v+4*j));for(int j=0;j<2;j++)dest.putFloat(b.getFloat(uv+8*v+4*j));
      for(int k=0;k<6;k++)for(int j=0;j<3;j++)dest.putFloat(b.getFloat(delta[k]+12*v+4*j));dest.putFloat(0).putFloat(1).putFloat(0);}
      for(int i=0;i<nt*3;i++){int v=b.getInt(ix+4*i);check(v>=0&&v<nv,"index");dest.putInt(v);}dest.flip();fields.add(new Field(m,0,mat,seg));}}
  }
 }
}
