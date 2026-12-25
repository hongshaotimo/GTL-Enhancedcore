package com.gtl.enhancedcore.common.structure;

import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gtl.enhancedcore.mixin.gtceu.BlockPatternAccessor;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.*;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Quaternionf;
import java.io.*;
import java.util.*;
import java.util.zip.GZIPInputStream;

/** Consumes the delivered FCT1 directly. Four rigid bodies, optical strata are never contacts.
 * Only actual half-cell masks contribute, not the bounding box. */
public final class Wfc2Contacts {
    private static final String PATH="/data/gtl_enhancedcore/collision/large_fragment_world_collection_machine.fit.gz";
    private static int key(int x,int y,int z){return ((x&1023)<<20)|((y&1023)<<10)|(z&1023);}
    private static int proj(int x,int y,int z,BlockPos a){return x*a.getX()+y*a.getY()+z*a.getZ();}
    private static final VoxelShape[] SHAPES=new VoxelShape[256];
    static {SHAPES[0]=Shapes.empty();for(int i=1;i<256;i++){
        var s=Shapes.empty();
        for(int k=0;k<8;k++)if((i&(1<<k))!=0){double x=(k&1)*.5,y=((k>>1)&1)*.5,z=((k>>2)&1)*.5;s=Shapes.or(s,Shapes.box(x,y,z,x+.5,y+.5,z+.5));}
        SHAPES[i]=s;
    }}
    private static final class Surface {
        final Int2ObjectOpenHashMap<byte[]> pages=new Int2ObjectOpenHashMap<>();
        Surface(DataInputStream in)throws IOException{
            if(in.readInt()!=0x43545631)throw new IOException("WFC2 CTV1");
            int n=in.readUnsignedShort();if(n<1||n>128)throw new IOException("WFC2 pages");
            for(int i=0;i<n;i++){int k=key(in.readByte(),in.readByte(),in.readByte());byte[] a=new byte[512];in.readFully(a);if(pages.put(k,a)!=null)throw new IOException("WFC2 duplicate page");}
        }
        int mask(int x,int y,int z){byte[] p=pages.get(key(x>>3,y>>3,z>>3));return p==null?0:Byte.toUnsignedInt(p[(x&7)*64+(y&7)*8+(z&7)]);}
        int bitAt(float x,float y,float z){
            // The source raster cells are centered on integer gridpoints; each bit has half a block.
            int a=(int)Math.floor(2*x+1),b=(int)Math.floor(2*y+1),c=(int)Math.floor(2*z+1);
            return (mask(a>>1,b>>1,c>>1)>>( (a&1)|((b&1)<<1)|((c&1)<<2)))&1;
        }
    }
    private static final class Body {
        final Surface solid;final float[] keys;
        Body(DataInputStream in,int group)throws IOException{
            int kind=in.readUnsignedByte(),mesh=in.readShort(),frames=in.readUnsignedShort();
            if(group==0?(kind!=0||mesh!=0||frames!=0):(kind!=9||mesh!=(group==3?19:group)||frames!=193))throw new IOException("WFC2 body inventory");
            keys=new float[frames*10];for(int i=0;i<keys.length;i++)if(!Float.isFinite(keys[i]=in.readFloat()))throw new IOException("WFC2 pose");
            solid=new Surface(in);
        }
        Matrix4f inverse(float frame){
            int a=Math.min(191,(int)frame)*10,b=a+10;float k=frame-(a/10);
            var q=new Quaternionf(keys[a+3],keys[a+4],keys[a+5],keys[a+6]).slerp(new Quaternionf(keys[b+3],keys[b+4],keys[b+5],keys[b+6]),k);
            return new Matrix4f().translation(val(a,b,0,k),val(a,b,1,k),val(a,b,2,k)).rotate(q).scale(val(a,b,7,k),val(a,b,8,k),val(a,b,9,k)).invert();
        }
        float val(int a,int b,int i,float f){return keys[a+i]+(keys[b+i]-keys[a+i])*f;}
        int movedMask(int x,int y,int z,Matrix4f inv){
            int result=0;
            for(int k=0;k<8;k++){float a=x+((k&1)!=0?.25f:-.25f),b=y+((k&2)!=0?.25f:-.25f),c=z+((k&4)!=0?.25f:-.25f);
                float xx=inv.m00()*a+inv.m10()*b+inv.m20()*c+inv.m30();
                float yy=inv.m01()*a+inv.m11()*b+inv.m21()*c+inv.m31();
                float zz=inv.m02()*a+inv.m12()*b+inv.m22()*c+inv.m32();
                if(solid.bitAt(xx,yy,zz)!=0)result|=1<<k;
            }return result;
        }
    }
    private static final class Data {
        final BlockPos[] air=new BlockPos[416];final Body[] bodies=new Body[4];
        Data(){try(var raw=Objects.requireNonNull(Wfc2Contacts.class.getResourceAsStream(PATH));var in=new DataInputStream(new BufferedInputStream(new GZIPInputStream(raw)))){
            if(in.readInt()!=0x46435431)throw new IOException("WFC2 FCT");
            byte[] signature=in.readNBytes(32);
            if(!java.util.HexFormat.of().formatHex(signature).equals("9a27805459292d52973e2b8dcf4fecaaafd3a47f1134ac77cad1782e46b29cfb")
                    ||in.readUnsignedShort()!=1||in.readUnsignedByte()!=1||in.readUnsignedShort()!=416)throw new IOException("WFC2 FCT revision");
            for(int i=0;i<air.length;i++)air[i]=new BlockPos(in.readShort(),in.readShort(),in.readShort());
            if(in.readUnsignedByte()!=0||in.readUnsignedShort()!=4)throw new IOException("WFC2 FCT groups");
            for(int i=0;i<bodies.length;i++)bodies[i]=new Body(in,i);
            if(in.read()!=-1)throw new IOException("WFC2 trailing collision payload");
        }catch(IOException e){throw new UncheckedIOException(e);}}
    }
    private static final class Holder {static final Data DATA=new Data();}
    private static DraconicModel.Placement axes(MultiblockControllerMachine m){
        var a=(BlockPatternAccessor)(Object)m.getPattern();var f=m.getFrontFacing();var u=m.getUpwardsFacing();boolean flip=m.isFlipped();
        return new DraconicModel.Placement(m.getPos(),a.enhanced$chamberOffset(1,0,0,f,u,flip),a.enhanced$chamberOffset(0,1,0,f,u,flip),a.enhanced$chamberOffset(0,0,1,f,u,flip));
    }
    private static final class Owner{
        final MultiblockControllerMachine m;final Level level;final Direction front,up;final boolean flip;
        final DraconicModel.Placement p;final AABB box;final int[] bits=new int[256];final Matrix4f[] pose=new Matrix4f[3];
        long frameTick=Long.MIN_VALUE,clearTick=Long.MIN_VALUE;boolean clear;
        Owner(MultiblockControllerMachine m){
            this.m=m;level=m.getLevel();front=m.getFrontFacing();up=m.getUpwardsFacing();flip=m.isFlipped();p=axes(m);
            var lo=new Vector3f();var hi=new Vector3f();p.basis().transformAab(new Vector3f(-5,-.25f,-7.1f),new Vector3f(5,10.1f,1),lo,hi);box=new AABB(lo.x,lo.y,lo.z,hi.x,hi.y,hi.z).move(p.center());
            for(int k=0;k<8;k++){var x=p.x();var y=p.y();var z=p.z();int a=(k&1)*2-1,b=((k>>1)&1)*2-1,c=((k>>2)&1)*2-1;
                var q=new BlockPos(a*x.getX()+b*y.getX()+c*z.getX(),a*x.getY()+b*y.getY()+c*z.getY(),a*x.getZ()+b*y.getZ()+c*z.getZ());
                bits[1<<k]=1<<((q.getX()>0?1:0)|(q.getY()>0?2:0)|(q.getZ()>0?4:0));}
            for(int k=1;k<256;k++)bits[k]|=bits[k&-k]|bits[k&(k-1)];
        }
        boolean current(){return m.getFrontFacing()==front&&m.getUpwardsFacing()==up&&m.isFlipped()==flip;}
        boolean alive(){return m.isFormed()&&!m.getHolder().self().isRemoved()&&m.getLevel()==level;}
        void tick(){long now=level.getGameTime();Wfc2Clock.sample(m,now,0,false);}
        synchronized VoxelShape at(BlockPos pos){
            if(!alive()||!current()||pos.getX()+1<=box.minX||pos.getX()>=box.maxX||pos.getY()+1<=box.minY||pos.getY()>=box.maxY||pos.getZ()+1<=box.minZ||pos.getZ()>=box.maxZ)return null;
            Data d=Holder.DATA;long t=level.getGameTime();
            if(clearTick!=t){clearTick=t;clear=true;for(var a:d.air){var b=BlockPos.of(p.pos(a.getX(),a.getY(),a.getZ()));
                 if(!level.hasChunkAt(b)||!level.getBlockState(b).isAir()){clear=false;break;}}}
            if(!clear)return null;
            if(frameTick!=t){frameTick=t;float f=Wfc2Clock.sample(m,t,0,false).frame();for(int i=0;i<3;i++)pose[i]=d.bodies[i+1].inverse(f);}
            var a=pos.subtract(p.origin());int x=proj(a.getX(),a.getY(),a.getZ(),p.x()),y=proj(a.getX(),a.getY(),a.getZ(),p.y()),z=proj(a.getX(),a.getY(),a.getZ(),p.z());
            int mask=d.bodies[0].solid.mask(x,y,z);
            if(mask!=255&&y>=2&&y<=8&&z>=-7&&z<=-1){
                for(int i=0;i<3;i++)mask|=d.bodies[i+1].movedMask(x,y,z,pose[i]);
            }
            return mask==0?null:SHAPES[bits[mask]];
        }
    }
    private static boolean target(MultiblockControllerMachine m){return Wfc2Site.ID.equals(m.getDefinition().getId());}
    public static final class Index{
        private final Map<MultiblockControllerMachine,Owner> tracked=new WeakHashMap<>();
        private volatile Owner[] active=new Owner[0];
        public synchronized void track(MultiblockControllerMachine m){if(target(m)&&!tracked.containsKey(m))tracked.put(m,null);}
        public synchronized void remove(MultiblockControllerMachine m){if(target(m)){tracked.remove(m);Wfc2Clock.remove(m);publish();}}
        private void publish(){active=tracked.values().stream().filter(Objects::nonNull).toArray(Owner[]::new);}
        public synchronized void refresh(){
            if(tracked.isEmpty())return;boolean changed=false;var it=tracked.entrySet().iterator();
            while(it.hasNext()){
                var e=it.next();var m=e.getKey();var o=e.getValue();
                if(m==null||m.getLevel()==null||m.getHolder().self().isRemoved()){it.remove();changed|=o!=null;continue;}
                var p=m.getPos();var l=m.getLevel();var ch=l.getChunkSource().getChunkNow(p.getX()>>4,p.getZ()>>4);
                var be=ch==null?null:ch.getBlockEntities().get(p);
                if(be!=null&&be!=m.getHolder().self()){it.remove();changed|=o!=null;Wfc2Clock.remove(m);continue;}
                // First onLoad can precede actual attachment. Keep the pending weak key,
                // publish no contact until that exact holder becomes visible.
                if(be==null||!m.isFormed()||!Wfc2Site.matches(m)){if(o!=null){e.setValue(null);changed=true;}if(!m.isFormed())Wfc2Clock.remove(m);continue;}
                if(o==null||!o.current()){o=new Owner(m);e.setValue(o);changed=true;}o.tick();
            }
            if(changed)publish();
        }
        public boolean intersects(AABB b){for(var o:active)if(o.alive()&&o.current()&&o.box.intersects(b))return true;return false;}
        public VoxelShape collision(BlockPos p,VoxelShape original){var result=original;for(var o:active){var s=o.at(p);if(s!=null)result=result==null?s:Shapes.or(result,s);}return result;}
    }
    private Wfc2Contacts(){}
}
