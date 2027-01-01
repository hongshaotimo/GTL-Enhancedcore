package com.gtl.enhancedcore.common.performance;

import com.gtl.enhancedcore.common.config.ForeignMachineMixinPolicy;
import com.gtl.enhancedcore.common.config.MachineOverrideConfig;
import com.gtl.enhancedcore.common.config.OptionalUiMixinPolicy;
import com.gtl.enhancedcore.common.integration.FtbMapBiomeScratchBinding;
import com.gtl.enhancedcore.common.integration.AdvancedHatchLaserRecipeCompatibility;
import com.gtl.enhancedcore.common.integration.AddSkyTearsRecipeCompatibility;
import com.gtl.enhancedcore.common.integration.AllTheLeaksChunkTracking;
import com.gtl.enhancedcore.common.integration.GtlFtbRectangleClaim;
import com.gtl.enhancedcore.common.integration.VoxelRegionPacketStats;
import com.gtl.enhancedcore.common.integration.ExPatternTerminalExtras;
import com.gtl.enhancedcore.common.integration.JerMobWorldLaziness;
import com.gtl.enhancedcore.common.integration.LibXInteractionStack;
import com.gtl.enhancedcore.common.integration.GtRecipeIndexFactoryBinding;
import com.gtl.enhancedcore.common.integration.MultiblockPreviewLaziness;
import java.util.List;
import java.util.Set;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

public final class PerformanceMixinPlugin implements IMixinConfigPlugin {
    private static final String GRID_HATCH_MIXIN = "com.gtl.enhancedcore.mixin.gtmadvancedhatch.GridEnergyRecipeInputMixin";

    @Override public void onLoad(String mixinPackage) {
        if (com.gtl.enhancedcore.common.integration.SubspacePreviewGate.ACTIVE) {
            com.bawnorton.mixinsquared.canceller.MixinCancellerRegistrar.register(new com.gtl.enhancedcore.common.integration.SubspacePreviewCanceller());
        }
        MachineOverrideConfig.current();
        ClientThreadSettings.configureBackground();
    }
    @Override public String getRefMapperConfig() { return null; }

    @Override public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        if (mixinClassName.startsWith("com.gtl.enhancedcore.mixin.gtladditions.client.SubspaceFix1")) return com.gtl.enhancedcore.common.integration.SubspacePreviewGate.ACTIVE;
        if (mixinClassName.startsWith("com.gtl.enhancedcore.mixin.oculus.")) return hasClass(targetClassName);
        if (AllTheLeaksChunkTracking.MIXIN.equals(mixinClassName)
                || mixinClassName.equals("com.gtl.enhancedcore.mixin.modernfix.ModFileScanDataCompactorMixin")
                || mixinClassName.endsWith(".BlockStateTransitionsMixin")
                || mixinClassName.endsWith(".ClonedChunkSectionExpiryMixin")) return hasClass(targetClassName);
        if (mixinClassName.equals("com.gtl.enhancedcore.mixin.gtceu.ServerAmountSetWidgetMixin"))
            return org.spongepowered.asm.mixin.MixinEnvironment.getDefaultEnvironment().getSide()
                    == org.spongepowered.asm.mixin.MixinEnvironment.Side.SERVER;
        if (mixinClassName.startsWith("com.gtl.enhancedcore.mixin.jeiguess.client."))
            return hasClass(targetClassName);
        if (mixinClassName.startsWith("com.gtl.enhancedcore.mixin.extendedae.client."))
            return hasClass(targetClassName);
        if (mixinClassName.equals("com.gtl.enhancedcore.mixin.ftbquests.NanoForgeQuestDisplayMixin"))
            return hasClass(targetClassName);
        if (mixinClassName.startsWith("com.gtl.enhancedcore.mixin.ftbquests.client."))
            return hasClass(targetClassName);
        if (!ForeignMachineMixinPolicy.shouldApply(MachineOverrideConfig.current(), mixinClassName)) return false;
        if (!OptionalUiMixinPolicy.shouldApply(targetClassName, mixinClassName, PerformanceMixinPlugin::hasClass)) return false;
        if (FtbMapBiomeScratchBinding.MIXIN.equals(mixinClassName)) return hasClass(targetClassName);
        if (mixinClassName.endsWith(".MapRegionPackedImageMixin") || mixinClassName.endsWith(".BloomPendingPruneMixin")
                || mixinClassName.endsWith(".BloomChunkProductionMixin"))
            return hasClass(targetClassName);
        if (mixinClassName.startsWith("com.gtl.enhancedcore.mixin.ae2ct.client.")
                || mixinClassName.startsWith("com.gtl.enhancedcore.mixin.jer.client."))
            return hasClass(targetClassName);
        if (mixinClassName.endsWith(".GridEnergyHatchUlvMixin")
                || mixinClassName.endsWith(".GridEnergyHatchScriptRecipesMixin")) return hasClass(targetClassName);
        if (mixinClassName.endsWith(".GridEnergyHatchGeneratedRecipesMixin"))
            return hasClass("dev.latvian.mods.kubejs.recipe.RecipesEventJS");
        if (mixinClassName.endsWith(".WorldFragmentRecipesMixin") || mixinClassName.endsWith(".GridEnergyHatchPackRecipesMixin"))
            return !hasClass("dev.latvian.mods.kubejs.recipe.RecipesEventJS");
        if (mixinClassName.endsWith(".WorldFragmentScriptRecipesMixin"))
            return hasClass("dev.latvian.mods.kubejs.recipe.RecipesEventJS");
        if (GRID_HATCH_MIXIN.equals(mixinClassName)
                || AdvancedHatchLaserRecipeCompatibility.MARKER.equals(mixinClassName))
            return hasClass(targetClassName);
        if (mixinClassName.startsWith("com.gtl.enhancedcore.mixin.ae2.remote."))
            return hasClass(targetClassName);
        if (mixinClassName.equals("com.gtl.enhancedcore.mixin.travelanchors.TravelAnchorRangeMixin"))
            return hasClass(targetClassName);
        if (LibXInteractionStack.MARKER.equals(mixinClassName))
            return hasClass("org.moddingx.libx.impl.libxcore.CoreInteract")
                    && hasClass("questsadditions.mixin.MixinPlayerInteractionManager");
        return true;
    }

    private static boolean hasClass(String className) {
        return PerformanceMixinPlugin.class.getClassLoader().getResource(className.replace('.', '/') + ".class") != null;
    }

    @Override public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {}
    @Override public List<String> getMixins() { return null; }

    @Override
    public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
        if (targetClassName.equals("net.minecraft.Util")) ClientThreadSettings.configureBackground();
        if (LibXInteractionStack.MARKER.equals(mixinClassName)) LibXInteractionStack.preApply(targetClass);
    }

    @Override
    public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
        if (AllTheLeaksChunkTracking.MIXIN.equals(mixinClassName))
            AllTheLeaksChunkTracking.bind(targetClass, mixinClassName);
        if (AdvancedHatchLaserRecipeCompatibility.MARKER.equals(mixinClassName))
            AdvancedHatchLaserRecipeCompatibility.transform(targetClass);
        if (AddSkyTearsRecipeCompatibility.MARKER.equals(mixinClassName))
            AddSkyTearsRecipeCompatibility.transform(targetClass);
        if (mixinClassName.equals("com.gtl.enhancedcore.mixin.gtladditions.client.StructureTierEmiCompatibilityMixin")
                && !hasClass("dev.emi.emi.api.stack.EmiStack")) {
            for (var method : targetClass.methods) {
                if (!method.name.equals("getXEIIngredientOverMouse") || !method.desc.equals("(DD)Ljava/lang/Object;")) {
                    continue;
                }
                for (var instruction : method.instructions.toArray()) {
                    if (instruction instanceof MethodInsnNode call && call.getOpcode() == Opcodes.INVOKESTATIC
                            && call.owner.equals("dev/emi/emi/api/stack/EmiStack") && call.name.equals("of")
                            && call.desc.equals("(Lnet/minecraft/world/item/ItemStack;)Ldev/emi/emi/api/stack/EmiStack;")) {
                        // Leave the ItemStack on the stack so Forge can merge the return paths without EMI.
                        method.instructions.remove(call);
                        break;
                    }
                }
            }
        }
        if ("com.gtl.enhancedcore.mixin.parallelcheck.OrdinaryStockMixin".equals(mixinClassName))
            com.gtl.enhancedcore.common.parallelcheck.OrdinaryStockBinding.bind(targetClass);
        OverlimitCraftingHostBinding.postApply(targetClass, mixinClassName);
        ExPatternTerminalExtras.postApply(targetClassName, targetClass, mixinClassName);
        MultiblockPreviewLaziness.postApply(targetClassName, targetClass, mixinClassName);
        GtRecipeIndexFactoryBinding.bind(targetClass, mixinClassName);
        JerMobWorldLaziness.postApply(targetClassName, targetClass, mixinClassName);
        GtlFtbRectangleClaim.postApply(targetClassName, targetClass, mixinClassName);
        VoxelRegionPacketStats.postApply(targetClass, mixinClassName);
        FtbMapBiomeScratchBinding.bind(targetClass, mixinClassName);
    }
}
