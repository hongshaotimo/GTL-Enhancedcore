package com.gtl.enhancedcore.common.detection;
import static com.gregtechceu.gtceu.api.machine.multiblock.PartAbility.*;
import com.gregtechceu.gtceu.api.machine.multiblock.PartAbility;
import com.gregtechceu.gtceu.api.pattern.predicates.SimplePredicate;
import com.lowdragmc.lowdraglib.utils.BlockInfo;
import java.util.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.level.block.Block;

// Presentation only; membership here never makes a block valid for a predicate.
final class CensusRoles {
 static final String PREFIX="gtl_enhancedcore.terminal_census.";
 static MutableComponent tr(String k,Object...v){return Component.translatable(PREFIX+k,v);}
 static final String[] KEYS={"in_item","in_fluid","out_item","out_fluid","maintenance","energy","dynamo","laser","laser_out","muffler","parallel","data","computation","rotor","special"};
 static final PartAbility[][] TABLE={{IMPORT_ITEMS,STEAM_IMPORT_ITEMS},{IMPORT_FLUIDS,IMPORT_FLUIDS_1X,IMPORT_FLUIDS_4X,IMPORT_FLUIDS_9X,PUMP_FLUID_HATCH},{EXPORT_ITEMS,STEAM_EXPORT_ITEMS},{EXPORT_FLUIDS,EXPORT_FLUIDS_1X,EXPORT_FLUIDS_4X,EXPORT_FLUIDS_9X},{MAINTENANCE},{INPUT_ENERGY,SUBSTATION_INPUT_ENERGY},{OUTPUT_ENERGY,SUBSTATION_OUTPUT_ENERGY},{INPUT_LASER},{OUTPUT_LASER},{MUFFLER},{PARALLEL_HATCH},{DATA_ACCESS,OPTICAL_DATA_RECEPTION,OPTICAL_DATA_TRANSMISSION,OBJECT_HOLDER},{COMPUTATION_DATA_RECEPTION,COMPUTATION_DATA_TRANSMISSION},{ROTOR_HOLDER},{TANK_VALVE,PASSTHROUGH_HATCH,HPCA_COMPONENT,INPUT_KINETIC,OUTPUT_KINETIC,STEAM}};
 final IdentityHashMap<Block,Integer> blockRoles=new IdentityHashMap<>();
 final IdentityHashMap<SimplePredicate,Label> rules=new IdentityHashMap<>();
 int roles(Block b){return blockRoles.computeIfAbsent(b,k->{int m=0;for(int i=0;i<TABLE.length;i++)for(PartAbility a:TABLE[i])if(a.isApplicable(k)){m|=1<<i;break;}return m;});}
 boolean encoder(Block b){return BuiltInRegistries.BLOCK.getKey(b).toString().equals("gtl_enhancedcore:circuit_encoder_hatch");}
 static Component byMask(int mask,boolean or){List<Component> items=new ArrayList<>();for(int i=0;i<KEYS.length;i++)if((mask&(1<<i))!=0)items.add(tr(KEYS[i]));return join(items,or?" / ":" + ");}
 static MutableComponent join(Collection<? extends Component> items,String sep){MutableComponent c=Component.empty();boolean first=true;for(Component i:items){if(!first)c.append(sep);c.append(i);first=false;}return c;}
 record Label(int roles,Set<Block> blocks,boolean encoderOnly,boolean mixed) {
  boolean port(){return roles!=0&&!mixed;}
  Component display(){
   if(encoderOnly)return tr("encoding_only");
   if(port())return byMask(roles,true);
   if(blocks.size()==1)return blocks.iterator().next().getName();
   if(!blocks.isEmpty()){List<Component> names=new ArrayList<>();for(Block b:blocks){names.add(b.getName());if(names.size()==2)break;}return tr("one_of",join(names," / "));}
   return tr("rule");
  }
 }
 Label label(SimplePredicate p){return rules.computeIfAbsent(p,v->{
  int all=0,overlap=-1;boolean ordinary=false,enc=false,remaining=false;Set<Block> examples=new LinkedHashSet<>();
  if(v.candidates!=null){BlockInfo[] arr=v.candidates.get();if(arr!=null)for(BlockInfo info:arr){if(info==null)continue;Block b=info.getBlockState().getBlock();if(encoder(b)){enc=true;continue;}remaining=true;int m=roles(b);all|=m;overlap&=m;ordinary|=m==0;if(examples.size()<3)examples.add(b);}}
  return new Label(overlap>0?overlap:all,examples,enc&&!remaining,ordinary);
 });}
}
