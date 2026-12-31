package com.gtl.enhancedcore.client.preview;
import appeng.api.stacks.*;
import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability;
import com.gregtechceu.gtceu.api.machine.multiblock.PartAbility;
import com.gregtechceu.gtceu.api.pattern.TraceabilityPredicate;
import com.gregtechceu.gtceu.api.pattern.predicates.SimplePredicate;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gtl.enhancedcore.common.structure.FusionSeriesPattern;
import java.util.*;
import java.util.function.Predicate;
import java.util.stream.Stream;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.*;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.level.block.Block;
/** A sample socket layout is not a bill. Resolve only legal, readable, interchangeable cells.
 * Rows for opaque/custom instruments, modules and unrecognized native variants are never guessed. */
public final class StructureMaterialPlan {
 private StructureMaterialPlan(){}
 private static RecipeManager lastManager;
 private static Set<Item> made=Set.of();
 private static Map<AEItemKey,Boolean> part=new HashMap<>();
 private static boolean isPart(AEItemKey k) {
   return part.computeIfAbsent(k,v->{if(!(v.getItem() instanceof com.gregtechceu.gtceu.api.item.MetaMachineItem mi))return false;
    var def=mi.getDefinition();if(def==null||def instanceof com.gregtechceu.gtceu.api.machine.MultiblockMachineDefinition)return false;
    var h=def.getBlockEntityType().create(BlockPos.ZERO,def.defaultBlockState());
    return h instanceof com.gregtechceu.gtceu.api.machine.IMachineBlockEntity a && a.getMetaMachine() instanceof com.gregtechceu.gtceu.api.machine.multiblock.part.MultiblockPartMachine;});
 }
 private static void recipes() {
   var level=Minecraft.getInstance().level;if(level==null)return;var mgr=level.getRecipeManager();if(mgr==lastManager)return;
   Set<Item> outputs=Collections.newSetFromMap(new IdentityHashMap<>());
   for(var r:mgr.getRecipes()){
    if(r instanceof GTRecipe gt){for(var c:gt.getOutputContents(ItemRecipeCapability.CAP)) for(var s:ItemRecipeCapability.CAP.of(c.content).getItems())if(!s.isEmpty())outputs.add(s.getItem());}
    else {try{var s=r.getResultItem(level.registryAccess());if(!s.isEmpty())outputs.add(s.getItem());}catch(IllegalArgumentException|UnsupportedOperationException ignored){}}
   }
   made=outputs;lastManager=mgr;part.clear();
 }
 public static void clear(){lastManager=null;made=Set.of();part.clear();}
 public record Note(int sockets,int minimum,boolean mandatory,boolean obtainable){}
 public record Plan(List<List<GenericStack>> rows,Set<AEItemKey> required,Map<AEItemKey,Note> notes){}
 static final class Spec {
   final Map<AEItemKey,List<SimplePredicate>> map=new HashMap<>(); final Map<SimplePredicate,List<AEItemKey>> choices=new IdentityHashMap<>();
   AEItemKey fill; boolean layered,opaque;
   List<SimplePredicate> rulesFor(AEItemKey k){var src=map.get(k);if(src!=null&&!src.isEmpty())return src;
    // Candidates may advertise an item capability tag while the preview stores the untagged
    // default block item. These predicates match a placed block, not a carried stack's FE tag.
    var matches=new ArrayList<SimplePredicate>();for(var e:map.entrySet())if(e.getKey().getItem()==k.getItem())for(var r:e.getValue())if(!matches.contains(r))matches.add(r);
    if(!matches.isEmpty()||!(k.getItem() instanceof BlockItem bi))return matches;
    // The display may choose a different amperage (even a different addon) than the examples
    // exposed by the same rule. Match an unambiguous native capability instead of its name.
    for(var ability:List.of(PartAbility.INPUT_LASER,PartAbility.OUTPUT_LASER,PartAbility.INPUT_ENERGY,PartAbility.OUTPUT_ENERGY,PartAbility.MUFFLER,PartAbility.MAINTENANCE,PartAbility.IMPORT_FLUIDS,PartAbility.EXPORT_FLUIDS,PartAbility.IMPORT_ITEMS,PartAbility.EXPORT_ITEMS,PartAbility.DATA_ACCESS,PartAbility.PARALLEL_HATCH)){
      if(!ability.isApplicable(bi.getBlock()))continue;
      for(var e:choices.entrySet()){var ids=e.getValue();if(ids.isEmpty())continue;boolean homogeneous=ids.stream().allMatch(ak->ak.getItem() instanceof BlockItem bj&&ability.isApplicable(bj.getBlock()));if(homogeneous&&!matches.contains(e.getKey()))matches.add(e.getKey());}
      if(!matches.isEmpty())return matches;
    }return matches;}
   Spec(TraceabilityPredicate p){var common=new LinkedHashSet<>(p.common);common.addAll(p.limited);
    for(var s:common){if(s==null||s.candidates==null){opaque=true;continue;}var infos=s.candidates.get();
     var cs=infos==null?List.<AEItemKey>of():Arrays.stream(infos).filter(Objects::nonNull).map(info->info.getBlockState().getBlock().asItem()).filter(it->it!=Items.AIR).map(AEItemKey::of).distinct().toList();choices.put(s,cs);
     if(cs.isEmpty()){opaque=true;continue;} for(var k:cs){map.computeIfAbsent(k,ignored->new ArrayList<>()).add(s);
      if(!isPart(k)&&cs.size()==1 && k.getItem() instanceof BlockItem && s.maxCount<0 && s.maxLayerCount<0){if(fill==null||fill.equals(k))fill=k;else opaque=true;}
     } if(s.minLayerCount>0||s.maxLayerCount>=0)layered=true;
    }}
 }
 private static int rank(AEItemKey v){var path=v.getId().getPath();int tier=16;for(int i=0;i<GTValues.VN.length;i++)if(path.startsWith(GTValues.VN[i].toLowerCase(Locale.ROOT)+"_")){tier=i;break;}
   return (!made.contains(v.getItem())?100000:0)+(path.contains("creative")?40000:0)+(!v.getId().getNamespace().equals("gtceu")?1000:0)+tier*8+(path.matches(".*_[0-9]+a(_.*)?")?2:0);
 }
 private static AEItemKey representative(List<AEItemKey> choices,AEItemKey old,Predicate<AEItemKey> eligible){
   return choices.stream().filter(StructureMaterialPlan::isPart).filter(eligible).filter(v->made.contains(v.getItem())).min(Comparator.comparingInt(StructureMaterialPlan::rank).thenComparing(v->v.getId().toString())).orElse(old);
 }
 public static Plan resolve(PreviewMaterialAccess p,List<List<GenericStack>> raw,Map<BlockPos,AEItemKey> edits,Predicate<BlockPos> visible,int stage,String id){
   recipes();var notes=new HashMap<AEItemKey,Note>();var req=new HashSet<AEItemKey>();if(raw.isEmpty())return new Plan(raw,req,notes);
   var free=new HashMap<AEItemKey,Long>();for(var row:raw)if(!row.isEmpty()&&row.getFirst().what() instanceof AEItemKey k)free.merge(k,row.getFirst().amount(),Long::sum);
   record Kind(Spec spec,AEItemKey old,boolean explicit){};var cells=new LinkedHashMap<Kind,Integer>();var specs=new IdentityHashMap<TraceabilityPredicate,Spec>();
   for(var e:p.enhanced$materials().entrySet()){
    BlockPos pos=e.getKey();AEItemKey k=edits.getOrDefault(pos,e.getValue());if(k==null||!isPart(k)||!free.containsKey(k)||!visible.test(pos))continue;
    var pred=p.enhanced$predicates().get(pos);if(pred==null||pred.isController||pred.isAny()||pred.isAir())continue;
    var spec=specs.computeIfAbsent(pred,Spec::new);cells.merge(new Kind(spec,k,edits.containsKey(pos) && !edits.get(pos).equals(e.getValue())),1,Integer::sum);
   }
   var paid=new IdentityHashMap<SimplePredicate,Integer>();var subtract=new LinkedHashMap<AEItemKey,Long>();var add=new LinkedHashMap<AEItemKey,Long>();
   Set<Block> energy=Set.of();boolean frs=id.equals("gtl_enhancedcore:fusion_reactor_series");if(frs){
    int tier=GTValues.LuV+Math.min(5,Math.max(1,stage))-1;
    energy=Set.copyOf(PartAbility.INPUT_ENERGY.getBlockRange(tier,FusionSeriesPattern.maxInputTier(tier)));
   }
   var allowEnergy=energy;
   for(var entry:cells.entrySet()){Kind k=entry.getKey();AEItemKey old=k.old;var spec=k.spec;int n=entry.getValue();long available=free.getOrDefault(old,0L);if(available<n)continue;free.put(old,available-n);
    List<SimplePredicate> rules=spec.rulesFor(old); boolean ordinaryEnergy=frs && old.getItem() instanceof BlockItem eib && PartAbility.INPUT_ENERGY.isApplicable(eib.getBlock());
    if(rules.isEmpty() && ordinaryEnergy && spec.fill!=null){ // FRS E is explicitly shell | one required member of the tiered energy range.
      var adjusted=spec.choices.keySet().stream().filter(sp->sp.minCount==1 && sp.previewCount==16).toList();if(adjusted.size()==1)rules=adjusted;
    }
    if(rules.isEmpty()){req.add(old);continue;}
    if(k.explicit||spec.layered||spec.opaque||rules.size()!=1){req.add(old);continue;}
    var rule=rules.getFirst();boolean exclusive=spec.fill==null;
    int needed=exclusive?n:Math.min(n,Math.max(0,Math.max(0,rule.minCount)-paid.getOrDefault(rule,0)));
    paid.merge(rule,needed,Integer::sum);List<AEItemKey> options=spec.choices.get(rule);
    boolean isEnergy=old.getItem() instanceof BlockItem bi && PartAbility.INPUT_ENERGY.isApplicable(bi.getBlock());
    Predicate<AEItemKey> eligibility=v->!frs||!isEnergy||(v.getItem() instanceof BlockItem bi && allowEnergy.contains(bi.getBlock()));
    if(ordinaryEnergy)options=allowEnergy.stream().map(b->AEItemKey.of(b.asItem())).toList();
    AEItemKey chosen=representative(options,old,eligibility);
    if(!eligibility.test(chosen)){req.add(old);continue;}
    if(needed>0 && made.contains(chosen.getItem()))req.add(chosen);int fill=n-needed;
    if(needed>0)notes.merge(chosen,new Note(n,needed,exclusive,made.contains(chosen.getItem())),(a,b)->new Note(a.sockets+b.sockets,a.minimum+b.minimum,a.mandatory&&b.mandatory,a.obtainable&&b.obtainable));
    if(fill>0)notes.merge(spec.fill,new Note(fill,0,false,true),(a,b)-> new Note(a.sockets+b.sockets,0,false,true));
    if(fill==0&&chosen.equals(old))continue;
    subtract.merge(old,(long)n,Long::sum);if(needed>0)add.merge(chosen,(long)needed,Long::sum);if(fill>0)add.merge(spec.fill,(long)fill,Long::sum);
   }
   if(subtract.isEmpty())return new Plan(raw,req,notes); List<List<GenericStack>> out=new ArrayList<>();
   for(var row:raw){if(row.isEmpty()||!(row.getFirst().what() instanceof AEItemKey k)||!subtract.containsKey(k)&&!add.containsKey(k)){out.add(row);continue;}
    long amount=row.getFirst().amount();long minus=Math.min(amount,subtract.getOrDefault(k,0L)); if(minus>0)subtract.compute(k,(v,val)->val-minus);
    long plus=add.getOrDefault(k,0L);add.remove(k);long amount2=amount-minus+plus;
    if(amount2>0){final long count=amount2;out.add(row.stream().map(v->new GenericStack(v.what(),count)).toList());}
   }
   add.forEach((key,n)->{if(n>0)out.add(List.of(new GenericStack(key,n)));});
   return new Plan(List.copyOf(out),Set.copyOf(req),Map.copyOf(notes));
 }
}
