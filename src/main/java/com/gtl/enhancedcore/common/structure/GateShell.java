package com.gtl.enhancedcore.common.structure;

import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine;
import com.gtl.enhancedcore.common.config.MachineOverrideConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/** Shared DC-1 placement and animation. Only a paid server callback can admit players. */
public final class GateShell {
    public static final ResourceLocation ID=new ResourceLocation("gtceu","door_of_create");
    public static boolean enabled() {
        return MachineOverrideConfig.current().replaceOriginalStructures() && GtlMegastructurePatterns.targets(ID);
    }
    public final WorkableMultiblockMachine machine;
    public record Layout(DraconicModel.Placement placement, Matrix4f basis, AABB bounds, int[] masks) {}
    private record Collision(Layout layout, GateRig rig, ThroneSurface.Instance[] parts) {}
    private volatile Collision volume;
    private static volatile boolean clientReady;
    private volatile GateFrame state=GateFrame.idle(0);
    private GatePassage passage;
    private boolean formed;
    private int initialSync;
    public static void setClientReady(boolean ready) { clientReady=ready; }
    GateShell(WorkableMultiblockMachine machine) { this.machine=machine; }

    public static DraconicModel.Placement placement(MultiblockControllerMachine m) {
        return DraconicModel.Placement.at(m,m.getFrontFacing(),m.getUpwardsFacing(),m.isFlipped(),87,0);
    }
    public static AABB bounds(DraconicModel.Placement p) {
        var lo=new Vector3f(); var hi=new Vector3f();
        p.basis().transformAab(new Vector3f(-142.5f,-120.5f,-72.5f),new Vector3f(142.5f,120.5f,72.5f),lo,hi);
        return new AABB(lo.x,lo.y,lo.z,hi.x,hi.y,hi.z).move(p.center());
    }
    public Layout layout() { var v=volume; return v==null || !alive() ? null : v.layout; }
    private boolean alive() { return machine.isFormed() && !machine.getHolder().self().isRemoved(); }
    public GateFrame frame(long t) { return state.at(t); }
    public void receive(GateFrame message) {
        if (machine.getLevel().isClientSide && message.time()>=state.time()) state=message;
    }
    /** Use the very same leaf transforms that block movement during this tick. */
    public void onWorking(ServerLevel level, ResourceKey<Level> destination) {
        var v=volume;
        if (v==null || !alive()) return;
        // Leaf_L slides along +X in collision space. Its inverse stores the negative displacement.
        double travel=-v.parts[18-GateRig.FIXED].inverse().m30();
        if (travel<=0) return;
        if (passage==null) passage=new GatePassage();
        passage.tick(level,destination,v.layout,v.rig.aperture,travel);
    }
    void watched() { initialSync=2; }
    void serverTick(long time) {
        if (!alive()) {
            if (formed) {
                formed=false;
                passage=null;
                volume=null;
                state=GateFrame.idle(time);
                GateNet.send(machine,state);
            }
            return;
        }
        var prev=state;
        var next=prev.next(time,machine.getRecipeLogic().isWorking());
        state=next;
        if (!next.working()) passage=null;
        if (!formed || prev.working()!=next.working() || (prev.hold()>0 && next.hold()==0)
                || (prev.charge()>0 && next.charge()==0) || (prev.charge()!=GateFrame.FULL && next.charge()==GateFrame.FULL)
                || time%40==0 || (initialSync>0 && --initialSync==0)) GateNet.send(machine,next);
        formed=true;
    }
    void update() {
        if (!alive()) {
            if (machine.getLevel().isClientSide && volume!=null) state=GateFrame.idle(0);
            volume=null;
            return;
        }
        var rig=GateRig.get();
        if (rig==null) { volume=null; return; }
        var v=volume;
        var p=placement(machine);
        var l=v!=null && v.layout.placement.equals(p) ? v.layout : place(p);
        long time=machine.getLevel().getGameTime();
        volume=new Collision(l,rig,rig.instances(GateFrame.seconds(time,0),frame(time).charge()/(float)GateFrame.FULL));
    }
    private Layout place(DraconicModel.Placement p) {
        var basis=p.basis();
        var v=new Vector3f();
        int[] masks=new int[256];
        for (int i=0; i<8; ++i) {
            basis.transformDirection(2*(i&1)-1,(i&2)-1,(i>>2)*2-1,v);
            masks[1<<i]=1<<((v.x>0 ? 1:0) | (v.y>0 ? 2:0) | (v.z>0 ? 4:0));
        }
        for (int i=3; i<256; ++i) masks[i]=masks[i&(i-1)] | masks[Integer.lowestOneBit(i)];
        basis.scale(-1,1,-1);
        return new Layout(p, basis, bounds(p), masks);
    }
    boolean intersects(AABB box) {
        var v=volume;
        if (v==null || !alive() || (machine.getLevel().isClientSide && !clientReady) || !v.layout.bounds.intersects(box)) return false;
        if (box.getXsize()>32 || box.getYsize()>32 || box.getZsize()>32) return true;
        var placement=v.layout.placement;
        long a=placement.localCell(BlockPos.containing(box.minX,box.minY,box.minZ));
        long b=placement.localCell(BlockPos.containing(box.maxX,box.maxY,box.maxZ));
        int x0=Math.min(BlockPos.getX(a),BlockPos.getX(b)), x1=Math.max(BlockPos.getX(a),BlockPos.getX(b));
        int y0=Math.min(BlockPos.getY(a),BlockPos.getY(b)), y1=Math.max(BlockPos.getY(a),BlockPos.getY(b));
        int z0=Math.min(BlockPos.getZ(a),BlockPos.getZ(b)), z1=Math.max(BlockPos.getZ(a),BlockPos.getZ(b));
        for (var part:v.parts) if (part.overlaps(x0,y0,z0,x1,y1,z1)) return true;
        for (int x=x0>>3; x<=x1>>3; x++)
            for (int y=y0>>3; y<=y1>>3; y++)
                for (int z=z0>>3; z<=z1>>3; z++)
                    if (v.rig.stationary.hasPage(x,y,z)) return true;
        return false;
    }
    int mask(BlockPos pos) {
        var v=volume;
        if (v==null || !alive() || (machine.getLevel().isClientSide && !clientReady) || !v.layout.bounds.contains(pos.getX()+.5,pos.getY()+.5,pos.getZ()+.5)) return 0;
        long cell=v.layout.placement.localCell(pos);
        int x=BlockPos.getX(cell), y=BlockPos.getY(cell), z=BlockPos.getZ(cell);
        int mask=v.rig.stationary.mask(x,y,z);
        for (var part:v.parts) mask |= part.mask(x,y,z);
        return v.layout.masks[mask];
    }
}
