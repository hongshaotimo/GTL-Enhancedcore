package com.gtl.enhancedcore.client.preview;

import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.client.renderer.AggregationRenderer;
import com.gtl.enhancedcore.client.renderer.CausalityRenderer;
import com.gtl.enhancedcore.client.renderer.StellarVortexRenderer;
import com.gtl.enhancedcore.common.machine.CausalityTerminalMachine;
import com.gtl.enhancedcore.common.machine.galaxy.StellarVortexSpaceStationMachine;
import com.gtl.enhancedcore.common.structure.CausalityShell;
import com.gtl.enhancedcore.common.structure.CreateAggregation;
import com.gtl.enhancedcore.common.structure.StellarShell;
import com.lowdragmc.lowdraglib.gui.widget.SceneWidget;
import com.lowdragmc.lowdraglib.utils.TrackedDummyWorld;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import java.util.Map;
import java.util.function.Function;

/** Binds a standby overlay to one assembled, whole-structure scene, not to the shared dummy world. */
public final class FormedMachinePreview {
    private static final Map<ResourceLocation, Function<MultiblockControllerMachine, Runnable>> MODELS = Map.of(
            CreateAggregation.ID, machine -> {
                if (!CreateAggregation.enabled()) return null;
                var center = Vec3.atCenterOf(CreateAggregation.center(machine.getPos()));
                return () -> AggregationRenderer.preview(frame(center), RenderSystem.getProjectionMatrix());
            },
            GTLEnhancedcore.id("stellar_vortex_space_station"), machine -> {
                var placement = StellarShell.placement((StellarVortexSpaceStationMachine) machine);
                var center = placement.center();
                var basis = placement.basis();
                return () -> StellarVortexRenderer.preview(frame(center).mul(basis), basis, RenderSystem.getProjectionMatrix());
            },
            GTLEnhancedcore.id("causality_terminal"), machine -> {
                var placement = CausalityShell.placement((CausalityTerminalMachine) machine);
                var center = placement.center();
                var basis = placement.basis().scale(-1, 1, -1);
                return () -> CausalityRenderer.preview(frame(center).mul(basis), basis, RenderSystem.getProjectionMatrix());
            });

    /** Implemented on LDLib's renderer; the callback captures placement only, not the dummy world. */
    public interface SceneAccess {
        void enhanced$setFormedModel(Runnable model);
    }

    private FormedMachinePreview() {}

    public static void configure(SceneWidget scene, MultiblockControllerMachine machine, int layer) {
        var renderer = scene.getRenderer();
        var factory = MODELS.get(machine.getDefinition().getId());
        var model = factory != null && layer == -1 && machine.isFormed()
                && renderer.world instanceof TrackedDummyWorld && machine.getLevel() instanceof TrackedDummyWorld
                ? factory.apply(machine) : null;
        ((SceneAccess) renderer).enhanced$setFormedModel(model);
    }

    private static Matrix4f frame(Vec3 center) {
        // The scene camera already includes the eye translation. These are absolute dummy-world coordinates.
        return new Matrix4f(RenderSystem.getModelViewMatrix()).translate((float) center.x, (float) center.y, (float) center.z);
    }
}
