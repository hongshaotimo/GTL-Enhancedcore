package com.gtl.enhancedcore.common.structure;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gtl.enhancedcore.common.machine.NanoForgeSeriesMachine;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.*;
import java.io.*;
import java.util.*;
import java.util.zip.GZIPInputStream;
/** NFS-1 authored physical surfaces only. No optical beam, block masking, owner scans in the world, or chunk loads. */
public final class Nfs1Contacts {
    private static final Owner[] EMPTY={}; private static final String ID="gtl_enhancedcore:nano_forge_series";
    public static DraconicModel.Placement placement(MultiblockControllerMachine m,Direction front,Direction up,boolean mirror){
        // NFS-1 imported south, unlike north-authored layouts. This uses the pattern backend's actual direction basis.
        var s=DraconicModel.Placement.at(m,front,up,mirror,0,-26);
        return new DraconicModel.Placement(s.origin(),s.x().multiply(-1),s.y(),s.z().multiply(-1));
    }
    private static boolean target(MultiblockControllerMachine m){return ID.equals(m.getDefinition().getId().toString());}
    private static final String[] SIG={"62b83dcd6fe93bb3ac4e7d90b37b5b80026c6c8bcc2f65d2c591afa3e1fdd885","afd62c7d08497acad6355f341f54c557a5ed00ee94c09c684f15681e8f73a8b8","7e576ce75bba9ea573320dcb63c6f4cb9fdc70c6da64f27d0f6eae1768a83d3c","06b9cab55119cf039aea65f366e9485104f20f8acd87243ecf284b329d1f0a37"};
    private static int key(int x,int y,int z){return ((x&1023)<<20)|((y&1023)<<10)|(z&1023);}
    private static final class Data {
      final Int2ObjectOpenHashMap<long[]>[] tables;final int[] group;
      @SuppressWarnings("unchecked") Data(int tier){try{String path="/data/gtl_enhancedcore/collision/nfs1_"+tier+".contact.gz";
        try(var raw=Objects.requireNonNull(Nfs1Contacts.class.getResourceAsStream(path))){byte[] b=raw.readNBytes(2000001);
        if(!java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(b)).equals(SIG[tier-1]))throw new IOException("NFS-1 contact signature");
        try(var in=new DataInputStream(new BufferedInputStream(new GZIPInputStream(new ByteArrayInputStream(b))))){if(in.readInt()!=0x4e465331)throw new IOException("NFS-1 contact revision");
        int ng=in.readInt();if(ng!=new int[]{3,5,9,9}[tier-1])throw new IOException("NFS-1 contact groups");
        group=ng==5?new int[]{0,1,2,7,8}:java.util.stream.IntStream.range(0,ng).toArray();tables=new Int2ObjectOpenHashMap[ng];for(int g=0;g<ng;g++){
          int n=in.readInt();if(n<1||n>16000)throw new IOException("NFS-1 group cells");tables[g]=new Int2ObjectOpenHashMap<>(n);
          for(int i=0;i<n;i++){int k=in.readInt();long[] mask=new long[64];for(int w=0;w<64;w++)mask[w]=in.readLong();tables[g].put(k,mask);}}
          if(in.read()!=-1)throw new IOException("trailing contact data");}}}
          catch(Exception e){throw new IllegalStateException("Invalid NFS-1 contact asset",e);}}
    }
    private static final Data[] TIERS=new Data[4];private static synchronized Data load(int tier){if(TIERS[tier-1]==null)TIERS[tier-1]=new Data(tier);return TIERS[tier-1];}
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
    private static AABB bounds(DraconicModel.Placement p){var v=p.center();var x=p.x();var y=p.y();var z=p.z();double loX=1e10,loY=1e10,loZ=1e10,hiX=-1e10,hiY=-1e10,hiZ=-1e10;
        for(int i=0;i<8;i++){double a=(i&1)==0?-41:41,b=(i&2)==0?-69:69,c=(i&4)==0?-44:44;
            double xx=v.x+a*x.getX()+b*y.getX()+c*z.getX(), yy=v.y+a*x.getY()+b*y.getY()+c*z.getY(), zz=v.z+a*x.getZ()+b*y.getZ()+c*z.getZ();
            loX=Math.min(loX,xx);loY=Math.min(loY,yy);loZ=Math.min(loZ,zz);hiX=Math.max(hiX,xx);hiY=Math.max(hiY,yy);hiZ=Math.max(hiZ,zz);}
        return new AABB(loX,loY,loZ,hiX,hiY,hiZ);}
    private static final class Owner{
        final MultiblockControllerMachine machine;final Direction front,up;final boolean flip;final Level level;
        final DraconicModel.Placement p; final AABB box;private final Cache fixed=new Cache(384),moving=new Cache(256); double lastAngle=Double.NaN; final int tier; final Data data;
        Owner(MultiblockControllerMachine m){tier=((NanoForgeSeriesMachine)m).visualTier();data=load(tier); machine=m;level=m.getLevel();front=m.getFrontFacing();up=m.getUpwardsFacing();flip=m.isFlipped();p=placement(m,front,up,flip);box=bounds(p);}
        boolean current(){return ((NanoForgeSeriesMachine)machine).visualTier()==tier&&machine.getFrontFacing()==front&&machine.getUpwardsFacing()==up&&machine.isFlipped()==flip;}
        boolean alive(){return machine.isFormed()&&!machine.getHolder().self().isRemoved()&&machine.getLevel()==level;}
        private static int proj(int x,int y,int z,BlockPos dir){return x*dir.getX()+y*dir.getY()+z*dir.getZ();}
        synchronized VoxelShape at(BlockPos cell){
            int wx=cell.getX(),wy=cell.getY(),wz=cell.getZ();
            if(wx+1<=box.minX||wx>=box.maxX||wy+1<=box.minY||wy>=box.maxY||wz+1<=box.minZ||wz>=box.maxZ || !alive()||!current())return null;
            int dx=wx-p.origin().getX(),dy=wy-p.origin().getY(),dz=wz-p.origin().getZ();int x=proj(dx,dy,dz,p.x()),y=proj(dx,dy,dz,p.y()),z=proj(dx,dy,dz,p.z());int key=key(x,y,z);long[] base=data.tables[0].get(key);
            // Rotors about Y; lateral gun strokes at Y=0. Query only the intersected local cell, no world scan.
            int which=-1;float f=Nfs1Motion.frame((NanoForgeSeriesMachine)machine,level.getGameTime(),0);
            int ax=Math.abs(x),ay=Math.abs(y),az=Math.abs(z);
            for(int i=1;i<data.group.length;i++){int g=data.group[i];
             int cy=g<=2?0:g<=4?26:-26;
             if(g<=6){if(ax>6||az>6||Math.pow(Math.max(0,ax-.5),2)+Math.pow(Math.max(0,az-.5),2)>39.57)continue;double ly=y-cy;
              if(!((g==1||g==3||g==5)?ly>=-8&&ly<=-1:ly>=1&&ly<=8))continue;
             }else if(ay>6||az>6||ax<6||ax>18||(g==7?x>=0:x<=0))continue;
             which=i;break;}
            if(which<0){if(base==null)return null;var cached=fixed.get(key);if(cached!=null)return cached;cached=shape(base,p);fixed.put(key,cached);return cached;}
            if(f!=lastAngle){moving.clear();lastAngle=f;}var cached=moving.get(key);if(cached!=null)return cached.isEmpty()?null:cached;
            long[] bits=data.tables[which].get(key);
            if(f!=0){int g=data.group[which];double a=Nfs1Motion.angle(g,f),cs=Math.cos(a),sn=Math.sin(a),slide=Nfs1Motion.slide(g,f);bits=new long[64];boolean found=false;
             for(int bx=0;bx<16;bx++)for(int bz=0;bz<16;bz++){double xx=x+(bx+.5)/16-.5-slide,zz=z+(bz+.5)/16-.5;
              int mx=(int)Math.floor((cs*xx-sn*zz+.5)*16),mz=(int)Math.floor((sn*xx+cs*zz+.5)*16);
              var mask=data.tables[which].get(key(mx>>4,y,mz>>4));if(mask==null)continue;
              for(int by=0;by<16;by++){int s=((mx&15)<<8)|(by<<4)|(mz&15);if((mask[s>>>6]&(1L<<(s&63)))==0)continue;
               int d=(bx<<8)|(by<<4)|bz;bits[d>>>6]|=1L<<(d&63);found=true;}}
             if(!found)bits=null;}
            if(base!=null){if(bits==null)bits=base;else{bits=bits.clone();for(int k=0;k<64;k++)bits[k]|=base[k];}}
            var ret=shape(bits,p);moving.put(key,ret==null?Shapes.empty():ret);return ret;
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
                if(!m.isFormed() || !(m instanceof NanoForgeSeriesMachine n&&n.visualTier()>=1&&n.visualTier()<=4)){if(o!=null){e.setValue(null);changed=true;}continue;}
                if(o==null||!o.current()){e.setValue(new Owner(m));changed=true;}
            }if(changed)publish();
        }
        public boolean intersects(AABB box){for(var o:active)if(o.box.intersects(box)&&o.alive()&&o.current())return true;return false;}
        public VoxelShape collision(BlockPos p,VoxelShape original){VoxelShape out=original;for(var o:active){var s=o.at(p);if(s!=null)out=out==null?s:Shapes.or(out,s);}return out;}
    }
    private Nfs1Contacts(){}
}
