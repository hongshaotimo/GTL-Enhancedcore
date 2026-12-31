package com.gtl.enhancedcore.audit;

import static com.gtl.enhancedcore.audit.OrderTraceChecks.*;
import appeng.api.config.Actionable;
import appeng.api.networking.energy.IEnergySource;
import appeng.api.networking.security.IActionSource;
import appeng.api.stacks.*;
import appeng.api.storage.MEStorage;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;
import com.gtl.enhancedcore.common.recipe.iv.*;
import java.util.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import org.gtlcore.gtlcore.common.data.GTLRecipeTypes;

/** Real registered recipes and actual AE poweredInsert, with a controlled destination and power supply.
 * This does not instrument, retry or credit a machine's shipment. */
final class FaultHistoryTransferChecks {
    static Map<String,Long> amounts(Map<AEKey,Long> table) {
        var result = new TreeMap<String,Long>();
        table.forEach((k, v) -> result.merge(k.getId().toString(), v, Math::addExact));
        return result;
    }
    static void run(ServerPlayer player) {
        int found = 0;
        for (var type : List.of(GTRecipeTypes.MIXER_RECIPES, GTLRecipeTypes.FUEL_REFINING_RECIPES)) {
            boolean mixer = type == GTRecipeTypes.MIXER_RECIPES;
            for (var recipe : IvBuffers.recipes(player.serverLevel(), type)) {
                if (!recipe.id.toString().equals("kubejs:" + (mixer ? "mixer" : "fuel_refining") + "/cryo_fuel")) continue;
                var input = amounts(IvRecipeInputs.outputs(recipe.inputs));
                var output = IvRecipeInputs.outputs(recipe.outputs);
                var exact = mixer ? Map.of("kubejs:ice_shard",16L,"gtceu:cetane_boosted_diesel",1000L,"gtceu:explosivehydrazine",1000L)
                        : Map.of("kubejs:ice_shard",8L,"gtceu:carbon_dust",60L,"gtceu:hydrogen",42000L,"gtceu:oxygen",20000L,
                                 "gtceu:nitrogen",8000L,"gtceu:heavy_fuel",1000L,"gtceu:light_fuel",4000L);
                record("live recipe " + recipe.id + " " + input + " -> " + amounts(output));
                require(input.entrySet().containsAll(exact.entrySet()) &&
                        amounts(output).equals(Map.of("kubejs:cryo_fuel",mixer ? 1000L : 8000L)), "cryo registration");
                if (mixer) exercise(output.keySet().iterator().next());
                found++;
            }
        }
        require(found == 2, "missing cryo route " + found);
    }
    static final class Sink implements MEStorage {
        long allowance;
        long accepted;
        int commits;
        boolean narrow, refuses;
        public Component getDescription() { return Component.empty(); }
        @Override public long insert(AEKey key, long amount, Actionable mode, IActionSource source) {
            if (narrow && amount > Integer.MAX_VALUE) return 0;
            long take = Math.min(allowance, amount);
            if (mode == Actionable.MODULATE) {
                commits++;
                if (refuses) return 0;
                accepted += take;
                allowance -= take;
            }
            return take;
        }
    }
    static void exercise(AEKey liquid) {
        require(liquid instanceof AEFluidKey, "cryo key");
        var s = new Sink();
        var source = IActionSource.empty();
        IEnergySource live = (n,mode,multiplier) -> n;
        IEnergySource empty = (n,mode,multiplier) -> 0;
        s.allowance = 48000;
        var first = IvOutputTransfer.transfer(live, s, liquid, 64000, source);
        require(first.state() == IvOutputTransfer.State.PROGRESS && first.inserted() == 48000
                && first.remaining() == 16000 && s.accepted == 48000, "partial shipment");
        var refused = IvOutputTransfer.transfer(live, s, liquid, 16000, source);
        s.allowance = 16000;
        var limited = IvOutputTransfer.transfer(empty, s, liquid, 16000, source);
        s.refuses = true;
        var reject = IvOutputTransfer.transfer(live, s, liquid, 16000, source);
        s.refuses = false;
        s.narrow = true;
        var large = IvOutputTransfer.transfer(live, s, liquid, (long)Integer.MAX_VALUE + 1000, source);
        var finish = IvOutputTransfer.transfer(live, s, liquid, 16000, source);
        record("AE2 controlled sink states " + List.of(first, refused, limited, reject, large, finish)
                + " committed=" + s.accepted + " requestedModulations=" + s.commits);
        require(refused.state() == IvOutputTransfer.State.STORAGE && refused.storable() == 0
                && limited.state() == IvOutputTransfer.State.POWER && limited.storable() == 16000 && limited.availableAE() == 0
                && reject.state() == IvOutputTransfer.State.REJECTED && large.state() == IvOutputTransfer.State.REQUEST_LIMIT
                && large.storable() == 16000 && finish.state() == IvOutputTransfer.State.COMPLETE
                && s.accepted == 64000, "AE insertion state or conservation");
    }
}
