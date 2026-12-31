package com.gtl.enhancedcore.common.processreview;

import static com.gtl.enhancedcore.common.processreview.ReviewData.tr;

import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.common.util.PlayerTooltipStyles;
import com.gtl.enhancedcore.common.util.TooltipPolicy;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = GTLEnhancedcore.MOD_ID)
public final class ProcessTerminalItem extends Item {
    public ProcessTerminalItem(Properties properties) { super(properties.stacksTo(1)); }

    @Override public InteractionResultHolder<ItemStack> use(Level world, Player player, InteractionHand hand) {
        if (player instanceof ServerPlayer server) ReviewScanner.open(server, hand, null);
        return InteractionResultHolder.sidedSuccess(player.getItemInHand(hand), world.isClientSide());
    }

    @Override public InteractionResult useOn(UseOnContext context) {
        if (context.getPlayer() instanceof ServerPlayer player) {
            var hand = context.getHand();
            var pos = context.getClickedPos();
            if (player.isShiftKeyDown()) ReviewAccess.bind(player, hand, pos, context.getClickedFace());
            else ReviewScanner.open(player, hand, pos);
        }
        return InteractionResult.sidedSuccess(context.getLevel().isClientSide());
    }

    @SubscribeEvent public static void onClick(PlayerInteractEvent.RightClickBlock event) {
        if (event.getItemStack().getItem() instanceof ProcessTerminalItem) {
            event.setUseBlock(Event.Result.DENY);
            event.setUseItem(Event.Result.ALLOW);
        }
    }

    @Override public void appendHoverText(ItemStack stack, Level level, List<Component> lines, TooltipFlag flag) {
        lines.add(tr("item.use").withStyle(ChatFormatting.DARK_AQUA));
        for (String key : List.of("bind", "open", "target", "read"))
            lines.add(tr("item." + key).withStyle(ChatFormatting.WHITE));
        var anchor = ReviewAccess.anchor(stack);
        if (anchor != null) lines.add(tr("item.bound", anchor.dimension(), anchor.pos().toShortString()).withStyle(ChatFormatting.GRAY));
        lines.add(PlayerTooltipStyles.rainbow(TooltipPolicy.CREDIT_KEY));
    }
}
