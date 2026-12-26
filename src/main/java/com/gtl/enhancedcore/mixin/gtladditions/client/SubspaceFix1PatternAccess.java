package com.gtl.enhancedcore.mixin.gtladditions.client;
import appeng.api.stacks.AEItemKey;
import com.lowdragmc.lowdraglib.utils.BlockInfo;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IMultiController;
import net.minecraft.core.BlockPos;
import java.util.Map;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
@Mixin(targets="org.gtlcore.gtlcore.api.gui.PatternPreviewWidget$MBPattern",remap=false)
public interface SubspaceFix1PatternAccess {
    @Accessor("controllerBase") IMultiController ec$getTierController();
    @Accessor("materials") Map<BlockPos,AEItemKey> ec$getTierMaterials();
    @Accessor("blockMap") Map<BlockPos,BlockInfo> ec$getTierBlocks();
}