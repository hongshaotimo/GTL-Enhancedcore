package com.gtl.enhancedcore.common.structure;

import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gtl.enhancedcore.common.sal.Sal4Site;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.*;
import java.io.*;
import java.util.*;
import java.util.zip.GZIPInputStream;

/** Physical SAL-4 surfaces only. No fluid track, block masking, owner scans in the world, or chunk loads. */
public final class Sal4Contacts {
    private static final Owner[] EMPTY={}; private static final String ID="gtceu:suprachronal_assembly_line";
    private static final String PATH="/data/gtl_enhancedcore/collision/sal4.contact.gz";
    public static DraconicModel.Placement placement(MultiblockControllerMachine m,Direction front,Direction up,boolean mirror){
        // SAL-4 imported south, unlike north-authored layouts. This uses the pattern backend's actual direction basis.
        var s=DraconicModel.Placement.at(m,front,up,mirror,0,0);
        return new DraconicModel.Placement(s.origin(),s.x().multiply(-1),s.y(),s.z().multiply(-1));
    }
    private static boolean target(MultiblockControllerMachine m){return ID.equals(m.getDefinition().getId().toString());}
    private static final class Data {

        final Sal4Raster.Part[][] pieces=new Sal4Raster.Part[21][],reflect=new Sal4Raster.Part[21][];
        final float[][][] poses=new float[21][1081][4];final int[][] zrange=new int[21][2];
        Data(){try(var raw=Objects.requireNonNull(Sal4Contacts.class.getResourceAsStream(PATH),PATH);var in=new DataInputStream(new BufferedInputStream(new GZIPInputStream(raw)))){
          if(in.readInt()!=0x53414c34)throw new IOException("SAL collision revision");
          for(int g=0;g<21;g++){int n=in.readInt();if(n<1||n>2000)throw new IOException("component count");pieces[g]=new Sal4Raster.Part[n];reflect[g]=g<17?pieces[g]:new Sal4Raster.Part[n];double lo=1e8,hi=-1e8;
            for(int k=0;k<n;k++){var p=pieces[g][k]=Sal4Raster.Part.read(in);lo=Math.min(lo,p.b[2]);hi=Math.max(hi,p.b[5]);
              if(g>=17){float[] tri=p.triangles.clone();for(int i=0;i<tri.length;i+=3)tri[i]=-tri[i];reflect[g][k]=new Sal4Raster.Part(p.closed,tri);}}
            zrange[g][0]=(int)Math.floor(lo-1);zrange[g][1]=(int)Math.ceil(hi+2);}
          for(int g=1;g<21;g++)for(var a:poses[g])for(int j=0;j<4;j++)a[j]=in.readFloat();
          if(in.read()!=-1)throw new IOException("trailing SAL data");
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
    private static AABB bounds(DraconicModel.Placement p){return Sal4Site.bounds(p);}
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
            int dx=wx-p.origin().getX(),dy=wy-p.origin().getY(),dz=wz-p.origin().getZ();int x=proj(dx,dy,dz,p.x()),y=proj(dx,dy,dz,p.y()),z=proj(dx,dy,dz,p.z());int key=Sal4Raster.key(x,y,z);

            var d=Holder.DATA;long t=level.getGameTime();var state=Sal4Site.state(level,machine.getPos());
            VoxelShape staticShape=fixed.get(key);if(staticShape==null){
                long[] bits=new long[64];if(z>=d.zrange[0][0]&&z<=d.zrange[0][1])raster(d,0,false,0,0,x,y,z,bits);staticShape=shape(bits,p);
                if(staticShape==null)staticShape=Shapes.empty();fixed.put(key,staticShape);}
            if(t!=lastAngle){moving.clear();lastAngle=t;}VoxelShape dyn=moving.get(key);
            if(dyn==null){long[] bits=new long[64];for(int g=1;g<17;g++){if(z<d.zrange[g][0]||z>d.zrange[g][1])continue;
                    float f=g<3?state.host().frame(t):state.host().station((g-3)/2,t);float bias=g==1?state.host().bias(t):g==2?-state.host().bias(t):0;
                    raster(d,g,false,f,bias,x,y,z,bits);}
                for(int side=0;side<2;side++){var slot=side==0?state.left():state.right();int typ=slot.type();if(typ==0)continue;for(int g=typ==1?17:19,j=0;j<2;g++,j++){
                     if(z<d.zrange[g][0]||z>d.zrange[g][1])continue;raster(d,g,side==0?typ==2:typ==1,slot.clock().frame(t),0,x,y,z,bits);}}
                dyn=shape(bits,p);if(dyn==null)dyn=Shapes.empty();moving.put(key,dyn);}
            if(dyn.isEmpty())return staticShape.isEmpty()?null:staticShape;return staticShape.isEmpty()?dyn:Shapes.or(staticShape,dyn);

        }
    }

    private static void raster(Data d,int g,boolean mirrored,float f,float bias,int x,int y,int z,long[] bits){
      int i=(int)f,j=Math.min(1080,i+1);float frac=f-i;var a=d.poses[g][i];var b=d.poses[g][j];
      double tx=a[0]+(b[0]-a[0])*frac,ty=a[1]+(b[1]-a[1])*frac,tz=a[2]+(b[2]-a[2])*frac,rad=a[3]+(b[3]-a[3])*frac+Math.toRadians(bias);
      if(mirrored){tx=-tx;rad=-rad;}double co=Math.cos(rad),si=Math.sin(rad);
      var clip=new Sal4Raster.Clip(x<<4,y<<4,z<<4,(x+1)<<4,(y+1)<<4,(z+1)<<4);
      Sal4Raster.Sink sink=(ax,ay,az)->{int v=Sal4Raster.index(ax,ay,az);bits[v>>>6]|=1L<<(v&63);};
      for(var part:(mirrored?d.reflect[g]:d.pieces[g]))Sal4Raster.raster(part,tx,ty,tz,co,si,clip,sink);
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
                if(!m.isFormed() || !Sal4Site.matches(m)){if(o!=null){e.setValue(null);changed=true;}continue;}
                if(o==null||!o.current()){e.setValue(new Owner(m));changed=true;}
            }if(changed)publish();
        }
        public boolean intersects(AABB box){for(var o:active)if(o.box.intersects(box)&&o.alive()&&o.current())return true;return false;}
        public VoxelShape collision(BlockPos p,VoxelShape original){VoxelShape out=original;for(var o:active){var s=o.at(p);if(s!=null)out=out==null?s:Shapes.or(out,s);}return out;}
    }
    private Sal4Contacts(){}
}
