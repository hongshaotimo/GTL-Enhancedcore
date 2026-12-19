package com.gtl.enhancedcore.common.structure;

import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gtl.enhancedcore.common.throne.ThroneFrame;
import com.gtl.enhancedcore.common.throne.ThronePlan;
import com.gtl.enhancedcore.common.throne.ThroneVisual;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/** World-owned and removed through the core's normal controller-unload and stale-owner paths. */
public final class ThroneShell {
    public final MultiblockControllerMachine machine;
    public final int kind;
    public final ThroneRig rig;
    private final ThroneState state;
    public record Layout(DraconicModel.Placement placement, Matrix4f basis, AABB bounds, int[] masks) {}
    private record Collision(Layout layout, float frame, ThroneSurface.Instance[] parts) {}
    private volatile Collision volume;
    private static volatile boolean clientReady;
    public static void setClientReady(boolean ready) { clientReady = ready; }

    ThroneShell(MultiblockControllerMachine machine, int kind) {
        this.machine = machine;
        this.kind = kind;
        state = ThroneHooks.state(machine);
        rig = ThroneRig.of(kind);
    }
    public Layout layout() { var v=volume; return v==null ? null : v.layout; }
    public ThroneFrame frame(long time) { return state.frame(time); }
    public ThroneVisual.Pose pose(ThroneFrame f, long tick, float sub, int quality) {
        return ThroneVisual.pose(tick, sub, f.start(), f.until(), ThroneHooks.alive(machine), f.full(),
                quality, f.eventTime(tick, sub));
    }
    void serverTick(long time) { state.serverTick(machine, kind, time); }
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
        return new Layout(p, basis, bounds(kind, p, basis), masks);
    }
    /** Same complete visual envelope in the world and the full-assembly JEI view. */
    public static AABB bounds(int kind, DraconicModel.Placement p, Matrix4f basis) {
        var lo=new Vector3f(); var hi=new Vector3f();
        basis.transformAab(kind==0 ? new Vector3f(-165,-86,-88) : new Vector3f(-14,-11,-14),
                kind==0 ? new Vector3f(165,138,131) : new Vector3f(14,19,14),lo,hi);
        return new AABB(lo.x,lo.y,lo.z,hi.x,hi.y,hi.z).move(p.center());
    }
    void update() {
        if (!ThroneHooks.alive(machine)) { volume=null; state.reset(); return; }
        if (machine.getLevel().isClientSide && !clientReady) { volume=null; return; }
        var p=ThroneHooks.placement(machine,kind==0 ? ThronePlan.STAR : ThronePlan.MODULE);
        long t=machine.getLevel().getGameTime();
        var pose=pose(frame(t),t,0,0);
        var v=volume;
        var l=(v!=null && v.layout.placement.equals(p)) ? v.layout : place(p);
        if (kind!=0 && v!=null && l==v.layout && v.frame==pose.frame()) return;
        volume=new Collision(l,pose.frame(),rig.instances(pose));
    }
    boolean intersects(AABB box) {
        var v=volume;
        if (v==null || !machine.isFormed() || !v.layout.bounds.intersects(box)) return false;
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
                    if (rig.stationary.hasPage(x,y,z)) return true;
        return false;
    }
    int mask(BlockPos pos) {
        var v=volume;
        if (v==null || !machine.isFormed() || !v.layout.bounds.contains(pos.getX()+.5,pos.getY()+.5,pos.getZ()+.5)) return 0;
        long cell=v.layout.placement.localCell(pos);
        int x=BlockPos.getX(cell), y=BlockPos.getY(cell), z=BlockPos.getZ(cell);
        int mask=rig.stationary.mask(x,y,z);
        for (var part:v.parts) mask |= part.mask(x,y,z);
        return v.layout.masks[mask];
    }
}
