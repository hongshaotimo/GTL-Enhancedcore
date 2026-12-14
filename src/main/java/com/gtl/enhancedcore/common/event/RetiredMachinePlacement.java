package com.gtl.enhancedcore.common.event;

import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.common.registration.RetiredMachines;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

/** Reject placing retired components through normal player and automation paths. */
@Mod.EventBusSubscriber(modid = GTLEnhancedcore.MOD_ID)
public final class RetiredMachinePlacement {
    private RetiredMachinePlacement() {}
    @SubscribeEvent
    public static void place(BlockEvent.EntityPlaceEvent event) {
        var id = ForgeRegistries.BLOCKS.getKey(event.getPlacedBlock().getBlock());
        if (id != null && RetiredMachines.hidden(id.toString())) event.setCanceled(true);
    }
}
