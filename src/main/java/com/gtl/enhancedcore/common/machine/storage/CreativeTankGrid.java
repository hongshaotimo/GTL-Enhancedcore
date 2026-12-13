package com.gtl.enhancedcore.common.machine.storage;

import appeng.api.networking.GridHelper;
import appeng.api.networking.IGridNode;
import appeng.api.networking.IGridNodeListener;
import appeng.api.networking.IManagedGridNode;
import appeng.api.storage.IStorageProvider;
import com.gregtechceu.gtceu.api.machine.trait.MachineTrait;
import com.gregtechceu.gtceu.common.machine.storage.CreativeTankMachine;
import com.lowdragmc.lowdraglib.syncdata.field.ManagedFieldHolder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;

/** GT owns the chunk lifecycle, GTLCore owns the wireless connection, and AE owns the mount. */
public final class CreativeTankGrid extends MachineTrait {
    private static final ManagedFieldHolder FIELDS = new ManagedFieldHolder(CreativeTankGrid.class);
    private static final IGridNodeListener<CreativeTankGrid> LISTENER = new IGridNodeListener<>() {
        @Override
        public void onSaveChanges(CreativeTankGrid owner, IGridNode node) {}

        @Override
        public void onStateChanged(CreativeTankGrid owner, IGridNode node, State reason) {
            boolean online = owner.node != null && owner.node.isOnline();
            if (owner.online != online) {
                owner.online = online;
                IStorageProvider.requestUpdate(owner.node);
            }
        }
    };

    private IManagedGridNode node;
    private boolean online;

    public CreativeTankGrid(CreativeTankMachine tank) {
        super(tank);
    }

    @Override
    public ManagedFieldHolder getFieldHolder() {
        return FIELDS;
    }

    public IGridNode getNode() {
        return node == null ? null : node.getNode();
    }

    @Override
    public void onMachineLoad() {
        if (!(machine.getLevel() instanceof ServerLevel level)) return;
        var holder = (BlockEntity) machine.getHolder();
        GridHelper.onFirstTick(holder, loaded -> {
            if (loaded.isRemoved() || node != null) return;
            var storage = new CreativeTankStorage();
            node = GridHelper.createManagedNode(this, LISTENER)
                    .setIdlePowerUsage(0)
                    .setVisualRepresentation(machine.getDefinition().getItem())
                    .addService(IStorageProvider.class,
                            mounts -> {
                                if (node.isOnline()) mounts.mount(storage, CreativeTankStorage.PRIORITY);
                            });
            node.create(level, holder.getBlockPos());
        });
    }

    @Override
    public void onMachineUnLoad() {
        if (node == null) return;
        var old = node;
        node = null;
        online = false;
        old.destroy();
    }
}
