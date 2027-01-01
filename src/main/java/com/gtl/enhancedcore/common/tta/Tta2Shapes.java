package com.gtl.enhancedcore.common.tta;
import com.gregtechceu.gtceu.api.block.IMachineBlock;import com.gregtechceu.gtceu.api.pattern.MultiblockShapeInfo;
import com.gtl.enhancedcore.common.structure.StructurePatterns;
import java.util.List;
import net.minecraft.core.Direction;import net.minecraft.resources.ResourceLocation;import net.minecraft.world.level.block.Block;import net.minecraft.world.level.block.state.BlockState;import net.minecraft.world.level.block.state.properties.Property;import net.minecraftforge.registries.ForgeRegistries;
public final class Tta2Shapes {
 public static final ResourceLocation ID=new ResourceLocation("gtladditions","taixu_turbid_array");
 private static Block block(String n){var id=new ResourceLocation(n);if(!ForgeRegistries.BLOCKS.containsKey(id))throw new IllegalStateException("Unknown TTA-2 preview block "+id);return ForgeRegistries.BLOCKS.getValue(id);}
 @SuppressWarnings({"rawtypes","unchecked"}) private static BlockState state(String id,String... props){var b=block(id);BlockState s=b.defaultBlockState();for(int i=0;i<props.length;i+=2){Property p=b.getStateDefinition().getProperty(props[i]);s=s.setValue(p,(Comparable)p.getValue(props[i+1]).orElseThrow());}return s;}
 public static List<MultiblockShapeInfo> one(){return Holder.PAGE;}
 private static class Holder{static final List<MultiblockShapeInfo> PAGE=List.of(build());}
 private static MultiblockShapeInfo.ShapeInfoBuilder geometry() {
  return StructurePatterns.start("/data/gtl_enhancedcore/structures/gtl/taixu_turbid_array.pattern.gz",
      25, 19, 17, (x, y, z) -> {
       if (z == 16 && y == 1 && x == 7) return '1';
       if (z == 16 && y == 1 && (x == 16 || x == 17)) return '4';
       if (z == 16 && y == 2 && x == 10) return '2';
       if (z == 16 && y == 2 && x == 14) return '3';
       return '#';
      });
 }
 private static MultiblockShapeInfo build(){var b=geometry();
 b.where('@',(IMachineBlock)block("gtladditions:taixu_turbid_array"),Direction.SOUTH);
b.where('1',(IMachineBlock)block("gtmadvancedhatch:uiv_67108864a_net_laser_target_hatch"),Direction.SOUTH);
b.where('2',(IMachineBlock)block("gtceu:uv_input_bus"),Direction.SOUTH);
b.where('3',(IMachineBlock)block("gtceu:uv_output_bus"),Direction.SOUTH);
b.where('4',(IMachineBlock)block("gtceu:uv_output_hatch"),Direction.SOUTH);
b.where('#',state("gtceu:uhv_machine_casing"));
b.where('O',state("gtceu:nichrome_coil_block"));
b.where('A',state("gtceu:uhv_machine_casing"));
b.where('D',state("gtlcore:iridium_casing"));
b.where('B',state("gtlcore:dimensionally_transcendent_casing"));
b.where('J',state("gtlcore:dimension_injection_casing"));
b.where('M',state("gtlcore:stellar_containment_casing"));
b.where('S',state("kubejs:speeding_pipe"));
b.where('N',state("gtlcore:fusion_casing_mk5"));
b.where('K',state("gtlcore:sps_casing"));
b.where('C',state("gtceu:computer_heat_vent"));
b.where('H',state("gtceu:white_lamp","bloom","false","lit","true","inverted","true","powered","false"));
b.where('L',state("gtceu:cyan_lamp","bloom","false","lit","true","inverted","true","powered","false"));
b.where('W',state("gtceu:robust_machine_casing"));
b.where('R',state("gtceu:secure_maceration_casing"));
 return b.build();}
}
