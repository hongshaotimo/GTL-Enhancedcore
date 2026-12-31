package com.gtl.enhancedcore.common.materialtrace;

import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gtl.enhancedcore.common.ordertrace.MaterialOrders;
import com.gtl.enhancedcore.common.recipe.iv.IvJob;
import java.lang.ref.WeakReference;
import java.util.Objects;
import java.util.UUID;
import net.minecraft.resources.ResourceLocation;
import org.gtlcore.gtlcore.common.machine.multiblock.part.ae.MEPatternBufferPartMachine;

/** Evidence is scoped to the owning target (grid incarnation + full AEKey). No stack or recipe retained. */
public final class MaterialSource {
    public enum Type { PLAYER, CPU, PASSIVE, MACHINE, PROVIDER, EXPORT, BRIDGE, OTHER }
    static final MaterialSource PLAYER = simple(Type.PLAYER), OTHER = simple(Type.OTHER);
    public final Type type;
    public final UUID order, plan, dispatch, task, rule, producer;
    public final ResourceLocation recipe;
    public final long batch;
    public final int slot;
    private final WeakReference<Object> owner;
    private final WeakReference<MEPatternBufferPartMachine> buffer;
    private final int hash;

    private MaterialSource(Type type, Object owner, MEPatternBufferPartMachine buffer, UUID order, UUID plan,
                           UUID dispatch, UUID task, UUID rule, UUID producer, ResourceLocation recipe, int slot, long batch) {
        this.type = type;
        this.owner = new WeakReference<>(owner);
        this.buffer = new WeakReference<>(buffer);
        this.order = order;
        this.plan = plan;
        this.dispatch = dispatch;
        this.task = task;
        this.rule = rule;
        this.producer = producer;
        this.recipe = recipe;
        this.slot = slot;
        this.batch = batch;
        hash = System.identityHashCode(owner) * 31 + type.ordinal() + Objects.hashCode(task) + Long.hashCode(batch);
    }
    static MaterialSource simple(Type kind) { return host(kind, null, null); }
    public static MaterialSource host(Type type, Object host, ResourceLocation recipe) {
        return new MaterialSource(type, host, null, null, null, null, null, null, null, recipe, -1, 0);
    }
    public static MaterialSource order(Type type, Object owner, UUID order, UUID plan, UUID dispatch) {
        return new MaterialSource(type, owner, null, order, plan, dispatch, null, null, null, null, -1, 0);
    }
    static MaterialSource task(MetaMachine machine, MEPatternBufferPartMachine buffer, IvJob job, long batch) {
        var receipt = MaterialOrders.receipt(job);
        return new MaterialSource(job.producer == null ? Type.MACHINE : Type.PASSIVE, machine, buffer,
                receipt == null ? null : receipt.order(), receipt == null ? null : receipt.plan(),
                receipt == null ? null : receipt.dispatch(), job.id, job.rule, job.producer, job.recipe.id, job.slot, batch);
    }
    public Object owner() { return owner.get(); }
    public MEPatternBufferPartMachine buffer() { return buffer.get(); }
    @Override public int hashCode() { return hash; }
    @Override public boolean equals(Object o) {
        if (this == o) return true;
        return o instanceof MaterialSource s && hash == s.hash && type == s.type && owner() != null && owner() == s.owner()
                && buffer() == s.buffer() && slot == s.slot && batch == s.batch && Objects.equals(task, s.task)
                && Objects.equals(order, s.order) && Objects.equals(plan, s.plan)
                && Objects.equals(dispatch, s.dispatch) && Objects.equals(recipe, s.recipe)
                && Objects.equals(producer, s.producer) && Objects.equals(rule, s.rule);
    }
}
