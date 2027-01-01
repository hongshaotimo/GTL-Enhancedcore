package com.gtl.enhancedcore.client.preview;

import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.client.renderer.AggregationRenderer;
import com.gtl.enhancedcore.client.renderer.FactoryAttachmentRenderer;
import com.gtl.enhancedcore.client.renderer.EicV1Renderer;
import com.gtl.enhancedcore.client.renderer.Spc21Renderer;
import com.gtl.enhancedcore.common.structure.Spc21Site;
import com.gtl.enhancedcore.common.machine.Spq4Presentation;
import com.gtl.enhancedcore.client.renderer.FourthBatchAttachments;
import com.gtl.enhancedcore.common.machine.FactoryPresentation;
import com.gtl.enhancedcore.common.structure.AssemblyLineK1;
import com.gtl.enhancedcore.common.structure.DesulfurizerDs01;
import com.gtl.enhancedcore.common.structure.EicV1Structure;
import com.gtl.enhancedcore.common.structure.LargeCrackerLr01;
import com.gtl.enhancedcore.common.structure.NeutronActivatorY1;
import com.gtl.enhancedcore.client.renderer.NeutronY1Renderer;
import com.gtl.enhancedcore.client.renderer.MachineResidency;
import com.gtl.enhancedcore.client.renderer.NanoForgeSeriesRenderer;
import com.gtl.enhancedcore.common.machine.NanoForgeSeriesMachine;
import com.gtl.enhancedcore.client.renderer.CausalityRenderer;
import com.gtl.enhancedcore.client.renderer.ImpulseRenderer;
import com.gtl.enhancedcore.client.renderer.machine.LargeFurnaceDoorRenderer;
import com.gtl.enhancedcore.client.renderer.machine.UhvMachineRenderer;
import com.gtl.enhancedcore.common.machine.LargeFurnaceMachine;
import com.gtl.enhancedcore.client.renderer.MeridianRenderer;
import com.gtl.enhancedcore.client.renderer.StellarVortexRenderer;
import com.gtl.enhancedcore.client.renderer.WeatherAnchorRenderer;
import com.gtl.enhancedcore.client.renderer.GateRenderer;
import com.gtl.enhancedcore.client.renderer.HarmonyRenderer;
import com.gtl.enhancedcore.client.renderer.AstrographRenderer;
import com.gtl.enhancedcore.common.structure.AstrographShell;
import com.gtl.enhancedcore.client.renderer.ThroneRenderer;
import com.gtl.enhancedcore.common.structure.ThroneHooks;
import com.gtl.enhancedcore.common.structure.ThroneShell;
import com.gtl.enhancedcore.common.throne.ThronePlan;
import com.gtl.enhancedcore.common.structure.GateShell;
import com.gtl.enhancedcore.common.structure.HarmonyShell;
import com.gtl.enhancedcore.common.machine.CausalityTerminalMachine;
import com.gtl.enhancedcore.common.machine.galaxy.StellarVortexSpaceStationMachine;
import com.gtl.enhancedcore.common.structure.CausalityShell;
import com.gtl.enhancedcore.common.structure.CreateAggregation;
import com.gtl.enhancedcore.common.structure.DraconicModel;
import com.gtl.enhancedcore.common.structure.ImpulseShell;
import com.gtl.enhancedcore.common.structure.MeridianShell;
import com.gtl.enhancedcore.common.structure.StellarShell;
import com.gtl.enhancedcore.common.structure.WeatherAnchorShell;
import com.lowdragmc.lowdraglib.gui.widget.SceneWidget;
import com.lowdragmc.lowdraglib.utils.TrackedDummyWorld;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.gtlcore.gtlcore.client.preview.PreviewRendererAccess;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.Map;
import java.util.HashMap;
import com.gtl.enhancedcore.common.structure.OrbitalMachineShell;
import com.gtl.enhancedcore.client.renderer.OrbitalRenderer;
import com.gtl.enhancedcore.common.config.MachineOverrideConfig;
import java.util.function.Function;

/** Keep the formed view and the installation envelope on the same placement. Slices still show actual blocks. */
public final class FormedMachinePreview {
    @FunctionalInterface private interface Draw { void run(Matrix4f frame, Matrix4f basis, Matrix4f projection); }
    private record Model(Vec3 center, Matrix4f basis, AABB envelope, Draw draw) {}

    private record Registration(MachineResidency.Asset<?> asset, Function<MultiblockControllerMachine, Model> create) {}

    private static final Map<ResourceLocation, Registration> MODELS = models();

    private static Map<ResourceLocation, Registration> models() {
        Map<ResourceLocation, Registration> models = new HashMap<>(Map.of(
            MeridianShell.ID, new Registration(MeridianRenderer.RESIDENT, machine -> {
                if (!MeridianShell.enabled()) return null;
                var p = MeridianShell.placement(machine);
                return new Model(p.center(), p.basis().scale(-1, 1, -1), MeridianShell.bounds(p), MeridianRenderer::preview);
            }),
            CreateAggregation.ID, new Registration(AggregationRenderer.RESIDENT, machine -> {
                if (!CreateAggregation.enabled()) return null;
                var center = Vec3.atCenterOf(CreateAggregation.center(machine.getPos()));
                return new Model(center, new Matrix4f(), AABB.ofSize(center, 228, 232, 228),
                        (frame, basis, projection) -> AggregationRenderer.preview(frame, projection));
            }),
            GTLEnhancedcore.id("stellar_vortex_space_station"), new Registration(StellarVortexRenderer.RESIDENT, machine -> {
                var p = StellarShell.placement((StellarVortexSpaceStationMachine) machine);
                return new Model(p.center(), p.basis(), bounds(p, -250, -121, -121, 250, 129, 143), StellarVortexRenderer::preview);
            }),
            GTLEnhancedcore.id("causality_terminal"), new Registration(CausalityRenderer.RESIDENT, machine -> {
                var p = CausalityShell.placement((CausalityTerminalMachine) machine);
                return new Model(p.center(), p.basis().scale(-1, 1, -1),
                        bounds(p, -240, -138, -112, 240, 168, 128), CausalityRenderer::preview);
            }),
            GTLEnhancedcore.id("infinity_singularity_compressor"), new Registration(ImpulseRenderer.RESIDENT, machine -> {
                if (!ImpulseShell.enabled()) return null;
                var p = ImpulseShell.placement(machine);
                return new Model(p.center(), p.basis().scale(-1, 1, -1),
                        bounds(p, -150, -34, -150, 150, 101, 150), (f, b, proj) -> ImpulseRenderer.preview(f, b, proj, 0));
            }),
            HarmonyShell.ID, new Registration(HarmonyRenderer.RESIDENT, machine -> {
                if (!HarmonyShell.enabled()) return null;
                var p = HarmonyShell.placement(machine);
                return new Model(p.center(), p.basis().scale(-1, 1, -1), HarmonyShell.bounds(p), HarmonyRenderer::preview);
            }),
            WeatherAnchorShell.ID, new Registration(WeatherAnchorRenderer.RESIDENT, machine -> {
                var p = WeatherAnchorShell.placement(machine);
                return new Model(p.center(), p.basis().scale(-1, 1, -1), WeatherAnchorShell.bounds(p), WeatherAnchorRenderer::preview);
            })));
        models.put(AstrographShell.ID, new Registration(AstrographRenderer.RESIDENT, machine -> {
            if (!AstrographShell.enabled()) return null;
            var p = AstrographShell.placement(machine);
            return new Model(p.center(), p.basis().scale(-1, 1, -1),
                    AstrographShell.bounds(p), AstrographRenderer::preview);
        }));
        for (var spec : OrbitalMachineShell.Spec.ALL) models.put(spec.machineId, new Registration(OrbitalRenderer.previewAsset(spec), machine -> {
            if (!spec.appliesTo(machine)) return null;
            var p = spec.placement(machine);
            return new Model(p.center(), p.basis().scale(-1,1,-1), spec.bounds(p),
                    (frame, basis, projection) -> OrbitalRenderer.preview(spec, frame, basis, projection));
        }));
        models.put(FactoryPresentation.SMELTER, new Registration(FactoryAttachmentRenderer.smelterAsset(), machine ->
                attachment(FactoryAttachmentRenderer.layout(machine, 0))));
        models.put(FactoryPresentation.GAS, new Registration(FactoryAttachmentRenderer.gasAsset(), machine ->
                attachment(FactoryAttachmentRenderer.layout(machine, FactoryAttachmentRenderer.GAS_SLOT))));
        models.put(DesulfurizerDs01.ID, new Registration(FactoryAttachmentRenderer.desulfurizerAsset(), machine ->
                attachment(FactoryAttachmentRenderer.layout(machine, FactoryAttachmentRenderer.DESULFURIZER_SLOT))));
        models.put(FactoryPresentation.WOOD, new Registration(FactoryAttachmentRenderer.woodAsset(), machine ->
                attachment(FactoryAttachmentRenderer.layout(machine, FactoryAttachmentRenderer.WOOD_SLOT))));
        models.put(LargeCrackerLr01.ID, new Registration(FactoryAttachmentRenderer.crackerAsset(), machine ->
                attachment(FactoryAttachmentRenderer.layout(machine, FactoryAttachmentRenderer.CRACKER_SLOT))));
        models.put(NeutronActivatorY1.ID, new Registration(NeutronY1Renderer.previewAsset(), machine -> {
            int height = NeutronActivatorY1.matchedHeight(machine);
            var layout = NeutronY1Renderer.layout(machine, height);
            return layout == null ? null : new Model(layout.placement().center(), layout.placement().basis(),
                    layout.bounds(), (frame, basis, projection) -> NeutronY1Renderer.preview(frame, basis, projection, height));
        }));
        for (var id : FourthBatchAttachments.IDS) {
            models.put(id, new Registration(FourthBatchAttachments.previewAsset(id), machine -> {
                var layout = FourthBatchAttachments.layout(machine);
                return layout == null ? null : new Model(layout.center(), layout.basis(), layout.bounds(),
                        (frame, basis, projection) -> FourthBatchAttachments.preview(id, frame, basis, projection));
            }));
        }
        models.put(Spc21Site.ID,new Registration(Spc21Renderer.previewAsset(),m->{
            if(!(m instanceof com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine machine))return null;
            var site=Spc21Site.preview(machine);
            return site==null?null:new Model(site.site.center(),site.site.basis(),site.bounds,Spc21Renderer::preview);
        }));
        models.put(com.gtl.enhancedcore.common.structure.RiftSite.ID,new Registration(com.gtl.enhancedcore.client.renderer.SkeletonRiftRenderer.previewAsset(),m->{
            if(!(m instanceof com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine machine))return null;
            var site=com.gtl.enhancedcore.common.structure.RiftSite.preview(machine);
            return site==null?null:new Model(site.site.center(),site.site.basis(),site.bounds,com.gtl.enhancedcore.client.renderer.SkeletonRiftRenderer::preview);
        }));
        models.put(com.gtl.enhancedcore.common.structure.ElementCopySite.ID,new Registration(com.gtl.enhancedcore.client.renderer.ElementCopyRenderer.previewAsset(),m->{
            if(!(m instanceof com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine machine))return null;
            var site=com.gtl.enhancedcore.common.structure.ElementCopySite.preview(machine);
            return site==null?null:new Model(site.site.center(),site.site.basis(),site.bounds,com.gtl.enhancedcore.client.renderer.ElementCopyRenderer::preview);
        }));
        models.put(com.gtl.enhancedcore.common.structure.Scaling2Site.ID,new Registration(com.gtl.enhancedcore.client.renderer.Scaling2Renderer.previewAsset(),m->{
            if(!(m instanceof com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine machine))return null;
            var site=com.gtl.enhancedcore.common.structure.Scaling2Site.preview(machine);
            return site==null?null:new Model(site.site.center(),site.site.basis(),site.bounds,com.gtl.enhancedcore.client.renderer.Scaling2Renderer::preview);
        }));
        models.put(com.gtl.enhancedcore.common.structure.Culture1Site.ID,new Registration(com.gtl.enhancedcore.client.renderer.Culture1Renderer.previewAsset(),m->{
            if(!(m instanceof com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine machine))return null;
            var site=com.gtl.enhancedcore.common.structure.Culture1Site.preview(machine);
            return site==null?null:new Model(site.site.center(),site.site.basis(),site.bounds,com.gtl.enhancedcore.client.renderer.Culture1Renderer::preview);
        }));
        models.put(com.gtl.enhancedcore.common.structure.Bagua2Site.ID,new Registration(com.gtl.enhancedcore.client.renderer.Bagua2Renderer.previewAsset(),m->{
            if(!(m instanceof com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine machine))return null;
            var site=com.gtl.enhancedcore.common.structure.Bagua2Site.preview(machine);
            return site==null?null:new Model(site.site.center(),site.site.basis(),site.bounds,com.gtl.enhancedcore.client.renderer.Bagua2Renderer::preview);
        }));
        models.put(com.gtl.enhancedcore.common.structure.NeutronAna2Site.ID,new Registration(com.gtl.enhancedcore.client.renderer.NeutronAna2Renderer.previewAsset(),m->{
            if(!(m instanceof com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine machine))return null;
            var site=com.gtl.enhancedcore.common.structure.NeutronAna2Site.preview(machine);
            return site==null?null:new Model(site.site.center(),site.site.basis(),site.bounds,com.gtl.enhancedcore.client.renderer.NeutronAna2Renderer::preview);
        }));
        models.put(com.gtl.enhancedcore.common.structure.Elevator22Site.ID,new Registration(com.gtl.enhancedcore.client.renderer.Elevator22Renderer.previewAsset(),m->{
            if(!(m instanceof com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine machine))return null;
            var site=com.gtl.enhancedcore.common.structure.Elevator22Site.preview(machine);
            return site==null?null:new Model(site.site.center(),site.site.basis(),site.bounds,com.gtl.enhancedcore.client.renderer.Elevator22Renderer::preview);
        }));
        models.put(com.gtl.enhancedcore.common.structure.Mixer1Site.ID,new Registration(com.gtl.enhancedcore.client.renderer.Mixer1Renderer.previewAsset(),m->{
            if(!(m instanceof com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine machine))return null;
            var site=com.gtl.enhancedcore.common.structure.Mixer1Site.preview(machine);
            return site==null?null:new Model(site.site.center(),site.site.basis(),site.bounds,com.gtl.enhancedcore.client.renderer.Mixer1Renderer::preview);
        }));
        models.put(com.gtl.enhancedcore.common.structure.Syphon1Site.ID,new Registration(com.gtl.enhancedcore.client.renderer.Syphon1Renderer.previewAsset(),m->{
            if(!(m instanceof com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine machine))return null;
            var site=com.gtl.enhancedcore.common.structure.Syphon1Site.preview(machine);
            return site==null?null:new Model(site.site.center(),site.site.basis(),site.bounds,com.gtl.enhancedcore.client.renderer.Syphon1Renderer::preview);
        }));
        models.put(com.gtl.enhancedcore.common.structure.Aep1Site.ID,new Registration(com.gtl.enhancedcore.client.renderer.Aep1Renderer.previewAsset(),m->{
            if(!(m instanceof com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine machine))return null;
            var site=com.gtl.enhancedcore.common.structure.Aep1Site.preview(machine);
            return site==null?null:new Model(site.site.center(),site.site.basis(),site.bounds,com.gtl.enhancedcore.client.renderer.Aep1Renderer::preview);
        }));
        models.put(com.gtl.enhancedcore.common.structure.Mass1Site.ID,new Registration(com.gtl.enhancedcore.client.renderer.Mass1Renderer.previewAsset(),m->{
            if(!(m instanceof com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine machine))return null;
            var site=com.gtl.enhancedcore.common.structure.Mass1Site.preview(machine);
            return site==null?null:new Model(site.site.center(),site.site.basis(),site.bounds,com.gtl.enhancedcore.client.renderer.Mass1Renderer::preview);
        }));
        models.put(com.gtl.enhancedcore.common.structure.Stellar2Site.ID,new Registration(com.gtl.enhancedcore.client.renderer.Stellar2Renderer.previewAsset(),m->{
            if(!(m instanceof com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine machine))return null;
            var site=com.gtl.enhancedcore.common.structure.Stellar2Site.preview(machine);
            return site==null?null:new Model(site.site.center(),site.site.basis(),site.bounds,com.gtl.enhancedcore.client.renderer.Stellar2Renderer::preview);
        }));
        models.put(com.gtl.enhancedcore.common.structure.Quantum2Site.ID,new Registration(com.gtl.enhancedcore.client.renderer.Quantum2Renderer.previewAsset(),m->{
            if(!(m instanceof com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine machine))return null;
            var site=com.gtl.enhancedcore.common.structure.Quantum2Site.preview(machine);
            return site==null?null:new Model(site.site.center(),site.site.basis(),site.bounds,com.gtl.enhancedcore.client.renderer.Quantum2Renderer::preview);
        }));
        models.put(com.gtl.enhancedcore.common.structure.Macro3Site.ID,new Registration(com.gtl.enhancedcore.client.renderer.Macro3Renderer.previewAsset(),m->{
            if(!(m instanceof com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine machine))return null;
            var site=com.gtl.enhancedcore.common.structure.Macro3Site.preview(machine);
            return site==null?null:new Model(site.site.center(),site.site.basis(),site.bounds,com.gtl.enhancedcore.client.renderer.Macro3Renderer::preview);
        }));
        models.put(com.gtl.enhancedcore.common.structure.Dt3Site.ID,new Registration(com.gtl.enhancedcore.client.renderer.Dt3Renderer.previewAsset(),m->{
            if(!(m instanceof com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine machine))return null;
            var site=com.gtl.enhancedcore.common.structure.Dt3Site.preview(machine);
            return site==null?null:new Model(site.placement.center(),site.placement.basis(),site.bounds,com.gtl.enhancedcore.client.renderer.Dt3Renderer::preview);
        }));
        models.put(com.gtl.enhancedcore.common.structure.Te1Site.ID,new Registration(com.gtl.enhancedcore.client.renderer.Te1Renderer.previewAsset(),m->{
            if(!(m instanceof com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine machine))return null;
            var site=com.gtl.enhancedcore.common.structure.Te1Site.preview(machine);
            return site==null?null:new Model(site.placement.center(),site.placement.basis(),site.bounds,com.gtl.enhancedcore.client.renderer.Te1Renderer::preview);
        }));
        models.put(EicV1Structure.ID, new Registration(EicV1Renderer.previewAsset(), machine -> {
            var model = EicV1Renderer.layout(machine);
            return model == null ? null : new Model(model.center(), model.basis(), model.bounds(), EicV1Renderer::preview);
        }));
        // The selected native JEI variant resolves its actual output position after formation.
        // Don't request an arbitrary model length in the earlier ID-only preparation callback.
        models.put(AssemblyLineK1.ID, new Registration(null, machine -> {
            int inputs = AssemblyLineK1.matchedInputs(machine);
            return inputs == 0 ? null : attachment(FactoryAttachmentRenderer.layout(machine, inputs));
        }));
        models.put(GateShell.ID, new Registration(GateRenderer.RESIDENT, machine -> {
            if (!GateShell.enabled()) return null;
            var p = GateShell.placement(machine);
            return new Model(p.center(), p.basis().scale(-1, 1, -1), GateShell.bounds(p), GateRenderer::preview);
        }));
        for (int i = 0; i < ThronePlan.TYPES.size(); i++) {
            int kind = i;
            models.put(new ResourceLocation("gtladditions", ThronePlan.TYPES.get(kind)), new Registration(ThroneRenderer.RESIDENT, machine -> {
                if (!ThroneHooks.enabled()) return null;
                var p = ThroneHooks.placement(machine, kind == 0 ? ThronePlan.STAR : ThronePlan.MODULE);
                var basis = p.basis().scale(-1, 1, -1);
                return new Model(p.center(), basis, ThroneShell.bounds(kind, p, basis),
                        (frame, axes, projection) -> ThroneRenderer.preview(kind, frame, axes, projection));
            }));
        }
        return Map.copyOf(models);
    }

    public interface SceneAccess {
        void enhanced$setFormedModel(Runnable model, int clearance);
        int enhanced$modelClearance();
        void enhanced$drawModelBeforeTranslucency();
        void enhanced$setTierFrame(AABB frame);
        AABB enhanced$tierFrame();
    }

    private FormedMachinePreview() {}

    /** Only called from visible preparation. The same content registration drives the later draw. */
    public static boolean prepare(ResourceLocation definition) {
        if (!com.gtl.enhancedcore.common.config.ForeignStructureBoundary.allow(definition)) return true;
        if (Spq4Presentation.target(definition) && !Spq4Presentation.enabled()) return true;
        if (EicV1Structure.target(definition) && !EicV1Structure.enabled()) return true;
        if (!MachineOverrideConfig.current().replaceOriginalStructures()
                && (OrbitalMachineShell.Spec.BOILER.machineId.equals(definition)
                    || OrbitalMachineShell.Spec.FISSION.machineId.equals(definition)
                    || OrbitalMachineShell.Spec.GREENHOUSE.machineId.equals(definition)
                    || OrbitalMachineShell.Spec.CHEMICAL.machineId.equals(definition)
                    || NeutronActivatorY1.ID.equals(definition)
                    || FactoryPresentation.targets(definition))) return true;
        var registration = MODELS.get(definition);
        return registration == null || registration.asset == null || registration.asset.preparePreview();
    }

    public static void configure(SceneWidget scene, MultiblockControllerMachine machine, int layer, int cumulativeTier) {
        if (ForeignPreviewBoundary.clearIfDisabled(scene, machine)) return;

        var renderer = scene.getRenderer();
        PreviewBakeRandom.track(renderer.world);
        var sceneAccess = (SceneAccess) renderer;
        sceneAccess.enhanced$setTierFrame(null);
        if (machine instanceof com.gtl.enhancedcore.common.machine.ore.OreCenterMachine && renderer.world instanceof TrackedDummyWorld
                && machine.getLevel() instanceof TrackedDummyWorld) {
            var layout = com.gtl.enhancedcore.client.renderer.OreCenterRenderer.layout(machine, cumulativeTier);
            if (layer != -1 || !machine.isFormed() || layout == null) {
                // ADD's delta-only view deliberately does not overlay the cumulative hull.
                sceneAccess.enhanced$setFormedModel(null, -1);
                return;
            }
            int clearance = Math.max(0, (int)Math.ceil(machine.getPos().getY() - layout.bounds().minY));
            sceneAccess.enhanced$setFormedModel(() -> com.gtl.enhancedcore.client.renderer.OreCenterRenderer.preview(cumulativeTier,
                    frame(layout.center()).mul(layout.basis()), RenderSystem.getProjectionMatrix()), clearance);
            sceneAccess.enhanced$setTierFrame(layout.bounds());
            refitTier(scene);
            return;
        }
        if (machine instanceof NanoForgeSeriesMachine && renderer.world instanceof TrackedDummyWorld
                && machine.getLevel() instanceof TrackedDummyWorld) {
            var layout = NanoForgeSeriesRenderer.layout(machine, cumulativeTier);
            if (layer != -1 || !machine.isFormed() || layout == null) {
                // ADD's delta-only view deliberately does not overlay the cumulative hull.
                sceneAccess.enhanced$setFormedModel(null, -1);
                return;
            }
            int clearance = Math.max(0, (int)Math.ceil(machine.getPos().getY() - layout.bounds().minY));
            sceneAccess.enhanced$setFormedModel(() -> NanoForgeSeriesRenderer.preview(cumulativeTier,
                    frame(layout.center()).mul(layout.basis()), layout.basis(), RenderSystem.getProjectionMatrix()), clearance);
            sceneAccess.enhanced$setTierFrame(layout.bounds());
            refitTier(scene);
            return;
        }
        if (renderer.world instanceof TrackedDummyWorld && machine != null
                && machine.getLevel() instanceof TrackedDummyWorld && UhvMachineRenderer.handles(machine)) {
            ((SceneAccess) renderer).enhanced$setFormedModel(layer == -1 && machine.isFormed()
                    ? UhvMachineRenderer.attachment(machine) : null, -1);
            return;
        }
        if (machine instanceof LargeFurnaceMachine furnace && renderer.world instanceof TrackedDummyWorld) {
            ((SceneAccess) renderer).enhanced$setFormedModel(layer == -1 && furnace.isFormed()
                    ? () -> LargeFurnaceDoorRenderer.preview(furnace) : null, -1);
            return;
        }
        var factory = machine == null ? null : MODELS.get(machine.getDefinition().getId());
        var model = factory != null && renderer.world instanceof TrackedDummyWorld
                && machine.getLevel() instanceof TrackedDummyWorld ? factory.create.apply(machine) : null;
        var access = (SceneAccess) renderer;
        if (model == null) {
            access.enhanced$setFormedModel(null, -1);
            return;
        }
        // Native height is zero-based: integer block Y of the controller minus the structure's bottom Y.
        int clearance = Math.max(0, (int) Math.ceil(machine.getPos().getY() - model.envelope.minY));
        boolean assembled = layer == -1 && machine.isFormed();
        // A mask was computed once during native formation. If the model failed or timed out
        // before then, retain the unmasked native scene instead of drawing over all real cells.
        if (assembled && factory.asset != null && factory.asset.needsMask()) {
            it.unimi.dsi.fastutil.longs.LongSet mask = machine.getMultiblockState().getMatchContext().get("renderMask");
            assembled = mask != null && !mask.isEmpty();
        }
        // LDLib invokes this callback at every drawWorld tail, even with cached block meshes.
        // A late texture/model becomes visible on the next frame without rebuilding the scene.
        access.enhanced$setFormedModel(assembled ? () -> model.draw.run(frame(model.center).mul(model.basis),
                model.basis, RenderSystem.getProjectionMatrix()) : null, clearance);
        if (assembled && EicV1Structure.target(machine.getDefinition().getId()))
            access.enhanced$drawModelBeforeTranslucency();
        if (assembled && renderer instanceof PreviewRendererAccess camera && scene.getSizeHeight() > 0 && scene.getSizeWidth() > 0) {
            var bounds = model.envelope;
            // Preserve the native zoom as a floor while centering the full visual envelope.
            scene.setCenter(bounds.getCenter().toVector3f());
            double aspect = Math.min(1.0, (double) scene.getSizeWidth() / scene.getSizeHeight());
            double halfFov = Math.atan(Math.tan(Math.toRadians(camera.gtlcore$fov()) * .5) * aspect * .87);
            double radius = new Vec3(bounds.minX, bounds.minY, bounds.minZ).distanceTo(bounds.getCenter());
            if (halfFov > 0) scene.setZoom(Math.max(scene.getZoom(), (float) (radius / Math.sin(halfFov))));
        }
    }

    /** On a tier/viewport transition replace the previous camera's scale, not its orientation. */
    public static void refitTier(SceneWidget scene) {
        var renderer=scene.getRenderer();
        if (!(renderer instanceof SceneAccess access) || !(renderer instanceof PreviewRendererAccess camera)
                || scene.getSizeHeight() <= 0 || scene.getSizeWidth() <= 0) return;
        var bounds=access.enhanced$tierFrame();
        if (bounds==null) return;
        var center=bounds.getCenter();
        double aspect=Math.min(1.0,(double)scene.getSizeWidth()/scene.getSizeHeight());
        double halfFov=Math.atan(Math.tan(Math.toRadians(camera.gtlcore$fov())*.5)*aspect*.87);
        if (halfFov<=0) return;
        double radius=new Vec3(bounds.minX,bounds.minY,bounds.minZ).distanceTo(center);
        scene.setCenter(center.toVector3f());
        scene.setZoom((float)(radius/Math.sin(halfFov)));
    }

    private static Model attachment(FactoryAttachmentRenderer.Layout layout) {
        if (layout == null) return null;
        return new Model(layout.site().center(), layout.site().basis(), layout.bounds(),
                (frame, basis, projection) -> FactoryAttachmentRenderer.preview(layout.inputs(), frame, basis, projection));
    }

    private static AABB bounds(DraconicModel.Placement p, float x0, float y0, float z0, float x1, float y1, float z1) {
        var lo = new Vector3f();
        var hi = new Vector3f();
        p.basis().transformAab(new Vector3f(x0, y0, z0), new Vector3f(x1, y1, z1), lo, hi);
        return new AABB(lo.x, lo.y, lo.z, hi.x, hi.y, hi.z).move(p.center());
    }

    private static Matrix4f frame(Vec3 center) {
        return new Matrix4f(RenderSystem.getModelViewMatrix()).translate((float) center.x, (float) center.y, (float) center.z);
    }
}
