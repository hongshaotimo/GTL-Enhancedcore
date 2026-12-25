package com.gtl.enhancedcore.common.structure;
import com.google.gson.*;
import com.google.common.base.Suppliers;
import com.gregtechceu.gtceu.api.pattern.*;
import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.mixin.gtceu.BlockPatternAccessor;
import com.gtl.enhancedcore.integration.terminal.LampPlacement;
import com.lowdragmc.lowdraglib.utils.BlockInfo;
import org.gtlcore.gtlcore.integration.terminal.StableBlockCandidates;
import java.io.*;import java.nio.charset.StandardCharsets;import java.util.Arrays;import java.util.function.Supplier;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraftforge.registries.ForgeRegistries;
/** Lossless lifting of existing CAL predicates. Limited SimplePredicate identity is retained across its
 * 61+32+2 casing positions. Dedicated inputs/outputs are references to native rules, not rebuilt copies. */
public final class Aal1Pattern{
 public static final ResourceLocation ID=new ResourceLocation("gtceu","advanced_assembly_line");
 static final String ROOT="/data/gtl_enhancedcore/structures/advanced_assembly_line/";
 public static final int N=105,MIDDLE=52;
 public static Supplier<BlockPattern> select(Supplier<BlockPattern> source){
  final boolean[] changed={false}; Supplier<BlockPattern> chosen=Suppliers.memoize(()->{
   var orig=source.get();var a=(BlockPatternAccessor)(Object)orig;var m=a.gtlEnhancedcore$getBlockMatches();
   if(m.length!=3||!Arrays.equals(orig.aisleRepetitions[1],new int[]{7,63})||!m[0][2][0].isController){GTLEnhancedcore.LOGGER.warn("AAL-1: native predicate signature changed; using upstream");return orig;}
   var f=net.minecraft.core.Direction.SOUTH;var u=net.minecraft.core.Direction.NORTH;
   var dx=a.enhanced$chamberOffset(0,0,1,f,u,false);var dz=a.enhanced$chamberOffset(1,0,0,f,u,false);
   if(Math.abs(dx.getX())!=1||Math.abs(dz.getZ())!=1)throw new IllegalStateException("AAL axes "+dx+" / "+dz);
   var dirs=orig.structureDir;var side=dx.getX()>0?dirs[2]:com.gregtechceu.gtceu.api.pattern.util.RelativeDirection.LEFT;
   var depth=dz.getZ()>0?dirs[0]:com.gregtechceu.gtceu.api.pattern.util.RelativeDirection.FRONT;
   var b=FactoryBlockPattern.start(depth,dirs[1],side);
   try{
    for(String part:new String[]{"head","repeat","tail"}){
     int w=part.equals("repeat")?1:52;try(var raw=Aal1Pattern.class.getResourceAsStream(ROOT+part+".pattern.gz");var br=new BufferedReader(new InputStreamReader(new java.util.zip.GZIPInputStream(raw),StandardCharsets.UTF_8))){
      String head=br.readLine();if(!head.trim().matches(w+"\\s+43\\s+41"))throw new IOException("AAL size "+head);
      char[][][] grid=new char[w][43][41];for(int z=0;z<41;z++)for(int y=0;y<43;y++){
       String row=br.readLine();if(row==null||row.length()!=w)throw new IOException("Truncated "+part);for(int x=0;x<w;x++)grid[x][y][z]=row.charAt(x);
      }if(br.readLine()!=null)throw new IOException("Trailing rows");for(var col:grid){String[] rows=new String[43];for(int y=0;y<43;y++)rows[y]=new String(col[y]);b.aisle(rows);if(w==1)b.setRepeatable(7,63);}
     }
    }
    b.where('@',m[0][2][0]).where('I',m[0][0][1]).where('F',m[0][0][0]).where('O',m[2][0][1]).where('D',m[1][2][0]).where('Y',m[0][3][1]).where('R',m[0][1][0]).where('T',m[0][1][1]).where('A',m[0][2][1]).where('G',m[0][2][2]).where(' ',Predicates.any());
    try(var rd=new InputStreamReader(Aal1Pattern.class.getResourceAsStream(ROOT+"variable.json"),StandardCharsets.UTF_8)){for(var e:JsonParser.parseReader(rd).getAsJsonObject().getAsJsonObject("blocks").entrySet()){
      char c=e.getKey().charAt(0);if("RTAG".indexOf(c)>=0)continue;var id=new ResourceLocation(e.getValue().getAsString());if(!ForgeRegistries.BLOCKS.containsKey(id))throw new IOException("Missing "+id);var block=ForgeRegistries.BLOCKS.getValue(id);BlockState opt=block.defaultBlockState();if((c=='H'||c=='Q')&&block instanceof com.gregtechceu.gtceu.common.block.LampBlock){opt=opt.setValue(com.gregtechceu.gtceu.common.block.LampBlock.INVERTED,true).setValue(com.gregtechceu.gtceu.common.block.LampBlock.LIGHT,true).setValue(com.gregtechceu.gtceu.common.block.LampBlock.BLOOM,false);}final BlockState state=opt;b.where(c,new TraceabilityPredicate(w->w.getBlockState().is(block),StableBlockCandidates.mark(()->new BlockInfo[]{LampPlacement.info(state)})));
    }}
   }catch(IOException e){throw new UncheckedIOException(e);}
   var result=b.build();changed[0]=true;return result;
  });return StructurePatterns.markReplacementWhen(ID,chosen,()->changed[0]);}
}
