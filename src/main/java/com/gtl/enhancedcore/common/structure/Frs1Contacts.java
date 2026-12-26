package com.gtl.enhancedcore.common.structure;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gtl.enhancedcore.common.machine.*;
import net.minecraft.core.BlockPos;import net.minecraft.core.Direction;import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;import net.minecraft.world.phys.shapes.*;
import org.joml.*;import java.util.*;import java.io.*;import java.util.zip.GZIPInputStream;
public final class Frs1Contacts{
 private static final Owner[] EMPTY={};private static final int[] AIR={563,528,1037,454,564};
 private static final String SHA="e989ad8e8aa365b229609330c38ef2e9ec2b9b2578199ad84ffd1866fa55997a";
 public static DraconicModel.Placement placement(MultiblockControllerMachine m){
  var p=DraconicModel.Placement.at(m,m.getFrontFacing(),m.getUpwardsFacing(),m.isFlipped(),0,0);
  return new DraconicModel.Placement(p.origin(),p.x().multiply(-1),p.y(),p.z().multiply(-1));}
 private static boolean target(MultiblockControllerMachine m){return m instanceof FusionSeriesMachine;}
 private record Part(int tier,int spin,Frs1Surface surface){}
 static final class Asset{
  static final Part[] DATA=read();
  static Part[] read(){String path="/data/gtl_enhancedcore/collision/fusion_reactor_series.fit.gz";var parts=new ArrayList<Part>();
   try(var in=new DataInputStream(new BufferedInputStream(new GZIPInputStream(Objects.requireNonNull(Frs1Contacts.class.getResourceAsStream(path)))))){
    if(in.readInt()!=0x46435431||!SHA.equals(HexFormat.of().formatHex(in.readNBytes(32)))||in.readUnsignedShort()!=5)throw new IOException("FRS-1 collision fingerprint");
    for(int i=1;i<=5;i++){if(in.readUnsignedByte()!=i||in.readUnsignedShort()!=AIR[i-1])throw new IOException("clearance");in.skipNBytes(6L*AIR[i-1]);
     if(in.readUnsignedByte()!=0)throw new IOException("mounts");int n=in.readUnsignedShort();if(n!=((i==3||i==4)?1:2))throw new IOException("FRS bodies");
     for(int j=0;j<n;j++){int kind=in.readUnsignedByte(),rate=in.readShort();
       if(kind!=(rate==0?0:3)||in.readUnsignedShort()!=0)throw new IOException("FRS rotation");
       parts.add(new Part(i,rate,new Frs1Surface(path,in,false)));}}
    if(in.read()!=-1)throw new IOException("FRS trailer");
   }catch(IOException e){throw new UncheckedIOException(e);}return parts.toArray(Part[]::new);}
 }
 private static final class Owner{
   final FusionSeriesMachine m;final Level level;final Direction front,up;final boolean flip;final DraconicModel.Placement p;final AABB box;
   long sample=Long.MIN_VALUE;int tier=-1;final Frs1Surface.Instance[] poses=new Frs1Surface.Instance[8];
   Owner(MultiblockControllerMachine raw){m=(FusionSeriesMachine)raw;level=m.getLevel();front=m.getFrontFacing();up=m.getUpwardsFacing();flip=m.isFlipped();p=placement(m);
    var a=new Vector3f();var b=new Vector3f();p.basis().transformAab(new Vector3f(-19.5f,-1.5f,-26.5f),new Vector3f(19.5f,29.5f,2.5f),a,b);
    box=new AABB(a.x,a.y,a.z,b.x,b.y,b.z).move(p.center());}
   boolean current(){return m.getFrontFacing()==front&&m.getUpwardsFacing()==up&&m.isFlipped()==flip;}
   boolean alive(){return m.isFormed()&&!m.getHolder().self().isRemoved()&&m.getLevel()==level;}
   synchronized VoxelShape at(BlockPos cell){if(!alive()||!current()||cell.getX()+1<=box.minX||cell.getX()>=box.maxX||cell.getY()+1<=box.minY||cell.getY()>=box.maxY||cell.getZ()+1<=box.minZ||cell.getZ()>=box.maxZ)return null;
     long now=level.getGameTime();int stage=m.fusionVisualTier();if(stage<=0)return null;
     if(sample!=now||stage!=tier){sample=now;tier=stage;var clock=(Frs1Clock.Reactor)(Object)m;float phase=clock.rotor(now,0).turns(false,now,0);
       int i=0;for(Part part:Asset.DATA){var rot=new Matrix4f();if(part.spin!=0)rot.translation(0,0,-9).rotateY(6.2831853f*phase*part.spin).translate(0,0,9);
       poses[i++]=part.tier<=stage ?part.surface.place(rot):null;}}
     var lp=BlockPos.of(p.localCell(cell));int bits=0;for(var q:poses)if(q!=null)bits|=q.mask(lp.getX(),lp.getY(),lp.getZ());
     if(bits==0)return null;if(bits==255)return Shapes.block();
     VoxelShape s=Shapes.empty();for(int i=0;i<8;i++)if((bits&(1<<i))!=0){
       int x=((i&1)==0?-1:1),y=((i&2)==0?-1:1),z=((i&4)==0?-1:1);
       double wx=(1+x*p.x().getX()+y*p.y().getX()+z*p.z().getX())*.25,wy=(1+x*p.x().getY()+y*p.y().getY()+z*p.z().getY())*.25,wz=(1+x*p.x().getZ()+y*p.y().getZ()+z*p.z().getZ())*.25;
       s=Shapes.or(s,Shapes.box(wx,wy,wz,wx+.5,wy+.5,wz+.5));}return s;}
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
    private Frs1Contacts(){}
}
