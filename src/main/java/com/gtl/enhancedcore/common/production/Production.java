package com.gtl.enhancedcore.common.production;

import com.gregtechceu.gtceu.api.GTCEuAPI;
import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.data.RotationState;
import com.gregtechceu.gtceu.api.machine.MachineDefinition;
import com.gregtechceu.gtceu.client.renderer.machine.OverlayTieredActiveMachineRenderer;
import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.common.util.*;
import com.tterrag.registrate.util.entry.ItemEntry;
import dev.ftb.mods.ftbchunks.api.*;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.*;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraftforge.event.BuildCreativeModeTabContentsEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;

@Mod.EventBusSubscriber(modid=GTLEnhancedcore.MOD_ID)
public final class Production extends Item {
    public static ItemEntry<Production> meter;
    public static MachineDefinition hatch;

    private Production(Properties props){super(props.stacksTo(1));}
    public static Component tr(String key,Object... args){
        return Component.translatable("gtl_enhancedcore.production."+key,args);
    }
    public static void init(){
        if(meter!=null)return;
        meter=GTLEnhancedcore.REGISTRATE.item("me_production_meter",Production::new)
                .model(com.tterrag.registrate.util.nullness.NonNullBiConsumer.noop()).register();
        var bus=FMLJavaModLoadingContext.get().getModEventBus();
        bus.addGenericListener(MachineDefinition.class,
                (GTCEuAPI.RegisterEvent<ResourceLocation, MachineDefinition> e)->registerPart());
        bus.addListener((BuildCreativeModeTabContentsEvent e)->{
            if(e.getTab()==GTLEnhancedcore.MAIN_TAB.get()){
                e.accept(meter.get());e.accept(hatch.asStack());
            }
        });
        ProductionNetwork.register();
    }
    private static void registerPart(){
        if(hatch!=null)return;
        hatch=GTLEnhancedcore.REGISTRATE.machine("me_passive_production_hatch",PassiveHatch::new)
                .langValue("ME Passive Production Hatch").tier(GTValues.IV).rotationState(RotationState.ALL)
                .abilities(PassiveHatch.ABILITY)
                .renderer(()->new OverlayTieredActiveMachineRenderer(GTValues.IV,
                        GTLEnhancedcore.id("block/machine/part/production"),
                        GTLEnhancedcore.id("block/machine/part/production_active")))
                .tooltipBuilder(MachineTooltips.create("me_passive_production_hatch")).register();
    }
    @Override public void appendHoverText(ItemStack stack,Level level,List<Component> lines,TooltipFlag flag){
        lines.add(tr("meter.intro").copy().withStyle(ChatFormatting.DARK_AQUA));
        lines.add(tr("meter.use").copy().withStyle(ChatFormatting.WHITE));
        lines.add(tr("meter.limit").copy().withStyle(ChatFormatting.WHITE));
        lines.add(PlayerTooltipStyles.rainbow(TooltipPolicy.CREDIT_KEY));
    }
    static boolean permitted(ServerPlayer player,InteractionHand hand,BlockPos pos) {
        var level=player.serverLevel();
        return player.isAlive()&&!player.isSpectator()&&level.getWorldBorder().isWithinBounds(pos)
                &&level.getChunkSource().getChunkNow(pos.getX()>>4,pos.getZ()>>4)!=null
                &&FTBChunksAPI.api().isManagerLoaded()&&level.mayInteract(player,pos)
                &&appeng.util.Platform.hasPermissions(new appeng.api.util.DimensionalBlockPos(level,pos),player)
                &&!FTBChunksAPI.api().getManager().shouldPreventInteraction(player,hand,pos,Protection.INTERACT_BLOCK,null);
    }
    @Override public InteractionResult useOn(UseOnContext ctx){
        if(ctx.getPlayer() instanceof ServerPlayer sp)ProductionNetwork.open(sp,ctx.getHand(),ctx.getClickedPos(),false);
        return InteractionResult.sidedSuccess(ctx.getLevel().isClientSide());
    }
    @SubscribeEvent public static void click(PlayerInteractEvent.RightClickBlock e) {
        if(e.getItemStack().getItem() instanceof Production){
            e.setUseBlock(Event.Result.DENY);e.setUseItem(Event.Result.ALLOW);
        }else if(hatch!=null&&e.getHand()==InteractionHand.MAIN_HAND&&e.getItemStack().isEmpty()
                &&e.getLevel().getBlockState(e.getPos()).is(hatch.getBlock())){
            if(e.getEntity() instanceof ServerPlayer sp)ProductionNetwork.open(sp,e.getHand(),e.getPos(),true);
            e.setCanceled(true);e.setCancellationResult(InteractionResult.sidedSuccess(e.getLevel().isClientSide()));
        }
    }
}
