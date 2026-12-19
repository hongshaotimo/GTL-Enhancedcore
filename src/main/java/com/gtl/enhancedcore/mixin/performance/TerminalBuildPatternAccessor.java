package com.gtl.enhancedcore.mixin.performance;

import appeng.api.networking.IGrid;
import com.gregtechceu.gtceu.api.pattern.MultiblockState;
import com.gregtechceu.gtceu.api.pattern.TraceabilityPredicate;
import com.lowdragmc.lowdraglib.utils.BlockInfo;
import java.util.List;
import java.util.Map;
import java.util.function.BiPredicate;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluid;
import net.minecraftforge.items.IItemHandler;
import org.gtlcore.gtlcore.api.pattern.AdvancedBlockPattern;
import org.gtlcore.gtlcore.api.pattern.PatternGroups;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(value = AdvancedBlockPattern.class, remap = false)
public interface TerminalBuildPatternAccessor {
    @Accessor("groups") PatternGroups enhanced$groups();
    @Invoker("getConfiguredRepetitions") int[] enhanced$repetitions(int requested);
    @Invoker("controllerDepth") int enhanced$controllerDepth(int[] order);
    @Invoker("clearWorldState") void enhanced$clear(MultiblockState state);
    @Invoker("updateWorldState") void enhanced$update(MultiblockState state, BlockPos pos, TraceabilityPredicate predicate);
    @Invoker("findBestGrid") IGrid enhanced$grid(Level level, Player player, GlobalPos bound);
    @Invoker("getFluid") Fluid enhanced$fluid(ItemStack stack);
    @Invoker("resetFacing") void enhanced$resetFacing(BlockPos pos, BlockState current, Direction front,
            BiPredicate<BlockPos, Direction> free, Consumer<BlockState> update);

    @Invoker("buildCandidates")
    static BlockInfo[] enhanced$candidates(Map<Supplier<BlockInfo[]>, BlockInfo[]> cache, Supplier<BlockInfo[]> supplier) {
        throw new AssertionError();
    }

    @Invoker("isExactState")
    static boolean enhanced$exact(BlockInfo info) { throw new AssertionError(); }

    @Invoker("curioItemHandlers")
    static List<IItemHandler> enhanced$curios(Player player) { throw new AssertionError(); }
}
