package com.gtl.enhancedcore.common.structure;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gtl.enhancedcore.common.asl.Asl1Site;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.*;
import java.io.*;
import java.util.*;
import java.util.zip.GZIPInputStream;
/** ASL-1 authored physical surfaces only. No optical beam, block masking, owner scans in the world, or chunk loads. */
public final class Asl1Contacts {
    private static final Owner[] EMPTY={};

    private static final String PATH="/data/gtl_enhancedcore/collision/";
    private static final String SHARED_SHA="3dfec2a3660811cfcd6502aa625681c91956055049c8533d9333779474b28c6e";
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
    private static final String[] DATA_SHA={
        "d3faa83e05b7713be6ad7d7abebed44f93ebbb89c5520575d511761d9df25549",
        "6dd755f3aef4f5ccb26e0c2b99986c92ac3e0ec9e7df76f074e7743d1ac414bb",
        "7d8e76d0eb7274dd8a518864e22d1e69d83cadd6364c35008f7413b9dd8ce1d7",
        "8f464795e1ba0a5fba73bd4d1d460811d25c68e8035e4d69c9b15251d18881e8",
        "7d42812dd5156a7daa31873610b9780c45bd23c694fc4b02b90041ab4212df8d",
        "4f81dff3b9f25da9029cb72c81b2131d46a948f1ef379ec64cb5d7a697fcd2af",
        "07dcde3e2f97e049b5c772a91a638d13131c196e0e179fd85e08e852b5c038c4",
        "b5387485eeec4fc01e1573f6a5fb934c4cdc9bc5cda073ac47004e2e4cd0e135",
        "3923cbf43121fb4819c5b31f22407e26b561c50f5155056d9d9e3f558122d529",
        "9d3efee8a3b448f4aec93a0b7ab952e681a9a78d81b365075545bba65c7fec4c",
        "2b97e569b62698bb54fa372347e5d709a4bcec5799987967013700bda6a482ea",
        "07b2c5fe441bf389e6b6ab86f43ea85513b16ef565586214ae738bcf447642c8",
        "2335dcf4af3de99971098a4d88e9ff634974c53aa2e18fa451c85609d165bff3"};
    private static DataInputStream open(String file,String sha,int cap)throws IOException{
        byte[] b;try(var s=Asl1Contacts.class.getResourceAsStream(PATH+file)){if(s==null)throw new IOException(file);b=s.readNBytes(cap+1);}
        try{if(b.length>cap||!HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(b)).equals(sha))throw new IOException("ASL-1 contact digest "+file);}
        catch(java.security.NoSuchAlgorithmException e){throw new IOException(e);}
        return new DataInputStream(new BufferedInputStream(new GZIPInputStream(new ByteArrayInputStream(b))));
    }
    private static boolean target(MultiblockControllerMachine m){return Asl1Site.ID.equals(m.getDefinition().getId());}
    public static DraconicModel.Placement placement(MultiblockControllerMachine m){return Asl1Site.placement(m);}
    private static final class Shared{
        final Asl1Raster.Part[][] parts=new Asl1Raster.Part[34][];
        final double[][] bounds=new double[34][6];
        Shared()throws IOException{
            try(var in=open("asl1.shared.contact.gz",SHARED_SHA,8<<20)){
                if(in.readInt()!=0x41534c31||in.readUnsignedByte()!=16||in.readUnsignedByte()!=34)throw new IOException("ASL shared revision");
                int triangles=0;
                for(int g=0;g<34;g++){
                    int n=in.readInt();if(n<0||n>500||(n==0)!=(g==3||g==5||g==7))throw new IOException("part count");
                    parts[g]=new Asl1Raster.Part[n];var b=bounds[g];Arrays.fill(b,0,3,Double.POSITIVE_INFINITY);Arrays.fill(b,3,6,Double.NEGATIVE_INFINITY);
                    for(int j=0;j<n;j++){var p=Asl1Raster.Part.read(in);parts[g][j]=p;triangles+=p.triangles.length/9;for(int k=0;k<3;k++){b[k]=Math.min(b[k],p.b[k]);b[k+3]=Math.max(b[k+3],p.b[k+3]);}}
                }
                if(triangles!=82340||in.read()!=-1)throw new IOException("contact triangle census");
            }
        }
    }
    private static final class Holder{static final Shared SHARED=load();static Shared load(){try{return new Shared();}catch(IOException|RuntimeException e){com.gtl.enhancedcore.GTLEnhancedcore.LOGGER.error("ASL contacts shared resource unavailable",e);return null;}}}
    private static final class Data{
        final Int2ObjectOpenHashMap<long[]> hull=new Int2ObjectOpenHashMap<>();
        final float[][][] poses=new float[34][789][10];
        Data(int n)throws IOException{
            try(var in=open(String.format(Locale.ROOT,"asl1-i%02d.contact.gz",n),DATA_SHA[n-4],4<<20)){
                if(in.readInt()!=0x41534c31||in.readUnsignedByte()!=16||in.readUnsignedByte()!=n||!HexFormat.of().formatHex(in.readNBytes(32)).equals(GRID_SHA[n-4])||!HexFormat.of().formatHex(in.readNBytes(32)).equals(SHM_SHA[n-4]))throw new IOException("ASL contact variant/master mismatch");
                int k=in.readInt();if(k<1||k>20000)throw new IOException("ASL contact cell count");
                for(int i=0;i<k;i++){int key=in.readInt();var bits=new long[64];for(int j=0;j<64;j++)bits[j]=in.readLong();hull.put(key,bits);}
                for(var a:poses)for(var row:a)for(int i=0;i<10;i++){row[i]=in.readFloat();if(!Float.isFinite(row[i]))throw new IOException("ASL contact pose");}
                if(in.read()!=-1)throw new IOException("ASL trailing data");
            }
        }
    }
    private static final Data[] LENGTHS=new Data[13];private static final boolean[] FAILED=new boolean[13];
    private static synchronized Data data(int n){
        int i=n-4;if(i<0||i>=13||FAILED[i])return null;
        if(LENGTHS[i]==null)try{LENGTHS[i]=new Data(n);}catch(IOException|RuntimeException e){FAILED[i]=true;com.gtl.enhancedcore.GTLEnhancedcore.LOGGER.error("ASL contacts unavailable for "+n,e);}
        return LENGTHS[i];
    }
    private static final double[] COORDS=new double[17];static {for(int i=0;i<=16;i++)COORDS[i]=i/16d;}
    private static final class CellShape extends ArrayVoxelShape {CellShape(BitSetDiscreteVoxelShape grid){super(grid,COORDS,COORDS,COORDS);}}
    static int word(int i,int amount){return amount>0?i:amount<0?15-i:0;}
    static VoxelShape shape(long[] mask,DraconicModel.Placement p){
        if(mask==null)return null;var vx=p.x();var vy=p.y();var vz=p.z();var g=new BitSetDiscreteVoxelShape(16,16,16);boolean any=false;
        for(int n=0;n<64;n++){long bits=mask[n];while(bits!=0){int k=(n<<6)+Long.numberOfTrailingZeros(bits);bits&=bits-1;
            int a=k>>>8,b=(k>>>4)&15,c=k&15;any=true;
            g.fill(word(a,vx.getX())+word(b,vy.getX())+word(c,vz.getX()),word(a,vx.getY())+word(b,vy.getY())+word(c,vz.getY()),word(a,vx.getZ())+word(b,vy.getZ())+word(c,vz.getZ()));}}
        return any?new CellShape(g):null;
    }
    private static final class Cache extends LinkedHashMap<Integer,VoxelShape>{private final int max;Cache(int max){super(16,.75f,true);this.max=max;}protected boolean removeEldestEntry(Map.Entry<Integer,VoxelShape> e){return size()>max;}}

    private static final class Owner{
        final MultiblockControllerMachine machine;final Direction front,up;final boolean flip;final Level level;
        final DraconicModel.Placement p;final AABB box;final int inputs;final Data data;
        final Cache fixed=new Cache(768),moving=new Cache(256);
        final double[][] extent=new double[34][6],affine=new double[34][9];final float[][] pos=new float[34][3];
        final boolean[] visible=new boolean[34];
        final org.joml.Quaternionf qa=new org.joml.Quaternionf(),qb=new org.joml.Quaternionf();
        final org.joml.Matrix3f mat=new org.joml.Matrix3f();
        com.gtl.enhancedcore.common.asl.Asl1Clock lastClock;long lastTick=Long.MIN_VALUE;
        Owner(MultiblockControllerMachine m){
            machine=m;level=m.getLevel();front=m.getFrontFacing();up=m.getUpwardsFacing();flip=m.isFlipped();
            inputs=Asl1Site.inputs(m);p=placement(m);box=Asl1Site.bounds(p,inputs);data=data(inputs);
        }
        boolean current(){return machine.getFrontFacing()==front&&machine.getUpwardsFacing()==up&&machine.isFlipped()==flip;}
        boolean alive(){return machine.isFormed()&&!machine.getHolder().self().isRemoved()&&machine.getLevel()==level;}
        static int proj(int x,int y,int z,BlockPos d){return x*d.getX()+y*d.getY()+z*d.getZ();}
        static float lerp(float a,float b,float u){return a+(b-a)*u;}
        void update(com.gtl.enhancedcore.common.asl.Asl1Clock c,long now,Shared shared){
            long stamp=c.state()==0?Long.MIN_VALUE:now;if(stamp==lastTick&&c.equals(lastClock))return;
            lastTick=stamp;lastClock=c;moving.clear();
            float f=Math.max(0,Math.min(788,c.frame(now,0)));int a=(int)f,b=Math.min(788,a+1);float u=f-a;
            for(int g=0;g<34;g++){
                visible[g]=false;if(shared.parts[g].length==0)continue;int body=g+1;
                if(body>=11&&!c.allowsLot((body-11)/4,now,0))continue;
                var t=data.poses[g][a];var r=data.poses[g][b];float sx=lerp(t[7],r[7],u),sy=lerp(t[8],r[8],u),sz=lerp(t[9],r[9],u);
                if(sx<=2.e-6f||sy<=2.e-6f||sz<=2.e-6f)continue;
                var p=pos[g];for(int k=0;k<3;k++)p[k]=lerp(t[k],r[k],u);
                qa.set(t[3],t[4],t[5],t[6]);qb.set(r[3],r[4],r[5],r[6]);qa.slerp(qb,u);
                if(g<2)qa.rotateZ(Math.floorMod(c.loopCycles(now,0),6)*(float)(Math.PI/3));
                mat.rotation(qa).scale(sx,sy,sz);var R=affine[g];
                R[0]=mat.m00();R[1]=mat.m10();R[2]=mat.m20();R[3]=mat.m01();R[4]=mat.m11();R[5]=mat.m21();R[6]=mat.m02();R[7]=mat.m12();R[8]=mat.m22();
                var local=shared.bounds[g];var e=extent[g];
                for(int j=0;j<3;j++){double center=p[j],rad=0;for(int k=0;k<3;k++){double v=R[j*3+k];center+=v*(local[k]+local[k+3])*.5;rad+=Math.abs(v)*(local[k+3]-local[k])*.5;}e[j]=center-rad;e[j+3]=center+rad;}
                visible[g]=true;
            }
        }
        synchronized VoxelShape at(BlockPos cell){
            int wx=cell.getX(),wy=cell.getY(),wz=cell.getZ();if(data==null||wx+1<=box.minX||wx>=box.maxX||wy+1<=box.minY||wy>=box.maxY||wz+1<=box.minZ||wz>=box.maxZ||!alive()||!current())return null;
            Shared shared=Holder.SHARED;if(shared==null)return null;
            int dx=wx-p.origin().getX(),dy=wy-p.origin().getY(),dz=wz-p.origin().getZ();
            int x=proj(dx,dy,dz,p.x()),y=proj(dx,dy,dz,p.y()),z=proj(dx,dy,dz,p.z()),key=Asl1Raster.key(x,y,z);
            long now=level.getGameTime();update(Asl1Site.localClock(level,machine.getPos()),now,shared);
            long groups=0;
            for(int g=0;g<34;g++)if(visible[g]){var e=extent[g];if(x+.5>=e[0]&&x-.5<=e[3]&&y+.5>=e[1]&&y-.5<=e[4]&&z+.5>=e[2]&&z-.5<=e[5])groups|=1L<<g;}
            long[] base=data.hull.get(key);
            if(groups==0){if(base==null)return null;VoxelShape cached=fixed.get(key);if(cached!=null)return cached;cached=shape(base,p);fixed.put(key,cached);return cached;}
            VoxelShape cached=moving.get(key);if(cached!=null)return cached.isEmpty()?null:cached;
            var bits=base==null?new long[64]:base.clone();
            var clip=new Asl1Raster.Clip(x<<4,y<<4,z<<4,(x+1)<<4,(y+1)<<4,(z+1)<<4);
            Asl1Raster.Sink sink=(i,j,k)->{int v=Asl1Raster.index(i,j,k);bits[v>>>6]|=1L<<(v&63);};
            for(int g=0;g<34;g++)if((groups&(1L<<g))!=0){var t=pos[g];for(var part:shared.parts[g])Asl1Raster.raster(part,t[0],t[1],t[2],affine[g],clip,sink);}
            VoxelShape ret=shape(bits,p);moving.put(key,ret==null?Shapes.empty():ret);return ret;
        }
    }
    private static boolean attached(MultiblockControllerMachine m){
        Level l=m.getLevel();if(l==null||m.getHolder().self().isRemoved())return false;BlockPos p=m.getPos();
        var chunk=l.getChunkSource().getChunkNow(p.getX()>>4,p.getZ()>>4);
        return chunk!=null&&chunk.getBlockEntities().get(p)==m.getHolder().self();
    }
    public static final class Index{
        private final IdentityHashMap<MultiblockControllerMachine,Owner> tracked=new IdentityHashMap<>();private final IdentityHashMap<MultiblockControllerMachine,Integer> pendingAttach=new IdentityHashMap<>();private volatile Owner[] active=EMPTY;
        public synchronized void track(MultiblockControllerMachine m){if(target(m)&&!tracked.containsKey(m)){tracked.put(m,null);pendingAttach.put(m,0);}}
        public synchronized void remove(MultiblockControllerMachine m){if(!tracked.isEmpty()&&tracked.containsKey(m)){tracked.remove(m);pendingAttach.remove(m);publish();}}
        private void publish(){active=tracked.values().stream().filter(Objects::nonNull).toArray(Owner[]::new);}
        public synchronized void refresh(){
            if(tracked.isEmpty())return;boolean changed=false;var it=tracked.entrySet().iterator();
            while(it.hasNext()){var e=it.next();var m=e.getKey();var o=e.getValue();
                if(!attached(m)){Integer waits=pendingAttach.get(m);if(waits!=null&&waits<100&&!m.getHolder().self().isRemoved()){pendingAttach.put(m,waits+1);continue;}it.remove();pendingAttach.remove(m);changed|=o!=null;continue;}pendingAttach.remove(m);
                if(!m.isFormed() || !Asl1Site.matches(m)){if(o!=null){e.setValue(null);changed=true;}continue;}
                if(o==null||!o.current()||o.inputs!=Asl1Site.inputs(m)){e.setValue(new Owner(m));changed=true;}
            }if(changed)publish();
        }
        public boolean intersects(AABB box){for(var o:active)if(o.box.intersects(box)&&o.alive()&&o.current())return true;return false;}
        public VoxelShape collision(BlockPos p,VoxelShape original){VoxelShape out=original;for(var o:active){var s=o.at(p);if(s!=null)out=out==null?s:Shapes.or(out,s);}return out;}
    }
    private Asl1Contacts(){}
}
