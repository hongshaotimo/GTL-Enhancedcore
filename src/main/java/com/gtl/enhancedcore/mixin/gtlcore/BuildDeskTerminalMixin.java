package com.gtl.enhancedcore.mixin.gtlcore;

import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IMultiController;
import com.gtl.enhancedcore.common.builddesk.BuildDesk;
import com.gtl.enhancedcore.common.builddesk.TerminalMenu;
import com.lowdragmc.lowdraglib.gui.widget.Widget;
import com.lowdragmc.lowdraglib.gui.widget.WidgetGroup;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.Block;
import org.gtlcore.gtlcore.common.item.UltimateTerminalBehavior;
import org.gtlcore.gtlcore.common.item.UltimateTerminalBehavior.AutoBuildSetting;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = UltimateTerminalBehavior.class, remap = false)
public abstract class BuildDeskTerminalMixin {
    @Shadow private AutoBuildSetting getAutoBuildSetting(ItemStack stack) { throw new AssertionError(); }

    @Shadow private static boolean isTierSelected(ItemStack tool, String type, int i) { throw new AssertionError(); }
    @Shadow private static Block setTierSelection(ItemStack tool, String type, int i) { throw new AssertionError(); }

    @ModifyConstant(method = "createUI", constant = @Constant(intValue = 169), require = 1)
    private int desk$height(int original) { return TerminalMenu.HEIGHT; }

    @Inject(method = "createWidget", at = @At("RETURN"), require = 1)
    private void desk$settings(Player player, CallbackInfoReturnable<Widget> cir) {
        var tool = player.getMainHandItem();
        TerminalMenu.attach((WidgetGroup) cir.getReturnValue(), player, this::getAutoBuildSetting,
                (type,i) -> isTierSelected(tool,type,i), (type,i) -> setTierSelection(tool,type,i));
    }

    @Inject(method = "useOn", at = @At(value = "INVOKE",
            target = "Lorg/gtlcore/gtlcore/common/item/UltimateTerminalBehavior;getAutoBuildSetting(Lnet/minecraft/world/item/ItemStack;)Lorg/gtlcore/gtlcore/common/item/UltimateTerminalBehavior$AutoBuildSetting;"),
            cancellable = true, require = 1)
    private void desk$build(UseOnContext context, CallbackInfoReturnable<InteractionResult> cir) {
        if (context.getHand() == InteractionHand.MAIN_HAND && context.getPlayer() instanceof ServerPlayer p
                && MetaMachine.getMachine(p.serverLevel(), context.getClickedPos()) instanceof IMultiController c
                && BuildDesk.configured(p, c, getAutoBuildSetting(p.getMainHandItem()))) {
            cir.setReturnValue(InteractionResult.CONSUME);
        }
    }
}
