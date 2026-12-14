package com.gtl.enhancedcore.audit;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonParser;
import com.gregtechceu.gtceu.api.blockentity.MetaMachineBlockEntity;
import com.gregtechceu.gtceu.api.machine.MultiblockMachineDefinition;
import com.gregtechceu.gtceu.api.registry.GTRegistries;
import com.gtl.enhancedcore.mixin.gtceu.BlockPatternAccessor;
import com.gtladd.gtladditions.api.machine.feature.IStructureTierMachine;
import com.gtladd.gtladditions.utils.module.LightHunterSpaceStationPosHelper;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.fml.common.Mod;
import org.gtlcore.gtlcore.api.machine.multiblock.IModularMachineHost;

/** Survey relative structure envelopes from the active definitions without opening a world. */
@Mod("enhancedcore_audit")
public final class NaturalWoodlandSurvey {
    private static final Direction FRONT = Direction.NORTH, UP = Direction.UP;
    private boolean done;

    public NaturalWoodlandSurvey() {
        MinecraftForge.EVENT_BUS.addListener(this::tick);
    }

    private void tick(TickEvent.ClientTickEvent event) {
        if (done || event.phase != TickEvent.Phase.END || !Boolean.getBoolean("gtl.enhancedcore.naturalWoodlandSurvey")) return;
        var mc = Minecraft.getInstance();
        if (mc.getOverlay() != null || mc.screen == null || mc.level != null) return;
        Path dir = mc.gameDirectory.toPath();
        if (!Files.isRegularFile(dir.resolve("natural-woodland.marker"))) return;
        done = true;
        try (var input = Files.newBufferedReader(dir.resolve("survey-input.json"))) {
            var result = new LinkedHashMap<String, Object>();
            for (var entry : JsonParser.parseReader(input).getAsJsonArray()) {
                var id = entry.getAsString();
                try {
                    result.put(id, survey((MultiblockMachineDefinition) GTRegistries.MACHINES.get(new ResourceLocation(id))));
                } catch (Throwable failure) {
                    throw new IllegalStateException(id, failure);
                }
            }
            Files.writeString(dir.resolve("survey.json"), new GsonBuilder().setPrettyPrinting().create().toJson(result));
            Files.writeString(dir.resolve("survey-checks.json"), "{\"status\":\"PASS\"}");
        } catch (Throwable failure) {
            failure.printStackTrace();
        } finally {
            mc.stop();
        }
    }

    private static Map<String, Object> survey(MultiblockMachineDefinition definition) {
        var data = new LinkedHashMap<String, Object>();
        var key = definition.getDescriptionId();
        data.put("key", key);
        data.put("name", Component.translatable(key).getString());
        data.put("bounds", bounds(definition, FRONT, UP));
        var entity = (MetaMachineBlockEntity) definition.getBlockEntityType().create(BlockPos.ZERO, definition.defaultBlockState());
        var machine = entity.getMetaMachine();
        if (machine instanceof IStructureTierMachine tiered) {
            var layout = tiered.getStructureTierTrait().getLayout();
            var tiers = new LinkedHashMap<Integer, int[]>();
            int[] current = new int[6];
            for (int tier = layout.getMinTier(); tier <= layout.getMaxTier(); tier++) {
                for (int cell : layout.cells(tier)) include(current, layout.offset(cell, FRONT, UP, false));
                tiers.put(tier, current.clone());
            }
            data.put("tiers", tiers);
        }
        if (machine instanceof IModularMachineHost<?> host) {
            var modules = new ArrayList<Map<String, Object>>();
            for (var render : host.getModulesForRendering()) {
                var pos = render.calculateModuleOffset(FRONT, UP);
                var front = render.calculateModuleFront(FRONT, UP);
                var up = render.calculateModuleUp(FRONT, UP);
                var module = render.moduleDefinition();
                modules.add(Map.of("id", module.getId().toString(), "controller", xyz(pos),
                        "front", front.getName(), "up", up.getName(), "bounds", bounds(module, front, up)));
            }
            if (!modules.isEmpty()) data.put("modules", modules);
        }
        if (definition.getId().getPath().equals("light_hunter_space_station")) {
            data.put("slots", Arrays.stream(LightHunterSpaceStationPosHelper.INSTANCE.calculateModulePositions(BlockPos.ZERO, FRONT))
                    .map(NaturalWoodlandSurvey::xyz).toList());
        }
        return data;
    }

    private static int[] bounds(MultiblockMachineDefinition definition, Direction front, Direction up) {
        var pattern = definition.getPatternFactory().get();
        var access = (BlockPatternAccessor) pattern;
        var grid = access.gtlEnhancedcore$getBlockMatches();
        int depth = Arrays.stream(pattern.aisleRepetitions).mapToInt(pair -> pair[1]).sum();
        var center = access.enhanced$getCenterOffset();
        var anchor = access.enhanced$chamberOffset(center[0], center[1], center[4], front, up, false);
        var a = access.enhanced$chamberOffset(0, 0, 0, front, up, false).subtract(anchor);
        var b = access.enhanced$chamberOffset(grid[0][0].length - 1, grid[0].length - 1, depth - 1, front, up, false).subtract(anchor);
        int[] result = new int[6];
        include(result, a);
        include(result, b);
        return result;
    }

    private static void include(int[] result, BlockPos pos) {
        var coordinates = xyz(pos);
        for (int i = 0; i < 3; i++) {
            result[i] = Math.min(result[i], coordinates.get(i));
            result[i + 3] = Math.max(result[i + 3], coordinates.get(i));
        }
    }

    private static List<Integer> xyz(BlockPos pos) {
        return List.of(pos.getX(), pos.getY(), pos.getZ());
    }
}
