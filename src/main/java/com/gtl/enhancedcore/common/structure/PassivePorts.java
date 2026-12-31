package com.gtl.enhancedcore.common.structure;

import com.gregtechceu.gtceu.api.pattern.*;
import com.gtl.enhancedcore.common.production.PassiveHatch;
import com.gtl.enhancedcore.common.recipe.iv.*;
import java.util.*;
import java.util.stream.Stream;
import net.minecraft.resources.ResourceLocation;

/** Independent, optional slot on existing material-port cells only. Keep all original counters by identity. */
public final class PassivePorts {
    private PassivePorts(){}
    public static boolean supports(ResourceLocation id) {
        return id!=null&&!IvExoticChemical.ID.equals(id)&&IvBuffers.supportsPassive(id);
    }
    static BlockPattern extend(ResourceLocation id,BlockPattern pattern) {
        if(pattern==null||!supports(id))return pattern;
        Set<TraceabilityPredicate> cells=Collections.newSetFromMap(new IdentityHashMap<>());
        boolean[] installed={false};
        ResourcePatternRows.remap(pattern,cell->{
            if(!cell.isController&&!cell.isAir()&&!cell.isAny())
                Stream.concat(cell.common.stream(),cell.limited.stream()).forEach(rule->{
                    var candidates=rule.candidates==null?null:rule.candidates.get();
                    if(candidates==null)return;
                    for(var info:candidates)if(info!=null){
                        var block=info.getBlockState().getBlock();
                        if(PassiveHatch.ABILITY.isApplicable(block))installed[0]=true;
                        if(IvNativeHatches.materials(block))cells.add(cell);
                    }
                });
            return cell;
        });
        if(installed[0]||cells.isEmpty())return pattern;
        var port=Predicates.abilities(PassiveHatch.ABILITY).setMaxGlobalLimited(1).setPreviewCount(0);
        return ResourcePatternRows.remap(pattern,cell->cells.contains(cell)?new TraceabilityPredicate(cell).or(port):cell);
    }
}
