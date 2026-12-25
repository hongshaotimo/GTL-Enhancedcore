package com.gtl.enhancedcore.common.detection;
import static com.gtl.enhancedcore.common.detection.CensusRoles.*;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IMultiController;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IMultiPart;
import com.gregtechceu.gtceu.api.pattern.*;
import com.gregtechceu.gtceu.api.pattern.predicates.SimplePredicate;
import com.gtl.enhancedcore.mixin.performance.TerminalBuildPatternAccessor;
import com.gtl.enhancedcore.mixin.gtceu.BlockPatternAccessor;
import com.gtl.enhancedcore.mixin.gtceu.CensusStateAccessor;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.concurrent.CompletableFuture;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.ChunkPos;
import net.minecraftforge.event.level.ChunkEvent;
import org.gtlcore.gtlcore.common.item.UltimateTerminalBehavior;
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
  var it=jobs.iterator();
  while(it.hasNext()){
   Job j=it.next();if(j.p!=p)continue;
   if(j.c==c&&j.repeat==rep&&!j.stale){j.progress(true);return;}
   it.remove(); // switching controller/repetition replaces the player's previous request
  }
  if(jobs.size()>=MAX_JOBS){p.sendSystemMessage(tr("full"));return;}
  p.sendSystemMessage(tr("accepted").withStyle(ChatFormatting.AQUA));
  jobs.addLast(new Job(p,c,rep));
 }
 @SubscribeEvent public static void tick(TickEvent.ServerTickEvent e){
  if(e.phase!=TickEvent.Phase.END||jobs.isEmpty())return;
  float avg=e.getServer().getAverageTickTime();
  // A short cooperative server-thread slice, reduced under pre-existing tick load.
  long room=avg<30?8_000_000L:avg<42?4_000_000L:2_000_000L;
  long end=System.nanoTime()+room;int n=jobs.size();long share=Math.max(500_000L,room/n);
  while(n-->0&&!jobs.isEmpty()&&System.nanoTime()<end){
   Job j=jobs.removeFirst();
   try{if(!j.step(Math.min(end,System.nanoTime()+share))){j.progress(false);jobs.addLast(j);}}
   catch(RuntimeException ex){LOG.warn("Ultimate terminal census could not evaluate pattern at {}",j.origin,ex);j.p.sendSystemMessage(tr("unknown").withStyle(ChatFormatting.YELLOW));}
   finally{j.chunks.clear();} // never retain a live chunk across tick boundaries
  }
 }
 @SubscribeEvent public static void stopped(ServerStoppedEvent e){jobs.clear();CensusPlan.reset();}
 // Called only for genuine Level.markAndNotifyBlock state changes. Invalidate a partially
 // sampled layout rather than presenting old + new counts as a complete snapshot.
 public static void changed(ServerLevel level,BlockPos pos){
  if(!level.getServer().isSameThread()||jobs.isEmpty())return;
  for(Job j:jobs)if(j.level==level&&j.started&&!j.wasFormed&&j.checked>0&&j.includes(pos))j.stale=true;
 }
 @SubscribeEvent public static void unloaded(ChunkEvent.Unload e){
  if(e.getLevel() instanceof ServerLevel level&&level.getServer().isSameThread()){
   long key=e.getChunk().getPos().toLong();
   for(Job j:jobs)if(j.level==level&&j.readChunks.contains(key))j.stale=true;
  }
 }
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
  long lastWork=since,lastFeedback=-100,expectedCells,checked,planNanos;
  boolean stale,earlyProblem,waitingLock,planWaiting,planReady,planCached;
  CompletableFuture<CensusPlan> future;CensusPlan plan;
  int rangeIndex,flat;
  BlockPattern originalPattern;CensusTierTarget tier;boolean seedCurrentParts;final LongOpenHashSet seededPartPositions=new LongOpenHashSet();
  final Long2ObjectOpenHashMap<LevelChunk> chunks=new Long2ObjectOpenHashMap<>();
  final LongOpenHashSet readChunks=new LongOpenHashSet();
  TraceabilityPredicate lastWrongTrace;Block lastWrongBlock;Spots lastWrong;
  TraceabilityPredicate lastRulesTrace;SimplePredicate[] lastRules;
  final IdentityHashMap<TraceabilityPredicate,SimplePredicate[]> limitLists=new IdentityHashMap<>();

  Job(ServerPlayer p,IMultiController c,int rep){this.p=p;this.c=c;this.level=p.serverLevel();origin=c.self().getPos().immutable();repeat=rep;}
  boolean present(BlockPos b){return !level.isOutsideBuildHeight(b)&&level.getChunkSource().getChunkNow(b.getX()>>4,b.getZ()>>4)!=null;}
  boolean valid(){return !p.hasDisconnected()&&!p.isRemoved()&&p.level()==level&&UltimateTerminalBehavior.isUltimateTerminal(p.getMainHandItem())&&present(origin)&&MetaMachine.getMachine(level,origin)==c.self()&&p.distanceToSqr(origin.getX()+.5,origin.getY()+.5,origin.getZ()+.5)<=64;}
  void setup(){
   front=c.self().getFrontFacing();up=c.self().getUpwardsFacing();flip=c.self().isFlipped();
   tier=CensusTierTarget.of(c);
   if(tier!=null){
    if(tier.onlyFormed()){formedParts=c.getParts();wasFormed=true;return;}
    if(tier.expansion()){formedParts=c.getParts();seedCurrentParts=true;}
   }else if(c.isFormed()){formedParts=c.getParts();wasFormed=true;return;}
   originalPattern=c.getPattern();
   BlockPattern pattern=tier==null?originalPattern:tier.layout().getPattern();
   if(pattern==null)throw new IllegalArgumentException("no pattern");
   AdvancedBlockPattern a=pattern instanceof AdvancedBlockPattern ready?ready:AdvancedBlockPattern.getAdvancedBlockPattern(pattern);
   if(a==null)throw new IllegalArgumentException("unreadable geometry");
   access=(TerminalBuildPatternAccessor)a;var geom=(TerminalDismantlePatternAccessor)a;
   grid=geom.enhancedcore$matches();int[] reps=access.enhanced$repetitions(tier==null?repeat:1);order=access.enhanced$groups().sliceOrder(reps);
   for(int i=0;i<geom.enhancedcore$repetitions().length;i++){int[] b=geom.enhancedcore$repetitions()[i];if(b[0]!=b[1]){variable=true;repShown=reps[i];}}
   int[] center=geom.enhancedcore$center();depth=access.enhanced$controllerDepth(order);if(depth<0)throw new IllegalArgumentException("no controller in configured layout");
   dx=geom.enhancedcore$offset(1,0,0,front,up,flip);dy=geom.enhancedcore$offset(0,1,0,front,up,flip);dz=geom.enhancedcore$offset(0,0,1,front,up,flip);
   start=offset(origin,-center[0],-center[1],-depth);
   scratch=new MultiblockState(level,origin);access.enhanced$clear(scratch);
   expectedCells=(long)order.length*grid[0].length*grid[0][0].length;
   // Requests on tiny native machines remain immediate; giants prepare sparse geometry off-thread.
   if(tier!=null){future=CensusPlan.tier(tier,grid);planWaiting=true;}
   else if(expectedCells>16384){planCached=CensusPlan.CACHE.containsKey(grid);future=CensusPlan.request(grid);planWaiting=true;}
   else planReady=true;
  }
  BlockPos offset(BlockPos b,int i,int j,int k){return b.offset(dx.getX()*i+dy.getX()*j+dz.getX()*k,dx.getY()*i+dy.getY()*j+dz.getY()*k,dx.getZ()*i+dy.getZ()*j+dz.getZ()*k);}
  boolean includes(BlockPos p0){
   if(start==null)return false;
   int a=p0.getX()-start.getX(),b=p0.getY()-start.getY(),c0=p0.getZ()-start.getZ();
   int xx=a*dx.getX()+b*dx.getY()+c0*dx.getZ(),yy=a*dy.getX()+b*dy.getY()+c0*dy.getZ(),zz=a*dz.getX()+b*dz.getY()+c0*dz.getZ();
   if(zz<0||zz>=order.length||yy<0||yy>=grid[0].length||xx<0||xx>=grid[0][0].length)return false;
   if(tier!=null)return plan!=null&&plan.contains(order[zz],yy*grid[0][0].length+xx);
   var t=grid[order[zz]][yy][xx];return t!=null&&!t.isAny();
  }
  void progress(boolean force){
   long tick=level.getGameTime();if(!force&&tick-lastFeedback<20)return;lastFeedback=tick;
   if(waitingLock){p.displayClientMessage(tr("lock_wait"),true);return;}
   if(planWaiting){p.displayClientMessage(tr("index_wait"),true);return;}
   if(!started){p.displayClientMessage(tr("accepted"),true);return;}
   if(wasFormed){p.displayClientMessage(tr("parts_progress",partIndex,formedParts.size()),true);return;}
   p.displayClientMessage(tr("progress",plan!=null?checked:visited,expectedCells,blocked+occupied.n,unknown),true);
   if(!earlyProblem&&expectedCells>16384&&!wrong.isEmpty()){
    earlyProblem=true;var e=wrong.entrySet().iterator().next();var report=new CensusReport(this);
    BlockPos at=e.getValue().pp.get(0);Component expected;
    try{expected=report.expected(e.getKey().trace());}catch(RuntimeException ex){expected=tr("rule");}
    p.sendSystemMessage(tr("known_problem",report.pos(at),expected).withStyle(ChatFormatting.YELLOW));
    GTLNetworkHandler.INSTANCE.sendTo(new SStructureDetectHighlight(at,level.dimension(),System.currentTimeMillis()+15000),p);
   }
  }
  boolean step(long end){
   if(stale||!valid()||System.nanoTime()-lastWork>120_000_000_000L){
    if(!p.hasDisconnected()&&!p.isRemoved())p.sendSystemMessage(tr(stale?"stale":"changed"));return true;
   }
   var lock=c.getPatternLock();if(!lock.tryLock()){waitingLock=true;return false;}waitingLock=false;
   try{
    if(!started){setup();started=true;lastWork=System.nanoTime();}
    if(c.self().getFrontFacing()!=front||c.self().getUpwardsFacing()!=up||c.self().isFlipped()!=flip){
     p.sendSystemMessage(tr("changed"));return true;
    }
    if(tier!=null&&!tier.stillCurrent(c)){p.sendSystemMessage(tr("stale"));return true;}
    if(tier==null&&c.isFormed()!=wasFormed){if(c.isFormed()){fitted.clear();encoders=0;unclassified=0;formedParts=c.getParts();partIndex=0;wasFormed=true;}else {p.sendSystemMessage(tr("changed"));return true;}}
    if(wasFormed||seedCurrentParts){
     for(int n=0;partIndex<formedParts.size()&&n<1024;n++){
      if((n&15)==0&&System.nanoTime()>=end)return false;
      var part=formedParts.get(partIndex++);var m=part.self();
      if(m!=null&&present(m.getPos())){
       if(seedCurrentParts)seededPartPositions.add(m.getPos().asLong());
       recordInstalled(m.getBlockState().getBlock(),true);
      }
     }
     lastWork=System.nanoTime();
     if(partIndex==formedParts.size()){if(wasFormed){report(true);return true;}seedCurrentParts=false;}else return false;
    }
    BlockPattern current=c.getPattern();
    if(current!=originalPattern&&(!(current instanceof BlockPatternAccessor m)||m.gtlEnhancedcore$getBlockMatches()!=grid)){
     p.sendSystemMessage(tr("stale"));return true;
    }
    if(!planReady){
     if(future!=null&&!future.isDone())return false;
     plan=future==null?null:future.getNow(null);future=null;planWaiting=false;planReady=true;
     if(tier!=null&&plan==null)throw new IllegalStateException("Native tier plan unavailable; do not scan all tiers");
     if(plan!=null){expectedCells=plan.cells(order);planNanos=plan.compiledNanos;}
    }
    try(var scope=StructureDetectionScope.begin(scratch,tier==null?repeat:0)){
     int budget=40000;
     do{
      if(z==order.length){report(false);return true;}
      if(plan!=null) {
       int[] spans=plan.spans[order[z]];
       if(rangeIndex>=spans.length){finishLayer();rangeIndex=0;flat=0;continue;}
       if(flat<spans[rangeIndex])flat=spans[rangeIndex];
       x=flat%plan.width;y=flat/plan.width;
       var trace=grid[order[z]][y][x];
       inspect(offset(start,x,y,z),trace);checked++;visited++;
       if(++flat>=spans[rangeIndex+1])rangeIndex+=2;
      }else{
       var row=grid[order[z]][y];
       if(x==0){markSkip=1;if(row==skipRow){visited+=row.length;nextRow();continue;}}
       var trace=row[x];
       if(trace!=null&&!trace.isAny()){markSkip=0;inspect(offset(start,x,y,z),trace);checked++;}
       visited++;if(++x==row.length){if(markSkip==1)skipRow=row;nextRow();}
      }
     }while(--budget>0&&((budget&15)!=0||System.nanoTime()<end));
    }
    lastWork=System.nanoTime();
    return false;
   }finally{lock.unlock();}
  }
  void finishLayer(){for(var l:layerRules.values())checkLayer(l);layerRules.clear();scratch.getLayerCount().clear();z++;x=0;y=0;}
  void nextRow(){x=0;if(++y!=grid[order[z]].length)return;finishLayer();}
  void checkLayer(Rule v){var r=v.r;int actual=scratch.getLayerCount().getOrDefault(r,0);int limit=r.minLayerCount>actual?r.minLayerCount:r.maxLayerCount>=0&&actual>r.maxLayerCount?r.maxLayerCount:-1;if(limit<0)return;if(layerIssues.size()>=40){hiddenLayer++;return;}layerIssues.add(new Def(r,actual,limit,z,actual>limit,List.copyOf(v.sites),List.copyOf(v.installed)));}
  LevelChunk liveChunk(BlockPos pos){
   if(level.isOutsideBuildHeight(pos))return null;
   long key=ChunkPos.asLong(pos.getX()>>4,pos.getZ()>>4);
   LevelChunk chunk=chunks.get(key);
   if(chunk==null&&!chunks.containsKey(key)){
    chunk=level.getChunkSource().getChunkNow(pos.getX()>>4,pos.getZ()>>4);chunks.put(key,chunk);
   }
   return chunk;
  }
  LevelChunk readable(BlockPos pos){
   LevelChunk chunk=liveChunk(pos);if(chunk==null)return null;
   int x=pos.getX()&15,z=pos.getZ()&15;
   // Native custom predicates can read neighbouring states. Never force chunk loads.
   if((x==0&&liveChunk(pos.west())==null)||(x==15&&liveChunk(pos.east())==null)||(z==0&&liveChunk(pos.north())==null)||(z==15&&liveChunk(pos.south())==null))return null;
   readChunks.add(ChunkPos.asLong(pos.getX()>>4,pos.getZ()>>4));return chunk;
  }
  void inspect(BlockPos pos,TraceabilityPredicate trace){
   var chunk=readable(pos);if(chunk==null){unknown++;if(unloaded==null)unloaded=pos;return;}
   BlockState state=chunk.getBlockState(pos);Block b=state.getBlock();
   access.enhanced$update(scratch,pos,trace);((CensusStateAccessor)scratch).enhanced$censusBlock(state);scratch.setError(null);
   var machine=state.hasBlockEntity()?MetaMachine.getMachine(level,pos):null;
   boolean claimed=machine instanceof IMultiPart mp&&mp.isFormed()&&!mp.canShared()&&!mp.hasController(origin);
   boolean ok;try{ok=!claimed&&trace.test(scratch);}catch(RuntimeException ex){if(rulesFailed++==0)LOG.debug("Uninspectable custom predicate at {}",pos,ex);return;}
   int cats=roles.roles(b);boolean part= cats!=0||machine instanceof IMultiPart;
   if(ok&&part&&!seededPartPositions.contains(pos.asLong()))recordInstalled(b,true);
   if(claimed){occupied.add(pos,b);}else if(!ok){
    blocked++;Spots w;
    if(trace==lastWrongTrace&&b==lastWrongBlock)w=lastWrong;
    else{
     DefKey key=new DefKey(trace,b);w=wrong.get(key);
     if(w==null&&wrong.size()<40){w=new Spots();w.firstState=state;wrong.put(key,w);}
     lastWrongTrace=trace;lastWrongBlock=b;lastWrong=w;
    }
    if(w!=null)w.add(pos,b);else unlisted++;
   }
   if(trace.limited.isEmpty())return;
   // Copy the finite-rule list once per actual predicate identity, not once per cell.
   if(lastRulesTrace!=trace){lastRulesTrace=trace;lastRules=limitLists.computeIfAbsent(trace,k->k.limited.toArray(SimplePredicate[]::new));}
   SimplePredicate[] rules=lastRules;
   // A suggested casing swap must not reduce a native minimum already at its threshold.
   // Limit rule membership is re-read into an isolated probe only for the few sample cells, not into the running native counters.
   Site suggestion=null;
   if(!part&&!pos.equals(origin)){
    boolean needed=false;for(var r:rules)if(r.minCount>0||r.minLayerCount>0){var group=totals.get(r);if(group==null||group.sites.size()<16||state.isAir()&&group.sites.stream().anyMatch(s->!s.vacant())||r.minLayerCount>0){needed=true;break;}}
    if(needed){
     ArrayList<SimplePredicate> costs=new ArrayList<>();if(!state.isAir())for(var r:rules)if(r.minCount>0||r.minLayerCount>0){if(matchAt(r,pos,trace,state))costs.add(r);}
     suggestion=new Site(pos,costs.toArray(SimplePredicate[]::new),z,state.isAir());
    }
   }
   for(var r:rules){
    Rule all=totals.computeIfAbsent(r,Rule::new);
    if(suggestion!=null&&(r.minCount>0||r.minLayerCount>0)&&!Arrays.asList(suggestion.displaced()).contains(r))all.addSite(suggestion);
    if(all.installed.size()<3&&ok&&r.maxCount>=0&&matchAt(r,pos,trace,state))all.installed.add(pos);
    if(r.minLayerCount>=0||r.maxLayerCount>=0){
     Rule l=layerRules.computeIfAbsent(r,Rule::new);if(suggestion!=null&&!Arrays.asList(suggestion.displaced()).contains(r))l.addSite(suggestion);
     if(l.installed.size()<3&&ok&&r.maxLayerCount>=0&&matchAt(r,pos,trace,state))l.installed.add(pos);
    }
   }
  }
  MultiblockState probe;
  boolean matchAt(SimplePredicate r,BlockPos pos,TraceabilityPredicate trace,BlockState state){if(probe==null){probe=new MultiblockState(level,origin);access.enhanced$clear(probe);}probe.getMatchContext().reset();access.enhanced$update(probe,pos,trace);((CensusStateAccessor)probe).enhanced$censusBlock(state);probe.setError(null);try{return r.test(probe);}catch(RuntimeException ex){return false;}}
  void recordInstalled(Block b,boolean recognizedPart){if(roles.encoder(b)){encoders++;return;}int mask=roles.roles(b);if(mask!=0)fitted.merge(mask,1,Integer::sum);else if(recognizedPart)unclassified++;}
  void report(boolean formed){p.displayClientMessage(tr("finished"),true);new CensusReport(this).send(formed);}
 }
}
