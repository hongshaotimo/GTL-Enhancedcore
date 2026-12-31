package com.gtl.enhancedcore.common.machine.dt3;

import com.gregtechceu.gtceu.api.capability.IEnergyContainer;
import com.gregtechceu.gtceu.api.capability.IParallelHatch;
import com.gregtechceu.gtceu.api.machine.IMachineBlockEntity;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.CoilWorkableElectricMultiblockMachine;
import com.gregtechceu.gtceu.api.machine.trait.RecipeLogic;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.api.recipe.GTRecipeType;
import com.gregtechceu.gtceu.utils.FormattingUtil;
import com.gtl.enhancedcore.common.structure.Dt3Pattern;
import com.gtl.enhancedcore.common.recipe.Dt3RecipeTypes;
import com.gtl.enhancedcore.common.recipe.iv.IvMachineScope;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import org.gtlcore.gtlcore.common.data.GTLRecipeTypes;

import static com.gtl.enhancedcore.common.recipe.Dt3RecipeTypes.BASE_HEAT;

/** Single controller, single inventory, three independently paid furnace jobs. */
public final class Dt3Machine extends CoilWorkableElectricMultiblockMachine implements Dt3VisualState {
    private static final String TEXT = "gtl_enhancedcore.dt3.";
    private static final String[] NAMES = {"stellar", "plasma", "hot"};
    private List<IEnergyContainer> dt3Inputs = List.of();
    private IParallelHatch dt3Parallel;
    private int heat;
    private boolean bound;

    public Dt3Machine(IMachineBlockEntity holder) {
        super(holder);
    }

    @Override protected RecipeLogic createRecipeLogic(Object... args) { return new Dt3Logic(this); }
    public Dt3Logic dt3() { return (Dt3Logic) getRecipeLogic(); }
    @Override public int runningMask() { return dt3().runningMask(); }
    @Override public int centralHeat() { return heat; }
    public int maximumHeat() { return Math.max(BASE_HEAT, heat); }
    public boolean portsBound() { return bound; }
    @Override public boolean keepSubscribing() { return bound; }

    /** A single valid-to-valid coil transaction need not trigger GT's formation callback. */
    public void centralCoilsReplaced(net.minecraft.world.level.block.Block coil) {
        if (!bound || !isFormed() || isRemote()) return;
        heat = Dt3Pattern.temperature(coil);
        markDirty();
    }

    Dt3Power power() { return new Dt3Power(dt3Inputs); }
    public int parallel() { return dt3Parallel == null ? 1 : Math.max(1, dt3Parallel.getCurrentParallel()); }

    static GTRecipeType type(int lane) {
        return switch (lane) {
            case 0 -> GTLRecipeTypes.STELLAR_FORGE_RECIPES;
            case 1 -> GTLRecipeTypes.DIMENSIONALLY_TRANSCENDENT_PLASMA_FORGE_RECIPES;
            case 2 -> Dt3RecipeTypes.hot();
            default -> throw new IllegalArgumentException("Invalid furnace index");
        };
    }

    static int temperature(GTRecipe recipe) { return recipe.data.getInt("ebf_temp"); }

    public static int laneFor(GTRecipe recipe) {
        if (recipe.getType() == type(0)) return 0;
        if (recipe.getType() == type(1)) return 1;
        return recipe.getType() == type(2) ? 2 : -1;
    }

    boolean permits(int lane, GTRecipe recipe) {
        if (lane < 0 || lane != laneFor(recipe)) return false;
        int required = temperature(recipe);
        return lane == 0 || (lane == 1 ? required >= 0 && required <= BASE_HEAT
                : required > BASE_HEAT && required <= heat);
    }

    @Override public boolean beforeWorking(GTRecipe recipe) {
        return permits(laneFor(recipe), recipe);
    }

    @Override public void onStructureFormed() {
        super.onStructureFormed();
        if (isRemote() || !Dt3Pattern.matches(getPattern())) return;
        var context = getMultiblockState().getMatchContext();
        heat = Dt3Pattern.temperature(context.get(Dt3Pattern.COIL));
        Long2IntOpenHashMap roles = context.get(Dt3Pattern.PORTS);
        var shared = new Dt3Ports(this);
        var inputs = new ArrayList<IEnergyContainer>(3);
        var seen = Collections.newSetFromMap(new IdentityHashMap<IEnergyContainer, Boolean>());
        dt3Parallel = null;
        if (roles != null) for (var part : getParts()) {
            // A mirror's self() can point to a remote buffer. Its own position is the socket.
            long pos = (part instanceof MetaMachine block ? block : part.self()).getPos().asLong();
            if (!roles.containsKey(pos)) continue;
            switch (roles.get(pos)) {
                case Dt3Pattern.MATERIAL -> shared.parts.add(part);
                case Dt3Pattern.PARALLEL -> {
                    if (part instanceof IParallelHatch parallel) dt3Parallel = parallel;
                }
                case Dt3Pattern.POWER, Dt3Pattern.LASER -> {
                    for (var handler : part.getRecipeHandlers())
                        if (handler instanceof IEnergyContainer energy && seen.add(energy)) inputs.add(energy);
                    if (part instanceof IEnergyContainer energy && seen.add(energy)) inputs.add(energy);
                }
            }
        }
        shared.build();
        dt3Inputs = List.copyOf(inputs);
        bound = true;
        dt3().bind(shared);
    }

    private void clearBindings() {
        bound = false;
        heat = 0;
        dt3Inputs = List.of();
        dt3Parallel = null;
        dt3().unbind();
    }

    @Override public void onStructureInvalid() {
        super.onStructureInvalid();
        clearBindings();
    }

    @Override public void onPartUnload() {
        super.onPartUnload();
        clearBindings();
    }

    @Override public void onUnload() {
        clearBindings();
        super.onUnload();
    }

    @Override public void addDisplayText(List<Component> text) {
        if (!isFormed()) {
            super.addDisplayText(text);
            return;
        }
        addForgeStatus(text);
    }

    /** GT's existing global switch controls all lanes. Both the controller and Jade read this projection. */
    public void addForgeStatus(List<Component> lines) {
        var logic = dt3();
        lines.add(Component.translatable(TEXT + "header", FormattingUtil.formatNumbers(maximumHeat()),
                Integer.bitCount(runningMask())).withStyle(ChatFormatting.GOLD));
        lines.add(Component.translatable(TEXT + (IvMachineScope.crossRecipeEnabled(this) ? "iv_power" : "power_line"), FormattingUtil.formatNumbers(logic.lastPaid()),
                FormattingUtil.formatNumbers(parallel())).withStyle(ChatFormatting.AQUA));
        for (int i = 0; i < NAMES.length; i++) {
            var r = logic.inspect(i);
            var name = Component.translatable(TEXT + NAMES[i]);
            String reason = logic.isWorkingEnabled() ? r.reason() : "paused";
            if (r.duration() > 0 && (reason.equals("working") || reason.equals("ready"))) {
                long percent = 100L * r.progress() / r.duration();
                lines.add(Component.translatable(TEXT + "progress", name, percent,
                        FormattingUtil.formatNumbers(r.parallel())).withStyle(ChatFormatting.GREEN));
            } else {
                boolean idle = reason.equals("input") || reason.equals("idle") || reason.equals("cold");
                lines.add(Component.translatable(TEXT + "status", name, Component.translatable(TEXT + reason))
                        .withStyle(idle ? ChatFormatting.GRAY : ChatFormatting.YELLOW));
            }
        }
        int required = logic.requiredHeat();
        if (required > maximumHeat() && logic.isWorkingEnabled()) {
            String tier = required <= 36_000 ? "infinity" : required <= 62_000 ? "hypogen" : "eternity";
            if (required <= 96_000) lines.add(Component.translatable(TEXT + "upgrade",
                    FormattingUtil.formatNumbers(required), Component.translatable(TEXT + tier)).withStyle(ChatFormatting.YELLOW));
            else lines.add(Component.translatable(TEXT + "too_hot", FormattingUtil.formatNumbers(required))
                    .withStyle(ChatFormatting.RED));
        }
    }

    @Override public void saveCustomPersistedData(CompoundTag tag, boolean forDrop) {
        super.saveCustomPersistedData(tag, forDrop);
        tag.put("EnhancedcoreDT3", dt3().saveLanes());
    }

    @Override public void loadCustomPersistedData(CompoundTag tag) {
        super.loadCustomPersistedData(tag);
        if (tag.contains("EnhancedcoreDT3")) dt3().loadLanes(tag.getCompound("EnhancedcoreDT3"));
    }
}
