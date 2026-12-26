package com.gtl.enhancedcore.common.structure;

import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gtl.enhancedcore.common.mpr.Mpr1Site;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.*;
import java.io.*;
import java.util.*;
import java.util.zip.GZIPInputStream;

/** Physical MPR-1 surfaces only. No fluid track, block masking, owner scans in the world, or chunk loads. */
public final class Mpr1Contacts {
    private static final Owner[] EMPTY={}; private static final String ID="gtceu:mega_presser";
    private static final String PATH="/data/gtl_enhancedcore/collision/mpr1.contact.gz";
    public static DraconicModel.Placement placement(MultiblockControllerMachine m,Direction front,Direction up,boolean mirror){
        // MPR-1 imported south, unlike north-authored layouts. This uses the pattern backend's actual direction basis.
        var s=DraconicModel.Placement.at(m,front,up,mirror,-5,-34);
        return new DraconicModel.Placement(s.origin(),s.x().multiply(-1),s.y(),s.z().multiply(-1));
    }
    private static boolean target(MultiblockControllerMachine m){return ID.equals(m.getDefinition().getId().toString());}
    private static final class Data {
        final Int2ObjectOpenHashMap<long[]> hull=new Int2ObjectOpenHashMap<>();
        final Int2ObjectOpenHashMap<long[]> ram=new Int2ObjectOpenHashMap<>();
        Data(){try(var raw=Objects.requireNonNull(Mpr1Contacts.class.getResourceAsStream(PATH),PATH);var in=new DataInputStream(new BufferedInputStream(new GZIPInputStream(raw)))){
            if(in.readInt()!=0x4d505231)throw new IOException("MPR collision revision");
            for(var map:List.of(hull,ram)){int n=in.readInt();if(n!=(map==hull?21437:20998))throw new IOException("contact cell census");for(int j=0;j<n;j++){int key=in.readInt();var mask=new long[64];for(int k=0;k<64;k++)mask[k]=in.readLong();map.put(key,mask);}}
            for(int i=0;i<401;i++)if(Math.abs(in.readFloat()-com.gtl.enhancedcore.common.mpr.Mpr1Clock.y(i))>.00002)throw new IOException("rig mismatch");
            if(in.read()!=-1)throw new IOException("extra contacts");
        }catch(IOException ex){throw new UncheckedIOException(ex);}}
    }
    private static final class Holder { static final Data DATA=new Data(); }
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
        for(int i=0;i<8;i++){double a=(i&1)==0?-75:75,b=(i&2)==0?-1:93,c=(i&4)==0?-41:35;
            double xx=v.x+a*x.getX()+b*y.getX()+c*z.getX(), yy=v.y+a*x.getY()+b*y.getY()+c*z.getY(), zz=v.z+a*x.getZ()+b*y.getZ()+c*z.getZ();
            loX=Math.min(loX,xx);loY=Math.min(loY,yy);loZ=Math.min(loZ,zz);hiX=Math.max(hiX,xx);hiY=Math.max(hiY,yy);hiZ=Math.max(hiZ,zz);}
        return new AABB(loX,loY,loZ,hiX,hiY,hiZ);}
    private static final class Owner{
        final MultiblockControllerMachine machine;final Direction front,up;final boolean flip;final Level level;
        final DraconicModel.Placement p; final AABB box;private final Cache fixed=new Cache(384),moving=new Cache(256); long lastX=Long.MIN_VALUE;
        Owner(MultiblockControllerMachine m){machine=m;level=m.getLevel();front=m.getFrontFacing();up=m.getUpwardsFacing();flip=m.isFlipped();p=placement(m,front,up,flip);box=bounds(p);}
        boolean current(){return machine.getFrontFacing()==front&&machine.getUpwardsFacing()==up&&machine.isFlipped()==flip;}
        boolean alive(){return machine.isFormed()&&!machine.getHolder().self().isRemoved()&&machine.getLevel()==level;}
        private static int proj(int x,int y,int z,BlockPos dir){return x*dir.getX()+y*dir.getY()+z*dir.getZ();}
        synchronized VoxelShape at(BlockPos cell){
            int wx=cell.getX(),wy=cell.getY(),wz=cell.getZ();
            if(wx+1<=box.minX||wx>=box.maxX||wy+1<=box.minY||wy>=box.maxY||wz+1<=box.minZ||wz>=box.maxZ || !alive()||!current())return null;
            int dx=wx-p.origin().getX(),dy=wy-p.origin().getY(),dz=wz-p.origin().getZ();int x=proj(dx,dy,dz,p.x()),y=proj(dx,dy,dz,p.y()),z=proj(dx,dy,dz,p.z());int key=Mpr1Raster.key(x,y,z);
            Data d=Holder.DATA;long[] base=d.hull.get(key);
            // Translate the watertight rest solids on the same 1/16 lattice used to bake them.
            // Quantisation at most 1/32 block; no collision at any optical vertex.
            int shift=Math.round(Mpr1Site.ram(level,machine.getPos(),0)*16),sy=(y<<4)-shift,bY=sy>>4;
            long[] a=d.ram.get(Mpr1Raster.key(x,bY,z)), b=(sy&15)==0?null:d.ram.get(Mpr1Raster.key(x,bY+1,z));
            if(a==null&&b==null){if(base==null)return null;VoxelShape cached=fixed.get(key);if(cached!=null)return cached;cached=shape(base,p);fixed.put(key,cached);return cached;}
            if(shift!=lastX){moving.clear();lastX=shift;}VoxelShape cached=moving.get(key);if(cached!=null)return cached.isEmpty()?null:cached;
            long[] bits=base==null?new long[64]:base.clone();for(int ly=0;ly<16;ly++){int u=(sy&15)+ly,oy=u&15;var v=u<16?a:b;if(v==null)continue;
             for(int lx=0;lx<16;lx++){int off=lx*4;long row=(v[off+(oy>>2)]>>>((oy&3)*16))&65535L;bits[off+(ly>>2)]|=row<<((ly&3)*16);}}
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
                if(!m.isFormed() || !Mpr1Site.matches(m)){if(o!=null){e.setValue(null);changed=true;}continue;}
                if(o==null||!o.current()){e.setValue(new Owner(m));changed=true;}
            }if(changed)publish();
        }
        public boolean intersects(AABB box){for(var o:active)if(o.box.intersects(box)&&o.alive()&&o.current())return true;return false;}
        public VoxelShape collision(BlockPos p,VoxelShape original){VoxelShape out=original;for(var o:active){var s=o.at(p);if(s!=null)out=out==null?s:Shapes.or(out,s);}return out;}
    }
    private Mpr1Contacts(){}
}
