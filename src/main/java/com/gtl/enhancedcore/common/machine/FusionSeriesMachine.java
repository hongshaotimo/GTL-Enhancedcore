package com.gtl.enhancedcore.common.machine;

import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.gui.fancy.TabsWidget;
import com.gregtechceu.gtceu.api.machine.IMachineBlockEntity;
import com.gregtechceu.gtceu.api.machine.feature.IDropSaveMachine;
import com.gregtechceu.gtceu.api.machine.feature.IMachineLife;
import com.gregtechceu.gtceu.common.machine.multiblock.electric.FusionReactorMachine;
import com.gtl.enhancedcore.common.config.MachineOverrideConfig;
import com.gtl.enhancedcore.common.recipe.FusionParallelPolicy;
import com.gtl.enhancedcore.common.structure.FusionSeriesPattern;
import com.gtladd.gtladditions.api.machine.feature.IStructureTierMachine;
import com.gtladd.gtladditions.api.machine.feature.StructureTierSpec;
import com.gtladd.gtladditions.api.machine.feature.TierCondition;
import com.gtl.enhancedcore.common.structure.FusionDirectBudget;
import com.gtladd.gtladditions.api.machine.feature.TierRequirement;
import com.gtladd.gtladditions.api.machine.gui.StructureTierPage;
import com.gtladd.gtladditions.common.machine.trait.StructureTierTrait;
import com.lowdragmc.lowdraglib.syncdata.annotation.DescSynced;
import com.lowdragmc.lowdraglib.syncdata.annotation.Persisted;
import com.lowdragmc.lowdraglib.syncdata.field.ManagedFieldHolder;
import java.util.List;
import java.util.Set;
import java.util.stream.IntStream;
import kotlin.Unit;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;

/** One physical computer, one native activation/payment ledger, five ordinary fusion tiers. */
public final class FusionSeriesMachine extends FusionReactorMachine
        implements IStructureTierMachine, IDropSaveMachine, IMachineLife, FusionSeriesVisual {
    private static final ManagedFieldHolder FIELDS =
            new ManagedFieldHolder(FusionSeriesMachine.class, FusionReactorMachine.MANAGED_FIELD_HOLDER);
    private static final List<String> ORIGINALS = List.of(
            "luv_fusion_reactor", "zpm_fusion_reactor", "uv_fusion_reactor", "uhv_fusion_reactor", "uev_fusion_reactor");
    public static final StructureTierSpec SPEC = new StructureTierSpec(1, FusionSeriesPattern.MAX,
            IntStream.rangeClosed(2, FusionSeriesPattern.MAX)
                    .mapToObj(stage -> new TierRequirement(
                            FusionDirectBudget.itemCosts(false, stage),
                            List.of(new PreviousStage(stage - 1)))).toList());

    @Persisted
    @DescSynced
    private final StructureTierTrait tiers;
    private int energyInputs;
    private boolean operational;
    // GTLAdd's trait is not a child of this block entity's LDLib description storage.
    // Publish only the assembled geometry tier. Payment and unlock data stay server-owned.
    @DescSynced private int visibleTier;
    @DescSynced private long pulse = Long.MIN_VALUE;
    @DescSynced private double rotorShift, rotorLoad;

    @Override public FittingMotion.Rotor rotor(long tick, float partial) {
        return FittingMotion.rotor(false, tick, partial, pulse, rotorShift, rotorLoad);
    }

    private void advanceRotor(long now, boolean driving) {
        var pose = rotor(now, 0);
        rotorShift = pose.shift();
        rotorLoad = driving ? pose.load() : 0;
        pulse = driving ? now : Long.MIN_VALUE;
    }

    public FusionSeriesMachine(IMachineBlockEntity holder) {
        // The superclass caps through a private final field, not getTier(). Use a ceiling only;
        // getMaxVoltage() below restores the appropriate GTCEu / GTLCore implementation.
        super(holder, GTValues.UEV);
        tiers = new StructureTierTrait(this, FusionSeriesPattern.layout(), null, Set.of(), range -> {
            refreshActiveTier();
            return Unit.INSTANCE;
        });
    }

    @Override public ManagedFieldHolder getFieldHolder() { return FIELDS; }
    @Override public StructureTierTrait getStructureTierTrait() { return tiers; }
    @Override public TierRequirement tierRequirement(int stage) { return SPEC.requirement(stage); }

    private record PreviousStage(int stage) implements TierCondition {
        @Override public boolean test(IStructureTierMachine machine) {
            return machine instanceof FusionSeriesMachine series && series.isFormed()
                    && series.tiers.getStructureTier() == stage && !series.getRecipeLogic().isActive();
        }

        @Override public Component describe(IStructureTierMachine machine) { return describeRequirement(); }
        @Override public Component describeRequirement() {
            return Component.translatable("gui.gtl_enhancedcore.fusion_series.previous", GTValues.VN[GTValues.LuV + stage - 1]);
        }
    }

    private int activeStage() {
        if (tiers == null) return 0; // the parent may consult getTier() during construction
        int stage = tiers.getStructureTier();
        return stage >= 1 && stage <= tiers.getUnlockedTier() && tiers.getUnlockedTier() <= FusionSeriesPattern.MAX
                ? stage : 0;
    }

    @Override public int getTier() { return GTValues.LuV + Math.max(1, activeStage()) - 1; }

    @Override public long getMaxVoltage() {
        // Every original ordinary FusionReactorMachine retains its fixed voltage ceiling.
        // Only the original compressed subclass overrides this with aggregate overclock voltage.
        return Math.min(GTValues.V[getTier()], super.getMaxVoltage());
    }

    public int parallelLimit() {
        if (!MachineOverrideConfig.current().enhanceOriginalMachines()) return 1;
        return FusionParallelPolicy.limit("gtceu", ORIGINALS.get(Math.max(1, activeStage()) - 1));
    }

    public boolean operational() {
        return operational && isFormed() && activeStage() > 0 && !getMultiblockState().hasError();
    }

    @Override public boolean checkPattern() {
        int unlocked = tiers.getUnlockedTier();
        int active = tiers.getStructureTier();
        if (unlocked < 1 || unlocked > FusionSeriesPattern.MAX || active < 0 || active > unlocked) {
            getMultiblockState().setError(new com.gregtechceu.gtceu.api.pattern.error.PatternError());
            return false;
        }
        return tiers.checkPattern() && (isRemote() || FusionSeriesPattern.validateStage(this));
    }

    @Override public void onStructureFormed() {
        operational = false;
        int parentTier = getTier();
        super.onStructureFormed();
        if (isRemote()) return;
        // Recover *exactly* the number of EU handlers admitted by GT, not a guessed hatch count.
        // The parent's EnergyContainerList has no public accessor for the underlying list.
        energyInputs = Math.toIntExact(energyContainer.getEnergyCapacity() / calculateEnergyStorageFactor(parentTier, 1));
        tiers.onStructureFormed(); // performs GTLAdd's own contiguous scan and invokes refreshActiveTier
        visibleTier = activeStage(); // also covers a reloaded structure with no tier transition
    }

    private void refreshActiveTier() {
        if (!(getLevel() instanceof ServerLevel)) return;
        int stage = activeStage();
        visibleTier = stage;
        operational = stage > 0 && energyInputs > 0 && isFormed()
                && FusionSeriesPattern.acceptsEnergy(this, stage, isFlipped());
        if (!operational) return;
        long capacity = calculateEnergyStorageFactor(getTier(), energyInputs);
        energyContainer.resetBasicInfo(capacity, 0L, 0L, 0L, 0L);
        if (energyContainer.getEnergyStored() > capacity) energyContainer.setEnergyStored(capacity);
        heat = Math.min(heat, capacity);
        updatePreHeatSubscription();
        pulse = Long.MIN_VALUE;
        rotorShift = rotorLoad = 0;
        onChanged();
    }

    @Override public void onStructureInvalid() {
        visibleTier = 0;
        operational = false;
        energyInputs = 0;
        pulse = Long.MIN_VALUE;
        rotorShift = rotorLoad = 0;
        tiers.onStructureInvalid();
        super.onStructureInvalid(); // GT resets the job, heat, stored EU, listeners and subscriptions
    }

    @Override public void onMachineRemoved() {
        visibleTier = 0;
        operational = false;
        pulse = Long.MIN_VALUE;
        rotorShift = rotorLoad = 0;
        tiers.onMachineRemoved();
    }

    // Keep the native break format, never make an item carry an active voltage, a job or a charged buffer.
    @Override public boolean saveBreak() { return tiers.getHasDropData(); }
    @Override public boolean savePickClone() { return false; }
    @Override public void saveToItem(CompoundTag tag) { tiers.saveCustomPersistedData(tag, true); }

    @Override public void loadFromItem(CompoundTag tag) {
        if (!tag.contains("gtladditionsStructureTier", net.minecraft.nbt.Tag.TAG_COMPOUND)) return;
        var data = tag.getCompound("gtladditionsStructureTier");
        int unlocked = data.getInt("unlocked");
        long[] payment = data.getLongArray("payment");
        if (unlocked < 1 || unlocked > FusionSeriesPattern.MAX || payment.length != 0) return;
        tiers.loadCustomPersistedData(tag);
    }

    @Override public void attachSideTabs(TabsWidget tabs) {
        super.attachSideTabs(tabs);
        tabs.attachSubTab(new StructureTierPage(this));
    }

    private Component blocked() {
        if (!(getLevel() instanceof ServerLevel server) || !server.getServer().isSameThread()
                || !operational()) return Component.translatable("gtladditions.structure_tier.not_formed");
        if (getRecipeLogic().isActive()) return Component.translatable("gui.gtl_enhancedcore.fusion_series.busy");
        return null;
    }

    /** Called by the narrowly scoped guard before native unlock consumes anything. */
    public Component unlockBlocker(Player player) {
        if (player == null || player.level() != getLevel()) return Component.translatable("gtladditions.structure_tier.not_formed");
        Component blocked = blocked();
        if (blocked != null) return blocked;
        if (tiers.getStructureTier() != tiers.getUnlockedTier()) {
            return Component.translatable("gui.gtl_enhancedcore.fusion_series.build_first");
        }
        return null;
    }

    /** Never pre-charge, place blocks, or set the native level ourselves. Let ADD report missing cells. */
    public Component activationBlocker() {
        Component blocked = blocked();
        if (blocked != null) return blocked;
        int complete = FusionSeriesPattern.present(this, tiers.getUnlockedTier(), isFlipped());
        if (complete < 0) return Component.translatable("gui.gtl_enhancedcore.fusion_series.unloaded");
        if (complete < activeStage()) return Component.translatable("gtladditions.structure_tier.not_formed");
        return complete > activeStage() && !FusionSeriesPattern.acceptsEnergy(this, complete, isFlipped())
                ? FusionSeriesPattern.energyError(complete) : null;
    }

    @Override public void addDisplayText(List<Component> lines) {
        super.addDisplayText(lines);
        if (!isFormed() || activeStage() == 0) return;
        int tier = getTier();
        lines.add(Component.translatable("gui.gtl_enhancedcore.fusion_series.active",
                GTValues.VN[tier], GTValues.VN[GTValues.LuV + tiers.getUnlockedTier() - 1]).withStyle(ChatFormatting.AQUA));
        var recipe = getRecipeLogic().getLastRecipe();
        int shown = recipe == null ? parallelLimit() : Math.max(1, recipe.parallels);
        lines.add(Component.translatable(recipe == null
                        ? "gui.gtl_enhancedcore.fusion_series.limit" : "gui.gtl_enhancedcore.fusion_reactor.parallel",
                Component.literal(Integer.toString(shown)).withStyle(ChatFormatting.LIGHT_PURPLE))
                .withStyle(ChatFormatting.GRAY));
    }

    @Override public void onLoad() {
        super.onLoad();
        if (isRemote()) FusionSeriesVisual.track(this);
    }

    @Override public void onUnload() {
        if (isRemote()) FusionSeriesVisual.untrack(this);
        super.onUnload();
    }

    @Override public boolean onWorking() {
        if (!operational()) return false;
        boolean accepted = super.onWorking();
        if (accepted && getRecipeLogic().isWorking() && getLevel() instanceof ServerLevel level) {
            long now = level.getGameTime();
            if (pulse == Long.MIN_VALUE || now < pulse || now - pulse >= 4L) advanceRotor(now, true);
        }
        return accepted;
    }

    @Override public void setWorkingEnabled(boolean enabled) {
        super.setWorkingEnabled(enabled);
        if (!enabled && pulse != Long.MIN_VALUE && getLevel() instanceof ServerLevel level)
            advanceRotor(level.getGameTime(), false);
    }

    @Override public int fusionVisualTier() {
        if (!isFormed()) return 0;
        return isRemote() ? visibleTier : activeStage();
    }
    @Override public long fusionVisualPulse() {
        return fusionVisualTier() == 0 || !getRecipeLogic().isWorkingEnabled() ? Long.MIN_VALUE : pulse;
    }
}
