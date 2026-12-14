package com.gtl.enhancedcore.common.registration;

import com.gregtechceu.gtceu.api.block.IMachineBlock;
import com.gregtechceu.gtceu.api.registry.GTRegistries;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraftforge.fml.ModList;

/** Maps conventional energy, dynamo and laser hatches to the corresponding grid tier and direction. */
public final class GridEnergyHatches {
    public static final String GRID_MOD = "gtmadvancedhatch";
    private static final String[] TIERS = {"ulv", "lv", "mv", "hv", "ev", "iv", "luv", "zpm", "uv", "uhv", "uev", "uiv", "uxv", "opv", "max"};
    private static final int[] LASER_AMPS = {256, 1024, 4096, 16384, 65536, 262144, 1048576, 4194304};
    private static final Map<String, ResourceLocation> REPLACEMENTS = replacements();
    private static final Map<String, ResourceLocation> ADD_LASER_REPLACEMENTS = addLaserReplacements();

    private GridEnergyHatches() {}

    public static boolean enabled() {
        return ModList.get().isLoaded(GRID_MOD);
    }

    public static boolean retired(String itemId) {
        return replacement(itemId) != null && enabled();
    }

    public static ResourceLocation replacement(String itemId) {
        var result = REPLACEMENTS.get(itemId);
        if (result != null) return result;
        var expandedLaser = ADD_LASER_REPLACEMENTS.get(itemId);
        return expandedLaser != null && hasAddLaserTiers() ? expandedLaser : null;
    }

    public static boolean hasAddLaserTiers() {
        return ModList.get().isLoaded("gtladditions");
    }

    public static Block replacementBlock(Block block) {
        if (block instanceof IMachineBlock machine) {
            var id = replacement(machine.getDefinition().getId().toString());
            if (id != null) return GTRegistries.MACHINES.get(id).getBlock();
        }
        return block;
    }

    private static Map<String, ResourceLocation> replacements() {
        var replacements = new HashMap<String, ResourceLocation>();
        for (int tier = 0; tier < TIERS.length; tier++) {
            String voltage = TIERS[tier];
            for (String direction : new String[]{"input", "output"}) {
                String energy = "energy_" + direction + "_hatch";
                add(replacements, "gtceu:" + voltage + '_' + energy, voltage, 2, energy);
                if (tier == 0) continue;
                for (int amps : new int[]{2, 4, 16, 64}) {
                    if (amps == 64 && tier < 4) continue;
                    add(replacements, "gtmthings:" + voltage + '_' + amps + "a_wireless_" + energy, voltage, amps, energy);
                    if (amps == 4 || amps == 16) {
                        add(replacements, "gtceu:" + voltage + '_' + energy + '_' + amps + 'a', voltage, amps, energy);
                    } else if (amps == 64) {
                        add(replacements, "gtceu:" + voltage + "_substation_" + direction + "_hatch_64a", voltage, amps, energy);
                    }
                }
            }
            if (tier >= 4) for (int amps : LASER_AMPS) addLaser(replacements, voltage, amps);
            if (tier >= 13) {
                addLaser(replacements, voltage, 16777216);
                addLaser(replacements, voltage, 67108864);
                for (String direction : new String[]{"source", "target"}) {
                    var stem = voltage + "_2147483647a_";
                    replacements.put(GRID_MOD + ':' + stem + "wireless_laser_" + direction + "_hatch",
                            new ResourceLocation(GRID_MOD, stem + "net_laser_" + direction + "_hatch"));
                }
            }
        }
        return Map.copyOf(replacements);
    }

    private static Map<String, ResourceLocation> addLaserReplacements() {
        var replacements = new HashMap<String, ResourceLocation>();
        // ADD already supplies the high-amp material recipes at each of these voltages.
        for (int tier = 5; tier < 13; tier++) {
            addLaser(replacements, TIERS[tier], 16777216);
            addLaser(replacements, TIERS[tier], 67108864);
        }
        return Map.copyOf(replacements);
    }

    private static void addLaser(Map<String, ResourceLocation> replacements, String voltage, int amps) {
        for (String direction : new String[]{"source", "target"}) {
            String laser = "laser_" + direction + "_hatch";
            String stem = voltage + '_' + amps + "a_";
            var grid = new ResourceLocation(GRID_MOD, stem + "net_" + laser);
            replacements.put("gtceu:" + stem + laser, grid);
            replacements.put("gtmthings:" + stem + "wireless_" + laser, grid);
            if (amps == 67108864 && direction.equals("source")) {
                // GTLCore and GTMThings use the one-amp-lower legacy ID for this tier's source.
                String legacy = voltage + "_67108863a_";
                replacements.put("gtceu:" + legacy + laser, grid);
                replacements.put("gtmthings:" + legacy + "wireless_" + laser, grid);
            }
        }
    }

    private static void add(Map<String, ResourceLocation> replacements, String oldId, String tier, int amps, String energy) {
        replacements.put(oldId, new ResourceLocation(GRID_MOD, tier + '_' + amps + "a_net_" + energy));
    }
}
