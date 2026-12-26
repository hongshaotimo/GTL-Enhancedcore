package com.gtl.enhancedcore.client.preview;
import com.gtl.enhancedcore.mixin.gtladditions.client.SubspaceFix1PatternAccess;
import com.gtladd.gtladditions.api.pattern.StructureTierLayout;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.GenericStack;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.objects.Object2LongOpenHashMap;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import kotlin.Unit;
import kotlin.ranges.IntRange;
import net.minecraft.core.BlockPos;
import org.gtlcore.gtlcore.client.preview.PreviewHeight;
/** The fix1 active page already contains exactly the selected module positions. Nothing is
 * drawn from a full-host cache to build the materials or the bounds of a module-only scene. */
public final class SubspaceTierView {
    public final SubspaceFix1PatternAccess pattern;
    public final IntRange range;
    public final PreviewHeight bounds=new PreviewHeight();
    private final PreviewHeight through=new PreviewHeight();
    private final LongOpenHashSet hidden=new LongOpenHashSet();
    private final Object2LongOpenHashMap<AEItemKey> minus=new Object2LongOpenHashMap<>();
    public SubspaceTierView(SubspaceFix1PatternAccess p,StructureTierLayout layout,IntRange range) {
        this.pattern=p;this.range=range;
        var mc=p.ec$getTierController().self(); var at=mc.getPos(); var beyond=new LongOpenHashSet();
        var mats=p.ec$getTierMaterials(); var blocks=p.ec$getTierBlocks(); var cur=new BlockPos.MutableBlockPos();
        for(int t=0;t<=layout.getMaxTier();t++){
            if(t>=range.getFirst()&&t<=range.getLast())continue;
            final boolean future=t>range.getLast();
            layout.forEachPosition(t,at.getX(),at.getY(),at.getZ(),mc.getFrontFacing(),mc.getUpwardsFacing(),mc.isFlipped(),(x,y,z)->{
                cur.set(x,y,z); long k=cur.asLong(); if(blocks.containsKey(cur)&&hidden.add(k)) {
                    if(future)beyond.add(k);
                    var key=mats.get(cur); if(key!=null)minus.addTo(key,1L);
                }
                return Unit.INSTANCE;
            });
        }
        blocks.forEach((pos,info)->{if(info==null||info.getBlockState().isAir())return;
            if(!hidden.contains(pos.asLong()))bounds.include(pos.getX(),pos.getY(),pos.getZ());
            if(!beyond.contains(pos.asLong()))through.include(pos.getX(),pos.getY(),pos.getZ());});
    }
    public int controllerHeight(){return through.aboveBottom(pattern.ec$getTierController().self().getPos().getY());}
    public boolean shown(BlockPos p){return !hidden.contains(p.asLong());}
    public List<List<GenericStack>> ingredients(List<List<GenericStack>> before, Map<BlockPos,AEItemKey> replacements) {
        var counts=minus; if(!replacements.isEmpty()) {
            counts=minus.clone(); for(var e:replacements.entrySet()){if(shown(e.getKey()))continue;
                var orig=pattern.ec$getTierMaterials().get(e.getKey());if(orig!=null&&!orig.equals(e.getValue())) {
                    counts.addTo(orig,-1L);counts.addTo(e.getValue(),1L);}}
        }
        var result=new ArrayList<List<GenericStack>>(before.size());
        for(var row:before){if(row.isEmpty())continue;var first=row.get(0);
            long n=counts.getLong(first.what());if(n<=0){result.add(row);continue;}
            long remaining=first.amount()-n;if(remaining>0)result.add(row.stream().map(s->new GenericStack(s.what(),remaining)).toList());}
        return result;
    }
}