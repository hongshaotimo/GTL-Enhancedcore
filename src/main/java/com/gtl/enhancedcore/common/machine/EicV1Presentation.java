
package com.gtl.enhancedcore.common.machine;

import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine;
import com.gregtechceu.gtceu.api.machine.trait.MachineTrait;
import com.gtl.enhancedcore.common.structure.EicV1Structure;
import com.lowdragmc.lowdraglib.syncdata.annotation.DescSynced;
import com.lowdragmc.lowdraglib.syncdata.field.ManagedFieldHolder;

/** Server-issued description state only: no persistence, capabilities, energy, or item operations. */
public final class EicV1Presentation extends MachineTrait {
    public static final long NONE = Long.MIN_VALUE;
    public static final int PERIOD = 74, RENEW = 9;
    private static final ManagedFieldHolder FIELDS = new ManagedFieldHolder(EicV1Presentation.class);
    @DescSynced private long start = NONE, paid = NONE;
    @DescSynced private int formation;
    @DescSynced private boolean diamond;
    public boolean diamond(){return diamond;}
    private transient com.gregtechceu.gtceu.api.recipe.GTRecipe observed;
    private long advanced = NONE;

    public interface Access { EicV1Presentation enhanced$eicV1Presentation(); }

    public EicV1Presentation(WorkableMultiblockMachine machine) { super(machine); }
    @Override public ManagedFieldHolder getFieldHolder() { return FIELDS; }
    public static EicV1Presentation of(WorkableMultiblockMachine machine) {
        return machine instanceof Access access ? access.enhanced$eicV1Presentation() : null;
    }

    public long start() { return start; }
    public long paid() { return paid; }
    public int formation() { return formation; }

    public void formed() { clear(); formation++; }
    public void clear() { start = paid = advanced = NONE; diamond=false; observed=null; }

    // WAITING, SUSPEND or explicit interruption cut the cycle. Ordinary IDLE at a legitimate
    // one-tick completion is intentionally different and lets that cycle finish.
    public static void stop(MetaMachine machine) {
        if (!(machine instanceof WorkableMultiblockMachine m) || !EicV1Structure.target(m.getDefinition().getId())
                || m.getLevel() == null || m.isRemote()) return;
        var state = of(m);
        if (state != null && state.paid != NONE) state.start = state.paid = NONE;
    }

    /** The existing RecipeLogic injection fires after successful work IO and progress. */
    public static void advanced(MetaMachine machine) {
        if (!(machine instanceof WorkableMultiblockMachine m) || !EicV1Structure.target(m.getDefinition().getId())
                || m.getLevel() == null || m.isRemote() || !m.isFormed() || !EicV1Structure.selected(m)) return;
        var state = of(m);
        if (state == null) return;
        long now = m.getLevel().getGameTime();
        long previous = state.advanced;
        if (now == previous) return;
        long oldStart = state.start;
        if (oldStart == NONE || now < previous) {
            state.start = now;
        } else if (now - oldStart >= PERIOD) {
            long boundary = oldStart + PERIOD;
            state.start = now - boundary <= RENEW && previous >= boundary - RENEW ? boundary : now;
        }
        state.advanced = now;
        var logic=m.getRecipeLogic();var rec=logic==null?null:logic.getLastRecipe();
        // Native ADD wrappers may label the committed batch as dummy/raw. Inspect the real batch output before using its exemplar.
        if(rec!=state.observed){state.observed=rec;state.diamond=false;
            if(rec!=null){if(rec.id!=null && rec.id.getNamespace().equals("gtceu") && rec.id.getPath().equals("electric_implosion_compressor/diamond"))state.diamond=true;
             else{var slots=rec.outputs.get(com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability.CAP);
              if(slots!=null&&!slots.isEmpty()){boolean all=true;for(var slot:slots){if(!(slot.content instanceof net.minecraft.world.item.crafting.Ingredient ii)){all=false;break;}
                var choices=ii.getItems();if(choices.length==0){all=false;break;}for(var item:choices)if(!item.is(net.minecraft.world.item.Items.DIAMOND)){all=false;break;}}
                state.diamond=all;}}}}
        // The first accepted tick and changed cycle stamp sync immediately; continuous work
        // updates the short renewal window no more than once per four server ticks.
        if (state.start != oldStart || state.paid == NONE || now < state.paid || now - state.paid >= 4)
            state.paid = now;
    }
}
