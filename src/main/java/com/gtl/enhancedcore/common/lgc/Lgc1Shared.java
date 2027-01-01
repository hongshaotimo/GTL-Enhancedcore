package com.gtl.enhancedcore.common.lgc;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gtl.enhancedcore.common.structure.FormedFacing;
import com.gregtechceu.gtceu.api.pattern.MultiblockWorldSavedData;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import java.io.*;import java.util.*;import java.util.zip.GZIPInputStream;
/** Check both the authored 17-block spacing and one-wall 22-block spacing; never load chunks.
 * Only fixed cells can be joint-owned. In terminal dismantle, preserve any adjacent registered
 * LGC controller's required shared fixed cell (including unformed neighbors being assembled). */
public final class Lgc1Shared {
 private static final class Shape{
  static final List<String> ROWS=load();
  static List<String> load(){try(var raw=Lgc1Shared.class.getResourceAsStream("/data/gtl_enhancedcore/structures/gtl/large_gas_collector.pattern.gz");var reader=new BufferedReader(new InputStreamReader(new GZIPInputStream(Objects.requireNonNull(raw))))){return reader.lines().toList();}catch(IOException e){throw new UncheckedIOException(e);}}
 }
 // The registered LGC axes are LEFT / UP / FRONT, with neither mirror nor roll.
 static char cell(BlockPos origin,BlockPos w,Direction front){
  int dx=w.getX()-origin.getX(),dz=w.getZ()-origin.getZ();
  int x=11+dx*front.getStepZ()-dz*front.getStepX(),y=2+w.getY()-origin.getY();
  int z=12+dx*front.getStepX()+dz*front.getStepZ();
  return x>=0&&x<23&&y>=0&&y<14&&z>=0&&z<13?Shape.ROWS.get(1+z*14+y).charAt(x):'#';
 }
 public static boolean preserve(MultiblockControllerMachine m,ServerLevel l,BlockPos p,Direction front){
  if(m==null||!Lgc1Site.matches(m)||!front.getAxis().isHorizontal()||m.isFlipped())return false;
  char own=cell(m.getPos(),p,front);if("ABFGHKPY".indexOf(own)<0)return false;
  for(int x=-2;x<=2;x++)for(int y=-1;y<=1;y++){
   if(x==0&&y==0)continue;
   int side=Math.abs(x)==2?x*11:x*17;
   BlockPos other=m.getPos().relative(front.getCounterClockWise(),side).above(y*13);
   if(cell(other,p,front)!=own)continue;
   // If the controller chunk is absent we cannot prove an adjacent owner absent. Retain the cell.
   if(l.getChunkSource().getChunkNow(other.getX()>>4,other.getZ()>>4)==null)return true;
   var n=MetaMachine.getMachine(l,other);
   if(n instanceof MultiblockControllerMachine c&&Lgc1Site.matches(c)&&!c.isFlipped()){
    Direction matched=FormedFacing.terminalMatch(c);
    if(!c.isFormed()||matched==null||cell(other,p,matched)==own)return true;
   }
  }
  // A differently oriented neighbor can also share a fixed cell outside those pitches.
  // GTLCore overrides getControllerInChunk with an empty array. Use the same membership
  // index as DeskGeometry.shared, without fetching or loading the remote controller.
  var members=MultiblockWorldSavedData.getOrCreate(l).chunkPosMapping.get(new ChunkPos(p));
  if(members!=null) for(var state:members){
   if(!state.controllerPos.equals(m.getPos())&&state.isPosInCache(p))return true;
  }
  return false;
 }
}
