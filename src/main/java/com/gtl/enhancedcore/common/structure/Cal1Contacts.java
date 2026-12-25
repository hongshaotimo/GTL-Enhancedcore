package com.gtl.enhancedcore.common.structure;

import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gtl.enhancedcore.common.cal.Cal1Site;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.*;
import java.io.*;
import java.util.*;
import java.util.zip.GZIPInputStream;

/** CAL-1 authored physical surfaces only. No optical beam, block masking, owner scans in the world, or chunk loads. */
public final class Cal1Contacts {
    private static final Owner[] EMPTY={}; private static final String ID="gtceu:circuit_assembly_line";
    private static final String PATH="/data/gtl_enhancedcore/collision/cal1.contact.gz";
    public static DraconicModel.Placement placement(MultiblockControllerMachine m,Direction front,Direction up,boolean mirror){
        // CAL-1 imported south, unlike north-authored layouts. This uses the pattern backend's actual direction basis.
        var s=DraconicModel.Placement.at(m,front,up,mirror,-2,-12);
        return new DraconicModel.Placement(s.origin(),s.x().multiply(-1),s.y(),s.z().multiply(-1));
    }
    private static boolean target(MultiblockControllerMachine m){return ID.equals(m.getDefinition().getId().toString());}
    private static final class Data {
        final Int2ObjectOpenHashMap<long[]> hull=new Int2ObjectOpenHashMap<>();
        final Cal1Raster.Part[][] impeller=new Cal1Raster.Part[6][];
        final float[][][] poses=new float[6][561][4];
        Data(){try(var raw=Objects.requireNonNull(Cal1Contacts.class.getResourceAsStream(PATH),PATH);var in=new DataInputStream(new BufferedInputStream(new GZIPInputStream(raw)))){
            if(in.readInt()!=0x43414c31||in.readUnsignedByte()!=16)throw new IOException("CRI collision revision");
            int n=in.readInt();if(n<1||n>200000)throw new IOException("CRI collision static cell count "+n);
            for(int i=0;i<n;i++){int key=in.readInt();var bits=new long[64];for(int j=0;j<bits.length;j++)bits[j]=in.readLong();hull.put(key,bits);}
            for(int j=0;j<6;j++){int count=in.readInt();if(count<1||count>946)throw new IOException("CRI lens part count "+count);
                impeller[j]=new Cal1Raster.Part[count];for(int k=0;k<count;k++)impeller[j][k]=Cal1Raster.Part.read(in);
                for(var f:poses[j])for(int k=0;k<4;k++)f[k]=in.readFloat();}
            if(in.read()!=-1)throw new IOException("CRI collision trailing bytes");
        }catch(IOException e){throw new UncheckedIOException(e);}}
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
        for(int i=0;i<8;i++){double a=(i&1)==0?-35.5:35.5,b=(i&2)==0?-1:28.5,c=(i&4)==0?-13.5:13.5;
            double xx=v.x+a*x.getX()+b*y.getX()+c*z.getX(), yy=v.y+a*x.getY()+b*y.getY()+c*z.getY(), zz=v.z+a*x.getZ()+b*y.getZ()+c*z.getZ();
            loX=Math.min(loX,xx);loY=Math.min(loY,yy);loZ=Math.min(loZ,zz);hiX=Math.max(hiX,xx);hiY=Math.max(hiY,yy);hiZ=Math.max(hiZ,zz);}
        return new AABB(loX,loY,loZ,hiX,hiY,hiZ);}
    private static final class Owner{
        final MultiblockControllerMachine machine;final Direction front,up;final boolean flip;final Level level;
        final DraconicModel.Placement p; final AABB box;private final Cache fixed=new Cache(384),moving=new Cache(256); double lastAngle=Double.NaN; final float[][] poseAtTick=new float[6][4];
        Owner(MultiblockControllerMachine m){machine=m;level=m.getLevel();front=m.getFrontFacing();up=m.getUpwardsFacing();flip=m.isFlipped();p=placement(m,front,up,flip);box=bounds(p);}
        boolean current(){return machine.getFrontFacing()==front&&machine.getUpwardsFacing()==up&&machine.isFlipped()==flip;}
        boolean alive(){return machine.isFormed()&&!machine.getHolder().self().isRemoved()&&machine.getLevel()==level;}
        private static int proj(int x,int y,int z,BlockPos dir){return x*dir.getX()+y*dir.getY()+z*dir.getZ();}
        synchronized VoxelShape at(BlockPos cell){
            int wx=cell.getX(),wy=cell.getY(),wz=cell.getZ();
            if(wx+1<=box.minX||wx>=box.maxX||wy+1<=box.minY||wy>=box.maxY||wz+1<=box.minZ||wz>=box.maxZ || !alive()||!current())return null;
            int dx=wx-p.origin().getX(),dy=wy-p.origin().getY(),dz=wz-p.origin().getZ();int x=proj(dx,dy,dz,p.x()),y=proj(dx,dy,dz,p.y()),z=proj(dx,dy,dz,p.z());int key=Cal1Raster.key(x,y,z);
            Data d=Holder.DATA;long[] base=d.hull.get(key);int group=-1;
            var clock=Cal1Site.playhead(level,machine.getPos());long time=level.getGameTime();float frame=clock.frame(time,0);double stamp=frame+clock.source()*1000;
            if(stamp!=lastAngle){moving.clear();lastAngle=stamp;int a=(int)frame,b=Math.min(560,a+1),sa=(int)clock.source(),sb=Math.min(560,sa+1);float mix=clock.blend(time,0);
             for(int g=0;g<6;g++){var samples=d.poses[g];var f=poseAtTick[g];for(int k=0;k<4;k++){float aim=samples[a][k]+(frame-a)*(samples[b][k]-samples[a][k]);float start=samples[sa][k]+(clock.source()-sa)*(samples[sb][k]-samples[sa][k]);float delta=aim-start;if(k==3)delta=(float)Math.atan2(Math.sin(delta),Math.cos(delta));f[k]=start+delta*mix;}}}
            long[] bits=null;for(int g=0;g<6;g++){float[] f=poseAtTick[g];
             if(Math.abs(x-f[0])>(g<4?5:6)||Math.abs(y-f[1])>(g<4?6:7)||Math.abs(z-f[2])>(g<4?5:4))continue;
             if(bits==null){VoxelShape hit=moving.get(key);if(hit!=null)return hit.isEmpty()?null:hit;bits=base==null?new long[64]:base.clone();}
             long[] result=bits;Cal1Raster.Clip clip=new Cal1Raster.Clip(x<<4,y<<4,z<<4,(x+1)<<4,(y+1)<<4,(z+1)<<4);
             Cal1Raster.Sink sink=(i,j,k)->{int v=Cal1Raster.index(i,j,k);result[v>>>6]|=1L<<(v&63);};
             for(var part:d.impeller[g])Cal1Raster.raster(part,f[0],f[1],f[2],Math.cos(f[3]),Math.sin(f[3]),clip,sink);}
            if(bits==null){if(base==null)return null;var cached=fixed.get(key);if(cached!=null)return cached;cached=shape(base,p);fixed.put(key,cached);return cached;}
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
                if(!m.isFormed() || !Cal1Site.matches(m)){if(o!=null){e.setValue(null);changed=true;}continue;}
                if(o==null||!o.current()){e.setValue(new Owner(m));changed=true;}
            }if(changed)publish();
        }
        public boolean intersects(AABB box){for(var o:active)if(o.box.intersects(box)&&o.alive()&&o.current())return true;return false;}
        public VoxelShape collision(BlockPos p,VoxelShape original){VoxelShape out=original;for(var o:active){var s=o.at(p);if(s!=null)out=out==null?s:Shapes.or(out,s);}return out;}
    }
    private Cal1Contacts(){}
}
