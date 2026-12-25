package com.gtl.enhancedcore.common.detection;
import static com.gtl.enhancedcore.common.detection.CensusRoles.*;
import com.gregtechceu.gtceu.api.pattern.TraceabilityPredicate;
import com.gregtechceu.gtceu.api.pattern.predicates.SimplePredicate;
import java.util.*;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.*;
import net.minecraft.world.level.block.Block;
import org.gtlcore.gtlcore.network.GTLNetworkHandler;
import org.gtlcore.gtlcore.network.packet.SStructureDetectHighlight;

final class CensusReport{
 final TerminalCensus.Job j;
 final LinkedHashSet<BlockPos> highlights=new LinkedHashSet<>(),reserved=new LinkedHashSet<>();
 final IdentityHashMap<SimplePredicate,Integer> spent=new IdentityHashMap<>();
 final ArrayList<Component> limits=new ArrayList<>(),blocks=new ArrayList<>();
 CensusReport(TerminalCensus.Job j){this.j=j;}
 void line(Component c){j.p.sendSystemMessage(c);}
 Component pos(BlockPos p){return Component.literal("["+p.getX()+", "+p.getY()+", "+p.getZ()+"]");}
 Component positions(List<BlockPos> ps){return join(ps.stream().limit(3).map(this::pos).toList()," · ");}
 void note(BlockPos p){if(p!=null&&highlights.size()<4)highlights.add(p);}
 void send(boolean formed){
  boolean expansion=j.tier!=null&&j.tier.expansion();
  line(tr("title",j.c.self().getBlockState().getBlock().getName(),tr(expansion?"tier_expansion":formed?"formed":"unformed")).withStyle(formed||expansion?ChatFormatting.GREEN:ChatFormatting.GOLD));
  if(j.tier!=null)line(tr("tier_scope",j.tier.active(),j.tier.unlocked(),j.tier.lastStage()).withStyle(ChatFormatting.AQUA));
  if(expansion)line(tr("tier_expansion_note").withStyle(ChatFormatting.GRAY));
  if(!formed&&(j.tier!=null||j.expectedCells>16384))line(tr("checked_cells",j.checked,j.blocked+j.occupied.n,j.unknown).withStyle(ChatFormatting.GRAY));
  if(j.variable&&!formed&&j.tier==null)line(tr("length",j.repShown).withStyle(ChatFormatting.GRAY));
  List<Component> all=new ArrayList<>();j.fitted.entrySet().stream().sorted(Map.Entry.comparingByKey()).forEach(e->all.add(tr("number",byMask(e.getKey(),false),e.getValue())));
  if(j.encoders>0)all.add(tr("number",tr("encoder_installed"),j.encoders));
  if(j.unclassified>0)all.add(tr("number",tr("other"),j.unclassified));
  // Every physical port counted once, even when it declares several abilities.
  line(tr("installed",all.isEmpty()?tr("none"):join(all," · ")).withStyle(ChatFormatting.AQUA));
  if(formed){line(tr("complete").withStyle(ChatFormatting.GREEN));return;}
  if(j.unknown>0||j.rulesFailed>0){
   line(tr("incomplete",j.unknown,j.rulesFailed).withStyle(ChatFormatting.YELLOW));
   if(j.unloaded!=null)line(tr("unknown_at",pos(j.unloaded)).withStyle(ChatFormatting.GRAY));
  }else{
   for(var r:j.totals.values()){
    int count=j.scratch.getGlobalCount().getOrDefault(r.r,0);
    if(r.r.minCount>count)limit(new TerminalCensus.Def(r.r,count,r.r.minCount,-1,false,r.sites,r.installed));
    else if(r.r.maxCount>=0&&count>r.r.maxCount)limit(new TerminalCensus.Def(r.r,count,r.r.maxCount,-1,true,r.sites,r.installed));
   }
   for(var l:j.layerIssues)limit(l);
  }
  j.wrong.forEach((k,v)->{
   Component need=expected(k.trace());
   Component row;
   if(sameType(k.trace(),k.actual())){
    var state=v.firstState;Component facing=tr("state_generic");
    for(var prop:state.getProperties())if(prop instanceof net.minecraft.world.level.block.state.properties.DirectionProperty d && prop.getName().equals("facing")){
     facing=tr("state_facing",tr("facing_"+state.getValue(d).getName()));break;
    }
    row=tr("same_type",k.actual().getName(),facing,v.n,positions(v.pp));
   }else row=tr("wrong",need,k.actual().getName(),v.n,positions(v.pp));
   blocks.add(row);
   if(highlights.isEmpty())note(v.pp.get(0));
  });
  if(j.occupied.n!=0){blocks.add(0,tr("occupied",j.occupied.n,positions(j.occupied.pp)).withStyle(ChatFormatting.RED));note(j.occupied.pp.get(0));}
  group(limits);group(blocks);
  if(!limits.isEmpty()&&!blocks.isEmpty())line(tr("overlap").withStyle(ChatFormatting.GRAY));
  int omitted=(j.unlisted>0?j.unlisted:0);if(omitted>0||j.hiddenLayer>0)line(tr("omitted",omitted,j.hiddenLayer).withStyle(ChatFormatting.GRAY));
  if(limits.isEmpty()&&blocks.isEmpty()&&j.unknown==0&&j.rulesFailed==0)line(tr(expansion?"tier_expansion_ready":"no_simple_error").withStyle(ChatFormatting.YELLOW));
  if(!highlights.isEmpty()){
   long until=System.currentTimeMillis()+15000;
   // GTLCore's highlight packet is single-position; send one reliably actionable marker.
   var first=highlights.iterator().next();GTLNetworkHandler.INSTANCE.sendTo(new SStructureDetectHighlight(first,j.level.dimension(),until),j.p);
   line(tr("marked",pos(first)).withStyle(ChatFormatting.GRAY));
  }
 }
 void group(List<Component> rows){
  int visible=Math.min(4,rows.size());for(int i=0;i<visible;i++)line(rows.get(i));
  for(int i=visible;i<rows.size();i+=10){int end=Math.min(i+10,rows.size());Component details=join(rows.subList(i,end),"\n");line(tr("more",end-i).withStyle(s->s.withColor(ChatFormatting.GRAY).withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT,details))));}
 }
 boolean sameType(TraceabilityPredicate trace,Block actual){
  for(var arr:List.of(trace.common,trace.limited))for(var r:arr){var name=j.roles.label(r);if(name.blocks().contains(actual)||name.port()&&(j.roles.roles(actual)&name.roles())!=0)return true;}
  return false;
 }
 Component expected(TraceabilityPredicate trc){
  LinkedHashSet<Block> refill=new LinkedHashSet<>();int masks=0;boolean enc=false,opaque=false;int n=0;
  for(var arr:List.of(trc.common,trc.limited))for(var r:arr){
   var l=j.roles.label(r);n++;
   if(l.encoderOnly()){enc=true;continue;}
   if(l.port()){masks|=l.roles();continue;}
   if(r==SimplePredicate.AIR)return tr("clearance");
   if(l.blocks().isEmpty())opaque=true;
   else {for(Block b:l.blocks())if(j.roles.roles(b)==0)refill.add(b);masks|=l.roles();}
  }
  if(!refill.isEmpty()&&masks!=0)return tr("refill",refill.iterator().next().getName());
  if(masks!=0)return byMask(masks,true);
  if(refill.size()==1&&!opaque)return refill.iterator().next().getName();
  if(!refill.isEmpty())return tr("one_of",join(refill.stream().limit(2).map(Block::getName).toList()," / "));
  return enc&&n==1?tr("encoding_only"):tr("rule");
 }
 void limit(TerminalCensus.Def d){
  Component desc=j.roles.label(d.r()).display();
  MutableComponent name=d.layer()<0?desc.copy():tr("layer",d.layer()+1,desc);
  MutableComponent row=tr(d.excess()?"excess":"lack",name,d.count(),d.limit(),Math.abs(d.limit()-d.count())).withStyle(ChatFormatting.YELLOW);
  if(d.excess()){if(!d.installed().isEmpty()){row.append(tr("inspect_at",positions(d.installed())));note(d.installed().get(0));}}
  else{
   TerminalCensus.Site best=null;
   for(int a=0;a<2&&best==null;a++)for(var s:d.places()){
    if(reserved.contains(s.pos())||s.vacant()!=(a==0))continue;
    boolean enough=true;for(SimplePredicate q:s.displaced())if(q.minLayerCount>0||j.scratch.getGlobalCount().getOrDefault(q,0)-spent.getOrDefault(q,0)<=q.minCount){enough=false;break;}
    if(enough){best=s;break;}
   }
   if(best!=null){
    reserved.add(best.pos());for(var q:best.displaced())spent.merge(q,1,Integer::sum);
    row.append(tr(best.vacant()?"place_at":"replace_at",pos(best.pos())).withStyle(ChatFormatting.GRAY));note(best.pos());
   }else row.append(tr("check_slots").withStyle(ChatFormatting.GRAY));
  }
  limits.add(row);
 }
}
