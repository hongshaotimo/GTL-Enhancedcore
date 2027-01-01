package com.gtl.enhancedcore.common.structure;

import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine;
import com.gtl.enhancedcore.common.machine.Spq4Presentation;
import com.gtl.enhancedcore.mixin.gtceu.BlockPatternAccessor;
import com.lowdragmc.lowdraglib.utils.TrackedDummyWorld;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.gtlcore.gtlcore.api.machine.IGTLRenderDisabled;
import org.joml.Vector3f;

/** All model layers and entity collision use this one signed, block-centred placement. */
public final class Spc21Site {
    public static final ResourceLocation ID=Spq4Presentation.ID;
    private static final Direction[] CARDINAL={Direction.SOUTH,Direction.NORTH,Direction.EAST,Direction.WEST};
    public final WorkableMultiblockMachine machine;
    public DraconicModel.Placement site;
    public AABB bounds;
    private Direction front,up;
    private boolean flipped,sent,formed;
    private long last=Long.MIN_VALUE,received=Long.MIN_VALUE;
    private ShellImage.Motion info=ShellImage.Motion.STILL;

    Spc21Site(WorkableMultiblockMachine m){
        machine=m;
        if(!(m.getLevel() instanceof TrackedDummyWorld)&&!m.getLevel().isClientSide)Spc21Collider.warm();
    }
    public static boolean matches(MultiblockControllerMachine m){
        if(!Spq4Presentation.selected(m))return false;
        var p=m.getPattern();
        if(p==null||p.aisleRepetitions.length!=Spq4Presentation.D)return false;
        var a=(BlockPatternAccessor)p;
        var c=a.enhanced$getCenterOffset();var g=a.gtlEnhancedcore$getBlockMatches();
        return g.length==Spq4Presentation.D&&g[0].length==Spq4Presentation.H&&g[0][0].length==Spq4Presentation.W
                &&c[0]==Spq4Presentation.X&&c[1]==Spq4Presentation.Y&&c[2]==Spq4Presentation.Z;
    }
    public static DraconicModel.Placement placement(MultiblockControllerMachine m,Direction front,Direction up,boolean flip) {
        // GT pattern coordinates are already LEFT/UP/FRONT. Author coordinates are SOUTH XYZ.
        var p=DraconicModel.Placement.at(m,front,up,flip,-5,-111);
        return new DraconicModel.Placement(p.origin(),p.x().multiply(-1),p.y(),p.z().multiply(-1));
    }
    private void layout(){
        site=placement(machine,front,up,flipped);
        var lo=new Vector3f();var hi=new Vector3f();
        site.basis().transformAab(new Vector3f(-149.5f,-.5f,-92.5f),new Vector3f(149.5f,179.5f,114.5f),lo,hi);
        bounds=new AABB(lo.x,lo.y,lo.z,hi.x,hi.y,hi.z).move(site.center());
    }
    /** Two authored rear casing witnesses lie outside every other horizontal footprint.
     * No terrain access or complete pattern scan; this also resolves no-facing controllers. */
    private static Direction cachedFacing(MultiblockControllerMachine m,Direction up,boolean flip,boolean preview){
        if(!preview&&m.hasFrontFacing())return m.getFrontFacing();
        var lock=m.getPatternLock();
        if(!lock.tryLock())return null;
        try{
            var result=m.getMultiblockState();
            var cells=result.cache;
            if(!m.isFormed()||cells==null||result.hasError())return null;
            Direction resolved=null;
            for(var candidate:CARDINAL) {
                var p=placement(m,candidate,up,flip);
                if(!cells.contains(p.pos(-65,156,-92))||!cells.contains(p.pos(58,150,-90)))continue;
                if(resolved!=null)return null;
                resolved=candidate;
            }
            return resolved;
        }finally{lock.unlock();}
    }
    public static Spc21Site preview(WorkableMultiblockMachine m){
        if(!(m.getLevel() instanceof TrackedDummyWorld)||!matches(m)||!m.isFormed())return null;
        var lock=m.getPatternLock();
        if(!lock.tryLock())return null;
        try{
            var s=new Spc21Site(m);
            s.up=m.getUpwardsFacing();
            s.flipped=m.getMultiblockState().isNeededFlip();
            s.front=cachedFacing(m,s.up,s.flipped,true);
            if(s.front==null)return null;
            s.layout();return s;
        }finally{lock.unlock();}
    }
    public Direction facing(){return front;}
    public Direction upwards(){return up;}
    public boolean mirrored(){return flipped;}
    public ShellImage.Motion motion(){return info;}
    public Spc21Clock.Frame frame(long now,float part){return Spc21Clock.at(info,now,part);}

    void accept(Spc21Snapshots.Image d){
        if(d.tick()<received||!matches(machine))return;
        received=d.tick();formed=d.formed();info=d.motion();
        if(!formed){site=null;bounds=null;return;}
        if(site==null||front!=d.front()||up!=d.up()||flipped!=d.flipped()){
            front=d.front();up=d.up();flipped=d.flipped();layout();
        }
    }
    public boolean formed(){
        if(site==null||machine.getHolder().self().isRemoved())return false;
        if(!machine.getLevel().isClientSide)return machine.isFormed();
        return formed&&machine.getLevel().getGameTime()-received<=60;
    }
    void tick(long now){
        if(machine.getLevel().isClientSide||last==now)return;
        last=now;
        if(!machine.isFormed()||machine.getHolder().self().isRemoved()){
            if(sent)Spc21Snapshots.send(this,false,now);
            sent=false;site=null;bounds=null;info=ShellImage.Motion.STILL;
            return;
        }
        var newUp=machine.getUpwardsFacing();
        var flip=machine.isFlipped();
        Direction newFront=machine.hasFrontFacing()?machine.getFrontFacing():
                site!=null&&up==newUp&&flipped==flip?front:cachedFacing(machine,newUp,flip,false);
        if(newFront==null)return;
        boolean relocated=site==null||front!=newFront||up!=newUp||flipped!=flip;
        if(relocated){
            if(!matches(machine))return;
            front=newFront;up=newUp;flipped=flip;layout();
        }
        var trait=Spq4Presentation.of(machine);
        if(trait==null)return;
        var clock=trait.clock();
        clock.update(now,machine.getRecipeLogic().isWorkingEnabled());
        var next=clock.motion(IGTLRenderDisabled.isRenderDisabled(machine));
        boolean sync=!sent||relocated||!next.equals(info)||Math.floorMod(now+machine.getPos().asLong(),20)==0;
        info=next;
        if(sync)Spc21Snapshots.send(this,true,now);
        sent=true;
    }
    public VoxelShape collision(BlockPos pos){
        if(bounds==null||!bounds.intersects(pos.getX(),pos.getY(),pos.getZ(),pos.getX()+1,pos.getY()+1,pos.getZ()+1)||!formed())return null;
        long cell=site.localCell(pos);
        return Spc21Collider.shape(site,BlockPos.getX(cell),BlockPos.getY(cell),BlockPos.getZ(cell),
                frame(machine.getLevel().getGameTime(),0));
    }
}
