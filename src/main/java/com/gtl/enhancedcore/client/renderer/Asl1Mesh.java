package com.gtl.enhancedcore.client.renderer;

import com.google.gson.*;
import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.common.asl.Asl1Clock;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.*;
import java.util.zip.GZIPInputStream;
import org.joml.Matrix4f;
import org.joml.Quaternionf;

/** 13 independent authored ASL-1 lengths. The only presentation transform is supplied
 * by Asl1Site; SHM vertices and axes are never mirrored a second time. */
final class Asl1Mesh {
    static final String ROOT="models/formed/assembly_line_asl1";
    static final String[] METALS={"Gun","Nickel","Steel","Enamel","Ink","Seal","Bronze","Copper","Carbon","Grid","Clay","Bisque","Space"};
    static final String[] GROUPS={"Housing","ReelL","ReelR","Press0","Spark0","Press1","Spark1","Press2","Spark2","LiftL","LiftR",
        "Tray0","Layer00","Layer10","Layer20","Tray1","Layer01","Layer11","Layer21","Tray2","Layer02","Layer12","Layer22",
        "Tray3","Layer03","Layer13","Layer23","Tray4","Layer04","Layer14","Layer24","Tray5","Layer05","Layer15","Layer25"};
    private static final String INDEX_SHA="9ecc24e2cae74713a26e2a4a8f899c4cf8ec21050754186ac3437dd53fa3f614";
    // Per-length authored release manifest / raw grid / SHM signatures.
    private static final String[] GRID_SHA={
        "b7a90625d328a2c718bb823dcda691140dfe69b24a5134f578524060b656afb8",
        "2b770ddd02ff98f9566f0d857708c81d7d894946c45bd5afee745b5c39f2b0a6",
        "1b0851b741cb64cdfb56068115cb01454d547ffed934d6f27704b93ae2bdfe21",
        "ed95c7f362ebf738ed17cadd02ba4547ef735c7c76b433b004bc0fdb6ef9fac8",
        "de5224e3137fe6c4c8873417f8e4c6929f8f9844a7aaf49e76e7b569e5b33a97",
        "7642d34780358459f58b03576c591623684f5a248993ff53043e05d3e3826b34",
        "119ea1779ce70a06e34a6196522fe80d8ee1b87675b0c7c2f12bf037ca556d2e",
        "3f8a83fcf7e41b803f932b4967178cf7815810019ed5abd50a460093661e27c5",
        "9cb26a70ee9a93d6bc582a5e80ef7cc8617afdbbb6d7bf8076c2c20947d757f8",
        "704c1740003cc5ba16ea149907dbbd18c41b4679afcad4492e76d3870961e032",
        "97ace55c4c8f0f638ab801a52094c4a4ed8f56e1bbd54310df67af2a84f2df6a",
        "851dde6b6a97615cc49cdc40cfcbb9b589fb603b6a9e6b486fede8c9b246bea7",
        "c4aa1e244103aac0c71677439113931d8656339535db01a99e9bf6916087bf5d"};
    private static final String[] TIMELINE_SHA={
        "d143e3f70a602ba3e0db5652720ca4f2385a16ff7de182714be9f0155db7ecc7",
        "6220c7c896144a4dff95ff234d99d834a05d9d9ccb8a36aaa1e181acbd04795b",
        "dd44bc747f9610bf8c6616904601d45ed07de797453122b7c29478b30841374f",
        "d67e4edccab1cb2a0ce0a51e607773cd4eff1dbce7e82561e1c25b0134977292",
        "8c90f20df30915e822c1f238a696d1ac0a41b2f8288e61c90935b994874b4292",
        "9e341bf1ec23120f57563a5b385c9924897adec9267f1604f416f8bafd102afb",
        "e5ebca464874f840865b8ad6cd8b0842c624223981aacc48aac3029f477a38aa",
        "5cb3b13e0994b75aa22c5a5bcfa18859fe601907bb457fda8a167a39d8c4651b",
        "64560b39047b176130af30c46b43bd9ab1b5b827c0fd2c8296a8cc13aace332f",
        "cb8c1ff3f18c4ceb55c9c5f7e4c9fff7f0a19ee4dc0a16df737cadd4d69e3d18",
        "2f99f87e26774ca7a24a64449215b38a5bcec655cd63773db33f6201d616ff9a",
        "1fcfbb84c72716aaa70f80f7026f360eda52b831077b3fbe4be9be849fff2e48",
        "f343c987a77122349dcfb55f327d69d7bdde116fa4e896670acea966cb75ff2a"};
    private static final String[] SHM_SHA={
        "1c25ce770fdd5b823b69379e3a458417b4b643572f42bda76ed83e4785ccbcf6",
        "248cfba96e4c4cd92be9126a350dc714875a1f99f6204037559721e32ee976bc",
        "5204140bf54d2f1aa83e078353751832b817241f95262a3a8c38f13645d9ae8b",
        "38dfcd74b24cc4c93050b6f265728a603c02e7a7d2c9d83f5492bcc5387c0241",
        "66ad543199496e0a360aeba35c39527e46dd5f4873c6e685c02f7c0bec363e4b",
        "3df3c68df88f8555163e4de156e611d567cd18b6e00c3f36b7ec6889fe42f383",
        "0cd12cf8dc6420d1d45f1055923eefac1fe2e714a81fda99c8a07a403ca1b828",
        "bca3196622e1e34e1b238599b8843c0d170adb96def6aac218e51687e3663e61",
        "85474b94b5f01bfec0f12afb239e9622c2717e04e894e9ab1858b6d79a743c3e",
        "41974b8fa2fcb12112ff0db8652bbca3edc8c5453f657d373c33505fb70fcf19",
        "17c7440102c39051381abd0d53f852ab8ebd697850c31c6f3fdddb6a17ac8b5d",
        "036b0029e8e04b1d4ca154ecf67b4bcceacde13db715f68332c992db522158ec",
        "f96b278aaf68948162df05bd5e3bde0e40fd37e90a2f01fa93caf94e6b685a5d"};
    private static final int[] TRIANGLES={96496,96676,96856,97312,97492,97672,98128,98308,98488,98944,99124,99304,99760};
    static final int FRAMES=789;
    record Solid(ShmMesh mesh,int group,int mat,int first,int count){}
    final ArrayList<Solid> solids=new ArrayList<>();
    final Matrix4f[] pose=new Matrix4f[GROUPS.length];
    final boolean[] visible=new boolean[GROUPS.length];
    final float[][] colors=new float[24][4];
    private final float[][][] positions=new float[34][FRAMES][3],rotations=new float[34][FRAMES][4],scales=new float[34][FRAMES][3];
    private final Quaternionf qa=new Quaternionf(),qb=new Quaternionf();
    final int inputs,triangles;

    static String stem(int inputs){return ROOT+"_i"+String.format(Locale.ROOT,"%02d",inputs);}
    private static void require(boolean b,String msg)throws IOException {if(!b)throw new IOException("ASL-1 "+msg);}
    private static byte[] verified(MachineUpload<?> in,String name,String expected,int cap)throws IOException{
        byte[] b;try(var s=((net.minecraft.server.packs.resources.ResourceProvider)in).open(GTLEnhancedcore.id(name))){b=s.readNBytes(cap+1);}
        try{require(b.length<=cap&&HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(b)).equals(expected),"resource digest "+name);}
        catch(NoSuchAlgorithmException e){throw new IOException(e);}in.check();return b;
    }
    private static JsonObject json(byte[] b){return JsonParser.parseString(new String(b,StandardCharsets.UTF_8)).getAsJsonObject();}
    private static float finite(float v)throws IOException{require(Float.isFinite(v),"non-finite transform");return v;}
    private static float num(JsonArray a,int i)throws IOException{return finite(a.get(i).getAsFloat());}
    private static void floats(DataInputStream in,float[][] out)throws IOException{
        for(var row:out)for(int i=0;i<row.length;i++)row[i]=finite(in.readFloat());
    }
    static boolean spark(int group){return group==4||group==6||group==8;}
    Asl1Mesh(MachineUpload<?> in,int inputs)throws IOException{
        require(inputs>=4&&inputs<=16,"length");this.inputs=inputs;
        int i=inputs-4;String stem=stem(inputs);
        var index=json(verified(in,ROOT+".index.json",INDEX_SHA,1<<20));
        require("ASL-1".equals(index.get("revision").getAsString())&&"gtceu:assembly_line".equals(index.get("machine").getAsString()),"index binding");
        String key=Integer.toString(inputs);
        require(("gtl_enhancedcore:"+stem).equals(index.getAsJsonObject("by_original_ulv_input_count").get(key).getAsString()),"variant binding");
        var variant=index.getAsJsonObject("variants").getAsJsonObject(key);
        require(variant.get("samples").getAsInt()==FRAMES&&variant.get("groups").getAsInt()==GROUPS.length,"variant census");
        var d=json(verified(in,stem+".timeline.json",TIMELINE_SHA[i],4<<20));
        require("ASL-1".equals(d.get("version").getAsString())&&"gtceu:assembly_line".equals(d.get("machine").getAsString())
            &&d.get("fps").getAsInt()==20&&GRID_SHA[i].equals(d.get("gridSha256").getAsString())
            &&SHM_SHA[i].equals(d.getAsJsonObject("sha256").get(stem.substring(stem.lastIndexOf('/')+1)+".bin.gz").getAsString())
            &&d.getAsJsonObject("drive").get("inputs").getAsInt()==inputs
            &&d.getAsJsonObject("drive").get("period").getAsInt()==88,"timeline variant binding");
        var material=d.getAsJsonArray("materialIndex");require(material.size()==24,"material census");
        var ids=new HashMap<String,Integer>();for(int j=0;j<24;j++)ids.put(material.get(j).getAsString(),j);
        for(int j=0;j<METALS.length;j++)require(Objects.equals(ids.get(METALS[j]),j),"base material order");
        for(var e:d.getAsJsonObject("emissive").entrySet()){
            int j=ids.get(e.getKey());require(j>=METALS.length&&j<20,"lamp material order");
            var a=e.getValue().getAsJsonArray();for(int k=0;k<3;k++)colors[j][k]=num(a.get(0).getAsJsonArray(),k);colors[j][3]=num(a,1);
        }
        require(d.getAsJsonObject("tracks").size()==34&&d.getAsJsonObject("groups").size()==35&&d.getAsJsonObject("shmRanges").size()==35,"group census");
        int total=0;
        try(var s=new DataInputStream(new BufferedInputStream(new GZIPInputStream(new ByteArrayInputStream(verified(in,stem+".bin.gz",SHM_SHA[i],16<<20)))))){
            require(s.readInt()==0x53484d31&&s.readUnsignedShort()==35&&s.readUnsignedShort()==1&&s.readUnsignedShort()==34,"SHM header");
            for(int g=0;g<35;g++){
                in.check();pose[g]=new Matrix4f();var mesh=ShmMesh.read(s,in);int end=0;
                for(var e:d.getAsJsonObject("shmRanges").getAsJsonArray(GROUPS[g])){
                    var a=e.getAsJsonArray();int m=ids.get(a.get(0).getAsString()),first=a.get(1).getAsInt(),count=a.get(2).getAsInt();
                    require(first==end&&count>0&&count%3==0&&count<=mesh.indexCount()-first&&m>=0&&m<20,"opaque material range");
                    require(!spark(g)||m>=13,"scanline must be emissive");
                    solids.add(new Solid(mesh,g,m,first,count));end+=count;
                }
                require(end==mesh.indexCount()&&end/3==d.getAsJsonObject("groups").getAsJsonObject(GROUPS[g]).get("triangles").getAsInt(),"body triangle census");
                total+=end/3;
            }
            for(int g=0;g<34;g++){
                in.check();
                var track=d.getAsJsonObject("tracks").getAsJsonObject(GROUPS[g+1]);require(track.get("parent").getAsInt()==-1,"track parent");
                require(s.readShort()==-1&&s.readShort()==g+1&&s.readUnsignedByte()==0&&s.readUnsignedByte()==0,"SHM track header");
                require(s.readUnsignedShort()==FRAMES,"translation count");floats(s,positions[g]);
                require(s.readUnsignedShort()==FRAMES,"rotation count");floats(s,rotations[g]);
                for(var q:rotations[g])require(Math.abs(q[0]*q[0]+q[1]*q[1]+q[2]*q[2]+q[3]*q[3]-1)<.001,"quaternion unit");
                require(s.readUnsignedShort()==FRAMES,"scale count");floats(s,scales[g]);
                for(var scale:scales[g])for(float x:scale)require(x>=0&&x<=16f,"physical scale range");
            }
            require(s.read()==-1,"extra SHM data");
        }
        require(total==TRIANGLES[i]&&total==variant.get("triangles").getAsInt(),"variant triangle census");triangles=total;
    }
    private static float lerp(float a,float b,float u){return a+(b-a)*u;}
    void sample(Matrix4f mv,Asl1Clock c,long tick,float partial,boolean fx){
        float f=Math.max(0,Math.min(788,c.frame(tick,partial)));int a=(int)f,b=Math.min(788,a+1);float u=f-a;
        visible[0]=true;pose[0].set(mv);
        for(int g=0;g<34;g++){
            int body=g+1;float[] p=positions[g][a],p1=positions[g][b],q=rotations[g][a],r=rotations[g][b],s=scales[g][a],s1=scales[g][b];
            float sx=lerp(s[0],s1[0],u),sy=lerp(s[1],s1[1],u),sz=lerp(s[2],s1[2],u);
            // Do not submit 1e-6 hidden workpieces; avoid near-singular normal matrices.
            boolean show=sx>2.e-6f&&sy>2.e-6f&&sz>2.e-6f&&(!spark(body)||fx&&c.state()!=0);
            if(body>=11)show&=c.allowsLot((body-11)/4,tick,partial);
            if(spark(body)&&(c.state()==2||c.state()==3)){
                int station=(body-4)/2;
                int lot=(int)Math.floor((f-74-station*88)/88.0);
                show&=lot>=0&&lot<6&&c.allowsLot(lot,tick,partial);
            }
            visible[body]=show;
            if(!show)continue;
            qa.set(q[0],q[1],q[2],q[3]);qb.set(r[0],r[1],r[2],r[3]);qa.slerp(qb,u);
            pose[body].set(mv).translate(lerp(p[0],p1[0],u),lerp(p[1],p1[1],u),lerp(p[2],p1[2],u)).rotate(qa);
            // Both authored reels advance +60 degrees per 88-tick pitch.
            // Keep cumulative phase modulo their sixfold physical symmetry; no long-float drift.
            if(g<2)pose[body].rotateZ(Math.floorMod(c.loopCycles(tick,partial),6)*(float)(Math.PI/3));
            pose[body].scale(sx,sy,sz);
        }
    }
}
