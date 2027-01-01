package com.gtl.enhancedcore.common.structure;

import com.gtl.enhancedcore.GTLEnhancedcore;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.io.*;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.zip.GZIPInputStream;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.shapes.*;
import org.joml.Vector3f;

/** Three SHM1 mechanical masks. Read only the queried air cell and up to two source cells of one slide.
 * The focal crossing, detector aperture, and every optical surface are not filled in. */
public final class Spc21Collider {
    private static final String PATH="/data/gtl_enhancedcore/structures/collision/super_particle_collider.spc21c.gz";
    private record Part(Long2ObjectOpenHashMap<long[]> cells) {
        long[] get(int x,int y,int z){return cells.get(BlockPos.asLong(x,y,z));}
    }
    private static final class Loader {
        static final CompletableFuture<Part[]> DATA=CompletableFuture.supplyAsync(Spc21Collider::read);
    }
    private static Part[] read() {
        try(var in=new DataInputStream(new BufferedInputStream(new GZIPInputStream(
                Objects.requireNonNull(Spc21Collider.class.getResourceAsStream(PATH)))))) {
            if(in.readInt()!=0x53504332)throw new IOException("Bad SPC-2.1 hull header");
            var parts=new Part[3];
            final int[] limit={400000,22000,22000};
            int count=0;
            for(int g=0;g<3;g++) {
                int n=in.readInt();
                if(n<1||n>limit[g])throw new IOException("Bad SPC-2.1 hull size");
                var cells=new Long2ObjectOpenHashMap<long[]>(n);
                for(int k=0;k<n;k++) {
                    int x=in.readShort(),y=in.readShort(),z=in.readShort();
                    if(Math.abs(x)>131||y<17||y>115||z<-51||z>96)throw new IOException("Bad SPC-2.1 hull coordinate");
                    var row=new long[8];long found=0;
                    for(int f=0;f<8;f++){row[f]=in.readLong();found|=row[f];}
                    if(found==0||cells.put(BlockPos.asLong(x,y,z),row)!=null)throw new IOException("Bad SPC-2.1 hull mask");
                }
                parts[g]=new Part(cells); count+=n;
            }
            if(in.read()!=-1)throw new IOException("Unexpected SPC-2.1 hull footer");
            GTLEnhancedcore.LOGGER.info("SPC-2.1 collision ready: {} sparse cells",count);
            return parts;
        }catch(Exception e){GTLEnhancedcore.LOGGER.warn("SPC-2.1 collision unavailable, leaving original block model",e);return null;}
    }
    public static void warm(){var task=Loader.DATA;}
    public static boolean ready(){return Loader.DATA.getNow(null)!=null;}

    static VoxelShape shape(DraconicModel.Placement placement,int x,int y,int z,Spc21Clock.Frame f) {
        if(Math.abs(x)>131||y<17||y>115||z<-51||z>96)return null;
        var data=Loader.DATA.getNow(null);if(data==null)return null;
        var fixed=data[0].get(x,y,z);
        int group=x<0?1:2;
        float slide=Spc21Pose.offsetX(group,f);
        int src=(int)Math.floor(x-slide);
        long[] a=null,b=null;
        if(Math.abs(x)>=14&&Math.abs(x)<=46&&y>=44&&y<=68&&z>=54&&z<=78){
            a=data[group].get(src,y,z);if(src+slide!=x)b=data[group].get(src+1,y,z);
        }
        if(fixed==null&&a==null&&b==null)return null;
        var lo=new Vector3f();var hi=new Vector3f();var basis=placement.basis();var shape=Shapes.empty();
        if(fixed!=null)shape=emit(shape,fixed,0,basis,lo,hi);
        // Keep the float translation exact and clip translated source subcells to this block.
        // The static raster is 1/8 block, but no motion step snaps to this raster.
        if(a!=null)shape=emit(shape,a,src-x+slide,basis,lo,hi);
        if(b!=null)shape=emit(shape,b,src+1-x+slide,basis,lo,hi);
        return shape.isEmpty()?null:shape;
    }
    private static VoxelShape emit(VoxelShape shape,long[] rows,float shift,org.joml.Matrix4f basis,Vector3f lo,Vector3f hi) {
        // Form contiguous slabs first: at most 8x8 rows in one requested cell, never a global scan.
        for(int y0=0;y0<8;){
            int y1=y0+1;while(y1<8&&rows[y0]==rows[y1])y1++;
            long plane=rows[y0];
            for(int z0=0;z0<8&&plane!=0;){
                int row=(int)(plane>>>(z0*8))&255,z1=z0+1;
                while(z1<8&&((int)(plane>>>(z1*8))&255)==row)z1++;
                while(row!=0){
                    int x0=Integer.numberOfTrailingZeros(row);
                    int x1=x0+Integer.numberOfTrailingZeros(~(row>>>x0));
                    row &= ~((1<<x1)-1);
                    float xa=Math.max(-.5f,x0*.125f-.5f+shift),xb=Math.min(.5f,x1*.125f-.5f+shift);
                    if(xa>=xb)continue;
                    basis.transformAab(lo.set(xa,y0*.125f-.5f,z0*.125f-.5f),
                            hi.set(xb,y1*.125f-.5f,z1*.125f-.5f),lo,hi);
                    shape=Shapes.joinUnoptimized(shape,
                            Shapes.box(lo.x+.5,lo.y+.5,lo.z+.5,hi.x+.5,hi.y+.5,hi.z+.5),BooleanOp.OR);
                }
                z0=z1;
            }
            y0=y1;
        }
        return shape;
    }
}
