package com.gtl.enhancedcore.common.structure;
import com.gregtechceu.gtceu.api.machine.MultiblockMachineDefinition;
import com.gregtechceu.gtceu.api.machine.multiblock.PartAbility;
import com.gregtechceu.gtceu.api.pattern.*;
import com.gregtechceu.gtceu.api.pattern.predicates.SimplePredicate;
import com.gregtechceu.gtceu.api.registry.GTRegistries;
import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.common.acv.Acv1Coils;
import com.gtl.enhancedcore.mixin.gtceu.BlockPatternAccessor;
import com.google.gson.JsonObject;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraftforge.registries.ForgeRegistries;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Stream;
/** Compatibility for this exact ADD compact predecessor only. Never use another controller's predicate. */
public final class Acv1Pattern{
 static Block block(String id){var k=new ResourceLocation(id);if(!ForgeRegistries.BLOCKS.containsKey(k))throw new IllegalStateException("Missing ACV-1 "+id);return ForgeRegistries.BLOCKS.getValue(k);}
 static Stream<SimplePredicate> simple(TraceabilityPredicate p){return Stream.concat(p.common.stream(),p.limited.stream()).distinct();}
 static Set<String> ids(SimplePredicate p){var result=new HashSet<String>();if(p.candidates!=null){var info=p.candidates.get();if(info!=null)for(var i:info)if(i!=null)result.add(String.valueOf(ForgeRegistries.BLOCKS.getKey(i.getBlockState().getBlock())));}return result;}
 static boolean ability(TraceabilityPredicate p,String id){return simple(p).anyMatch(v->ids(v).contains(id));}
 public static BlockPattern compact(BlockPattern original,JsonObject spec,Function<JsonObject,TraceabilityPredicate> literal){
  for(var n:original.aisleRepetitions)if(n[0]!=1||n[1]!=1)throw new IllegalStateException("ACV compact source is repeatable");
  var all=Collections.newSetFromMap(new IdentityHashMap<TraceabilityPredicate,Boolean>());var grid=((BlockPatternAccessor)(Object)original).gtlEnhancedcore$getBlockMatches();
  for(var aisle:grid)for(var row:aisle)for(var p:row)all.add(p);
  var d=(MultiblockMachineDefinition)GTRegistries.MACHINES.get(Acv1Coils.ID);if(d==null)throw new IllegalStateException("ACV controller registry changed");
  String shell="gtlcore:oxidation_resistant_hastelloy_n_mechanical_casing";
  var suitable=all.stream().filter(p->ability(p,"gtceu:iv_input_bus")&&ability(p,"gtceu:iv_output_bus")&&ability(p,"gtceu:iv_energy_input_hatch")).toList();
  var exact=suitable.stream().filter(p->simple(p).anyMatch(v->ids(v).equals(Set.of(shell)))).toList();
  if(!exact.isEmpty())suitable=exact;
  if(suitable.size()!=1){
    // Fail closed on an unknown runtime layout instead of replacing a different machine's rule.
    throw new IllegalStateException("ACV compact predecessor: unique native ability predicate not located; found "+suitable.size()+" "+all.stream().map(p->simple(p).map(v->ids(v).stream().limit(5).toList()).toList()).toList());}
  var old=suitable.get(0);var hatch=new TraceabilityPredicate(old);boolean wanted=simple(old).anyMatch(v->ids(v).equals(Set.of(shell)));
  if(!wanted){
    var fixed=simple(old).filter(v->{var cs=ids(v);return cs.size()==1&&cs.stream().allMatch(k->k.endsWith("_casing")||k.endsWith("_casing_block"));}).toList();
    if(fixed.size()!=1)throw new IllegalStateException("ACV compact source shell ambiguous "+fixed.size());
    var prev=fixed.get(0);
    if(prev.minCount>0)throw new IllegalStateException("ACV compact counted shell changed");
    hatch.common.remove(prev);hatch.limited.remove(prev);hatch=hatch.or(Predicates.blocks(block(shell)));
  }
  GTLEnhancedcore.LOGGER.info("ACV-1: compact native predicate rebound; input/outputs/energy/added ADD capabilities retained; original C exact={}, predicates={}",wanted,simple(hatch).map(v->Map.of("ids",ids(v).stream().limit(4).toList(),"min",v.minCount,"max",v.maxCount)).toList());
  var b=StructurePatterns.start("/data/gtl_enhancedcore/structures/gtl/arcane_cache_vault.pattern.gz");
  for(var entry:spec.getAsJsonObject("bindings").entrySet()){char k=entry.getKey().charAt(0);var bind=entry.getValue().getAsJsonObject();
    var p=switch(k){case ' '->Predicates.any();case 'A'->Predicates.air();case '@'->Predicates.controller(Predicates.blocks(d.get()));case '#'->hatch;case 'T'->Acv1Coils.make();
       case 'S','D'->Predicates.blocks(block(bind.get("block").getAsString()));default->literal.apply(bind);};
    b.where(k,p);}
  return b.build();}
}