package com.gtl.enhancedcore.common.detection;
import static com.gtl.enhancedcore.common.detection.CensusRoles.*;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IMultiController;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IMultiPart;
import com.gregtechceu.gtceu.api.pattern.*;
import com.gregtechceu.gtceu.api.pattern.predicates.SimplePredicate;
import com.gtl.enhancedcore.mixin.performance.TerminalBuildPatternAccessor;
import com.gtl.enhancedcore.mixin.gtlcore.TerminalDismantlePatternAccessor;
import java.util.*;
import net.minecraft.ChatFormatting;
import net.minecraft.core.*;
import net.minecraft.network.chat.*;
import net.minecraft.server.level.*;
import net.minecraft.world.level.block.Block;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.gtlcore.gtlcore.api.pattern.*;
import org.gtlcore.gtlcore.network.GTLNetworkHandler;
import org.gtlcore.gtlcore.network.packet.SStructureDetectHighlight;

@Mod.EventBusSubscriber(modid="gtl_enhancedcore")
public final class TerminalCensus {
 static final ArrayDeque<Job> jobs=new ArrayDeque<>();
 static final org.slf4j.Logger LOG=com.mojang.logging.LogUtils.getLogger();
 static final int MAX_JOBS=8;
 public static void request(ServerPlayer p,IMultiController c,int rep){
  if(!p.server.isSameThread()){p.server.execute(()->request(p,c,rep));return;}
  for(Job j:jobs)if(j.p==p){p.sendSystemMessage(tr("busy"));return;}
  if(jobs.size()>=MAX_JOBS){p.sendSystemMessage(tr("full"));return;}
  jobs.addLast(new Job(p,c,rep));
 }
 @SubscribeEvent public static void tick(TickEvent.ServerTickEvent e){
  if(e.phase!=TickEvent.Phase.END||jobs.isEmpty())return;
  long end=System.nanoTime()+2_000_000L;
  int n=jobs.size();
  while(n-->0&&!jobs.isEmpty()&&System.nanoTime()<end){
   Job j=jobs.removeFirst();
   try{if(!j.step(Math.min(end,System.nanoTime()+1_000_000L)))jobs.addLast(j);}
   catch(RuntimeException ex){LOG.warn("Ultimate terminal census could not evaluate pattern at {}",j.origin,ex);j.p.sendSystemMessage(tr("unknown").withStyle(ChatFormatting.YELLOW));}
  }
 }
 @SubscribeEvent public static void stopped(ServerStoppedEvent e){jobs.clear();}
 static final class Spots {
  int n; final ArrayList<BlockPos> pp=new ArrayList<>(3);Block first;net.minecraft.world.level.block.state.BlockState firstState;
  void add(BlockPos p,Block b){n++;if(pp.size()<3&&!pp.contains(p))pp.add(p.immutable());if(first==null)first=b;}
 }
 record Site(BlockPos pos,SimplePredicate[] displaced,int layer,boolean vacant){}
 static final class Rule {
  final SimplePredicate r; final ArrayList<Site> sites=new ArrayList<>();final ArrayList<BlockPos> installed=new ArrayList<>();
  int seen; Rule(SimplePredicate r){this.r=r;}
  void addSite(Site s){
   if(sites.size()<16){sites.add(s);return;}
   if(s.vacant())for(int k=sites.size()-1;k>=0;k--)if(!sites.get(k).vacant()){sites.set(k,s);return;}
  }
 }
 record Def(SimplePredicate r,int count,int limit,int layer,boolean excess,List<Site> places,List<BlockPos> installed){}
 record DefKey(TraceabilityPredicate trace,Block actual){}
 static final class Job{
  final ServerPlayer p; final IMultiController c; final ServerLevel level; final BlockPos origin; final int repeat;
  final CensusRoles roles=new CensusRoles();
  final LinkedHashMap<SimplePredicate,Rule> totals=new LinkedHashMap<>(),layerRules=new LinkedHashMap<>();
  final ArrayList<Def> layerIssues=new ArrayList<>();int hiddenLayer;
  final LinkedHashMap<DefKey,Spots> wrong=new LinkedHashMap<>();
  final Spots occupied=new Spots();final Map<Integer,Integer> fitted=new LinkedHashMap<>();
  int encoders,unclassified,blocked,unlisted,unknown,rulesFailed;long visited; boolean started,variable,wasFormed;
  int x,y,z,repShown,depth; BlockPos start,dx,dy,dz;Direction front,up; boolean flip;
  TerminalBuildPatternAccessor access;TraceabilityPredicate[][][] grid;int[] order;MultiblockState scratch;
  TraceabilityPredicate[] skipRow; int markSkip=-1; // set only after an entire row was observed to consist of ANY
  BlockPos unloaded;List<IMultiPart> formedParts;int partIndex;
  final long since=System.nanoTime();
  Job(ServerPlayer p,IMultiController c,int rep){this.p=p;this.c=c;this.level=p.serverLevel();origin=c.self().getPos().immutable();repeat=rep;}
  boolean present(BlockPos b){return !level.isOutsideBuildHeight(b)&&level.getChunkSource().getChunkNow(b.getX()>>4,b.getZ()>>4)!=null;}
  boolean valid(){return !p.hasDisconnected()&&!p.isRemoved()&&p.level()==level&&present(origin)&&MetaMachine.getMachine(level,origin)==c.self()&&p.distanceToSqr(origin.getX()+.5,origin.getY()+.5,origin.getZ()+.5)<=64;}
  void setup(){
   front=c.self().getFrontFacing();up=c.self().getUpwardsFacing();flip=c.self().isFlipped();
   if(c.isFormed()){formedParts=c.getParts();wasFormed=true;return;}
   BlockPattern pattern=c.getPattern(); if(pattern==null)throw new IllegalArgumentException("no pattern");
   AdvancedBlockPattern a=pattern instanceof AdvancedBlockPattern ready?ready:AdvancedBlockPattern.getAdvancedBlockPattern(pattern);
   if(a==null)throw new IllegalArgumentException("unreadable geometry");
   access=(TerminalBuildPatternAccessor)a;var geom=(TerminalDismantlePatternAccessor)a;
   grid=geom.enhancedcore$matches();int[] reps=access.enhanced$repetitions(repeat);order=access.enhanced$groups().sliceOrder(reps);
   for(int i=0;i<geom.enhancedcore$repetitions().length;i++){int[] b=geom.enhancedcore$repetitions()[i];if(b[0]!=b[1]){variable=true;repShown=reps[i];}}
   int[] center=geom.enhancedcore$center();depth=access.enhanced$controllerDepth(order);if(depth<0)throw new IllegalArgumentException("no controller in configured layout");
   dx=geom.enhancedcore$offset(1,0,0,front,up,flip);dy=geom.enhancedcore$offset(0,1,0,front,up,flip);dz=geom.enhancedcore$offset(0,0,1,front,up,flip);
   start=offset(origin,-center[0],-center[1],-depth);
   scratch=new MultiblockState(level,origin);access.enhanced$clear(scratch);
   if((long)order.length*grid[0].length*grid[0][0].length>65536)p.sendSystemMessage(tr("scanning").withStyle(ChatFormatting.GRAY));
  }
  BlockPos offset(BlockPos b,int i,int j,int k){return b.offset(dx.getX()*i+dy.getX()*j+dz.getX()*k,dx.getY()*i+dy.getY()*j+dz.getY()*k,dx.getZ()*i+dy.getZ()*j+dz.getZ()*k);}
  boolean step(long end){
   if(!valid()){if(!p.hasDisconnected()&&!p.isRemoved())p.sendSystemMessage(tr("changed"));return true;}
   var lock=c.getPatternLock();if(!lock.tryLock()){if((System.nanoTime()-since)>45_000_000_000L){p.sendSystemMessage(tr("changed"));return true;}return false;}
   try{
    if(!started){setup();started=true;}
    if(c.self().getFrontFacing()!=front||c.self().getUpwardsFacing()!=up||c.self().isFlipped()!=flip){p.sendSystemMessage(tr("changed"));return true;}
    if(c.isFormed()!=wasFormed){if(c.isFormed()){fitted.clear();encoders=0;unclassified=0;formedParts=c.getParts();partIndex=0;wasFormed=true;}else {p.sendSystemMessage(tr("changed"));return true;}}
    if(wasFormed){
     for(int n=0;partIndex<formedParts.size()&&n<160;n++){
      if(n>0&&System.nanoTime()>=end)return false;
      var part=formedParts.get(partIndex++);var m=part.self();if(m!=null&&present(m.getPos()))recordInstalled(m.getBlockState().getBlock(),true);
     }
     if(partIndex==formedParts.size()){report(true);return true;}return false;
    }
    try(var scope=StructureDetectionScope.begin(scratch,repeat)){
     int budget=1400;
     do{
      if(z==order.length){report(false);return true;}
      var row=grid[order[z]][y];
      if(x==0){markSkip=1;if(row==skipRow){visited+=row.length;nextRow();continue;}}
      var trace=row[x];
      if(trace!=null&&!trace.isAny()){markSkip=0;var pos=offset(start,x,y,z);inspect(pos,trace);}
      visited++;if(++x==row.length){if(markSkip==1)skipRow=row;nextRow();}
     }while(--budget>0&&System.nanoTime()<end);
    }
    return false;
   }finally{lock.unlock();}
  }
  void nextRow(){x=0;if(++y!=grid[order[z]].length)return;y=0;for(var l:layerRules.values())checkLayer(l);layerRules.clear();scratch.getLayerCount().clear();z++;}
  void checkLayer(Rule v){var r=v.r;int actual=scratch.getLayerCount().getOrDefault(r,0);int limit=r.minLayerCount>actual?r.minLayerCount:r.maxLayerCount>=0&&actual>r.maxLayerCount?r.maxLayerCount:-1;if(limit<0)return;if(layerIssues.size()>=40){hiddenLayer++;return;}layerIssues.add(new Def(r,actual,limit,z,actual>limit,List.copyOf(v.sites),List.copyOf(v.installed)));}
  boolean readable(BlockPos pos){
   if(!present(pos))return false;int x=pos.getX()&15,z=pos.getZ()&15;
   // Adjacent-face predicates must not read across a missing chunk boundary.
   return (x!=0||present(pos.west()))&&(x!=15||present(pos.east()))&&(z!=0||present(pos.north()))&&(z!=15||present(pos.south()));
  }
  void inspect(BlockPos pos,TraceabilityPredicate trace){
   if(!readable(pos)){unknown++;if(unloaded==null)unloaded=pos;return;}
   var state=level.getBlockState(pos);Block b=state.getBlock();access.enhanced$update(scratch,pos,trace);scratch.setError(null);
   var machine=state.hasBlockEntity()?MetaMachine.getMachine(level,pos):null;
   boolean claimed=machine instanceof IMultiPart mp&&mp.isFormed()&&!mp.canShared()&&!mp.hasController(origin);
   boolean ok;try{ok=!claimed&&trace.test(scratch);}catch(RuntimeException ex){if(rulesFailed++==0)LOG.debug("Uninspectable custom predicate at {}",pos,ex);return;}
   int cats=roles.roles(b);boolean part= cats!=0||machine instanceof IMultiPart;
   if(ok&&part)recordInstalled(b,true);
   if(claimed){occupied.add(pos,b);}else if(!ok){
    blocked++;DefKey key=new DefKey(trace,b);
    var w=wrong.get(key);if(w!=null||wrong.size()<40){if(w==null){w=new Spots();w.firstState=state;wrong.put(key,w);}w.add(pos,b);}else unlisted++;
   }
   if(trace.limited.isEmpty())return;
   // A suggested casing swap must not reduce a native minimum already at its threshold.
   // Limit rule membership is re-read into an isolated probe only for the few sample cells, not into the running native counters.
   Site suggestion=null;
   if(!part&&!pos.equals(origin)){
    boolean needed=false;for(var r:trace.limited)if(r.minCount>0||r.minLayerCount>0){var group=totals.get(r);if(group==null||group.sites.size()<16||state.isAir()&&group.sites.stream().anyMatch(s->!s.vacant())||r.minLayerCount>0){needed=true;break;}}
    if(needed){
     ArrayList<SimplePredicate> costs=new ArrayList<>();if(!state.isAir())for(var r:trace.limited)if(r.minCount>0||r.minLayerCount>0){if(matchAt(r,pos,trace))costs.add(r);}
     suggestion=new Site(pos,costs.toArray(SimplePredicate[]::new),z,state.isAir());
    }
   }
   for(var r:trace.limited){
    Rule all=totals.computeIfAbsent(r,Rule::new);
    if(suggestion!=null&&(r.minCount>0||r.minLayerCount>0)&&!Arrays.asList(suggestion.displaced()).contains(r))all.addSite(suggestion);
    if(all.installed.size()<3&&ok&&r.maxCount>=0&&matchAt(r,pos,trace))all.installed.add(pos);
    if(r.minLayerCount>=0||r.maxLayerCount>=0){
     Rule l=layerRules.computeIfAbsent(r,Rule::new);if(suggestion!=null&&!Arrays.asList(suggestion.displaced()).contains(r))l.addSite(suggestion);
     if(l.installed.size()<3&&ok&&r.maxLayerCount>=0&&matchAt(r,pos,trace))l.installed.add(pos);
    }
   }
  }
  MultiblockState probe;
  boolean matchAt(SimplePredicate r,BlockPos pos,TraceabilityPredicate trace){if(probe==null){probe=new MultiblockState(level,origin);access.enhanced$clear(probe);}probe.getMatchContext().reset();access.enhanced$update(probe,pos,trace);probe.setError(null);try{return r.test(probe);}catch(RuntimeException ex){return false;}}
  void recordInstalled(Block b,boolean recognizedPart){if(roles.encoder(b)){encoders++;return;}int mask=roles.roles(b);if(mask!=0)fitted.merge(mask,1,Integer::sum);else if(recognizedPart)unclassified++;}
  void report(boolean formed){new CensusReport(this).send(formed);}
 }
}
