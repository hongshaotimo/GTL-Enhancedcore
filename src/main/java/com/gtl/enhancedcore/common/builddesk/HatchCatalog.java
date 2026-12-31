package com.gtl.enhancedcore.common.builddesk;

import com.gregtechceu.gtceu.api.block.IMachineBlock;
import com.gregtechceu.gtceu.api.machine.MultiblockMachineDefinition;
import com.gregtechceu.gtceu.api.machine.multiblock.PartAbility;
import com.gregtechceu.gtceu.api.pattern.TraceabilityPredicate;
import com.gregtechceu.gtceu.api.pattern.predicates.SimplePredicate;
import com.gtl.enhancedcore.common.detection.DeskGeometry;
import com.gtl.enhancedcore.common.machine.hatch.ThreadHatchMachine;
import com.gtl.enhancedcore.common.recipe.iv.IvBufferRegistry;
import com.gtl.enhancedcore.mixin.performance.TerminalBuildPatternAccessor;
import com.lowdragmc.lowdraglib.utils.BlockInfo;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.registries.ForgeRegistries;
import org.gtlcore.gtlcore.common.item.UltimateTerminalBehavior.AutoBuildSetting;
import org.gtlcore.gtlcore.utils.DirectionalBlockStates;

import java.util.*;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import static com.gtl.enhancedcore.common.builddesk.DeskPage.tr;

final class HatchCatalog {
    static final String[] GROUPS={"power","logistics","patterns","control","special"};
    static final Pattern AMPS=Pattern.compile("(?:^|_)([0-9]+)a(?:_|$)");
    private final DeskGeometry geo;
    private final AutoBuildSetting setting;
    final Map<Block,String> types=new LinkedHashMap<>();
    final IdentityHashMap<TraceabilityPredicate,Options> options=new IdentityHashMap<>();
    final IdentityHashMap<SimplePredicate,BlockInfo[]> candidates=new IdentityHashMap<>();
    record Options(Map<Block,List<SimplePredicate>> ports,Map<Block,List<SimplePredicate>> bodies,BlockState body,List<BlockState> bodyChoices) {}

    HatchCatalog(DeskGeometry geo,AutoBuildSetting setting) { this.geo=geo; this.setting=setting; }
    static String id(Block b) { return String.valueOf(ForgeRegistries.BLOCKS.getKey(b)); }
    static boolean retired(Block b) {
        return com.gtl.enhancedcore.common.registration.RetiredMachines.hidden(id(b));
    }
    static Block current(Block b) {
        if (!retired(b)) return b;
        var equivalent=com.gtl.enhancedcore.common.registration.GridEnergyHatches.replacement(id(b));
        if (equivalent==null) return null;
        var candidate=ForgeRegistries.BLOCKS.getValue(equivalent);
        return candidate!=null && !retired(candidate)?candidate:null;
    }
    static boolean thread(Block b) { return ThreadHatchMachine.THREAD_HATCH.isApplicable(b); }
    static boolean isolated(Block b) { return IvBufferRegistry.contains(ForgeRegistries.BLOCKS.getKey(b)); }
    private String category(Block b) {
        int mask=geo.roles(b);
        var path=id(b);
        if (isolated(b) || path.contains("pattern") || path.contains("mirror")) return GROUPS[2];
        if (thread(b) || path.contains("circuit_encoder") || (mask & ((1<<4)|(1<<9)|(1<<10)))!=0) return GROUPS[3];
        if ((mask & 0x1e0)!=0) return GROUPS[0];
        if ((mask & 15)!=0) return GROUPS[1];
        return GROUPS[4];
    }
    static Component variant(Block b) {
        int slot=AdaptivePlacement.slot(b);
        if (slot>=0) return tr("adaptive",slot+1);
        if (!(b instanceof IMachineBlock m)) return Component.empty();
        var amps=AMPS.matcher(id(b));
        String suffix=amps.find()?amps.group(1)+" A":"";
        if (suffix.isEmpty() && id(b).matches("gtceu:[a-z]+_energy_(input|output)_hatch")) suffix="2 A";
        return Component.literal(AdaptivePlacement.tierName(m.getDefinition().getTier())+" "+suffix);
    }
    Options get(TraceabilityPredicate t) {
        return options.computeIfAbsent(t,trace->{
            var ports=new LinkedHashMap<Block,List<SimplePredicate>>();
            var bodies=new LinkedHashMap<Block,List<SimplePredicate>>();
            var choices=new ArrayList<BlockState>();
            for (var rule:Stream.concat(trace.limited.stream(),trace.common.stream()).toList()) {
                if (rule.candidates==null) continue;
                var infos=candidates.computeIfAbsent(rule,k->k.candidates.get());
                if (infos==null) continue;
                boolean hasBody=false;
                for (var info:infos) {
                    if (info==null || info.getBlockState().isAir()) continue;
                    Block block=info.getBlockState().getBlock();
                    if (!(block.asItem() instanceof BlockItem bi) || bi.getBlock()!=block) continue;
                    if (block instanceof IMachineBlock machine) {
                        if (machine.getDefinition() instanceof MultiblockMachineDefinition) continue;
                        var rules=ports.computeIfAbsent(block,k->new ArrayList<>());
                        if (!rules.contains(rule)) rules.add(rule);
                        if (!retired(block)) types.computeIfAbsent(block,this::category);
                    } else {
                        if (retired(block)) continue;
                        var rules=bodies.computeIfAbsent(block,k->new ArrayList<>());
                        if (!rules.contains(rule)) rules.add(rule);
                        hasBody=true;
                    }
                }
                if (!hasBody) continue;
                for (var item:setting.apply(infos)) {
                    if (!(item.getItem() instanceof BlockItem b) || !bodies.containsKey(b.getBlock()) || rule.nbtParser!=null
                            || item.hasTag() && !(b.getBlock() instanceof com.gregtechceu.gtceu.common.block.LampBlock)) continue;
                    var candidate=b.getBlock().defaultBlockState();
                    for (var info:infos) if (info!=null && info.getBlockState().is(b.getBlock())
                            && (TerminalBuildPatternAccessor.enhanced$exact(info)
                            || b.getBlock() instanceof com.gregtechceu.gtceu.common.block.LampBlock))
                        candidate=DirectionalBlockStates.toActualState(info.getBlockState(),geo.front);
                    if (candidate.hasBlockEntity() || !candidate.getFluidState().isEmpty()) continue;
                    if (!choices.contains(candidate)) choices.add(candidate);
                    break;
                }
            }
            // Only one configured material per native predicate. Different coil tiers from the
            // same rule must not be introduced just to satisfy a count. Preserve order.
            return new Options(ports,bodies,choices.isEmpty()?null:choices.getFirst(),List.copyOf(choices));
        });
    }
}
