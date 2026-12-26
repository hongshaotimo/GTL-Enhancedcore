package com.gtl.enhancedcore.integration.ftbquests;

import appeng.api.networking.GridFlags;
import appeng.api.networking.GridHelper;
import appeng.api.networking.IGrid;
import appeng.api.networking.IGridNode;
import appeng.api.networking.IInWorldGridNodeHost;
import appeng.api.networking.IManagedGridNode;
import appeng.api.stacks.AEFluidKey;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.AEKey;
import appeng.api.stacks.KeyCounter;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

import static com.gtl.enhancedcore.integration.ftbquests.QuestRelayOption.*;

public final class QuestRelayEntity extends BlockEntity implements IInWorldGridNodeHost {
    // Server thread only. Keep the placement UUID independent of AE's numerical owner id.
    static final Set<QuestRelayEntity> loaded = new LinkedHashSet<>();
    private final IManagedGridNode node = GridHelper.createManagedNode(this, (host, changed) -> host.setChanged())
            .setInWorldNode(true).setFlags(GridFlags.REQUIRE_CHANNEL).setIdlePowerUsage(1)
            .setExposedOnSides(EnumSet.allOf(Direction.class)).setVisualRepresentation(QuestRelayBlock.BLOCK.get());
    private UUID owner;
    private int disabled;
    record Sample(KeyCounter returned, KeyCounter heldPeak) {
        Sample() { this(new KeyCounter(), new KeyCounter()); }
    }
    final EnumMap<QuestRelayOption, Sample> samples = new EnumMap<>(QuestRelayOption.class);

    public QuestRelayEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    void bind(ServerPlayer player) {
        owner = player.getUUID();
        node.setOwningPlayer(player);
        setChanged();
    }

    UUID owner() { return owner; }
    int disabled() { return disabled; }
    boolean enabled(QuestRelayOption option) { return option.enabled(disabled); }
    void configure(int value) {
        if (disabled == value) return;
        disabled = value & MASK;
        // Do not let a buffered delivery slip through after its source was turned off.
        samples.keySet().removeIf(option -> !enabled(option));
        setChanged();
    }

    IGrid grid() { return !isRemoved() && owner != null && node.isActive() ? node.getGrid() : null; }
    @Override public IGridNode getGridNode(Direction side) { return node.getNode(); }

    @Override public void onLoad() {
        super.onLoad();
        if (!level.isClientSide) GridHelper.onFirstTick(this, relay -> {
            if (relay.isRemoved() || relay.node.isReady()) return;
            relay.node.create(relay.level, relay.worldPosition);
            loaded.add(relay);
            relay.updateLight();
        });
    }

    void updateLight() {
        var state = getBlockState();
        boolean active = grid() != null;
        if (state.getValue(BlockStateProperties.LIT) != active)
            level.setBlock(worldPosition, state.setValue(BlockStateProperties.LIT, active), 2);
    }

    private void disconnect() {
        if (level != null && !level.isClientSide) {
            loaded.remove(this);
            if (node.isReady()) node.destroy();
        }
    }

    @Override public void onChunkUnloaded() { disconnect(); super.onChunkUnloaded(); }
    @Override public void setRemoved() { disconnect(); super.setRemoved(); }

    @Override public void load(CompoundTag tag) {
        super.load(tag);
        owner = tag.hasUUID("Owner") ? tag.getUUID("Owner") : null;
        disabled = QuestRelayOption.read(tag);
        samples.clear();
        node.loadFromNBT(tag);
    }

    @Override protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        if (owner != null) tag.putUUID("Owner", owner);
        QuestRelayOption.write(tag, disabled);
        node.saveToNBT(tag);
    }

    // A full batch can be consumed before the next scan. Record its peak without adding the
    // returned amount twice or treating pre-existing inputs as newly crafted.
    public static void observeReturn(IGrid grid, AEKey key, long accepted, long held, boolean overlimit) {
        if (grid == null || loaded.isEmpty()) return;
        QuestRelayOption option;
        if (key instanceof AEItemKey) option = overlimit ? OVERLIMIT_ITEMS : CPU_ITEMS;
        else if (key instanceof AEFluidKey) option = overlimit ? OVERLIMIT_FLUIDS : CPU_FLUIDS;
        else return;
        for (var relay : grid.getActiveMachines(QuestRelayEntity.class)) {
            if (relay.owner == null || !relay.enabled(option)) continue;
            var sample = relay.samples.computeIfAbsent(option, ignored -> new Sample());
            if (accepted > sample.returned.get(key)) sample.returned.set(key, accepted);
            if (held > sample.heldPeak.get(key)) sample.heldPeak.set(key, held);
        }
    }
}
