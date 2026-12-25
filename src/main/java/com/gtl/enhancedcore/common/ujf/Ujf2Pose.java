package com.gtl.enhancedcore.common.ujf;
import com.google.gson.*;
import java.io.*;import java.nio.charset.StandardCharsets;
import org.joml.Matrix4f;import org.joml.Quaternionf;
/** Shared absolute TRS keys, in authored E/U/S basis. Collision and GPU sample exactly the same matrix. */
public final class Ujf2Pose{
 public static final int FRAMES=193;
 public static final String ROOT="models/formed/universal_joint_factory";
 public static final String[] SOLID={"Housing","Index","Chuck0","Chuck1","Chuck2","Chuck3","Chuck4","Chuck5","Chuck6","Chuck7","Sun","DieL","RamL","DieR","RamR"};
 private static final class Data{
  final float[][][] t=new float[14][FRAMES][3],q=new float[14][FRAMES][4],s=new float[14][FRAMES][3];
  Data(){try(var in=Ujf2Pose.class.getResourceAsStream("/assets/gtl_enhancedcore/"+ROOT+".timeline.json")){
   if(in==null)throw new IOException("UJF timeline missing");var d=JsonParser.parseReader(new InputStreamReader(in,StandardCharsets.UTF_8)).getAsJsonObject();
   if(!"UJF-2".equals(d.get("version").getAsString())||d.get("fps").getAsInt()!=12||d.get("paidTicks").getAsInt()!=320)throw new IOException("UJF timeline revision");
   var tracks=d.getAsJsonObject("tracks");for(int g=0;g<14;g++){var tr=tracks.getAsJsonObject(SOLID[g+1]);read(tr.getAsJsonArray("translation"),t[g]);read(tr.getAsJsonArray("rotation"),q[g]);read(tr.getAsJsonArray("scale"),s[g]);for(int f=0;f<FRAMES;f++){float norm=0;for(float x:q[g][f])norm+=x*x;if(Math.abs(norm-1)>1e-4)throw new IOException("UJF quaternion");for(float x:s[g][f])if(!(x>0))throw new IOException("UJF scale");}}
  }catch(IOException e){throw new UncheckedIOException(e);}}
 }
 private static final class Holder{static final Data D=new Data();}
 private static void read(JsonArray a,float[][] target)throws IOException{if(a.size()!=FRAMES)throw new IOException("UJF keys");for(int i=0;i<FRAMES;i++){var row=a.get(i).getAsJsonArray();if(row.size()!=target[i].length)throw new IOException("UJF key size");for(int j=0;j<row.size();j++){var x=row.get(j).getAsFloat();if(!Float.isFinite(x))throw new IOException("UJF nonfinite");target[i][j]=x;}}}
 private static final class Tmp{final Quaternionf a=new Quaternionf(),b=new Quaternionf();}
 private static final ThreadLocal<Tmp> TMP=ThreadLocal.withInitial(Tmp::new);
 public static Matrix4f sample(int group,float frame,Matrix4f dst){dst.identity();if(group==0)return dst;var d=Holder.D;int g=group-1;float f=Math.max(0,Math.min(192,frame));int a=(int)f,b=Math.min(192,a+1);float u=f-a;var t=d.t[g];var q=d.q[g];var s=d.s[g];var tmp=TMP.get();tmp.a.set(q[a][0],q[a][1],q[a][2],q[a][3]).slerp(tmp.b.set(q[b][0],q[b][1],q[b][2],q[b][3]),u).normalize();
 return dst.translation(lerp(t[a][0],t[b][0],u),lerp(t[a][1],t[b][1],u),lerp(t[a][2],t[b][2],u)).rotate(tmp.a).scale(lerp(s[a][0],s[b][0],u),lerp(s[a][1],s[b][1],u),lerp(s[a][2],s[b][2],u));}
 public static float lerp(float a,float b,float u){return a+(b-a)*u;}
 private Ujf2Pose(){}
}