package com.gtl.enhancedcore.common.lgc;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import java.io.*;import java.util.*;import java.util.zip.GZIPInputStream;
/** The authored lattice has eight immediate possible owners; never search or load arbitrary chunks.
 * Only fixed cells can be joint-owned. In terminal dismantle, preserve any adjacent registered
 * LGC controller's required shared fixed cell (including unformed neighbors being assembled). */
public final class Lgc1Shared {
 private static final class Shape{
  static final List<String> ROWS=load();
  static List<String> load(){try(var raw=Lgc1Shared.class.getResourceAsStream("/data/gtl_enhancedcore/structures/gtl/large_gas_collector.pattern.gz");var reader=new BufferedReader(new InputStreamReader(new GZIPInputStream(Objects.requireNonNull(raw))))){return reader.lines().toList();}catch(IOException e){throw new UncheckedIOException(e);}}
 }
 public static char cell(BlockPos origin,BlockPos w){
  int x=11-(w.getX()-origin.getX()),y=2+w.getY()-origin.getY(),z=12-(w.getZ()-origin.getZ());
  return x>=0&&x<23&&y>=0&&y<14&&z>=0&&z<13?Shape.ROWS.get(1+z*14+y).charAt(x):'#';
 }
 public static boolean preserve(MultiblockControllerMachine m,ServerLevel l,BlockPos p){
  if(m==null||!Lgc1Site.matches(m)||m.getFrontFacing()!=Direction.NORTH||m.isFlipped())return false;
  char own=cell(m.getPos(),p);if("ABFGHKPY".indexOf(own)<0)return false;
  for(int x=-1;x<=1;x++)for(int y=-1;y<=1;y++){
   if(x==0&&y==0)continue;BlockPos other=m.getPos().offset(x*17,y*13,0);
   if(cell(other,p)!=own)continue;
   // If the controller chunk is absent we cannot prove an adjacent owner absent. Retain the cell.
   if(!l.hasChunkAt(other))return true;
   var n=MetaMachine.getMachine(l,other);
   if(n instanceof MultiblockControllerMachine c&&Lgc1Site.matches(c)&&c.getFrontFacing()==Direction.NORTH&&!c.isFlipped())return true;
  }return false;
 }
}
