package com.gtl.enhancedcore.mixin.performance.client;

import com.gtl.enhancedcore.client.performance.SectionUpdateBudget;
import net.minecraft.client.Minecraft;
import net.minecraft.util.thread.ReentrantBlockableEventLoop;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(Minecraft.class)
abstract class SectionUpdateDrainMixin extends ReentrantBlockableEventLoop<Runnable> {
    protected SectionUpdateDrainMixin(String name) { super(name); }

    @Redirect(method = "runTick", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/Minecraft;runAllTasks()V"), require = 1, allow = 1)
    private void enhanced$budgetBulkChanges(Minecraft client) {
        if (client.level == null || client.player == null || client.getOverlay() != null
                || client.screen != null || client.isPaused()) runAllTasks();
        else SectionUpdateBudget.drain(client);
    }
}
