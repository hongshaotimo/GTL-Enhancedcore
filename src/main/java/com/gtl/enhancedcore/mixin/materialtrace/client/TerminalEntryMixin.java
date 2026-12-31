package com.gtl.enhancedcore.mixin.materialtrace.client;

import appeng.client.gui.AEBaseScreen;
import appeng.client.gui.me.common.MEStorageScreen;
import appeng.client.gui.me.crafting.CraftConfirmScreen;
import appeng.client.gui.me.crafting.CraftingCPUScreen;
import appeng.client.gui.style.ScreenStyle;
import appeng.menu.AEBaseMenu;
import com.gtl.enhancedcore.client.materialtrace.MaterialClient;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import org.gtlcore.gtlcore.client.ae2.wireless.ThroughputMonitorTerminalScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = {MEStorageScreen.class, ThroughputMonitorTerminalScreen.class,
        CraftingCPUScreen.class, CraftConfirmScreen.class}, remap = false)
abstract class TerminalEntryMixin extends AEBaseScreen<AEBaseMenu> {
    protected TerminalEntryMixin(AEBaseMenu menu, Inventory inv, Component title, ScreenStyle style) {
        super(menu, inv, title, style);
    }
    @Inject(method = "<init>", at = @At("TAIL"), require = 1)
    private void material$entry(CallbackInfo ci) { addToLeftToolbar(MaterialClient.button(this)); }
}
