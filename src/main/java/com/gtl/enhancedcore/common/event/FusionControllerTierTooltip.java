package com.gtl.enhancedcore.common.event;

import com.gtl.enhancedcore.GTLEnhancedcore;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.entity.player.ItemTooltipEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

/** The actual research input and the one in JEI carry the same paid tier. */
@Mod.EventBusSubscriber(modid=GTLEnhancedcore.MOD_ID, value=Dist.CLIENT)
public final class FusionControllerTierTooltip {
    private static final String[] VOLTAGES={"LuV","ZPM","UV","UHV","UEV"};
    private FusionControllerTierTooltip() {}
    @SubscribeEvent public static void describe(ItemTooltipEvent e) {
        var item=e.getItemStack(); var id=ForgeRegistries.ITEMS.getKey(item.getItem());
        if(id==null || !id.getNamespace().equals(GTLEnhancedcore.MOD_ID) ||
           !(id.getPath().equals("fusion_reactor_series")||id.getPath().equals("compressed_fusion_reactor_series"))) return;
        var state=item.getTagElement("gtladditionsStructureTier"); int tier=state==null?1:state.getInt("unlocked");
        if(tier<1 || tier>5 || (state!=null && state.getLongArray("payment").length!=0)) return;
        e.getToolTip().add(Math.min(1,e.getToolTip().size()),
          Component.translatable("gtladditions.structure_tier.unlocked",tier).append(" · "+VOLTAGES[tier-1])
                   .withStyle(ChatFormatting.AQUA));
    }
}