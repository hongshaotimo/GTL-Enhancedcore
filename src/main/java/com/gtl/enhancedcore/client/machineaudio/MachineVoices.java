package com.gtl.enhancedcore.client.machineaudio;

import com.gregtechceu.gtceu.api.capability.IWorkable;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.feature.IMufflableMachine;
import com.gregtechceu.gtceu.api.machine.feature.IRecipeLogicMachine;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IMultiController;
import com.gregtechceu.gtceu.common.machine.electric.WorldAcceleratorMachine;
import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.common.machine.ClaimReplacementTerminalMachine;
import com.gtl.enhancedcore.common.machine.CompressedFusionSeriesMachine;
import com.gtl.enhancedcore.common.machine.EndCrystalResonatorMachine;
import com.gtl.enhancedcore.common.machine.FusionSeriesMachine;
import com.gtl.enhancedcore.common.machine.MachineActivity;
import com.gtl.enhancedcore.common.machine.NanoForgeSeriesMachine;
import com.gtl.enhancedcore.common.machine.OverlimitCraftingStorageMachine;
import com.gtl.enhancedcore.common.machine.WeatherAnchorMachine;
import com.gtl.enhancedcore.common.machine.galaxy.StellarVortexSpaceStationMachine;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;

/** Resolve by chassis first. GT's activeRecipeType is persisted, but not generally client-synchronized. */
final class MachineVoices {
    record Voice(ResourceLocation event, ResourceLocation sample, int reach) {}

    private static final Map<String, Voice> EVENTS = new HashMap<>();
    private static final Voice ABSENT = new Voice(null, null, 0);

    private MachineVoices() {}

    static boolean eligible(MetaMachine machine) {
        return machine instanceof IWorkable || machine instanceof MachineActivity
                || machine instanceof WorldAcceleratorMachine || machine instanceof OverlimitCraftingStorageMachine
                || machine instanceof EndCrystalResonatorMachine || machine instanceof ClaimReplacementTerminalMachine;
    }

    static boolean enabled(MetaMachine machine) {
        if (machine instanceof IMufflableMachine muffled && muffled.isMuffled()) return false;
        if (machine instanceof IMultiController controller && !controller.isFormed()) return false;
        return !(machine instanceof IRecipeLogicMachine plant) || plant.shouldWorkingPlaySound();
    }

    static boolean working(MetaMachine machine) {
        if (machine instanceof MachineActivity activity) return activity.enhanced$running();
        if (machine instanceof EndCrystalResonatorMachine resonator) return resonator.isResonating();
        if (machine instanceof ClaimReplacementTerminalMachine terminal) return terminal.isReplacing();
        if (machine instanceof WeatherAnchorMachine anchor) return anchor.isAnchoring();
        if (machine instanceof StellarVortexSpaceStationMachine station) return station.isFieldActive();
        if (machine instanceof OverlimitCraftingStorageMachine storage) return storage.isCrafting();
        if (machine instanceof WorldAcceleratorMachine accelerator)
            return accelerator.isWorkingEnabled() && accelerator.isActive();
        if (machine instanceof IRecipeLogicMachine plant) {
            var logic = plant.getRecipeLogic();
            // GT also reports an unfinished, starved recipe as active. Some controllers instead
            // have a separate, synchronized active flag and leave the recipe status at IDLE.
            return logic != null && logic.isWorkingEnabled()
                    && (logic.isWorking() || (logic.isIdle() && plant.isActive()));
        }
        return machine instanceof IWorkable device && device.isWorkingEnabled() && device.isActive();
    }

    static String family(String path) {
        int cut = path.indexOf('_');
        if (cut <= 0 || cut > 3) return path;
        return switch (path.substring(0, cut)) {
            case "ulv", "lv", "mv", "hv", "ev", "iv", "luv", "zpm", "uv", "uhv", "uev", "uiv",
                    "uxv", "opv", "max", "hp", "lp" -> path.substring(cut + 1);
            default -> path;
        };
    }

    static Voice resolve(MetaMachine machine, String family) {
        if (machine instanceof NanoForgeSeriesMachine forge) {
            family = switch (forge.visualTier()) {
                case 1 -> "nano_forge";
                case 2 -> "nano_forge_2";
                case 3 -> "nano_forge_3";
                default -> "nano_forge_series";
            };
        }
        var voice = find(family);
        if (voice == ABSENT && machine instanceof IRecipeLogicMachine plant) {
            var types = plant.getRecipeTypes();
            if (types != null && types.length == 1) {
                var type = types[0];
                if (type != null && type.registryName != null) voice = find(type.registryName.getPath());
            }
        }
        return voice != ABSENT ? voice : find("motor");
    }

    static float pitch(MetaMachine machine) {
        var definition = machine.getDefinition();
        String path = definition.getId().getPath();
        int tier = definition.getTier();
        float tone = path.startsWith("hp_") ? 1.066F : path.startsWith("lp_") ? .95F
                : tier < 1 ? 1F : .953F + .011F * Math.min(tier, 13);
        if (machine instanceof FusionSeriesMachine series) tone += .017F * series.fusionVisualTier();
        if (machine instanceof CompressedFusionSeriesMachine series) tone += .015F * series.fusionVisualTier();
        // Detune adjacent identical drives; don't let a wall of them phase-lock.
        return tone + (Math.floorMod(machine.getPos().hashCode() * 157, 431) - 215) * .0001F;
    }

    static Voice find(String key) {
        return EVENTS.computeIfAbsent(key, name -> {
            var event = GTLEnhancedcore.id("machine." + name);
            var entries = Minecraft.getInstance().getSoundManager().getSoundEvent(event);
            if (entries == null || entries.getWeight() < 1) return ABSENT;
            var sample = entries.getSound(RandomSource.create(0));
            return new Voice(event, sample.getLocation(), sample.getAttenuationDistance());
        });
    }

    static void clear() {
        EVENTS.clear();
    }
}
