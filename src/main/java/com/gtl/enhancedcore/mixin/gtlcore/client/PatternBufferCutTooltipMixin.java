package com.gtl.enhancedcore.mixin.gtlcore.client;

import com.gtl.enhancedcore.common.patterncut.PatternCutService;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import org.gtlcore.gtlcore.common.item.MEPatternBufferCutBehavior;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = MEPatternBufferCutBehavior.class, remap = false)
public abstract class PatternBufferCutTooltipMixin {
    @Inject(method = "appendHoverText", at = @At("HEAD"), cancellable = true)
    private void enhancedcore$transferTip(ItemStack stack, Level level, List<Component> tips, TooltipFlag flag,
                               CallbackInfo ci) {
        tips.add(PatternCutService.text("hint").withStyle(ChatFormatting.DARK_AQUA));
        tips.add(PatternCutService.text("default_smart_hint").withStyle(ChatFormatting.WHITE));
        tips.add(PatternCutService.text("menu_hint").withStyle(ChatFormatting.WHITE));
        tips.add(Component.translatable("tooltip.gtl_enhancedcore.pattern_buffer_cut.iv_idle_transfer")
                .withStyle(ChatFormatting.YELLOW));
        tips.add(PatternCutService.text("mirror_hint").withStyle(ChatFormatting.YELLOW));
        if (Screen.hasShiftDown()) {
            tips.add(PatternCutService.text("direct_hint").withStyle(ChatFormatting.GRAY));
            tips.add(PatternCutService.text("storage_hint").withStyle(ChatFormatting.GRAY));
        } else {
            tips.add(Component.translatable("tooltip.gtl_enhancedcore.hold_shift").withStyle(ChatFormatting.DARK_GRAY));
        }
        ci.cancel();
    }
}
