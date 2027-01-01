package com.gtl.enhancedcore.audit;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonParser;
import com.gregtechceu.gtceu.api.block.IMachineBlock;
import com.gregtechceu.gtceu.api.blockentity.MetaMachineBlockEntity;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine;
import com.gregtechceu.gtceu.api.machine.MultiblockMachineDefinition;
import com.gregtechceu.gtceu.api.registry.GTRegistries;
import com.gtl.enhancedcore.client.preview.FormedMachinePreview;
import com.gtl.enhancedcore.client.renderer.*;
import com.gtl.enhancedcore.client.renderer.machine.UhvMachineRenderer;
import com.gtl.enhancedcore.common.machine.NanoForgeSeriesMachine;
import com.gtl.enhancedcore.common.structure.*;
import com.gtl.enhancedcore.mixin.gtceu.BlockPatternAccessor;
import com.gtladd.gtladditions.api.machine.feature.IStructureTierMachine;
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
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.fml.common.Mod;
import org.gtlcore.gtlcore.api.machine.multiblock.IModularMachineHost;

/** Survey relative structure envelopes from the active definitions without opening a world. */
@Mod("enhancedcore_audit")
public final class NaturalWoodlandSurvey {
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
        try {
            NaturalWoodlandSurveyProbe.capture(dir);
        } catch (Exception failure) {
            failure.printStackTrace();
        } finally {
            mc.stop();
        }
    }
}

/** Shared by the menu probe and the optional inspection of a fresh, loaded park. */
final class NaturalWoodlandSurveyProbe {
    private static final Direction FRONT = Direction.NORTH, UP = Direction.UP;

    static void capture(Path dir) throws java.io.IOException {
        try (var input = Files.newBufferedReader(dir.resolve("survey-input.json"))) {
            var result = new LinkedHashMap<String, Object>();
            var requested = new java.util.TreeSet<String>();
            for (var entry : JsonParser.parseReader(input).getAsJsonArray()) requested.add(entry.getAsString());
            if (requested.remove("*")) for (var entry : GTRegistries.MACHINES.values())
                if (entry instanceof MultiblockMachineDefinition) requested.add(entry.getId().toString());
            var failures = new LinkedHashMap<String, String>();
            var structures = new LinkedHashMap<String, Object>();
            for (var id : requested) {
                try {
                    result.put(id, survey((MultiblockMachineDefinition) GTRegistries.MACHINES.get(new ResourceLocation(id)), structures));
                } catch (Throwable failure) {
                    failures.put(id, failure.toString());
                    failure.printStackTrace();
                }
            }
            Files.writeString(dir.resolve("survey-structures.json"), new GsonBuilder().setPrettyPrinting().create().toJson(structures));
            Files.writeString(dir.resolve("survey.json"), new GsonBuilder().setPrettyPrinting().create().toJson(result));
            Files.writeString(dir.resolve("survey-checks.json"), new GsonBuilder().create().toJson(Map.of(
                    "status", failures.isEmpty() ? "PASS" : "FAIL", "machines", result.size(), "failures", failures)));
        }
    }

    private static Map<String, Object> survey(MultiblockMachineDefinition definition,
                                               Map<String, Object> structures) throws Exception {
        var data = new LinkedHashMap<String, Object>();
        var key = definition.getDescriptionId();
        data.put("key", key);
        data.put("name", Component.translatable(key).getString());
        Direction facing = FRONT;
        var state = definition.defaultBlockState();
        if (state.getBlock().getStateDefinition().getProperty("facing") instanceof DirectionProperty property) {
            if (!property.getPossibleValues().contains(facing)) facing = state.getValue(property);
            state = state.setValue(property, facing);
            data.put("facings", property.getPossibleValues().stream().map(Direction::getName).sorted().toList());
        }
        if (state.hasProperty(IMachineBlock.UPWARDS_FACING_PROPERTY))
            state = state.setValue(IMachineBlock.UPWARDS_FACING_PROPERTY, FRONT);
        Direction upward = facing.getAxis().isHorizontal() ? UP : FRONT;
        data.put("bounds", bounds(definition, facing, upward));
        var entity = (MetaMachineBlockEntity) definition.getBlockEntityType().create(BlockPos.ZERO, state);
        var machine = entity.getMetaMachine();
        if (machine instanceof IStructureTierMachine tiered) {
            var layout = tiered.getStructureTierTrait().getLayout();
            var tiers = new LinkedHashMap<Integer, int[]>();
            int[] current = new int[6];
            for (int tier = 0; tier <= layout.getMaxTier(); tier++) {
                for (int cell : layout.cells(tier)) include(current, layout.offset(cell, facing, upward, false));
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
        // A level-dependent renderer may reject a menu-only probe. Preserve the
        // live structural results without suppressing the separate projection failure.
        structures.put(definition.getId().toString(), new LinkedHashMap<>(data));
        if (machine instanceof MultiblockControllerMachine controller) {
            // Time-dependent placements need an actual level. Never register or place
            // this temporary block entity in that level.
            var clientLevel = Minecraft.getInstance().level;
            if (clientLevel != null) entity.setLevel(clientLevel);
            var model = visualEnvelope(controller);
            if (definition.getId().equals(EicV1Structure.ID) && model == null) {
                // The upstream predicate guard can select the smaller native compressor.
                // Reserve both that footprint and the authored EIC-V1 envelope without changing its factory.
                data.put("fallback", "native + reserved EIC-V1");
                model = new AABB(-5, -1, 0, 6, 7, 8);
            }
            if (model != null) {
                data.put("model", new int[]{(int)Math.floor(model.minX), (int)Math.floor(model.minY), (int)Math.floor(model.minZ),
                        (int)Math.ceil(model.maxX)-1, (int)Math.ceil(model.maxY)-1, (int)Math.ceil(model.maxZ)-1});
                data.put("modelFacing", List.of(controller.getFrontFacing().getName(),controller.getUpwardsFacing().getName()));
            }
        }
        return data;
    }

    // Inspect client projections only in the audit. The generator and dedicated server never load renderer classes.
    private static AABB visualEnvelope(MultiblockControllerMachine machine) throws Exception {
        var id = machine.getDefinition().getId();
        if (machine instanceof NanoForgeSeriesMachine) {
            AABB combined = NanoForgeSeriesRenderer.layout(machine, 1).bounds();
            for (int i=2; i<=NanoForgeSeriesMachine.MAX; i++)
                combined = combined.minmax(NanoForgeSeriesRenderer.layout(machine, i).bounds());
            return combined;
        }
        if (machine instanceof IStructureTierMachine tiers && (id.getPath().equals("fusion_reactor_series")
                || id.getPath().equals("compressed_fusion_reactor_series"))) {
            var type = id.getPath().startsWith("compressed") ? CompressedFusionSeriesRenderer.class : FusionSeriesRenderer.class;
            var placement = type.getDeclaredMethod("placement", WorkableMultiblockMachine.class);
            var bounds = type.getDeclaredMethod("bounds", DraconicModel.Placement.class, int.class);
            placement.setAccessible(true); bounds.setAccessible(true);
            var site = placement.invoke(null, machine);
            AABB combined = (AABB) bounds.invoke(null, site, 1);
            for (int i=2; i<=tiers.getStructureTierTrait().getLayout().getMaxTier(); i++)
                combined = combined.minmax((AABB) bounds.invoke(null, site, i));
            return combined;
        }
        if (id.equals(DraconicModel.ID)) {
            var site = DraconicModel.Placement.of(machine, FRONT, UP, false);
            return new AABB(site.center(),site.center()).inflate(DraconicModel.RADIUS);
        }
        if (UhvMachineRenderer.targets(id)) {
            var type = Class.forName(UhvMachineRenderer.class.getPackageName() + ".UhvLayout");
            var method = type.getDeclaredMethod("get", ResourceLocation.class);
            var envelope = type.getDeclaredField("envelope");
            method.setAccessible(true); envelope.setAccessible(true);
            var axes = Class.forName(UhvMachineRenderer.class.getName() + "$Axes");
            var of = axes.getDeclaredMethod("of", MultiblockControllerMachine.class);
            var world = axes.getDeclaredMethod("world", AABB.class, BlockPos.class);
            of.setAccessible(true); world.setAccessible(true);
            return (AABB) world.invoke(of.invoke(null, machine), envelope.get(method.invoke(null, id)), machine.getPos());
        }
        if (id.equals(NeutronActivatorY1.ID)) return NeutronY1Renderer.layout(machine, 200).bounds();
        if (id.equals(AssemblyLineK1.ID)) return FactoryAttachmentRenderer.layout(machine, 16).bounds();
        var models = FormedMachinePreview.class.getDeclaredField("MODELS");
        models.setAccessible(true);
        var entry = ((Map<?,?>)models.get(null)).get(id);
        if (entry == null) return null;
        var accessor = entry.getClass().getDeclaredMethod("create");
        accessor.setAccessible(true);
        @SuppressWarnings("unchecked")
        var factory = (java.util.function.Function<MultiblockControllerMachine, ?>)accessor.invoke(entry);
        var model = factory.apply(machine);
        if (model == null && id.equals(EicV1Structure.ID)) return null;
        java.util.Objects.requireNonNull(model, "No preview placement for " + id);
        var box = model.getClass().getDeclaredMethod("envelope");
        box.setAccessible(true);
        return (AABB) box.invoke(model);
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
