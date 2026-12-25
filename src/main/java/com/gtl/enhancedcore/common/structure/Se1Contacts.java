package com.gtl.enhancedcore.common.structure;

import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gtl.enhancedcore.common.se.Se1Site;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.*;
import java.io.*;
import java.util.*;
import java.util.zip.GZIPInputStream;

/** Physical TTA-2 surfaces only. No fluid track, block masking, owner scans in the world, or chunk loads. */
public final class Se1Contacts {
    private static final Owner[] EMPTY={}; private static final String ID="gtceu:space_elevator";
    private static final String PATH="/data/gtl_enhancedcore/collision/se1.contact.gz";
    public static DraconicModel.Placement placement(MultiblockControllerMachine m,Direction front,Direction up,boolean mirror){
        // TTA-2 imported south, unlike north-authored layouts. This uses the pattern backend's actual direction basis.
        var s=DraconicModel.Placement.at(m,front,up,mirror,-5,-3);
        return new DraconicModel.Placement(s.origin(),s.x().multiply(-1),s.y(),s.z().multiply(-1));
    }
    private static boolean target(MultiblockControllerMachine m){return ID.equals(m.getDefinition().getId().toString());}
    private static final class Data {
      final java.util.HashMap<Long,ArrayList<Se1Raster.Part>>[] bins=new java.util.HashMap[4];
      private static long bin(int x,int y,int z){return ((long)(x+32)<<40)|((long)(y+32)<<16)|(z+32);}
      Data(){for(int k=0;k<4;k++)bins[k]=new HashMap<>();
        try(var raw=Objects.requireNonNull(Se1Contacts.class.getResourceAsStream(PATH));var in=new DataInputStream(new BufferedInputStream(new GZIPInputStream(raw)))){
          if(in.readInt()!=0x53453143)throw new IOException("SE1 contact schema");int n=in.readInt();if(n!=1871)throw new IOException("SE1 parts "+n);
          while(n-->0){int g=in.readUnsignedByte();var p=Se1Raster.Part.read(in);var b=p.b;
            for(int x=lo(b[0]-.51);x<=lo(b[3]+.51);x++)for(int y=lo(b[1]-.51);y<=lo(b[4]+.51);y++)for(int z=lo(b[2]-.51);z<=lo(b[5]+.51);z++)bins[g].computeIfAbsent(bin(x,y,z),k->new ArrayList<>()).add(p);}
          if(in.read()!=-1)throw new IOException("trailing physical shape");}catch(IOException e){throw new UncheckedIOException(e);}}
      static int lo(double f){return (int)Math.floor(f/16.);}
      void fill(int g,int x,int y,int z,double tx,double ty,Se1Raster.Clip cl,Se1Raster.Sink sn){
        var ps=bins[g].get(bin(lo(x-tx),lo(y-ty),lo(z)));if(ps==null)return;
        for(var p:ps)Se1Raster.raster(p,tx,ty,0,1,0,cl,sn);}
    }
    private static class Holder{static final Data DATA=new Data();}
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
    private static final class Cache extends LinkedHashMap<Long,VoxelShape>{private final int max;Cache(int max){super(16,.75f,true);this.max=max;}protected boolean removeEldestEntry(Map.Entry<Long,VoxelShape> e){return size()>max;}}
    public static AABB bounds(DraconicModel.Placement p){var v=p.center();var x=p.x();var y=p.y();var z=p.z();double loX=1e10,loY=1e10,loZ=1e10,hiX=-1e10,hiY=-1e10,hiZ=-1e10;
        for(int i=0;i<8;i++){double a=(i&1)==0?-52:52,b=(i&2)==0?-1:16386,c=(i&4)==0?-52:56;
            double xx=v.x+a*x.getX()+b*y.getX()+c*z.getX(), yy=v.y+a*x.getY()+b*y.getY()+c*z.getY(), zz=v.z+a*x.getZ()+b*y.getZ()+c*z.getZ();
            loX=Math.min(loX,xx);loY=Math.min(loY,yy);loZ=Math.min(loZ,zz);hiX=Math.max(hiX,xx);hiY=Math.max(hiY,yy);hiZ=Math.max(hiZ,zz);}
        return new AABB(loX,loY,loZ,hiX,hiY,hiZ);}
    private static final class Owner{
        final MultiblockControllerMachine machine;final Direction front,up;final boolean flip;final Level level;
        final DraconicModel.Placement p; final AABB box;private final Cache fixed=new Cache(384),moving=new Cache(256); double lastAngle=Double.NaN;
        Owner(MultiblockControllerMachine m){machine=m;level=m.getLevel();front=m.getFrontFacing();up=m.getUpwardsFacing();flip=m.isFlipped();p=placement(m,front,up,flip);box=bounds(p);}
        boolean current(){return machine.getFrontFacing()==front&&machine.getUpwardsFacing()==up&&machine.isFlipped()==flip;}
        boolean alive(){return machine.isFormed()&&!machine.getHolder().self().isRemoved()&&machine.getLevel()==level;}
        private static int proj(int x,int y,int z,BlockPos dir){return x*dir.getX()+y*dir.getY()+z*dir.getZ();}
        synchronized VoxelShape at(BlockPos cell){
            int wx=cell.getX(),wy=cell.getY(),wz=cell.getZ();
            if(wx+1<=box.minX||wx>=box.maxX||wy+1<=box.minY||wy>=box.maxY||wz+1<=box.minZ||wz>=box.maxZ || !alive()||!current())return null;
            int dx=wx-p.origin().getX(),dy=wy-p.origin().getY(),dz=wz-p.origin().getZ();int x=proj(dx,dy,dz,p.x()),y=proj(dx,dy,dz,p.y()),z=proj(dx,dy,dz,p.z());long key=((long)(x+512)<<40)|((long)(y+512)<<16)|(z+512);
            float f=Se1Site.frame(level,machine.getPos(),0);var d=Se1Pose.at(f);
            boolean dyn=y>=11&&y<=56&&Math.abs(x)<24 || (y>=13+d[2] && y<=55+d[2] && Math.abs(x)<=12);
            if(dyn && lastAngle!=f){lastAngle=f;moving.clear();}var cache=dyn?moving:fixed;var cached=cache.get(key);
            if(cached!=null)return cached.isEmpty()?null:cached;
            var cl=new Se1Raster.Clip(x*16,y*16,z*16,(x+1)*16,(y+1)*16,(z+1)*16);
            var bits=new long[64];Se1Raster.Sink sn=(a,b,c)->{int i=Se1Raster.index(a,b,c);bits[i>>>6]|=1L<<(i&63);};
            Holder.DATA.fill(0,x,y,z,0,0,cl,sn);
            if(dyn){Holder.DATA.fill(1,x,y,z,d[0],0,cl,sn);Holder.DATA.fill(2,x,y,z,d[1],0,cl,sn);Holder.DATA.fill(3,x,y,z,0,d[2],cl,sn);}
            var out=shape(bits,p);cache.put(key,out==null?Shapes.empty():out);return out;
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
                if(!m.isFormed() || !Se1Site.matches(m)){if(o!=null){e.setValue(null);changed=true;}continue;}
                if(o==null||!o.current()){e.setValue(new Owner(m));changed=true;}
            }if(changed)publish();
        }
        public boolean intersects(AABB box){for(var o:active)if(o.box.intersects(box)&&o.alive()&&o.current())return true;return false;}
        public VoxelShape collision(BlockPos p,VoxelShape original){VoxelShape out=original;for(var o:active){var s=o.at(p);if(s!=null)out=out==null?s:Shapes.or(out,s);}return out;}
    }
    private Se1Contacts(){}
}
