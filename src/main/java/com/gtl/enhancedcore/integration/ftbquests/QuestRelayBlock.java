package com.gtl.enhancedcore.integration.ftbquests;

import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.common.util.MachineTooltips;
import com.gtl.enhancedcore.common.util.PlayerTooltipStyles;
import com.tterrag.registrate.util.entry.BlockEntityEntry;
import com.tterrag.registrate.util.entry.BlockEntry;
import com.tterrag.registrate.util.nullness.NonNullBiConsumer;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;

public final class QuestRelayBlock extends Block implements EntityBlock {
    public static BlockEntry<QuestRelayBlock> BLOCK;
    static BlockEntityEntry<QuestRelayEntity> entity;

    public static void init() {
        if (BLOCK != null) return;
        QuestRelayMenu.register(FMLJavaModLoadingContext.get().getModEventBus());
        BLOCK = GTLEnhancedcore.REGISTRATE.block("me_quest_relay", QuestRelayBlock::new)
                .properties(p -> p.mapColor(MapColor.METAL).strength(2.0F, 6.0F).sound(SoundType.METAL)
                        .lightLevel(state -> state.getValue(BlockStateProperties.LIT) ? 5 : 0))
                .blockstate(NonNullBiConsumer.noop()).loot(NonNullBiConsumer.noop())
                .item(RelayItem::new).model(NonNullBiConsumer.noop()).build().register();
        entity = GTLEnhancedcore.REGISTRATE.blockEntity("me_quest_relay", QuestRelayEntity::new)
                .validBlocks(BLOCK).register();
        if (ModList.get().isLoaded("ftbquests")) {
            MinecraftForge.EVENT_BUS.addListener(QuestRelay::tick);
            MinecraftForge.EVENT_BUS.addListener(QuestRelay::stop);
        }
    }

    private QuestRelayBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(BlockStateProperties.LIT, false));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(BlockStateProperties.LIT);
    }

    @Override public QuestRelayEntity newBlockEntity(BlockPos pos, BlockState state) {
        return entity.create(pos, state);
    }

    @Override public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity placer, ItemStack stack) {
        if (placer instanceof ServerPlayer player && level.getBlockEntity(pos) instanceof QuestRelayEntity relay) {
            relay.bind(player);
            relay.configure(QuestRelayOption.read(stack.getTag()));
        }
    }

    @Override public List<ItemStack> getDrops(BlockState state, LootParams.Builder params) {
        var drops = super.getDrops(state, params);
        if (params.getOptionalParameter(LootContextParams.BLOCK_ENTITY) instanceof QuestRelayEntity relay)
            for (var stack : drops) if (stack.is(asItem())) QuestRelayOption.write(stack, relay.disabled());
        return drops;
    }

    @Override public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player,
                                            InteractionHand hand, BlockHitResult hit) {
        if (player instanceof ServerPlayer server && level.getBlockEntity(pos) instanceof QuestRelayEntity relay)
            QuestRelayMenu.open(server, hand, relay);
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    private static final class RelayItem extends BlockItem {
        RelayItem(QuestRelayBlock block, Properties properties) { super(block, properties); }

        @Override public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
            if (player instanceof ServerPlayer server) QuestRelayMenu.open(server, hand, null);
            return InteractionResultHolder.sidedSuccess(player.getItemInHand(hand), level.isClientSide);
        }
    }

    @Override public void appendHoverText(ItemStack stack, BlockGetter level, List<Component> lines, TooltipFlag flag) {
        int disabled = QuestRelayOption.read(stack.getTag());
        String reward = QuestRelayOption.DEPOSIT.enabled(disabled) ? "reward" : "reward_bag";
        for (String suffix : List.of("intro", "cpu", "pending", "submit", reward, "settings")) {
            String key = "tooltip.gtl_enhancedcore.me_quest_relay." + suffix;
            lines.add(Component.translatable(key).withStyle(MachineTooltips.rowColor(key)));
        }
        lines.add(PlayerTooltipStyles.rainbow("tooltip.gtl_enhancedcore.credit_added"));
    }
}
