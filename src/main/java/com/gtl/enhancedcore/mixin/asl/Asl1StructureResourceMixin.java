package com.gtl.enhancedcore.mixin.asl;
import com.gtl.enhancedcore.common.structure.StructurePatterns;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
/** The shipped older StructurePatterns has AL-K1 constants inlined. Adapt precisely those
 * constants, while the synchronized source already uses ASL-1 directly. */
@Mixin(value=StructurePatterns.class,remap=false)
public abstract class Asl1StructureResourceMixin {
    private static final String START="start(Ljava/lang/String;Lcom/gregtechceu/gtceu/api/pattern/util/RelativeDirection;Lcom/gregtechceu/gtceu/api/pattern/util/RelativeDirection;Lcom/gregtechceu/gtceu/api/pattern/util/RelativeDirection;III)Lcom/gregtechceu/gtceu/api/pattern/FactoryBlockPattern;";
    @ModifyConstant(method={START,"machineResource"},constant=@Constant(stringValue="/data/gtl_enhancedcore/structures/assembly_line/assembly_line_alk1.pattern.gz"),require=0)
    private static String asl1$resource(String old){return "/data/gtl_enhancedcore/structures/assembly_line/assembly_line_asl1.pattern.gz";}
    @ModifyConstant(method=START,constant=@Constant(intValue=7),require=0)
    private static int asl1$width(int old){return 13;}
    @ModifyConstant(method=START,constant=@Constant(intValue=9),require=0)
    private static int asl1$height(int old){return 18;}
    @ModifyConstant(method=START,constant=@Constant(intValue=11),require=0)
    private static int asl1$depth(int old){return 33;}
    @ModifyConstant(method=START,constant=@Constant(stringValue="Unexpected AL-K1 r2 grid"),require=0)
    private static String asl1$err(String old){return "Unexpected ASL-1 grid";}
}
