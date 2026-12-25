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
public final class Coal1Pattern{
 public static final ResourceLocation ID=new ResourceLocation("gtceu","component_assembly_line");
 static final String ROOT="/data/gtl_enhancedcore/structures/gtl/";
 static final String GRID=ROOT+"component_assembly_line.pattern.gz";
 public static Supplier<BlockPattern> select(Supplier<BlockPattern> source){
  final boolean[] changed={false}; Supplier<BlockPattern> chosen=Suppliers.memoize(()->{
   var orig=source.get();var access=(BlockPatternAccessor)orig;var m=access.gtlEnhancedcore$getBlockMatches();
   if(!nativeShape(orig,m)){GTLEnhancedcore.LOGGER.warn("COAL-1: upstream pattern no longer matches the fixed 16-section line; leaving it unchanged");return orig;}
   var builder=StructurePatterns.start(GRID);
   try(var in=Coal1Pattern.class.getResourceAsStream(ROOT+"coal1.rules.json")){
    if(in==null)throw new IOException("Missing CAL rules");var rules=JsonParser.parseReader(new InputStreamReader(in,StandardCharsets.UTF_8)).getAsJsonObject().getAsJsonObject("component_assembly_line").getAsJsonObject("bindings");
    for(var kv:rules.entrySet()){char key=kv.getKey().charAt(0);var rule=kv.getValue().getAsJsonObject();var mode=rule.get("mode").getAsString();TraceabilityPredicate p;
     if("literal".equals(mode))p=literal(rule);else if("any".equals(mode))p=Predicates.any();else if("nativeCAL".equals(mode))p=switch(key){
       case '@'->m[2][1][1];case '#'->m[0][0][0];case 'd'->m[1][2][1];case 'f'->m[0][2][1];case 'g'->m[2][2][1];
       case 'i'->m[1][2][0];case 'j'->m[1][2][2];case 'u'->m[2][2][0];case 'v'->m[2][2][2];default->throw new IOException("Unmapped native CAL rule "+key);};
     else throw new IOException("Unknown CAL rule "+mode);builder.where(key,p);
    }
   }catch(IOException ex){throw new UncheckedIOException(ex);}
   var result=builder.build();changed[0]=true;return result;});
  return StructurePatterns.markReplacementWhen(ID,chosen,()->changed[0]);
 }
 private static boolean nativeShape(BlockPattern p,TraceabilityPredicate[][][] m){
  if(m.length!=3||p.aisleRepetitions.length!=3)return false;for(int i=0;i<3;i++){int k=i==1?16:1;if(!Arrays.equals(p.aisleRepetitions[i],new int[]{k,k})||m[i].length!=3)return false;for(var r:m[i])if(r.length!=3)return false;}
  return m[2][1][1].isController;
 }
 private static TraceabilityPredicate literal(JsonObject rule){
  var id=new ResourceLocation(rule.get("block").getAsString());if(!ForgeRegistries.BLOCKS.containsKey(id))throw new IllegalStateException("Unknown CAL block "+id);
  var block=ForgeRegistries.BLOCKS.getValue(id);BlockState state=block.defaultBlockState();
  for(var v:rule.getAsJsonObject("properties").entrySet())state=with(state,block.getStateDefinition().getProperty(v.getKey()),v.getValue().getAsString());
  BlockState preview=state;return new TraceabilityPredicate(w->w.getBlockState().is(block),StableBlockCandidates.mark(()->new BlockInfo[]{LampPlacement.info(preview)}));
 }
 private static <T extends Comparable<T>> BlockState with(BlockState s,Property<T> property,String value){if(property==null)throw new IllegalStateException("Invalid CAL property");return s.setValue(property,property.getValue(value).orElseThrow());}
}