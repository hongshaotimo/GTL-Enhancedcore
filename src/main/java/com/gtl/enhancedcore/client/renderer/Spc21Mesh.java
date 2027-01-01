package com.gtl.enhancedcore.client.renderer;

import com.google.gson.*;
import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.common.structure.Spc21Pose;
import com.gtl.enhancedcore.common.structure.PackedShm;
import java.io.*;
import java.nio.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.zip.GZIPInputStream;

/** SPC-2.1 model decoder. Verifies named groups, original shell poses and new event tracks together. */
final class Spc21Mesh {
    static final String NAME="super_particle_collider",PATH="models/formed/"+NAME;
    static final String[] MATERIALS={"Polar","Ink","Armour","Slate","Machined","Nickel","Cobalt","Gasket","Signal","Ocean","Tread","Titanium","Ceramic","Ice","Marker","Amber","Lilac","Indigo","Pulse","Hot","Violet","Pale","Haze","TrackV","TrackC","BeamBlue","BeamViolet","Ion","Frost","Peri","White","CoronaL","CoronaR","ArcL","ArcR","RidgeL","RidgeR","Veil"};
    static final List<String> SOLID=List.of("Housing","West","East");
    static final List<String> TRACKS=List.of("Inner","InnerBunch","WestJet","Outer","OuterBunch","EastJet","Pinch","Shock","Readout","Front","Pickup","Waist");
    static final String[][] CHANNELS={{"Beam"},{"Carrier","C1","S1","C2","S2","C3","S3"},{"Stroke","Width","Extension","Following","Crest","Collision"},{"Beam"},{"Carrier","C1","S1","C2","S2","C3","S3"},{"Stroke","Width","Extension","Following","Crest","Collision"},{"Hot","Column","Spike"},{"Radial","Waist","Bow","Sheet"},{"Travel","Edge"},{"Span","Drive"},{"Stage0","Stage1","Stage2","Stage3"},{"Fire","Flatten"}};
    static final int METALS=13, FRAMES=228, MATERIAL_COUNT=MATERIALS.length, DRIVE_COUNT=TRACKS.size();
    record Range(ShmMesh mesh,int group,int material,int first,int count){}
    final ArrayList<Range> solids=new ArrayList<>();
    final float[][] colors=new float[MATERIAL_COUNT][4], film=new float[MATERIAL_COUNT][4];
    final float[][][] track=new float[DRIVE_COUNT][FRAMES][7];
    final Spc21Optics optics;
    static void require(boolean valid,String where)throws IOException{if(!valid)throw new IOException("Invalid SPC-2.1 "+where);}
    Spc21Mesh(MachineUpload<?> upload)throws IOException {
        JsonObject meta;
        try(var read=new InputStreamReader(upload.open(GTLEnhancedcore.id(PATH+".timeline.json")),StandardCharsets.UTF_8)){
            meta=JsonParser.parseReader(read).getAsJsonObject();
        }
        require("SPC-2.1".equals(meta.get("version").getAsString())&&meta.get("fps").getAsInt()==20,"timeline");
        var marker=meta.getAsJsonObject("markers");
        require(marker.get("peak").getAsInt()==158&&marker.get("impact").getAsInt()==163&&marker.get("handover").getAsInt()==169,
                "revision event keys");
        var table=meta.getAsJsonArray("materialIndex");require(table.size()==MATERIAL_COUNT,"material count");
        for(int i=0;i<MATERIAL_COUNT;i++){
            String name=MATERIALS[i];require(table.get(i).getAsString().equals(name),"material order");
            if(i<METALS)continue;
            boolean translucent=meta.getAsJsonObject("film").has(name);
            var c=meta.getAsJsonObject(translucent?"film":"emissive").getAsJsonArray(name);
            for(int k=0;k<3;k++)colors[i][k]=c.get(0).getAsJsonArray().get(k).getAsFloat();
            colors[i][3]=c.get(translucent?3:1).getAsFloat();
            if(translucent){film[i][0]=c.get(1).getAsFloat();film[i][1]=c.get(2).getAsFloat();}
        }
        var sh=meta.getAsJsonObject("shmRanges");
        try(var in=new DataInputStream(PackedShm.open(upload.open(GTLEnhancedcore.id(PATH+".bin.gz"))))){
            require(in.readInt()==0x53484d31&&in.readUnsignedShort()==3&&in.readUnsignedShort()==1&&in.readUnsignedShort()==2,"SHM header");
            int total=0;
            for(int g=0;g<3;g++){
                var mesh=ShmMesh.read(in,upload);int cur=0;
                for(var e:sh.getAsJsonArray(SOLID.get(g))){
                    var a=e.getAsJsonArray();int mat=Arrays.asList(MATERIALS).indexOf(a.get(0).getAsString());
                    int first=a.get(1).getAsInt(),count=a.get(2).getAsInt();
                    require(mat>=0&&mat<22&&first==cur&&count>0&&count%3==0&&count<=mesh.indexCount()-cur,"SHM range");
                    solids.add(new Range(mesh,g,mat,first,count));cur+=count;
                }
                require(cur==mesh.indexCount(),"SHM range length");total+=cur;
            }
            require(total==182272*3,"SHM triangle count");
            for(int g=1;g<=2;g++){
                var spec=meta.getAsJsonObject("tracks").getAsJsonObject(SOLID.get(g));var xs=spec.getAsJsonArray("offsetX");
                require(xs.size()==FRAMES&&spec.get("parent").getAsInt()==-1,"SHM translation table");
                require(in.readShort()==-1&&in.readShort()==g&&in.readUnsignedByte()==0&&in.readUnsignedByte()==g-1
                        &&in.readUnsignedShort()==FRAMES,"SHM translation header");
                for(int t=0;t<FRAMES;t++){
                    float actual=in.readFloat();
                    require(in.readFloat()==0&&in.readFloat()==0&&Math.abs(actual-Spc21Pose.authoredOffsetX(g,t))<.00001f
                            &&Math.abs(actual-xs.get(t).getAsFloat())<.00001f,"SHM head translation key");
                }
                require(in.readUnsignedShort()==FRAMES,"SHM quaternion count");
                for(int t=0;t<FRAMES;t++)require(in.readFloat()==0&&in.readFloat()==0&&in.readFloat()==0&&in.readFloat()==1,"SHM fixed rotation");
                require(in.readUnsignedShort()==1&&in.readFloat()==1&&in.readFloat()==1&&in.readFloat()==1,"SHM fixed scale");
            }
            require(in.read()==-1,"SHM trailing bytes");
        }
        var fieldMeta=meta.getAsJsonObject("field");var drives=fieldMeta.getAsJsonObject("tracks");
        require(drives.size()==DRIVE_COUNT,"field track number");
        for(int g=0;g<DRIVE_COUNT;g++){
            var t=drives.getAsJsonObject(TRACKS.get(g));var keys=t.getAsJsonArray("keys");var channels=t.getAsJsonArray("channels");
            int count=CHANNELS[g].length;
            require(channels.size()==count&&keys.size()==FRAMES,"field sampling");
            for(int c=0;c<count;c++)require(CHANNELS[g][c].equals(channels.get(c).getAsString()),"field channel names");
            for(int f=0;f<FRAMES;f++){
                var row=keys.get(f).getAsJsonArray();
                require(row.size()==count,"field channel count");
                for(int c=0;c<count;c++){
                    float v=row.get(c).getAsFloat();require(Float.isFinite(v)&&v>=-1e-6f&&v<=1.00001f,"field curve");
                    track[g][f][c]=v;
                }
            }
        }
        byte[] raw;
        try(var in=new GZIPInputStream(upload.open(GTLEnhancedcore.id(PATH+".field.gz")))){
            raw=in.readNBytes(24_000_001);require(raw.length<=24_000_000,"field size");
        }
        optics=new Spc21Optics(upload,this,fieldMeta.getAsJsonArray("arrays"),raw);
    }
}
