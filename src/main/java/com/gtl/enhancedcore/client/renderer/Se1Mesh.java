package com.gtl.enhancedcore.client.renderer;

import com.gtl.enhancedcore.common.structure.PackedShm;
import com.google.gson.*;
import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.common.structure.Se1Pose;
import java.io.*;import java.nio.*;import java.nio.charset.StandardCharsets;import java.util.*;import java.util.zip.GZIPInputStream;
import net.minecraft.world.phys.AABB;
final class Se1Mesh{
 static final String ROOT="models/formed/space_elevator";static final String[] BODY={"Housing","LockWest","LockEast","Express"},FX={"Up","Down","Route"};
 static final String[] MAT={"Ink","Armour","Slate","Machined","Nickel","Edge","Gasket","Signal","Ocean","Tread","Solar","Tint","Stripe","Trim","Marker","Beacon","Amber","Proceed","BeaconBlue"};
 static int mat(String n)throws IOException {int i=Arrays.asList(MAT).indexOf(n);req(i>=0);return i;}
 static InputStream open(MachineUpload<?> u,String suffix)throws IOException{return ((net.minecraft.server.packs.resources.ResourceProvider)u).open(GTLEnhancedcore.id(ROOT+suffix));}
 static JsonObject json(MachineUpload<?> u,String suffix)throws IOException{try(var r=new InputStreamReader(open(u,suffix),StandardCharsets.UTF_8)){return ".timeline.json".equals(suffix) ? MeshTimeline.withoutRigidTracks(r) : JsonParser.parseReader(r).getAsJsonObject();}}
 static void req(boolean c)throws IOException{if(!c)throw new IOException("SE-1 geometry does not match manifest");}
 record Draw(int mat,int first,int count){}
 record Bucket(AABB box,Draw[] ranges){}
 final ShmMesh[] solids=new ShmMesh[4],effects=new ShmMesh[3];
 final Bucket[][] chunks=new Bucket[128][2];final Draw[][] groups=new Draw[4][];final AABB[] bounds=new AABB[]{null,new AABB(-11.92,14.69,18.23,-9.31,18.73,25.09),new AABB(9.31,14.69,18.23,11.92,18.73,25.09),new AABB(-10.54,14.99,12.44,10.54,54.01,29.16)};
 final float[][] color=new float[19][4], weights=new float[3][6];final float[][][] keys=new float[3][6001][6];
 static Draw[] ranges(JsonArray a,int limit)throws IOException{var out=new Draw[a.size()];for(int i=0;i<a.size();i++){var l=a.get(i).getAsJsonArray();int f=l.get(1).getAsInt(),n=l.get(2).getAsInt();req(f>=0&&n>0&&n%3==0&&f<=limit-n);out[i]=new Draw(mat(l.get(0).getAsString()),f,n);}return out;}
 static AABB bounds(JsonObject b){var a=b.getAsJsonArray("min");var c=b.getAsJsonArray("max");return new AABB(a.get(0).getAsDouble(),a.get(1).getAsDouble(),a.get(2).getAsDouble(),c.get(0).getAsDouble(),c.get(1).getAsDouble(),c.get(2).getAsDouble());}
 static int slice(JsonArray a,int len,int cap)throws IOException{int p=a.get(0).getAsInt();req(p>=0&&p%4==0&&a.get(1).getAsInt()==len&&p<=cap-len);return p;}
 Se1Mesh(MachineUpload<?> u)throws IOException{
 var d=json(u,".timeline.json");req(d.get("version").getAsString().equals("SE-1")&&d.get("gridSha256").getAsString().equals("f86f5d8b99fd691690d5908a8295118f18c4b064011c2730859faf0ef349c0f7")&&d.get("tetherCap").getAsInt()==16384);
 for(var k:d.getAsJsonObject("emissive").entrySet()){var c=color[mat(k.getKey())];var a=k.getValue().getAsJsonArray();for(int i=0;i<3;i++)c[i]=a.get(0).getAsJsonArray().get(i).getAsFloat();c[3]=a.get(1).getAsFloat();}
 try(var in=PackedShm.openForUpload(open(u,".bin.gz"))){
 req(in.readInt()==0x53484d31&&in.readUnsignedShort()==4&&in.readUnsignedShort()==1&&in.readUnsignedShort()==3);
 int triangles=0;for(int i=0;i<4;i++){var m=solids[i]=ShmMesh.read(in,u);groups[i]=ranges(d.getAsJsonObject("shmRanges").getAsJsonArray(BODY[i]),m.indexCount());int end=0;for(var r:groups[i]){req(r.first==end);end+=r.count;}req(end==m.indexCount());triangles+=end/3;}req(triangles==61220);
 for(int g=0;g<3;g++){req(in.readShort()==-1&&in.readShort()==g+1&&in.readByte()==0&&in.readByte()==g&&in.readUnsignedShort()==6001);
 for(int i=0;i<=6000;i++){float x=in.readFloat(),y=in.readFloat(),z=in.readFloat();float v=Se1Pose.get(g,i);req(Math.abs(x-(g<2?v:0))<.004&&Math.abs(y-(g==2?v:0))<.004&&z==0);}
 req(in.readUnsignedShort()==6001);for(int i=0;i<=6000;i++)req(in.readFloat()==0&&in.readFloat()==0&&in.readFloat()==0&&in.readFloat()==1);
 req(in.readUnsignedShort()==1&&in.readFloat()==1&&in.readFloat()==1&&in.readFloat()==1);}req(in.read()==-1);}
 var f=d.getAsJsonObject("field");byte[] raw;try(var in=new GZIPInputStream(open(u,".field.gz"))){raw=in.readNBytes(524289);req(raw.length>0&&raw.length<=524288);}
 var b=ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN);int tris=0;
 for(int g=0;g<3;g++){var a=f.getAsJsonArray("arrays").get(g).getAsJsonObject();req(a.get("group").getAsString().equals(FX[g]));int nv=a.get("vertices").getAsInt(),ni=3*a.get("triangles").getAsInt();tris+=ni/3;
 int p=slice(a.getAsJsonArray("position3"),12*nv,b.limit()),uv=slice(a.getAsJsonArray("uv2"),8*nv,b.limit()),idx=slice(a.getAsJsonArray("indices"),4*ni,b.limit());
 var shifts=a.getAsJsonArray("morphs");int[] off=new int[shifts.size()];req(off.length==(g==2?6:2));for(int j=0;j<off.length;j++)off[j]=slice(shifts.get(j).getAsJsonArray(),12*nv,b.limit());
 var o=(effects[g]=ShmMesh.aep(nv,ni,u)).riftBytes();for(int v=0;v<nv;v++){for(int j=0;j<3;j++)o.putFloat(b.getFloat(p+12*v+4*j));for(int j=0;j<2;j++)o.putFloat(b.getFloat(uv+8*v+4*j));for(int k=0;k<6;k++)for(int j=0;j<3;j++)o.putFloat(k<off.length?b.getFloat(off[k]+12*v+4*j):0);o.putFloat(0).putFloat(1).putFloat(0);}
 for(int v=0;v<ni;v++){int vi=b.getInt(idx+v*4);req(vi>=0&&vi<nv);o.putInt(vi);}o.flip();
 var anim=f.getAsJsonObject("tracks").getAsJsonObject(FX[g]).getAsJsonArray("keys");req(anim.size()==6001);for(int i=0;i<=6000;i++){var a0=anim.get(i).getAsJsonArray();req(a0.size()==off.length);for(int k=0;k<off.length;k++)keys[g][i][k]=a0.get(k).getAsFloat();}
 }req(tris==2452);
 var seg=json(u,".segments.json").getAsJsonArray("segments");req(seg.size()==128);for(int i=0;i<128;i++){var s=seg.get(i).getAsJsonObject();req(s.get("id").getAsInt()==i);for(int k=0;k<2;k++){var v=s.get(k==0?"Housing":"Route");if(v==null||v.isJsonNull())continue;var rec=v.getAsJsonObject();chunks[i][k]=new Bucket(bounds(rec),ranges(rec.getAsJsonArray("ranges"),(k==0?solids[0]:effects[2]).indexCount()));}}
 }
 void sample(float f){int i=Math.max(0,Math.min((int)f,6000)),j=Math.min(6000,i+1);for(int g=0;g<3;g++)for(int k=0;k<6;k++)weights[g][k]=keys[g][i][k]+(keys[g][j][k]-keys[g][i][k])*(f-i);}
}