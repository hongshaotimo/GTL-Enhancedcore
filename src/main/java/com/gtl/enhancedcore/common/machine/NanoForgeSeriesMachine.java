package com.gtl.enhancedcore.common.machine;

import com.gtl.enhancedcore.common.structure.SeriesUpgradeGate;
import com.gregtechceu.gtceu.api.gui.fancy.TabsWidget;
import com.gregtechceu.gtceu.api.machine.IMachineBlockEntity;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.feature.IDropSaveMachine;
import com.gregtechceu.gtceu.api.machine.feature.IMachineLife;
import com.gregtechceu.gtceu.api.pattern.error.PatternError;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.api.recipe.OverclockingLogic;
import com.gregtechceu.gtceu.api.recipe.logic.OCParams;
import com.gregtechceu.gtceu.api.recipe.logic.OCResult;
import com.gregtechceu.gtceu.common.data.GTRecipeModifiers;
import com.gtl.enhancedcore.common.structure.NanoForgeSeriesPattern;
import com.gtladd.gtladditions.api.machine.feature.IStructureTierMachine;
import com.gtladd.gtladditions.api.machine.feature.StructureTierSpec;
import com.gtladd.gtladditions.api.machine.feature.TierCondition;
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
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.gtlcore.gtlcore.common.data.GTLRecipeModifiers;
import org.gtlcore.gtlcore.common.machine.multiblock.electric.StorageMachine;

/** Paid progression is owned by ADD. Existing GTLCore definitions, saves and recipe IDs do not route here. */
public final class NanoForgeSeriesMachine extends StorageMachine implements IStructureTierMachine, IDropSaveMachine, IMachineLife {
    public static final ResourceLocation ID = new ResourceLocation("gtl_enhancedcore", "nano_forge_series");
    public static final int MAX = 4;
    public static final long NEVER = Long.MIN_VALUE;
    public static final int PERIOD = 116, TAIL = 11;
    private static final ManagedFieldHolder FIELDS =
            new ManagedFieldHolder(NanoForgeSeriesMachine.class, StorageMachine.MANAGED_FIELD_HOLDER);
    private static final String GUI = "gui.gtl_enhancedcore.nano_forge_series.";
    public static final StructureTierSpec SPEC = new StructureTierSpec(1, MAX,
            IntStream.rangeClosed(2,MAX).mapToObj(next -> new TierRequirement(
                    NanoForgeUpgradeCost.items(next),
                    List.of(new Previous(next-1)))).toList());

    @Persisted @DescSynced
    private final StructureTierTrait tiers;
    private boolean selecting;
    @DescSynced private int visibleTier, visualEpoch;
    @DescSynced private long start = NEVER, paid = NEVER;
    private int boundTier;
    private long lastAdvance = NEVER;

    public NanoForgeSeriesMachine(IMachineBlockEntity owner) {
        super(owner,64); // exactly one native swarm storage slot.
        tiers = new StructureTierTrait(this,NanoForgeSeriesPattern.layout(),null,Set.of(),range -> {
            if (!selecting && isFormed()) publishStage();
            return Unit.INSTANCE;
        });
    }

    @Override public ManagedFieldHolder getFieldHolder() { return FIELDS; }
    @Override public StructureTierTrait getStructureTierTrait() { return tiers; }
    @Override public TierRequirement tierRequirement(int stage) { return SPEC.requirement(stage); }

    private record Previous(int stage) implements TierCondition {
        @Override public boolean test(IStructureTierMachine target) {
            return target instanceof NanoForgeSeriesMachine machine && SeriesUpgradeGate.state(machine, stage) == null;
        }

        @Override public Component describe(IStructureTierMachine target) {
            if (target instanceof NanoForgeSeriesMachine machine) {
                Component issue = SeriesUpgradeGate.state(machine, stage);
                return issue != null ? issue : SeriesUpgradeGate.message("ready", stage);
            }
            return describeRequirement();
        }

        @Override public Component describeRequirement() { return Component.translatable(GUI+"previous",stage); }
    }

    public int technologyTier() { return activeTier(); }
    private int activeTier() {
        if (tiers == null) return 0;
        int active = tiers.getStructureTier(), unlocked = tiers.getUnlockedTier();
        return active > 0 && active <= unlocked && unlocked <= MAX ? active : 0;
    }
    public int visualTier() { return isFormed() ? visibleTier : 0; }
    public int visualEpoch() { return visualEpoch; }
    public long firstPaid() { return start; }
    public long lastPaid() { return paid; }
    public boolean operational() {
        int stage = activeTier();
        return stage > 0 && stage == boundTier && isFormed() && !getMultiblockState().hasError()
                && (stage != MAX || isEmpty());
    }
    public boolean terminalOperational() { return activeTier() == MAX && operational(); }

    @Override protected boolean filter(ItemStack stack) {
        return activeTier() != MAX && visibleTier != MAX && super.filter(stack);
    }

    public static GTRecipe recipe(MetaMachine input, GTRecipe recipe, OCParams params, OCResult result) {
        if (!(input instanceof NanoForgeSeriesMachine n) || !n.operational()) return null;
        int tier = n.activeTier();
        if (tier < MAX) return GTLRecipeModifiers.nanoForgeOverclock(n,recipe,params,result,tier);
        // Exact order of stock GTLCore 1.2.3.4 nano_core (no swarm slot or forge tier filtering).
        var shortRecipe = GTLRecipeModifiers.reduction(n,recipe,1.0,.05);
        if (shortRecipe == null) return null;
        var parallel = GTRecipeModifiers.accurateParallel(n,shortRecipe,8192,false).getFirst();
        return parallel == null ? null : GTRecipeModifiers.ELECTRIC_OVERCLOCK
                .apply(OverclockingLogic.PERFECT_OVERCLOCK_SUBTICK).apply(n,parallel,params,result);
    }

    @Override public boolean checkPattern() {
        if (tiers.getUnlockedTier() < 1 || tiers.getUnlockedTier() > MAX || tiers.getStructureTier() > tiers.getUnlockedTier()
                || tiers.getStructureTier() < 0) {
            getMultiblockState().setError(new PatternError());
            return false;
        }
        if (!tiers.checkPattern()) return false;
        if (isRemote()) return true;
        boolean flip = getMultiblockState().isNeededFlip();
        int stage = activeTier();
        if (stage == MAX && !isEmpty() || NanoForgeSeriesPattern.socketsError(this,Math.max(1,stage),flip) != null) {
            getMultiblockState().setError(new PatternError());
            return false;
        }
        return true;
    }

    /** Narrow guard for native scans after rebuild/reload; a paid terminal cannot swallow its old swarm. */
    public int capNativeScan(int requested) {
        if (requested < MAX) return requested;
        return isEmpty() && NanoForgeSeriesPattern.socketsError(this,MAX,isFlipped()) == null ? MAX : MAX-1;
    }

    @Override public void onStructureFormed() {
        if (isRemote()) { super.onStructureFormed(); return; }
        selecting = true;
        try {
            tiers.onStructureFormed(); // native paid ceiling, persisted tier, world notifications
            NanoForgeSeriesPattern.normalizeParts(this,activeTier(),isFlipped());
            super.onStructureFormed(); // same GT work slots/EU/traits as the legacy controllers
        } finally { selecting = false; }
        boundTier = activeTier();
        visibleTier = boundTier;
        start = paid = lastAdvance = NEVER;
        visualEpoch++;
        getRecipeLogic().markLastRecipeDirty();
        onChanged();
    }

    private void publishStage() {
        if (!(getLevel() instanceof ServerLevel) || !isFormed()) return;
        int current = activeTier();
        if (boundTier == current) return;
        // Before native activation this series must be idle, so there is no job to discard. Rebind the
        // actual native IMultiPart handlers after removing old ownership and before publishing the new tier.
        boundTier = 0;
        for (var part : List.copyOf(getParts())) part.removedFromController(this);
        NanoForgeSeriesPattern.normalizeParts(this,current,isFlipped());
        super.onStructureFormed();
        boundTier = visibleTier = current;
        start = paid = lastAdvance = NEVER;
        visualEpoch++;
        getRecipeLogic().markLastRecipeDirty();
        onChanged();
    }

    private void clearVisual(boolean resetEpoch) {
        visibleTier = boundTier = 0;
        start = paid = lastAdvance = NEVER;
        if (resetEpoch) visualEpoch++;
    }

    @Override public void onStructureInvalid() {
        clearVisual(true);
        tiers.onStructureInvalid();
        super.onStructureInvalid();
    }
    @Override public void onLoad() {
        super.onLoad();
        if (isRemote() && getLevel() instanceof com.gtl.enhancedcore.common.structure.DraconicVolumes.Access)
            com.gtl.enhancedcore.common.structure.DraconicVolumes.of(getLevel()).track(this);
    }
    @Override public void onUnload() {
        if (isRemote() && getLevel() instanceof com.gtl.enhancedcore.common.structure.DraconicVolumes.Access)
            com.gtl.enhancedcore.common.structure.DraconicVolumes.of(getLevel()).untrack(this);
        super.onUnload();
    }
    @Override public void onMachineRemoved() {
        clearVisual(true);
        tiers.onMachineRemoved();
    }

    @Override public void attachSideTabs(TabsWidget tabs) {
        super.attachSideTabs(tabs);
        tabs.attachSubTab(new StructureTierPage(this));
    }
    @Override public void addDisplayText(List<Component> lines) {
        super.addDisplayText(lines);
        if (visualTier() != 0) {
            lines.add(Component.translatable(GUI+"status",visualTier(),tiers.getUnlockedTier()));
            lines.add(Component.translatable(GUI+"inspect"));
        }
    }

    @Override public boolean saveBreak() { return tiers.getHasDropData(); }
    @Override public boolean savePickClone() { return false; }
    @Override public void saveToItem(CompoundTag tag) { tiers.saveCustomPersistedData(tag,true); }
    @Override public void loadFromItem(CompoundTag tag) {
        if (!tag.contains("gtladditionsStructureTier",Tag.TAG_COMPOUND)) return;
        var data = tag.getCompound("gtladditionsStructureTier");
        int unlocked=data.getInt("unlocked");
        long[] payments=data.getLongArray("payment");
        if (unlocked < 1 || unlocked > MAX || payments.length != 0) return;
        tiers.loadCustomPersistedData(tag);
    }

    private Component blocked() {
        if (!(getLevel() instanceof ServerLevel level) || !level.getServer().isSameThread() || !operational())
            return Component.translatable("gtladditions.structure_tier.not_formed");
        return SeriesUpgradeGate.idle(getRecipeLogic());
    }
    public Component unlockBlocker(Player player) {
        if (player == null || player.level() != getLevel() || player.distanceToSqr(
                getPos().getX()+.5,getPos().getY()+.5,getPos().getZ()+.5) > 64.0)
            return Component.translatable("gtladditions.structure_tier.not_formed");
        Component status = blocked();
        if (status != null) return status;
        return activeTier() != tiers.getUnlockedTier() ? Component.translatable(GUI+"build_first") : null;
    }
    public Component activationBlocker() {
        Component status = blocked();
        if (status != null) return status;
        if (activeTier() == MAX-1 && tiers.getUnlockedTier() == MAX) {
            if (!isEmpty()) return Component.translatable(GUI+"remove_swarm");
            return NanoForgeSeriesPattern.socketsError(this,MAX,isFlipped());
        }
        return null;
    }

    @Override public void setWorkingEnabled(boolean active) {
        super.setWorkingEnabled(active);
        if (!active) quench(this);
    }
    public static void paidAdvance(MetaMachine machine) {
        if (!(machine instanceof NanoForgeSeriesMachine n) || !(n.getLevel() instanceof ServerLevel level)
                || !n.operational() || !n.getRecipeLogic().isWorkingEnabled()) return;
        long time=level.getGameTime();
        if (time == n.lastAdvance) return;
        if (n.start == NEVER || time < n.lastAdvance || time - n.lastAdvance > TAIL) n.start=time;
        n.lastAdvance=time;
        if (n.paid == NEVER || time < n.paid || time-n.paid >= 3) n.paid=time;
    }
    public static void quench(MetaMachine machine) {
        if (machine instanceof NanoForgeSeriesMachine n && n.getLevel() instanceof ServerLevel) n.start=n.paid=NEVER;
    }
}
