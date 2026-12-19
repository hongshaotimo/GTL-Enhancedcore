package com.gtl.enhancedcore.audit;

import appeng.api.stacks.AEFluidKey;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.GenericStack;
import com.google.gson.GsonBuilder;
import com.gregtechceu.gtceu.api.item.ComponentItem;
import com.gregtechceu.gtceu.api.item.LampBlockItem;
import com.gregtechceu.gtceu.api.item.MetaMachineItem;
import com.gtl.enhancedcore.common.data.GTLEnhancedcoreItems;
import com.gtl.enhancedcore.common.item.PatternGeneratorBehavior;
import com.gtl.enhancedcore.common.item.PatternGeneratorFilter.Material;
import com.gtl.enhancedcore.common.item.PatternGeneratorSettings;
import com.gtl.enhancedcore.common.item.PortableCentralTeleporterItem;
import com.gtl.enhancedcore.common.machine.GTLEnhancedcoreMachines;
import com.gtl.enhancedcore.common.registration.RetiredDebugPatternTool;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.material.Fluids;
import net.minecraftforge.registries.ForgeRegistries;
import org.gtlcore.gtlcore.common.data.GTLItems;

/** Optional companion to the isolated recipe audit. No listeners, player, recipe injection or world IO. */
public final class ItemScopeChecks {
    private static final String LOCAL = "gtl_enhancedcore";
    private static final Set<String> RELATED = Set.of(LOCAL, "gtlcore", "gtladditions", "gtmadvancedhatch",
            "gtmthings", "kubejs");
    private static final Set<String> SAMPLES = Set.of("expatternprovider:fishbig", "gtceu:gold_credit",
            "gtceu:ancient_gold_coin", "gtceu:steel_ingot", "gtceu:data_stick", "gtceu:data_orb",
            "gtceu:data_module", "gtceu:programmed_circuit", "ae2:processing_pattern", "ae2:blank_pattern",
            "ae2:pattern_provider", "ae2:pattern_encoding_terminal", "minecraft:end_crystal");
    private ItemScopeChecks() {}

    public static void run(MinecraftServer server) {
        String root = System.getProperty("gtl.enhancedcore.recipeCoverageRoot");
        if (root == null || !server.isSameThread()) return;
        try {
            Path dir = Path.of(root).toRealPath();
            if (!Files.isRegularFile(dir.resolve("recipe-coverage.marker"))
                    || !Boolean.getBoolean("gtl.enhancedcore.memoryAuditProductionTicks")
                    || !Files.readAllLines(dir.resolve("options.txt")).stream()
                        .filter(s -> s.startsWith("soundCategory_master:")).toList().equals(List.of("soundCategory_master:0.0"))) return;
            Map<String, Object> report = new LinkedHashMap<>();
            var checks = new LinkedHashMap<String, Boolean>();
            report.put("checks", checks);
            try {
                inspect(report, checks);
                report.put("status", checks.containsValue(false) ? "FAIL" : "PASS");
            } catch (Exception | LinkageError failure) {
                report.put("status", "ERROR");
                report.put("error", failure.toString());
            }
            Files.writeString(dir.resolve("item-scope.json"),
                    new GsonBuilder().disableHtmlEscaping().create().toJson(report), StandardOpenOption.CREATE_NEW);
        } catch (Exception error) {
            System.err.println("[ITEM_SCOPE] " + error);
        }
    }

    private static void inspect(Map<String, Object> report, Map<String, Boolean> checks) {
        var registry = ForgeRegistries.ITEMS;
        var items = new TreeMap<String, Object>();
        report.put("items", items);
        var warnings = new ArrayList<String>();
        report.put("warnings", warnings);
        var ids = registry.getKeys().stream().sorted().toList();
        report.put("registered", ids.stream().map(ResourceLocation::toString).toList());
        int local = 0;
        for (ResourceLocation key : ids) {
            Item item = registry.getValue(key);
            if (item == null) continue;
            String id = key.toString();
            boolean own = key.getNamespace().equals(LOCAL);
            if (!RELATED.contains(key.getNamespace()) && !(item instanceof MetaMachineItem)
                    && !(item instanceof LampBlockItem) && !SAMPLES.contains(id)) continue;
            var row = new LinkedHashMap<String, Object>();
            items.put(id, row);
            row.put("class", item.getClass().getName());
            row.put("limit", item.getMaxStackSize());
            if (item instanceof BlockItem block) row.put("block", String.valueOf(ForgeRegistries.BLOCKS.getKey(block.getBlock())));
            if (item instanceof MetaMachineItem machine) row.put("machine", machine.getDefinition().getId().toString());
            if (item instanceof ComponentItem components) {
                var classes = components.getComponents().stream().map(c -> c.getClass().getName().split("/", 2)[0]).toList();
                if (!classes.isEmpty()) row.put("components", classes);
            }
            var tags = item.builtInRegistryHolder().tags().map(t -> t.location().toString()).sorted().toList();
            if (!tags.isEmpty()) row.put("tags", tags);
            if (own) {
                local++;
                var stack = new ItemStack(item);
                row.put("stackLimit", stack.getMaxStackSize());
                row.put("damageable", stack.isDamageableItem());
                row.put("fireResistant", item.isFireResistant());
                row.put("translation", stack.getDescriptionId());
                row.put("defaultTag", stack.hasTag());
                var restored = ItemStack.of(stack.save(new CompoundTag()));
                if (!ItemStack.isSameItemSameTags(stack, restored) || restored.getCount() != 1) warnings.add(id + ":roundTrip");
                if (item instanceof BlockItem && !id.equals(row.get("block"))) warnings.add(id + ":block");
                if (item instanceof MetaMachineItem && !id.equals(row.get("machine"))) warnings.add(id + ":machine");
            }
        }
        var machines = GTLEnhancedcoreMachines.all().stream().map(m -> m.getId().toString()).toList();
        report.put("localDefinitions", machines);
        checks.put("localRegistration", local == 61 && machines.size() == 53 && machines.stream().distinct().count() == 53
                && items.keySet().containsAll(machines) && warnings.isEmpty());
        var tool = GTLEnhancedcoreItems.PATTERN_GENERATOR.get();
        checks.put("retiredToolAlias", !registry.containsKey(RetiredDebugPatternTool.OLD_ID)
                && GTLItems.DEBUG_PATTERN_TEST.get() == tool && tool.getComponents().contains(PatternGeneratorBehavior.INSTANCE));
        checks.put("rewardItems", List.of("gtceu:steel_ingot", "gtceu:gold_credit", "gtceu:ancient_gold_coin",
                "gtladditions:super_parallel_hatch", "gtladditions:astral_array", "expatternprovider:fishbig")
                .stream().allMatch(id -> registry.containsKey(new ResourceLocation(id))));
        report.put("emptyParsedAs", String.valueOf(ResourceLocation.tryParse("")));
        filters(checks);
        portable(checks);
    }

    /** Uses the actual 1.20.1 registry holders and AE keys, not hand-written tag tables. */
    static void filters(Map<String, Boolean> checks) {
        var input = List.of(new Material("minecraft:iron_ingot", false, 0));
        var other = List.of(new Material("minecraft:gold_ingot", false, 0));
        var output = List.of(new Material("minecraft:water", true, 0));
        var distinct = List.of(new Material("minecraft:water", false, 0));
        var config = new PatternGeneratorSettings();
        var iron = new GenericStack(AEItemKey.of(Items.IRON_INGOT), 1);
        var water = new GenericStack(AEFluidKey.of(Fluids.WATER), 1);
        config.inputInclude[6] = iron;
        config.outputInclude[0] = water;
        checks.put("itemInclude", config.allowsGhosts(input, true) && !config.allowsGhosts(other, true));
        checks.put("fluidInclude", config.allowsGhosts(output, false) && !config.allowsGhosts(distinct, false));
        config.inputInclude[0] = new GenericStack(AEItemKey.of(Items.GOLD_INGOT), 1);
        checks.put("includeOr", config.allowsGhosts(input, true) && config.allowsGhosts(other, true));
        config.inputBlack[1] = iron;
        config.outputBlack[6] = water;
        checks.put("excludeWins", !config.allowsGhosts(input, true) && config.allowsGhosts(other, true)
                && !config.allowsGhosts(output, false));
        config.clearFilters();
        config.inputBlack[2] = iron;
        config.outputBlack[4] = water;
        checks.put("excludeOnly", !config.allowsGhosts(input, true) && !config.allowsGhosts(output, false)
                && config.allowsGhosts(other, true) && config.allowsGhosts(distinct, false));
        config.inputBlackTag[2] = "forge:ingots";
        config.outputBlackTag[4] = "minecraft:water";
        var tool = GTLEnhancedcoreItems.PATTERN_GENERATOR.asStack();
        tool.getOrCreateTag().put(PatternGeneratorSettings.TAG, config.write());
        var restored = PatternGeneratorSettings.load(ItemStack.of(tool.save(new CompoundTag())));
        checks.put("tagRoundTrip", "forge:ingots".equals(restored.inputBlackTag[2])
                && "minecraft:water".equals(restored.outputBlackTag[4]) && !restored.allowsGhosts(other, true)
                && !restored.allowsGhosts(output, false) && restored.allowsGhosts(distinct, false));
        restored.inputBlackTag[2] = "minecraft:water";
        restored.outputBlackTag[4] = "gtl_enhancedcore:no_such_fluid_tag";
        restored.read(restored.write());
        checks.put("unknownTagToExact", restored.inputBlackTag[2].isEmpty() && restored.outputBlackTag[4].isEmpty()
                && !restored.allowsGhosts(input, true) && restored.allowsGhosts(other, true)
                && !restored.allowsGhosts(output, false));
        restored.clearFilters();
        checks.put("clear", restored.filterCount() == 0 && restored.allowsGhosts(input, true) && restored.allowsGhosts(output, false));
        var legacy = new CompoundTag();
        legacy.putInt("schema", 5);
        legacy.put("inputInclude", GenericStack.writeTag(iron));
        legacy.put("outputInclude", GenericStack.writeTag(water));
        restored.read(legacy);
        checks.put("legacySlots", restored.allowsGhosts(input, true) && !restored.allowsGhosts(other, true)
                && restored.allowsGhosts(output, false) && !restored.allowsGhosts(distinct, false));
    }

    private static void portable(Map<String, Boolean> checks) {
        var tool = GTLEnhancedcoreItems.PORTABLE_CENTRAL_TELEPORTER.asStack();
        checks.put("unboundReadOnly", PortableCentralTeleporterItem.binding(tool) == null && !tool.hasTag());
        var tag = new CompoundTag();
        tag.putString("Dimension", "gtl_enhancedcore:test_plot");
        tag.putLong("Origin", new BlockPos(0, -52, 0).asLong());
        tag.putString("Layout", "test-layout");
        tool.getOrCreateTag().put("CampusBinding", tag);
        var copied = ItemStack.of(tool.save(new CompoundTag()));
        var result = PortableCentralTeleporterItem.binding(copied);
        checks.put("portableRoundTrip", result != null && result.dimension().toString().equals("gtl_enhancedcore:test_plot")
                && result.origin().equals(new BlockPos(0, -52, 0)) && result.layoutIdentity().equals("test-layout"));
        tag.remove("Origin");
        checks.put("incompleteBinding", PortableCentralTeleporterItem.binding(tool) == null);
    }
}
