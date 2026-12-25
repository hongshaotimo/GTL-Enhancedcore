package com.gtl.enhancedcore.client.renderer;
import com.gtl.enhancedcore.GTLEnhancedcore;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterShadersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
@Mod.EventBusSubscriber(modid=GTLEnhancedcore.MOD_ID, value=Dist.CLIENT, bus=Mod.EventBusSubscriber.Bus.MOD)
public final class Frs1Registration {
 private static RegisterShadersEvent last;
 @SubscribeEvent public static void shaders(RegisterShadersEvent event) { if(last==event)return; last=event; FusionSeriesRenderer.Registration.shaders(event); }
}