package com.gtl.enhancedcore.common.structure;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gtl.enhancedcore.common.machine.Cfr02Clock;
import org.joml.Matrix4f;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.*;
import java.io.*;
import java.util.*;
import java.util.zip.GZIPInputStream;
/** IOP-1 authored physical surfaces only. No optical beam, block masking, owner scans in the world, or chunk loads. */
public final class Cfr02Contacts {
    private static final Owner[] EMPTY={}; private static final String ID="gtl_enhancedcore:compressed_fusion_reactor_series";
    public static DraconicModel.Placement placement(MultiblockControllerMachine m){
        var a=(com.gtl.enhancedcore.mixin.gtceu.BlockPatternAccessor)m.getPattern();
        var f=m.getFrontFacing();var u=m.getUpwardsFacing();boolean flipped=m.isFlipped();
        return new DraconicModel.Placement(m.getPos(),a.enhanced$chamberOffset(1,0,0,f,u,flipped),a.enhanced$chamberOffset(0,1,0,f,u,flipped),a.enhanced$chamberOffset(0,0,1,f,u,flipped));
    }
    private static boolean target(MultiblockControllerMachine m){return ID.equals(m.getDefinition().getId().toString());}
    static final int[] IDS={0,1,4,7,10,11,13,14}, TIER={1,1,2,3,4,4,5,5}, SPIN={0,1,0,0,0,-1,0,-2};
    static final class Data{static final ThroneSurface[] v=load();static ThroneSurface[] load(){try{var v=new ThroneSurface[IDS.length];for(int i=0;i<v.length;i++)v[i]=new ThroneSurface("cfr02_g"+IDS[i]);return v;}catch(IOException e){throw new UncheckedIOException(e);}}}
    private static final VoxelShape[] half=new VoxelShape[256];
    static {half[0]=Shapes.empty();for(int n=1;n<256;n++){int i=Integer.numberOfTrailingZeros(n);double x=(i&1)*.5,y=(i&2)*.25,z=(i&4)*.125;half[n]=Shapes.or(half[n&(n-1)],Shapes.box(x,y,z,x+.5,y+.5,z+.5));}}
    static AABB bounds(DraconicModel.Placement p){var a=new org.joml.Vector3f();var b=new org.joml.Vector3f();p.basis().transformAab(new org.joml.Vector3f(-37.5f,-2.5f,-59.5f),new org.joml.Vector3f(37.5f,50.5f,6.5f),a,b);return new AABB(a.x,a.y,a.z,b.x,b.y,b.z).move(p.center());}
    private static final class Owner{
        final MultiblockControllerMachine machine;final Direction front,up;final boolean flip;final Level level;
        final DraconicModel.Placement p; final AABB box;final int[] map=new int[256];long stamp=Long.MIN_VALUE;int last;final ThroneSurface.Instance[] poses=new ThroneSurface.Instance[IDS.length];
        Owner(MultiblockControllerMachine m){machine=m;level=m.getLevel();front=m.getFrontFacing();up=m.getUpwardsFacing();flip=m.isFlipped();p=placement(m);box=bounds(p);for(int i=0;i<8;i++){var d=p.basis().transformDirection(new org.joml.Vector3f((i&1)*2-1,(i&2)-1,(i>>2)*2-1));map[1<<i]=1<<((d.x>0?1:0)|(d.y>0?2:0)|(d.z>0?4:0));}for(int i=3;i<256;i++)map[i]=map[i&(i-1)]|map[Integer.lowestOneBit(i)];}
        boolean current(){return machine.getFrontFacing()==front&&machine.getUpwardsFacing()==up&&machine.isFlipped()==flip;}
        boolean alive(){return machine.isFormed()&&!machine.getHolder().self().isRemoved()&&machine.getLevel()==level;}
        private static int proj(int x,int y,int z,BlockPos dir){return x*dir.getX()+y*dir.getY()+z*dir.getZ();}
        synchronized VoxelShape at(BlockPos cell){
            int wx=cell.getX(),wy=cell.getY(),wz=cell.getZ();
            if(wx+1<=box.minX||wx>=box.maxX||wy+1<=box.minY||wy>=box.maxY||wz+1<=box.minZ||wz>=box.maxZ || !alive()||!current())return null;
            int dx=wx-p.origin().getX(),dy=wy-p.origin().getY(),dz=wz-p.origin().getZ();int x=proj(dx,dy,dz,p.x()),y=proj(dx,dy,dz,p.y()),z=proj(dx,dy,dz,p.z());var clock=(Cfr02Clock)machine;int stage=clock.cfr02$tier();long now=level.getGameTime();
            if(stage<1 || stage>5)return null;
            if(stamp!=now||last!=stage){double phase=clock.cfr02$pose(now,0).turns(now,0);for(int i=0;i<IDS.length;i++){
                if(TIER[i]>stage){poses[i]=null;continue;}if(SPIN[i]==0&&poses[i]!=null)continue;
                var q=new Matrix4f();if(SPIN[i]!=0)q.translate(0,-2,-24).rotateY((float)(2*Math.PI*phase*SPIN[i])).translate(0,2,24);
                poses[i]=Data.v[i].place(q);}stamp=now;last=stage;}
            int m=0;for(var body:poses)if(body!=null)m|=body.mask(x,y,z);
            return m!=0?half[map[m]]:null;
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
                if(!m.isFormed() || !target(m)){if(o!=null){e.setValue(null);changed=true;}continue;}
                if(o==null||!o.current()){e.setValue(new Owner(m));changed=true;}
            }if(changed)publish();
        }
        public boolean intersects(AABB box){for(var o:active)if(o.box.intersects(box)&&o.alive()&&o.current())return true;return false;}
        public VoxelShape collision(BlockPos p,VoxelShape original){VoxelShape out=original;for(var o:active){var s=o.at(p);if(s!=null)out=out==null?s:Shapes.or(out,s);}return out;}
    }
    private Cfr02Contacts(){}
}
