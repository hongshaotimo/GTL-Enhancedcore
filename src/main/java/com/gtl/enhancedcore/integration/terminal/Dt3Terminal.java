package com.gtl.enhancedcore.integration.terminal;

import com.gregtechceu.gtceu.api.GTCEuAPI;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gtl.enhancedcore.common.machine.dt3.Dt3Machine;
import com.gtl.enhancedcore.common.performance.Dt3TerminalGuard;
import com.gtl.enhancedcore.common.performance.TerminalBuildTasks;
import com.gtl.enhancedcore.common.structure.Dt3Pattern;
import com.gtl.enhancedcore.common.structure.StructureData;
import com.gtl.enhancedcore.mixin.gtceu.BlockPatternAccessor;
import com.hepdd.gtmthings.common.item.AdvancedTerminalBehavior;
import com.lowdragmc.lowdraglib.utils.BlockInfo;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Function;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.Block;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.registries.ForgeRegistries;
import org.gtlcore.gtlcore.api.pattern.AdvancedBlockPattern;
import org.gtlcore.gtlcore.common.item.UltimateTerminalBehavior.AutoBuildSetting;

/** Freeze one choice per invocation, including across UltimateTerminal's queued ticks. */
public final class Dt3Terminal {
    static final int COUNT = 704;
    private Dt3Terminal() {}

    private static Block block(String id) {
        return ForgeRegistries.BLOCKS.getValue(new ResourceLocation(id));
    }

    private static final class Layout {
        static final Block FIXED = block("kubejs:uruium_coil_block");
        static final List<Block> TIERS = List.of(block("gtceu:heatproof_machine_casing"),
                block("kubejs:infinity_coil_block"), block("kubejs:hypogen_coil_block"), block("kubejs:eternity_coil_block"));
        static final List<BlockPos> CENTRAL = central();

        private static List<BlockPos> central() {
            var points = new ArrayList<BlockPos>(COUNT);
            int[] depth = {0};
            try {
                StructureData.read(Dt3Pattern.class.getResourceAsStream(Dt3Pattern.ROOT + ".pattern.gz")).forEachAisle(rows -> {
                    for (int y = 0; y < rows.length; y++) {
                        String row = rows[y];
                        for (int x = row.indexOf('Z'); x >= 0; x = row.indexOf('Z', x + 1))
                            points.add(new BlockPos(x, y, depth[0]));
                    }
                    depth[0]++;
                });
            } catch (IOException failure) {
                throw new UncheckedIOException(failure);
            }
            return List.copyOf(points);
        }
    }

    private static boolean central(BlockInfo[] options) {
        if (options == null || options.length != 4) return false;
        for (int i = 0; i < 4; i++)
            if (!options[i].getBlockState().is(Layout.TIERS.get((i + 1) % 4))) return false;
        return true;
    }

    private static int sample(ItemStack stack) {
        for (int i = 0; i < Layout.TIERS.size(); i++)
            if (stack.is(Layout.TIERS.get(i).asItem())) return i;
        return -1;
    }

    private static int selected(AutoBuildSetting ultimate, int coilTier) {
        if (ultimate != null) {
            BlockInfo[] choices = Layout.TIERS.stream().skip(1)
                    .map(b -> BlockInfo.fromBlockState(b.defaultBlockState())).toArray(BlockInfo[]::new);
            var result = ultimate.apply(choices);
            return result.size() == 1 ? Math.max(0, sample(result.get(0))) : 0;
        }
        if (coilTier <= 0 || coilTier >= GTCEuAPI.HEATING_COILS.size()) return 0;
        return GTCEuAPI.HEATING_COILS.entrySet().stream()
                .sorted(Comparator.comparingInt(e -> e.getKey().getTier())).skip(coilTier).findFirst()
                .map(e -> Math.max(0, Layout.TIERS.indexOf(e.getValue().get()))).orElse(0);
    }

    static boolean tell(ServerPlayer player, String key, Object... args) {
        player.displayClientMessage(Component.translatable("gtl_enhancedcore.dt3.terminal." + key, args), false);
        return true;
    }

    public static boolean use(UseOnContext context, Function<ItemStack, AutoBuildSetting> readUltimate) {
        if (context.getPlayer() == null || !context.getPlayer().isShiftKeyDown()
                || !(MetaMachine.getMachine(context.getLevel(), context.getClickedPos()) instanceof Dt3Machine forge))
            return false;
        if (context.getLevel().isClientSide) return readUltimate == null && forge.isFormed();
        if (!(context.getPlayer() instanceof ServerPlayer player) || !Dt3Pattern.matches(forge.getPattern())) return false;
        ItemStack terminal = context.getItemInHand();
        AutoBuildSetting ultimate = readUltimate == null ? null : readUltimate.apply(terminal);
        if (ultimate != null && ultimate.isDismantleMode()) return false;
        if (context.getHand() != InteractionHand.MAIN_HAND || player instanceof FakePlayer
                || player.isSpectator() || !player.mayBuild()) return tell(player, "denied");
        if (Dt3TerminalGuard.busy(player, forge)) return tell(player, "idle");
        int sample = sample(player.getOffhandItem());
        boolean formed = forge.isFormed();
        if (formed && sample <= 0) return tell(player, "sample");
        if (formed && forge.dt3().hasWork()) return tell(player, "idle");

        var access = (BlockPatternAccessor) forge.getPattern();
        var center = access.enhanced$getCenterOffset();
        var grid = access.gtlEnhancedcore$getBlockMatches();
        boolean flip = formed || ultimate == null ? forge.isFlipped() : ultimate.isFlipped();
        var level = player.serverLevel();
        var positions = new ArrayList<BlockPos>(COUNT);
        int current = -1;
        if (Layout.CENTRAL.size() != COUNT) return tell(player, "invalid");
        for (BlockPos local : Layout.CENTRAL) {
            var rule = grid[local.getZ()][local.getY()][local.getX()];
            if (rule.common.size() != 1 || rule.common.get(0).candidates == null
                    || !central(rule.common.get(0).candidates.get())) return tell(player, "invalid");
            var pos = forge.getPos().offset(access.enhanced$chamberOffset(local.getX() - center[0],
                    local.getY() - center[1], local.getZ() - center[4], forge.getFrontFacing(), forge.getUpwardsFacing(), flip));
            if (!level.hasChunkAt(pos)) return tell(player, "loaded");
            var state = level.getBlockState(pos);
            if (!formed && state.isAir()) continue;
            int tier = Layout.TIERS.indexOf(state.getBlock());
            if (tier < 0 || current >= 0 && current != tier || state.hasBlockEntity()) return tell(player, "invalid");
            current = tier;
            positions.add(pos);
        }
        if (formed) {
            if (sample <= current) return tell(player, "sample");
            return Dt3Upgrade.schedule(player, forge, positions, Layout.TIERS.get(current), Layout.TIERS.get(sample));
        }
        var tag = terminal.getOrCreateTag();
        int tier = current >= 0 ? current : sample >= 0 ? sample : selected(ultimate, tag.getInt("CoilTier"));
        var target = Layout.TIERS.get(tier);
        tell(player, "build", target.getName());
        if (ultimate != null) {
            var pattern = AdvancedBlockPattern.getAdvancedBlockPattern(forge.getPattern());
            var setting = new AutoBuildSetting() {
                @Override public List<ItemStack> apply(BlockInfo[] options) {
                    return central(options) ? List.of(new ItemStack(target)) : ultimate.apply(options);
                }
            };
            setting.setAeMode(ultimate.isAeMode());
            setting.setBoundAE(ultimate.getBoundAE());
            setting.setFlipped(flip);
            setting.setRepeatCount(ultimate.getRepeatCount());
            setting.setNoHatchMode(ultimate.isNoHatchMode());
            // Never run upstream's global replace pass against DT-3, even on an incomplete machine.
            if (pattern == null || !TerminalBuildTasks.trySubmit(pattern, player, forge.getMultiblockState(), setting, context))
                return tell(player, "denied");
        } else {
            var pattern = com.hepdd.gtmthings.api.pattern.AdvancedBlockPattern.getAdvancedBlockPattern(forge.getPattern());
            if (pattern == null) return tell(player, "denied");
            var setting = new AdvancedTerminalBehavior.AutoBuildSetting() {
                @Override public List<ItemStack> apply(BlockInfo[] options) {
                    if (central(options)) return List.of(new ItemStack(target));
                    // GTMThings omits the last candidate in auto mode, even a singleton coil.
                    if (options != null && options.length == 1 && options[0].getBlockState().is(Layout.FIXED))
                        return List.of(new ItemStack(Layout.FIXED));
                    return super.apply(options);
                }
            };
            setting.setRepeatCount(tag.getInt("RepeatCount"));
            setting.setNoHatchMode(tag.getInt("NoHatchMode"));
            pattern.autoBuild(player, forge.getMultiblockState(), setting);
        }
        return true;
    }
}
