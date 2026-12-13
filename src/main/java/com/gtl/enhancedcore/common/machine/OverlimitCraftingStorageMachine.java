package com.gtl.enhancedcore.common.machine;

import appeng.api.networking.IGrid;
import appeng.api.networking.IGridNodeListener;
import appeng.api.networking.IManagedGridNode;
import appeng.api.networking.crafting.ICraftingPlan;
import appeng.api.networking.crafting.ICraftingRequester;
import appeng.api.networking.crafting.ICraftingSubmitResult;
import appeng.api.networking.energy.IEnergyService;
import appeng.api.networking.security.IActionSource;
import appeng.me.service.CraftingService;
import com.gregtechceu.gtceu.api.machine.IMachineBlockEntity;
import com.gregtechceu.gtceu.api.machine.feature.IDropSaveMachine;
import com.gregtechceu.gtceu.integration.ae2.machine.feature.IGridConnectedMachine;
import com.gregtechceu.gtceu.integration.ae2.machine.trait.GridNodeHolder;
import com.lowdragmc.lowdraglib.syncdata.annotation.DescSynced;
import com.lowdragmc.lowdraglib.syncdata.annotation.UpdateListener;
import com.lowdragmc.lowdraglib.syncdata.field.ManagedFieldHolder;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.BlockHitResult;
import org.gtlcore.gtlcore.common.machine.multiblock.electric.TransfiniteComputationArrayMachine;

/** Hosts the existing virtual crafting CPUs on one block with its own AE node. */
public final class OverlimitCraftingStorageMachine extends TransfiniteComputationArrayMachine
        implements IGridConnectedMachine, IDropSaveMachine {
    public static final int PARALLELISM = 64;
    private static final ManagedFieldHolder FIELDS = new ManagedFieldHolder(
            OverlimitCraftingStorageMachine.class, MANAGED_FIELD_HOLDER);

    private final GridNodeHolder nodeHolder;
    private final IActionSource actionSource = IActionSource.ofMachine(this);
    private boolean online;
    @DescSynced
    @UpdateListener(methodName = "onCraftingSynced")
    private boolean crafting;

    public OverlimitCraftingStorageMachine(IMachineBlockEntity holder) {
        super(holder);
        nodeHolder = new GridNodeHolder(this);
    }

    @Override public ManagedFieldHolder getFieldHolder() { return FIELDS; }
    @Override public IManagedGridNode getMainNode() { return nodeHolder.getMainNode(); }
    @Override public IGrid getGrid() { return getMainNode().getGrid(); }
    @Override public IActionSource getActionSource() { return actionSource; }
    @Override public boolean isOnline() { return online; }
    @Override public void setOnline(boolean online) { this.online = online; }
    @Override public boolean isOperational() { return getMainNode().isActive(); }
    @Override public long getParallelism() { return PARALLELISM; }
    @Override public boolean shouldOpenUI(Player player, InteractionHand hand, BlockHitResult hit) { return false; }

    @Override
    public void asyncCheckPattern(long tick) {
        // The controller is the entire structure; no adjacent interface is required.
        if (!isFormed()) super.asyncCheckPattern(tick);
    }

    @Override
    public ICraftingSubmitResult submitJob(IGrid grid, ICraftingPlan plan, IActionSource source,
            ICraftingRequester requester) {
        var result = super.submitJob(grid, plan, source, requester);
        if (result.successful()) crafting = true;
        return result;
    }

    @Override
    public long tickCraftingCpus(IEnergyService energy, CraftingService service) {
        long result = super.tickCraftingCpus(energy, service);
        crafting = isOperational() && getActiveJobCount() > 0;
        return result;
    }

    @Override
    public void onMainNodeStateChanged(IGridNodeListener.State reason) {
        online = isOperational();
        if (!online) crafting = false;
    }

    public boolean isCrafting() { return crafting; }

    private void onCraftingSynced(boolean previous, boolean value) { scheduleRenderUpdate(); }

    // Breaking and replacing the block keeps the paid jobs; pick-block never copies them.
    @Override public boolean savePickClone() { return false; }
    @Override public void saveToItem(CompoundTag tag) {
        saveCustomPersistedData(tag, true);
        if (tag.getList("TransfiniteCraftingCpus", 10).isEmpty()) tag.remove("TransfiniteCraftingCpus");
    }
    @Override public void loadFromItem(CompoundTag tag) { loadCustomPersistedData(tag); }
}
