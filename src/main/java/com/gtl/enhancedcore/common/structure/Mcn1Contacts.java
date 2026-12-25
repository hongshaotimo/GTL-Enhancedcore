package com.gtl.enhancedcore.common.structure;

import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gtl.enhancedcore.common.mcn.Mcn1Site;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.*;
import java.io.*;
import java.util.*;
import java.util.zip.GZIPInputStream;

/** Physical MCN-1 surfaces only. No fluid track, block masking, owner scans in the world, or chunk loads. */
public final class Mcn1Contacts {
    private static final Owner[] EMPTY={}; private static final String ID="gtceu:mega_canner";
    private static final String PATH="/data/gtl_enhancedcore/collision/mcn1.contact.gz";
    public static DraconicModel.Placement placement(MultiblockControllerMachine m,Direction front,Direction up,boolean mirror){
        // MCN-1 imported south, unlike north-authored layouts. This uses the pattern backend's actual direction basis.
        var s=DraconicModel.Placement.at(m,front,up,mirror,-2,-35);
        return new DraconicModel.Placement(s.origin(),s.x().multiply(-1),s.y(),s.z().multiply(-1));
    }
    private static boolean target(MultiblockControllerMachine m){return ID.equals(m.getDefinition().getId().toString());}
    private static final class Data {

        final Mcn1Raster.Part[][] pieces=new Mcn1Raster.Part[12][];
        final float[][][] poses=new float[12][1577][4];final double[][] yr=new double[12][2];
        Data(){try(var raw=Objects.requireNonNull(Mcn1Contacts.class.getResourceAsStream(PATH),PATH);var in=new DataInputStream(new BufferedInputStream(new GZIPInputStream(raw)))){
          if(in.readInt()!=0x4d434e31)throw new IOException("MCN1 contact version");
          for(int g=0;g<12;g++){int n=in.readInt();if(n<1||n>665)throw new IOException("component count");pieces[g]=new Mcn1Raster.Part[n];double lo=1e8,hi=-1e8;
           for(int i=0;i<n;i++){var p=pieces[g][i]=Mcn1Raster.Part.read(in);lo=Math.min(lo,p.b[1]);hi=Math.max(hi,p.b[4]);}yr[g]=new double[]{lo-1,hi+1};}
          for(int g=1;g<12;g++){double lo=0,hi=0;for(var a:poses[g]){for(int j=0;j<4;j++)a[j]=in.readFloat();lo=Math.min(lo,a[1]);hi=Math.max(hi,a[1]);}yr[g][0]+=lo;yr[g][1]+=hi;}
          if(in.read()!=-1)throw new IOException("trailing MCN data");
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
    private static AABB bounds(DraconicModel.Placement p){return Mcn1Site.bounds(p);}
    private static final class Owner{
        final MultiblockControllerMachine machine;final Direction front,up;final boolean flip;final Level level;
        final DraconicModel.Placement p; final AABB box;private final Cache fixed=new Cache(384),moving=new Cache(256); long lastPose=Long.MIN_VALUE;
        Owner(MultiblockControllerMachine m){machine=m;level=m.getLevel();front=m.getFrontFacing();up=m.getUpwardsFacing();flip=m.isFlipped();p=placement(m,front,up,flip);box=bounds(p);}
        boolean current(){return machine.getFrontFacing()==front&&machine.getUpwardsFacing()==up&&machine.isFlipped()==flip;}
        boolean alive(){return machine.isFormed()&&!machine.getHolder().self().isRemoved()&&machine.getLevel()==level;}
        private static int proj(int x,int y,int z,BlockPos dir){return x*dir.getX()+y*dir.getY()+z*dir.getZ();}
        synchronized VoxelShape at(BlockPos cell){
            int wx=cell.getX(),wy=cell.getY(),wz=cell.getZ();
            if(wx+1<=box.minX||wx>=box.maxX||wy+1<=box.minY||wy>=box.maxY||wz+1<=box.minZ||wz>=box.maxZ || !alive()||!current())return null;
            int dx=wx-p.origin().getX(),dy=wy-p.origin().getY(),dz=wz-p.origin().getZ();int x=proj(dx,dy,dz,p.x()),y=proj(dx,dy,dz,p.y()),z=proj(dx,dy,dz,p.z());int key=Mcn1Raster.key(x,y,z);

            var d=Holder.DATA;long t=level.getGameTime();var clock=Mcn1Site.clock(level,machine.getPos());
            float f=clock==null?0:clock.frame(t,0),u=clock==null?0:clock.settle(t,0);
            VoxelShape staticShape=fixed.get(key);if(staticShape==null){long[] bits=new long[64];if(y>=d.yr[0][0]&&y<=d.yr[0][1])raster(d,0,0,0,x,y,z,bits);staticShape=shape(bits,p);if(staticShape==null)staticShape=Shapes.empty();fixed.put(key,staticShape);}
            long signature=((long)Float.floatToIntBits(f)<<32)|(Float.floatToIntBits(u)&0xffffffffL);
            if(signature!=lastPose){moving.clear();lastPose=signature;}VoxelShape dyn=moving.get(key);
            if(dyn==null){long[] bits=new long[64];for(int g=1;g<12;g++)if(y>=d.yr[g][0]&&y<=d.yr[g][1])raster(d,g,f,u,x,y,z,bits);
              dyn=shape(bits,p);if(dyn==null)dyn=Shapes.empty();moving.put(key,dyn);}
            if(dyn.isEmpty())return staticShape.isEmpty()?null:staticShape;return staticShape.isEmpty()?dyn:Shapes.or(staticShape,dyn);

        }
    }

    private static void raster(Data d,int g,float f,float settle,int x,int y,int z,long[] bits){
      int i=(int)f,j=Math.min(1576,i+1);float frac=f-i;var a=d.poses[g][i];var b=d.poses[g][j];var rest=d.poses[g][0];
      double tx=a[0]+(b[0]-a[0])*frac,ty=a[1]+(b[1]-a[1])*frac,tz=a[2]+(b[2]-a[2])*frac,rad=a[3]+(b[3]-a[3])*frac;
      tx+=(rest[0]-tx)*settle;ty+=(rest[1]-ty)*settle;tz+=(rest[2]-tz)*settle;rad+=Math.IEEEremainder(rest[3]-rad,2*Math.PI)*settle;
      double co=Math.cos(rad),si=Math.sin(rad);
      var clip=new Mcn1Raster.Clip(x<<4,y<<4,z<<4,(x+1)<<4,(y+1)<<4,(z+1)<<4);
      Mcn1Raster.Sink sink=(ax,ay,az)->{int v=Mcn1Raster.index(ax,ay,az);bits[v>>>6]|=1L<<(v&63);};
      for(var part:d.pieces[g])Mcn1Raster.raster(part,tx,ty,tz,co,si,clip,sink);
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
                if(!m.isFormed() || !Mcn1Site.matches(m)){if(o!=null){e.setValue(null);changed=true;}continue;}
                if(o==null||!o.current()){e.setValue(new Owner(m));changed=true;}
            }if(changed)publish();
        }
        public boolean intersects(AABB box){for(var o:active)if(o.box.intersects(box)&&o.alive()&&o.current())return true;return false;}
        public VoxelShape collision(BlockPos p,VoxelShape original){VoxelShape out=original;for(var o:active){var s=o.at(p);if(s!=null)out=out==null?s:Shapes.or(out,s);}return out;}
    }
    private Mcn1Contacts(){}
}
