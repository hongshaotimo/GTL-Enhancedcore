package com.gtl.enhancedcore.common.structure;

import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gtl.enhancedcore.common.aal.Aal1Site;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.*;
import java.io.*;
import java.util.*;
import java.util.zip.GZIPInputStream;

/** AAL-1 authored physical surfaces only. No optical beam, block masking, owner scans in the world, or chunk loads. */
public final class Aal1Contacts {
    private static final Owner[] EMPTY={}; private static final String ID="gtceu:advanced_assembly_line";
    private static final String PATH="/data/gtl_enhancedcore/collision/aal1.contact.gz";
    public static DraconicModel.Placement placement(MultiblockControllerMachine m,Direction front,Direction up,boolean mirror){
        // AAL-1 imported south, unlike north-authored layouts. This uses the pattern backend's actual direction basis.
        var a=(com.gtl.enhancedcore.mixin.gtceu.BlockPatternAccessor)(Object)m.getPattern();
        return new DraconicModel.Placement(m.getPos().offset(a.enhanced$chamberOffset(-18,-3,-35,front,up,mirror)),a.enhanced$chamberOffset(0,0,1,front,up,mirror),a.enhanced$chamberOffset(0,1,0,front,up,mirror),a.enhanced$chamberOffset(1,0,0,front,up,mirror));}
    private static boolean target(MultiblockControllerMachine m){return ID.equals(m.getDefinition().getId().toString());}
    private static final class Data {
        final Aal1Raster.Part[][] parts=new Aal1Raster.Part[19][]; // six housing anchors + conveyor; then twelve rigid links
        final float[][][] poses=new float[12][1249][4];
        Data(){try(var raw=Objects.requireNonNull(Aal1Contacts.class.getResourceAsStream(PATH),PATH);var in=new DataInputStream(new BufferedInputStream(new GZIPInputStream(raw)))){
         if(in.readInt()!=0x41414c31)throw new IOException("AAL contact version");for(int g=0;g<19;g++){int n=in.readUnsignedShort();if(n>5000)throw new IOException("bad part count");parts[g]=new Aal1Raster.Part[n];for(int j=0;j<n;j++)parts[g][j]=Aal1Raster.Part.read(in);}
         for(var r:poses)for(var f:r)for(int j=0;j<4;j++)f[j]=in.readFloat();if(in.read()!=-1)throw new IOException("trailing collision data");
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
        for(int i=0;i<8;i++){double a=(i&1)==0?-.5:166.5,b=(i&2)==0?-.5:45.5,c=(i&4)==0?-22.5:18.5;
            double xx=v.x+a*x.getX()+b*y.getX()+c*z.getX(), yy=v.y+a*x.getY()+b*y.getY()+c*z.getY(), zz=v.z+a*x.getZ()+b*y.getZ()+c*z.getZ();
            loX=Math.min(loX,xx);loY=Math.min(loY,yy);loZ=Math.min(loZ,zz);hiX=Math.max(hiX,xx);hiY=Math.max(hiY,yy);hiZ=Math.max(hiZ,zz);}
        return new AABB(loX,loY,loZ,hiX,hiY,hiZ);}
    private static final class Owner{
        final MultiblockControllerMachine machine;final Direction front,up;final boolean flip;final Level level;
        final DraconicModel.Placement p;final AABB box;final int inputs;final float delta;
        final Cache fixed=new Cache(2048), moving=new Cache(256); final Aal1Raster.Part[] rails;
        float last=Float.NaN;final float[][] fly=new float[12][4];final double[][] extent=new double[12][6];
        Owner(MultiblockControllerMachine m){machine=m;level=m.getLevel();front=m.getFrontFacing();up=m.getUpwardsFacing();flip=m.isFlipped();p=placement(m,front,up,flip);box=bounds(p);inputs=Math.max(8,Aal1Site.inputs(m));delta=inputs-64;
         var source=Holder.DATA.parts[0];rails=new Aal1Raster.Part[source.length];for(int i=0;i<source.length;i++){var q=source[i];float[] tr=q.triangles.clone();for(int j=0;j<tr.length;j+=3)if(tr[j]>83)tr[j]+=delta;rails[i]=new Aal1Raster.Part(q.closed,tr);}}
        boolean current(){return machine.getFrontFacing()==front&&machine.getUpwardsFacing()==up&&machine.isFlipped()==flip;}
        boolean alive(){return machine.isFormed()&&!machine.getHolder().self().isRemoved()&&machine.getLevel()==level;}
        static int proj(int x,int y,int z,BlockPos d){return x*d.getX()+y*d.getY()+z*d.getZ();}
        static void include(double[] b,double[] box,double x,double y,double z,double co,double si){double cx=(b[0]+b[3])*.5,cy=(b[1]+b[4])*.5;double rx=(b[3]-b[0])*.5,ry=(b[4]-b[1])*.5;double dx=co*cx-si*cy+x,dy=si*cx+co*cy+y,wx=Math.abs(co)*rx+Math.abs(si)*ry,wy=Math.abs(si)*rx+Math.abs(co)*ry;
         box[0]=Math.min(box[0],dx-wx);box[1]=Math.min(box[1],dy-wy);box[2]=Math.min(box[2],b[2]+z);box[3]=Math.max(box[3],dx+wx);box[4]=Math.max(box[4],dy+wy);box[5]=Math.max(box[5],b[5]+z);}
        synchronized VoxelShape at(BlockPos cell){
         int wx=cell.getX(),wy=cell.getY(),wz=cell.getZ();if(wx+1<=box.minX||wx>=box.maxX||wy+1<=box.minY||wy>=box.maxY||wz+1<=box.minZ||wz>=box.maxZ||!alive()||!current())return null;
         int dx=wx-p.origin().getX(),dy=wy-p.origin().getY(),dz=wz-p.origin().getZ();int x=proj(dx,dy,dz,p.x()),y=proj(dx,dy,dz,p.y()),z=proj(dx,dy,dz,p.z()),key=Aal1Raster.key(x,y,z);
         var d=Holder.DATA;float frame=Aal1Site.playhead(level,machine.getPos()).frame(level.getGameTime(),0);
         if(frame!=last){moving.clear();last=frame;int a=(int)frame,b=Math.min(1248,a+1);for(int g=0;g<12;g++){var f=fly[g];var st=d.poses[g];for(int k=0;k<4;k++)f[k]=st[a][k]+(frame-a)*(st[b][k]-st[a][k]);f[0]+=(g/3)*delta/3;double[] e=extent[g];Arrays.fill(e,0,3,1e9);Arrays.fill(e,3,6,-1e9);
          for(var part:d.parts[7+g])include(part.b,e,f[0],f[1],f[2],Math.cos(f[3]),Math.sin(f[3]));}}
         VoxelShape hit=moving.get(key);if(hit!=null)return hit.isEmpty()?null:hit;
         var clip=new Aal1Raster.Clip(x<<4,y<<4,z<<4,(x+1)<<4,(y+1)<<4,(z+1)<<4);
         long[] bits=new long[64];Aal1Raster.Sink sink=(i,j,k)->{int v=Aal1Raster.index(i,j,k);bits[v>>>6]|=1L<<(v&63);};var hull=fixed.get(key);
         if(hull==null){for(int g=0;g<7;g++){double mx=g==2?delta:g>=3?(g-3)*delta/3:0;for(var part:g==0?rails:d.parts[g])Aal1Raster.raster(part,mx,0,0,1,0,clip,sink);}
          hull=shape(bits,p);if(hull==null)hull=Shapes.empty();fixed.put(key,hull);Arrays.fill(bits,0L);}
         boolean dyn=false;for(int g=0;g<12;g++){var e=extent[g];if(x+.5<e[0]||x-.5>e[3]||y+.5<e[1]||y-.5>e[4]||z+.5<e[2]||z-.5>e[5])continue;dyn=true;var f=fly[g];for(var part:d.parts[7+g])Aal1Raster.raster(part,f[0],f[1],f[2],Math.cos(f[3]),Math.sin(f[3]),clip,sink);}
         if(dyn){var sh=shape(bits,p);if(sh!=null)hull=hull.isEmpty()?sh:Shapes.or(hull,sh);moving.put(key,hull);}return hull.isEmpty()?null:hull;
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
                if(!m.isFormed() || !Aal1Site.matches(m)){if(o!=null){e.setValue(null);changed=true;}continue;}
                if(o==null||!o.current()){e.setValue(new Owner(m));changed=true;}
            }if(changed)publish();
        }
        public boolean intersects(AABB box){for(var o:active)if(o.box.intersects(box)&&o.alive()&&o.current())return true;return false;}
        public VoxelShape collision(BlockPos p,VoxelShape original){VoxelShape out=original;for(var o:active){var s=o.at(p);if(s!=null)out=out==null?s:Shapes.or(out,s);}return out;}
    }
    private Aal1Contacts(){}
}
