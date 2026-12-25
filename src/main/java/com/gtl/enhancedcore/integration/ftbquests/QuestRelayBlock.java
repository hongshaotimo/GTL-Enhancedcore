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
import net.minecraft.world.entity.LivingEntity;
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
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.ModList;

public final class QuestRelayBlock extends Block implements EntityBlock {
    public static BlockEntry<QuestRelayBlock> BLOCK;
    static BlockEntityEntry<QuestRelayEntity> entity;

    public static void init() {
        if (BLOCK != null) return;
        BLOCK = GTLEnhancedcore.REGISTRATE.block("me_quest_relay", QuestRelayBlock::new)
                .properties(p -> p.mapColor(MapColor.METAL).strength(2.0F, 6.0F).sound(SoundType.METAL)
                        .lightLevel(state -> state.getValue(BlockStateProperties.LIT) ? 5 : 0))
                .blockstate(NonNullBiConsumer.noop()).loot(NonNullBiConsumer.noop())
                .item().model(NonNullBiConsumer.noop()).build().register();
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
        if (placer instanceof ServerPlayer player && level.getBlockEntity(pos) instanceof QuestRelayEntity relay)
            relay.bind(player);
    }

    @Override public void appendHoverText(ItemStack stack, BlockGetter level, List<Component> lines, TooltipFlag flag) {
        for (String suffix : List.of("intro", "cpu", "pending", "submit", "reward")) {
            String key = "tooltip.gtl_enhancedcore.me_quest_relay." + suffix;
            lines.add(Component.translatable(key).withStyle(MachineTooltips.rowColor(key)));
        }
        lines.add(PlayerTooltipStyles.rainbow("tooltip.gtl_enhancedcore.credit_added"));
    }
}
