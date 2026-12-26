package com.gtl.enhancedcore.common.pcb;
import com.google.gson.*;import java.io.*;import java.nio.charset.StandardCharsets;
public final class Pcb1Motion {
 public static final int COUNT=34; // x,v,24 laminate weights, 2 copper weights, 6 selective lights
 static final float[][] T=new float[281][COUNT];
 static{try(var raw=Pcb1Motion.class.getResourceAsStream("/assets/gtl_enhancedcore/models/formed/pcb_factory.timeline.json");var reader=new InputStreamReader(raw,StandardCharsets.UTF_8)){
  var d=JsonParser.parseReader(reader).getAsJsonObject();if(!"PCB-1".equals(d.get("version").getAsString())||d.get("fps").getAsInt()!=20)throw new IOException("PCB track edition");
  var b=d.getAsJsonObject("tracks");var x=b.getAsJsonObject("Scanner").getAsJsonArray("translation");var h=b.getAsJsonObject("Probe").getAsJsonArray("translation");var f=d.getAsJsonObject("field").getAsJsonObject("tracks");
  for(int i=0;i<281;i++){T[i][0]=x.get(i).getAsJsonArray().get(0).getAsFloat();T[i][1]=(h.get(i).getAsJsonArray().get(1).getAsFloat()-15f)/.8f;int k=2;
   for(String g:new String[]{"Laminate","Blank","Jet","Line","Fence","Tell","Status","Pressure"}){var w=f.getAsJsonObject(g).getAsJsonArray("keys").get(i).getAsJsonArray();for(var n:w){if(k>=COUNT)throw new IOException("PCB pose");T[i][k++]=n.getAsFloat();}}if(k!=COUNT)throw new IOException("PCB weights");}}
  catch(Exception ex){throw new ExceptionInInitializerError(ex);}}
 public static float at(float f,int k){f=Math.max(0,Math.min(280,f));int i=(int)f;float a=T[i][k];return a+(T[Math.min(280,i+1)][k]-a)*(f-i);}
 public static float x(float f){return at(f,0);}public static float z(float f){return at(f,1);}
}