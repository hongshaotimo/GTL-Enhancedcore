package com.gtl.enhancedcore.common.structure;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.pattern.MultiblockWorldSavedData;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IMultiController;
import com.gtl.enhancedcore.mixin.gtceu.BlockPatternAccessor;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
/** Deliberately use GT's multivalued chunk→states index, never an exclusive whole-box lease. */
public final class Wfc2Site {
    public static final ResourceLocation ID=new ResourceLocation("gtceu","large_fragment_world_collection_machine");
    private Wfc2Site(){}
    public static boolean matches(MultiblockControllerMachine m) {
        if (!com.gtl.enhancedcore.common.config.ForeignStructureBoundary.allowMachine(m)) return false;
        if(m==null||!ID.equals(m.getDefinition().getId()))return false;
        var p=m.getPattern();if(p==null||p.aisleRepetitions.length!=11)return false;
        var a=(BlockPatternAccessor)(Object)p;var s=a.gtlEnhancedcore$getBlockMatches();
        // The installed foreign factory is itself decorated by GTLCore/ADD. The
        // live cells, not a particular Supplier marker, identify this revision.
        return s.length==11&&s[0].length==17&&s[0][0].length==13&&s[10][3][6].isController;
    }

    private static final String GRID="/data/gtl_enhancedcore/structures/gtl/large_fragment_world_collection_machine.pattern.gz";
    private static DraconicModel.Placement axes(MultiblockControllerMachine m){
        var a=(BlockPatternAccessor)(Object)m.getPattern();var f=m.getFrontFacing();var u=m.getUpwardsFacing();boolean flip=m.isFlipped();
        return new DraconicModel.Placement(m.getPos(),a.enhanced$chamberOffset(1,0,0,f,u,flip),
                a.enhanced$chamberOffset(0,1,0,f,u,flip),a.enhanced$chamberOffset(0,0,1,f,u,flip));
    }
    private static int dot(BlockPos a,BlockPos b){return a.getX()*b.getX()+a.getY()*b.getY()+a.getZ()*b.getZ();}
    private static int fixedSymbol(DraconicModel.Placement p,BlockPos cell){
        var d=cell.subtract(p.origin());
        return StructurePatterns.data(GRID).symbol(dot(d,p.x())+6,dot(d,p.y())+3,dot(d,p.z())+10);
    }
    private static boolean fixed(int c){return c=='T'||c=='U'||c=='C'||c=='G'||c=='K';}
    private static boolean adjacentFixedClaim(MultiblockControllerMachine owner,ServerLevel level,BlockPos cell){
        var p=axes(owner);
        var d=cell.subtract(p.origin());int x=dot(d,p.x())+6,y=dot(d,p.y())+3,z=dot(d,p.z())+10;
        // An X/Y overlap is exactly two columns/layers; a back overlap is three
        // slices. A point in the private interior has no possible array neighbor.
        int sx=x<=1?-11:x>=11?11:0,sy=y<=1?-15:y>=15?15:0,sz=z<=2?-18:0;
        if((sx==0&&sy==0&&sz==0)||!fixed(fixedSymbol(p,cell)))return false;
        for(int ax=0;ax<=(sx==0?0:1);ax++)for(int ay=0;ay<=(sy==0?0:1);ay++)for(int az=0;az<=(sz==0?0:1);az++){
            if(ax+ay+az==0)continue;
            var c=BlockPos.of(p.pos(ax*sx,ay*sy,az*sz));
            if(level.getChunkSource().getChunkNow(c.getX()>>4,c.getZ()>>4)==null)continue;
            var other=MetaMachine.getMachine(level,c);
            if(other instanceof MultiblockControllerMachine m&&m.isFormed()&&matches(m)&&
                    fixed(fixedSymbol(axes(m),cell)))return true;
        }
        return false;
    }
    /** Only during a WFC-2 targeted dismantle. Other terminals retain their existing logic.
     * Never remove/refund one block while another formed controller still references that exact position.
     * The manual break path is intentionally unchanged, allowing physical repair of shared columns. */
    public static boolean referencedByAnother(IMultiController owner,ServerLevel level,BlockPos pos) {
        var m=owner.self();if(!matches(m))return false;
        var p=axes(m);
        if(!fixed(fixedSymbol(p,pos)))return false;
        if(adjacentFixedClaim(m,level,pos))return true;
        var index=MultiblockWorldSavedData.getOrCreate(level);
        for(var state:index.getControllerInChunk(new ChunkPos(pos))) {
            if(state.controllerPos.equals(m.getPos())||!state.isPosInCache(pos))continue;
            var otherPos=state.controllerPos;
            // The mapped controller may be beyond the currently loaded boundary. Do not
            // force a chunk load or dismantle a still-referenced block in that case.
            if(level.getChunkSource().getChunkNow(otherPos.getX()>>4,otherPos.getZ()>>4)==null)return true;
            var other=MetaMachine.getMachine(level,otherPos);
            if(other instanceof IMultiController controller&&controller.isFormed()&&controller.getMultiblockState()==state)return true;
        }
        return false;
    }
}
