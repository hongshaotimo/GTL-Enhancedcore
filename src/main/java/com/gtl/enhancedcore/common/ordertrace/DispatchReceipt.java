package com.gtl.enhancedcore.common.ordertrace;

import appeng.api.stacks.AEKey;
import appeng.api.stacks.AEItemKey;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine;
import com.gtl.enhancedcore.common.recipe.iv.IvJob;
import java.math.BigInteger;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;

/** Durable join to one accepted IV job. Neither paid stock nor recipe state lives here. */
public final class DispatchReceipt {
    static final String MACHINE_ID = "EnhancedOrderController";
    final UUID order, plan, dispatch, buffer, machine;
    final BlockPos position;
    final AEKey output;
    final long operations;
    final Map<AEKey, Long> inputs;
    private AEItemKey original;
    BigInteger returned = BigInteger.ZERO;
    // Tick timestamps are only meaningful during one server lifetime.
    long started, advanced, completed, delivery;
    boolean retired, cancelled;

    DispatchReceipt(UUID order, UUID plan, UUID dispatch, UUID buffer, UUID machine, BlockPos position,
                    AEKey output, long operations, Map<AEKey, Long> inputs) {
        this.order = order;
        this.plan = plan;
        this.dispatch = dispatch;
        this.buffer = buffer;
        this.machine = machine;
        this.position = position.immutable();
        this.output = output;
        this.operations = operations;
        this.inputs = inputs;
    }

    static UUID identify(WorkableMultiblockMachine controller) {
        var tag = controller.getHolder().getSelf().getPersistentData();
        if (!tag.hasUUID(MACHINE_ID)) {
            tag.putUUID(MACHINE_ID, UUID.randomUUID());
            controller.markDirty();
        }
        return tag.getUUID(MACHINE_ID);
    }

    boolean matches(WorkableMultiblockMachine controller) {
        var tag = controller.getHolder().getSelf().getPersistentData();
        return position.equals(controller.getPos()) && tag.hasUUID(MACHINE_ID) && tag.getUUID(MACHINE_ID).equals(machine);
    }

    AEItemKey pattern(IvJob job) {
        // The accepted pattern snapshot belongs to the job. Never decode a large
        // pattern again per viewer, and never cache the mutable contents of a slot.
        if (original == null) original = AEItemKey.of(net.minecraft.world.item.ItemStack.of(job.pattern));
        return original;
    }

    public void delivered(AEKey key, long quantity) {
        if (output.equals(key)) {
            returned = returned.add(BigInteger.valueOf(quantity));
            delivery = DispatchBook.now();
        }
    }

    public void started() { started = DispatchBook.now(); }
    public void advanced() { advanced = DispatchBook.now(); }
    public void completed() { completed = DispatchBook.now(); }
    public void retired(boolean cancelled) { this.retired = true; this.cancelled = cancelled; }

    public void save(CompoundTag parent) {
        try {
            var tag = new CompoundTag();
            tag.putUUID("order", order);
            tag.putUUID("plan", plan);
            tag.putUUID("dispatch", dispatch);
            tag.putUUID("buffer", buffer);
            tag.putUUID("machine", machine);
            tag.putLong("position", position.asLong());
            tag.put("key", output.toTagGeneric());
            tag.putLong("operations", operations);
            tag.put("selected", IvJob.saveStock(inputs));
            tag.putString("returned", returned.toString());
            parent.put("orderTrace", tag);
        } catch (RuntimeException ex) { DispatchBook.degraded(ex); }
    }

    public static DispatchReceipt read(CompoundTag parent) {
        if (!parent.contains("orderTrace", Tag.TAG_COMPOUND)) return null;
        try {
            var tag = parent.getCompound("orderTrace");
            var input = tag.getList("selected", Tag.TAG_COMPOUND);
            var output = AEKey.fromTagGeneric(tag.getCompound("key"));
            if (input.size() > 64 || output == null || tag.getLong("operations") <= 0
                    || !tag.contains("position", Tag.TAG_LONG) || tag.getString("returned").length() > 64) return null;
            var receipt = new DispatchReceipt(tag.getUUID("order"), tag.getUUID("plan"), tag.getUUID("dispatch"),
                    tag.getUUID("buffer"), tag.getUUID("machine"), BlockPos.of(tag.getLong("position")),
                    output, tag.getLong("operations"), Map.copyOf(IvJob.loadStock(input)));
            receipt.returned = new BigInteger(tag.getString("returned"));
            return receipt.returned.signum() < 0 ? null : receipt;
        } catch (RuntimeException ex) {
            DispatchBook.degraded(ex);
            return null;
        }
    }
}
