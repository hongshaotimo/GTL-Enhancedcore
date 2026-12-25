package com.gtl.enhancedcore.common.acv;
import com.google.gson.JsonParser;
import com.gregtechceu.gtceu.api.GTCEuAPI;
import com.gregtechceu.gtceu.api.block.ICoilType;
import com.gregtechceu.gtceu.api.pattern.TraceabilityPredicate;
import com.gregtechceu.gtceu.api.pattern.error.PatternStringError;
import com.lowdragmc.lowdraglib.utils.BlockInfo;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraftforge.registries.ForgeRegistries;
import java.io.*;import java.nio.charset.StandardCharsets;import java.util.Objects;
/** Only ACV's physical T is substituted. Preserve the original registered performance type by identity, never by temperature alone. */
public final class Acv1Coils{
 public static final ResourceLocation ID=new ResourceLocation("gtladditions","arcane_cache_vault");
 private record Rule(Block physical,ICoilType effective,String key){}
 private static Rule read(){try(var in=Objects.requireNonNull(Acv1Coils.class.getResourceAsStream("/data/gtl_enhancedcore/structures/acv1/coil-performance.json"));
       var r=new InputStreamReader(in,StandardCharsets.UTF_8)){
  var j=JsonParser.parseReader(r).getAsJsonObject();String physical=j.get("physical").getAsString(), effective=j.get("effective").getAsString(),key=j.get("contextKey").getAsString();
  if(!ID.toString().equals(j.get("machine").getAsString())||!"T".equals(j.get("symbol").getAsString())||j.get("count").getAsInt()!=48||!"CoilType".equals(key)
    ||!"gtceu:naquadah_coil_block".equals(physical)||!"kubejs:uruium_coil_block".equals(effective)||j.get("temperature").getAsInt()!=273||
    !"18b2a44c60cea904e800cdf41d9a071281f27915b53b876dd96881d7dee7e6c9".equals(j.get("patternSha256").getAsString()))throw new IllegalStateException("Unexpected ACV-1 coil contract");
  var id=new ResourceLocation(physical);if(!ForgeRegistries.BLOCKS.containsKey(id))throw new IllegalStateException("Missing ACV-1 block: "+id);Block b=ForgeRegistries.BLOCKS.getValue(id);
  var e=new ResourceLocation(effective);if(!ForgeRegistries.BLOCKS.containsKey(e))throw new IllegalStateException("Missing original ACV-1 coil: "+e);
  var old=ForgeRegistries.BLOCKS.getValue(e);var types=GTCEuAPI.HEATING_COILS.entrySet().stream().filter(a->a.getValue().get()==old&&a.getKey().getCoilTemperature()==273).toList();
  if(types.size()!=1)throw new IllegalStateException("Missing/ambiguous ACV original 273K type for "+e);
  return new Rule(b,types.get(0).getKey(),key);
 }catch(IOException e){throw new UncheckedIOException(e);}}
 public static TraceabilityPredicate make(){var r=read();return new TraceabilityPredicate(world->{
   if(!world.getBlockState().is(r.physical()))return false;Object prev=world.getMatchContext().getOrPut(r.key(),r.effective());if(prev==r.effective())return true;
   world.setError(new PatternStringError("gtceu.multiblock.pattern.error.coils"));return false;
 },org.gtlcore.gtlcore.integration.terminal.StableBlockCandidates.mark(()->new BlockInfo[]{BlockInfo.fromBlockState(r.physical().defaultBlockState())}));}
}