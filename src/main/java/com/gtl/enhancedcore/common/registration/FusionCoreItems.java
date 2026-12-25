
package com.gtl.enhancedcore.common.registration;

import com.gregtechceu.gtceu.api.machine.IMachineBlockEntity;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gtl.enhancedcore.GTLEnhancedcore;
import java.util.List;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.world.item.Item;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

/** Legacy IDs retained for save/load compatibility, not for acquisition, upgrades or display. */
public final class FusionCoreItems {
    public static final List<String> VOLTAGES = List.of("luv", "zpm", "uv", "uhv", "uev");
    private static final Map<String, String> RETIRED = replacements();
    private static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, GTLEnhancedcore.MOD_ID);
    private static final List<RegistryObject<Item>> PARTS = RETIRED.values().stream()
            .map(id -> ITEMS.register(id.substring(id.indexOf(':') + 1), () -> new Item(new Item.Properties()))).toList();

    private FusionCoreItems() {}
    private static Map<String, String> replacements() {
        var out = new LinkedHashMap<String, String>();
        for (boolean compressed : new boolean[]{false, true}) for (String tier : VOLTAGES)
            out.put("gtceu:" + tier + (compressed ? "_compressed" : "") + "_fusion_reactor",
                    "gtl_enhancedcore:fusion_" + (compressed ? "compressed" : "ordinary") + "_core_" + tier);
        return Map.copyOf(out);
    }

    public static boolean retiredPart(String id) { return RETIRED.containsValue(id); }
    public static String replacement(String id) { return RETIRED.get(id); }
    public static void register(IEventBus bus) { ITEMS.register(bus); }
    public static List<Item> visibleParts() { return List.of(); }

    /** Commands, old schematics and layout markers can't make these process recipes. */
    public static final class RetiredController extends MultiblockControllerMachine {
        public RetiredController(IMachineBlockEntity holder) { super(holder); }
        @Override public boolean checkPattern() { return false; }
        @Override public boolean isFormed() { return false; }
        @Override public void onStructureFormed() {}
        @Override public void asyncCheckPattern(long period) {}
    }
}
