// Reconstructed from the project’s 7.8.24 release (e6053e4b); see docs/核心源码恢复.md.
package com.gtl.enhancedcore.client.renderer;

import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine;
import com.gregtechceu.gtceu.api.machine.trait.RecipeLogic;
import com.gregtechceu.gtceu.api.machine.trait.RecipeLogic.Status;
import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.client.config.GalaxyEffectSettings;
import com.gtl.enhancedcore.client.item.AstralWingTrails;
import com.gtl.enhancedcore.client.item.AstralFlightRig.Curve;
import com.gtl.enhancedcore.client.item.AstralFlightRig.Wings;
import com.gtl.enhancedcore.client.renderer.MachineTexture.Spec;
import com.gtl.enhancedcore.client.renderer.OrbitalModel.Inventory;
import com.gtl.enhancedcore.client.renderer.OrbitalStationMotion.Pose;
import com.gtl.enhancedcore.common.machine.FactoryPresentation;
import com.gtl.enhancedcore.common.structure.OrbitalMachineShell;
import com.gtl.enhancedcore.common.structure.DraconicModel.Placement;
import com.gtl.enhancedcore.common.structure.ShellImage.Kind;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceProvider;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterShadersEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent.Stage;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber.Bus;
import org.gtlcore.gtlcore.api.machine.IGTLRenderDisabled;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL20;

@EventBusSubscriber(
    modid = "gtl_enhancedcore",
    bus = Bus.MOD,
    value = {Dist.CLIENT}
)
public final class OrbitalRenderer {
    private static final Matrix4f FRAME = new Matrix4f();
    private static final Matrix3f WORLD_NORMAL = new Matrix3f();
    private static final Map<OrbitalMachineShell.Spec, OrbitalRenderer.Asset> MACHINES = Map.of(
        OrbitalMachineShell.Spec.STRIPPER,
        new OrbitalRenderer.Asset(OrbitalMachineShell.Spec.STRIPPER.id, new Inventory(65, 1, 125, 306230)),
        OrbitalMachineShell.Spec.DRAGON,
        new OrbitalRenderer.Asset(OrbitalMachineShell.Spec.DRAGON.id, new Inventory(23, 8, 15, 432802)),
        OrbitalMachineShell.Spec.FUSION,
        new OrbitalRenderer.Asset(OrbitalMachineShell.Spec.FUSION.id, new Inventory(35, 10, 34, 449446)),
        OrbitalMachineShell.Spec.FACTORY,
        new OrbitalRenderer.Asset(OrbitalMachineShell.Spec.FACTORY.id, new Inventory(21, 5, 16, 188592)),
        OrbitalMachineShell.Spec.BOILER,
        new OrbitalRenderer.Asset(OrbitalMachineShell.Spec.BOILER.id, new Inventory(31, 16, 15, 63628), true),
        OrbitalMachineShell.Spec.FISSION,
        new OrbitalRenderer.Asset(OrbitalMachineShell.Spec.FISSION.id, new Inventory(30, 24, 6, 25028), true),
        OrbitalMachineShell.Spec.SAMPLER,
        new OrbitalRenderer.Asset(OrbitalMachineShell.Spec.SAMPLER.id, new Inventory(3, 1, 2, 5484), true),
        OrbitalMachineShell.Spec.GREENHOUSE,
        new OrbitalRenderer.Asset(OrbitalMachineShell.Spec.GREENHOUSE.id, new Inventory(15, 9, 6, 14766), true),
        OrbitalMachineShell.Spec.CHEMICAL,
        new OrbitalRenderer.Asset(OrbitalMachineShell.Spec.CHEMICAL.id, new Inventory(17, 13, 4, 16328), true)
    );
    private static final OrbitalRenderer.Asset WINGS = new OrbitalRenderer.Asset(GTLEnhancedcore.id("astral_wings"), new Inventory(13, 1, 12, 83584));
    private static final Map<OrbitalMachineShell, OrbitalRenderer.FissionLight> FISSION_LIGHT = new WeakHashMap<>();
    private static final int[][][] FISSION_PROBES = new int[][][]{{{0, 10, -1}}, {{0, 10, 9}}, {{-7, 7, 4}, {7, 7, 4}}, {{0, 13, 4}}};
    private static final int[][][] SAMPLER_PROBES = new int[][][]{{{0, 4, 1}}, {{0, 6, 9}}, {{-2, 4, 2}, {2, 4, 2}}, {{0, 13, 4}}};
    private static final int[][][] GREENHOUSE_PROBES = new int[][][]{{{0, 5, -1}}, {{0, 5, 13}}, {{-8, 4, 6}, {8, 4, 6}}, {{0, 9, 6}}};
    private static final int[][][] CHEMICAL_PROBES = new int[][][]{{{0, 5, -1}}, {{0, 4, 9}}, {{2, 9, 5}}, {{-2, 9, 5}}};
    private static final Map<OrbitalMachineShell, OrbitalRenderer.StationDraw> STATIONS = new WeakHashMap<>();
    private static final ArrayList<OrbitalRenderer.WingDraw> WING_DRAWS = new ArrayList<>();
    private static boolean deferWings;

    private OrbitalRenderer() {
    }

    public static boolean wingModelReady() {
        return WINGS.model != null && WINGS.shader != null && WINGS.parts >= 0;
    }

    static void beginWingFrame() {
        AstralWingTrails.beginWorldFrame();
        WING_DRAWS.clear();
        deferWings = MachineShaders.shaderPack();
    }

    static void flushWingFrame() {
        deferWings = false;
        if (!WING_DRAWS.isEmpty()) {
            try (GiantMachinePass var0 = new GiantMachinePass()) {
                for (OrbitalRenderer.WingDraw var2 : WING_DRAWS) {
                    drawWing(var0, var2.view, var2.normal, var2.projection, var2.wings, var2.light);
                }
            } finally {
                WING_DRAWS.clear();
            }
        }
    }

    public static MachineResidency.Asset<?> previewAsset(OrbitalMachineShell.Spec spec) {
        return MACHINES.get(spec).resident;
    }

    static void prefetch(OrbitalMachineShell[] shells) {
        for (OrbitalMachineShell shell : shells) {
            if (shell.machine.isFormed() && shell.spec.appliesTo(shell.machine)) {
                MACHINES.get(shell.spec).resident.request();
            }
        }

        for (OrbitalMachineShell.Spec spec : OrbitalMachineShell.Spec.ALL) {
            if (spec.supportsShellView() && ShellClient.has(Kind.ORBITAL, spec.ordinal())) {
                MACHINES.get(spec).resident.request();
            }
        }
    }

    @SubscribeEvent
    public static void shaders(RegisterShadersEvent e) {
        FISSION_LIGHT.clear();
        STATIONS.clear();
        MACHINES.forEach((spec, asset) -> asset.register(e, spec));
        WINGS.register(e, null);
    }

    static void world(RenderLevelStageEvent event, Matrix4f view, OrbitalMachineShell[] shells, float light) {
        Vec3 eye = event.getCamera().getPosition();
        Matrix4f proj = event.getProjectionMatrix();
        float partial = Minecraft.getInstance().isPaused() ? 0.0F : event.getPartialTick();
        boolean effects = GalaxyEffectSettings.quality() > 0;

        try (GiantMachinePass scope = new GiantMachinePass()) {
            for (OrbitalMachineShell shell : shells) {
                if (shell.spec.supportsShellView()) {
                    ShellClient.pair(shell);
                }

                MultiblockControllerMachine m = shell.machine;
                if (shell.spec != OrbitalMachineShell.Spec.SAMPLER
                    && shell.spec != OrbitalMachineShell.Spec.GREENHOUSE
                    && shell.spec != OrbitalMachineShell.Spec.CHEMICAL) {
                    RecipeLogic logic = shell.spec != OrbitalMachineShell.Spec.DRAGON && m instanceof WorkableMultiblockMachine w ? w.getRecipeLogic() : null;
                    boolean enabled = logic != null && logic.isWorkingEnabled();
                    if (shell.spec == OrbitalMachineShell.Spec.FISSION) {
                        if (IGTLRenderDisabled.isRenderDisabled(m)) {
                            shell.resetFissionAnimation();
                            continue;
                        }

                        if (!effects) {
                            shell.resetFissionAnimation();
                        }

                        if (!effects || logic != null && logic.isWaiting()) {
                            enabled = false;
                        }
                    }

                    float frame = shell.frame(enabled && logic.isWorking(), enabled && logic.getStatus() == Status.IDLE, m.getLevel().getGameTime(), partial);
                    OrbitalMachineShell.Layout layout = shell.layout();
                    if (layout != null && GiantMachinePass.visible(event, m, layout.bounds())) {
                        OrbitalRenderer.Asset asset = MACHINES.get(shell.spec);
                        if (asset.ready()) {
                            Matrix4f basis = layout.glbBasis();
                            GiantMachinePass.worldFrame(FRAME, view, eye, layout.placement().origin(), basis);
                            if (shell.spec == OrbitalMachineShell.Spec.BOILER) {
                                double age = ((double)m.getLevel().getGameTime() + partial) * 1.2 % 99.73310011396168;
                                drawBoiler(asset, scope, FRAME, WORLD_NORMAL.set(basis), proj, light, effects, frame, shell.boilerGain(), (float)age);
                            } else if (shell.spec == OrbitalMachineShell.Spec.FISSION) {
                                ClientLevel level = (ClientLevel)m.getLevel();
                                OrbitalRenderer.FissionLight sample = fissionLight(shell, level, layout.placement());
                                fissionUniforms(asset, level.dimensionType().hasSkyLight() ? level.getSkyDarken(partial) : 0.0F, sample.sky, sample.block);
                                int mode = effects && frame >= 0.0F ? 1 : 0;
                                float pose = mode == 0 ? 0.0F : frame;
                                int passes = asset.model.prepare(FRAME, proj, mode, pose);
                                asset.draw(scope, FRAME, WORLD_NORMAL.set(basis), proj, light, effects ? mode : -1, pose, passes & 1, 1.0F);
                            } else {
                                int state = frame >= 0.0F && effects ? 1 : 0;
                                if (state == 0) {
                                    frame = 0.0F;
                                }

                                if (shell.spec == OrbitalMachineShell.Spec.FACTORY && effects && !shell.factoryRunning()) {
                                    state = 0;
                                }

                                int passes = asset.model.prepare(FRAME, proj, state, frame);
                                if (shell.spec == OrbitalMachineShell.Spec.DRAGON && !effects) {
                                    state = -1;
                                    passes &= 1;
                                }

                                if (passes != 0) {
                                    asset.draw(scope, FRAME, WORLD_NORMAL.set(basis), proj, light, state, frame, passes, 1.0F);
                                }
                            }
                        }
                    }
                } else {
                    station(event, scope, shell, view, proj, effects, partial, light);
                }
            }

            for (ShellClient.Visual image : ShellClient.images(Kind.ORBITAL)) {
                if (image.visible(event)) {
                    OrbitalMachineShell.Spec spec = OrbitalMachineShell.Spec.ALL.get(image.shape.variant());
                    OrbitalRenderer.Asset asset = MACHINES.get(spec);
                    if (asset.ready()) {
                        Matrix4f modelView = image.frame(view, eye);
                        float frame = image.orbit.frame(image.running(), image.motion.has(4), image.time(), partial);
                        int statex = frame >= 0.0F && effects ? 1 : 0;
                        if (statex == 0) {
                            frame = 0.0F;
                        }

                        if (spec == OrbitalMachineShell.Spec.FACTORY && effects && !image.orbit.factoryRunning()) {
                            statex = 0;
                        }

                        int passesx = asset.model.prepare(modelView, proj, statex, frame);
                        if (spec == OrbitalMachineShell.Spec.DRAGON && !effects) {
                            statex = -1;
                            passesx &= 1;
                        }

                        if (passesx != 0) {
                            asset.draw(scope, modelView, WORLD_NORMAL.set(image.basis), proj, light, statex, frame, passesx, 1.0F);
                        }
                    }
                }
            }
        }
    }

    private static void drawBoiler(
        OrbitalRenderer.Asset asset,
        GiantMachinePass scope,
        Matrix4f view,
        Matrix3f normal,
        Matrix4f proj,
        float light,
        boolean effects,
        float frame,
        float gain,
        float age
    ) {
        float phaseGain = effects ? gain : 0.0F;
        int mode = phaseGain > 0.0F ? 1 : 0;
        float pose = mode == 0 ? 0.0F : frame;
        int passes = asset.model.prepare(view, proj, mode, pose, phaseGain);
        if (passes != 0) {
            asset.shader.safeGetUniform("Age").set(age);
            asset.shader.safeGetUniform("PhaseGain").set(phaseGain);
            asset.draw(scope, view, normal, proj, light, effects ? mode : -1, pose, passes, 1.0F);
        }
    }

    private static void station(
        RenderLevelStageEvent event,
        GiantMachinePass scope,
        OrbitalMachineShell shell,
        Matrix4f view,
        Matrix4f proj,
        boolean effects,
        float partial,
        float light
    ) {
        if (shell.machine instanceof WorkableMultiblockMachine machine
            && machine.getLevel() instanceof ClientLevel level
            && machine.isFormed()
            && !IGTLRenderDisabled.isRenderDisabled(machine)) {
            OrbitalMachineShell.Layout layout = shell.layout();
            OrbitalRenderer.Asset asset = MACHINES.get(shell.spec);
            if (layout == null || !asset.ready()) {
                STATIONS.remove(shell);
            } else if (GiantMachinePass.visible(event, machine, layout.bounds())) {
                OrbitalRenderer.StationDraw state = STATIONS.computeIfAbsent(shell, ignored -> new OrbitalRenderer.StationDraw());
                boolean nursery = shell.spec == OrbitalMachineShell.Spec.GREENHOUSE;
                RecipeLogic logic = machine.getRecipeLogic();
                boolean enabled = logic != null && logic.isWorkingEnabled();
                boolean actual = enabled && logic.isWorking() && !logic.isWaiting();
                long tick = level.getGameTime();
                Pose pose;
                if (nursery) {
                    boolean sky = effects && state.clock.greenhouseSky(level, machine.getPos());
                    pose = state.clock.greenhouse(tick, partial, effects, sky && actual, sky && enabled && logic.getStatus() == Status.IDLE);
                    asset.shader.safeGetUniform("ExteriorOnly").set(event.getStage() == Stage.AFTER_LEVEL ? 1.0F : 0.0F);
                } else if (shell.spec == OrbitalMachineShell.Spec.CHEMICAL) {
                    FactoryPresentation presentation = FactoryPresentation.of(machine);
                    long pulse = presentation == null ? Long.MIN_VALUE : presentation.lastWorkTick();
                    boolean paid = pulse != Long.MIN_VALUE && pulse <= tick + 6L && pulse >= tick - 7L;
                    pose = state.clock.chemical(tick, partial, effects, actual && paid, enabled && logic.getStatus() == Status.IDLE);
                } else {
                    FactoryPresentation presentation = FactoryPresentation.of(machine);
                    long pulse = presentation == null ? Long.MIN_VALUE : presentation.lastWorkTick();
                    if (!state.unobstructed(level, layout.placement(), asset.model.visualAir)) {
                        state.clock.reset(pulse);
                        return;
                    }

                    pose = state.clock.sampler(tick, partial, effects && enabled, actual, pulse);
                }

                OrbitalRenderer.FissionLight site = fissionLight(shell, level, layout.placement());
                fissionUniforms(asset, level.dimensionType().hasSkyLight() ? level.getSkyDarken(partial) : 0.0F, site.sky, site.block);
                Matrix4f basis = layout.glbBasis();
                GiantMachinePass.worldFrame(FRAME, view, event.getCamera().getPosition(), layout.placement().origin(), basis);
                int passes = asset.model.prepare(FRAME, proj, pose.mode(), pose.frame(), pose.gain());
                drawStation(scope, asset, FRAME, basis, proj, light, effects ? pose.mode() : -1, pose.frame(), passes);
            }
        } else {
            STATIONS.remove(shell);
        }
    }

    private static void drawStation(
        GiantMachinePass scope, OrbitalRenderer.Asset asset, Matrix4f view, Matrix4f basis, Matrix4f proj, float light, int state, float frame, int passes
    ) {
        if ((passes & 1) != 0) {
            int face = GL11.glGetInteger(2886);

            try {
                scope.bind(asset.shader, asset.resident.texture(0), proj, light);
                if (!asset.id.equals(OrbitalMachineShell.Spec.GREENHOUSE.id)) {
                    RenderSystem.enableCull();
                    GL11.glFrontFace(basis.determinant3x3() < 0.0F ? 2304 : 2305);
                }

                asset.draw(scope, view, WORLD_NORMAL.set(basis), proj, light, state, frame, passes & 1, 1.0F);
            } finally {
                GL11.glFrontFace(face);
                RenderSystem.disableCull();
            }
        }
    }

    private static OrbitalRenderer.FissionLight fissionLight(OrbitalMachineShell shell, ClientLevel level, Placement site) {
        long tick = level.getGameTime();
        OrbitalRenderer.FissionLight cached = FISSION_LIGHT.get(shell);
        if (cached != null && cached.site.equals(site) && tick >= cached.tick && tick - cached.tick < 5L) {
            return cached;
        } else {
            float[] sky = new float[4];
            float[] block = new float[4];
            boolean skylight = level.dimensionType().hasSkyLight();

            int[][][] probes = switch (shell.spec) {
                case SAMPLER -> SAMPLER_PROBES;
                case GREENHOUSE -> GREENHOUSE_PROBES;
                case CHEMICAL -> CHEMICAL_PROBES;
                default -> FISSION_PROBES;
            };

            for (int group = 0; group < probes.length; group++) {
                int count = 0;

                for (int[] probe : probes[group]) {
                    BlockPos pos = BlockPos.of(site.pos(probe[0], probe[1], probe[2]));
                    if (level.hasChunkAt(pos)) {
                        if (skylight) {
                            sky[group] += level.getBrightness(LightLayer.SKY, pos);
                        }

                        block[group] += level.getBrightness(LightLayer.BLOCK, pos);
                        count++;
                    }
                }

                if (count != 0) {
                    sky[group] /= 15.0F * count;
                    block[group] /= 15.0F * count;
                }
            }

            OrbitalRenderer.FissionLight sample = new OrbitalRenderer.FissionLight(site, tick, sky, block);
            FISSION_LIGHT.put(shell, sample);
            return sample;
        }
    }

    private static void fissionUniforms(OrbitalRenderer.Asset asset, float daylight, float[] sky, float[] block) {
        asset.shader.safeGetUniform("Daylight").set(daylight);
        asset.shader.safeGetUniform("SiteSky").set(sky[0], sky[1], sky[2], sky[3]);
        asset.shader.safeGetUniform("SiteBlock").set(block[0], block[1], block[2], block[3]);
    }

    public static void preview(OrbitalMachineShell.Spec spec, Matrix4f view, Matrix4f basis, Matrix4f proj) {
        OrbitalRenderer.Asset asset = MACHINES.get(spec);
        if (asset.ready()) {
            try (GiantMachinePass scope = new GiantMachinePass()) {
                if (spec == OrbitalMachineShell.Spec.BOILER) {
                    drawBoiler(asset, scope, view, new Matrix3f(basis), proj, 1.0F, GalaxyEffectSettings.quality() > 0, 0.0F, 0.0F, 42.0F);
                    return;
                }

                if (spec == OrbitalMachineShell.Spec.SAMPLER || spec == OrbitalMachineShell.Spec.GREENHOUSE || spec == OrbitalMachineShell.Spec.CHEMICAL) {
                    fissionUniforms(asset, 1.0F, new float[]{1.0F, 1.0F, 1.0F, 1.0F}, new float[4]);
                    if (spec == OrbitalMachineShell.Spec.GREENHOUSE) {
                        asset.shader.safeGetUniform("ExteriorOnly").set(1.0F);
                    }

                    int passes = asset.model.prepare(view, proj, 0, 0.0F);
                    drawStation(scope, asset, view, basis, proj, 1.0F, GalaxyEffectSettings.quality() > 0 ? 0 : -1, 0.0F, passes);
                    return;
                }

                if (spec == OrbitalMachineShell.Spec.FISSION) {
                    fissionUniforms(asset, 1.0F, new float[]{1.0F, 1.0F, 1.0F, 1.0F}, new float[4]);
                    int passes = asset.model.prepare(view, proj, 0, 0.0F);
                    asset.draw(scope, view, new Matrix3f(basis), proj, 1.0F, GalaxyEffectSettings.quality() > 0 ? 0 : -1, 0.0F, passes & 1, 1.0F);
                    return;
                }

                int passes = asset.model.prepare(view, proj, 0, 0.0F);
                boolean quiet = spec == OrbitalMachineShell.Spec.DRAGON && GalaxyEffectSettings.quality() == 0;
                asset.draw(scope, view, new Matrix3f(basis), proj, 1.0F, quiet ? -1 : 0, 0.0F, quiet ? passes & 1 : passes, 1.0F);
            }
        }
    }

    public static void wings(Matrix4f var0, Matrix3f var1, Wings var2, float var3) {
        if (!MachineShaders.shadow()) {
            Matrix4f var4 = RenderSystem.getProjectionMatrix();
            if (deferWings) {
                WING_DRAWS.add(new OrbitalRenderer.WingDraw(var0, var1, new Matrix4f(var4), var2, var3));
            } else {
                try (GiantMachinePass var5 = new GiantMachinePass()) {
                    drawWing(var5, var0, var1, var4, var2, var3);
                }
            }
        }
    }

    private static void drawWing(GiantMachinePass var0, Matrix4f var1, Matrix3f var2, Matrix4f var3, Wings var4, float var5) {
        if (WINGS.ready()) {
            WINGS.model.prepareWings(var4);

            for (int var6 = -1; var6 <= 1; var6 += 2) {
                for (int var7 = 0; var7 < 3; var7++) {
                    Curve var8 = var4.pose(var6, var7).curve();
                    String var9 = var7 == 0
                        ? (var6 < 0 ? "FlightL" : "FlightR")
                        : (var7 == 1 ? (var6 < 0 ? "SparL" : "SparR") : (var6 < 0 ? "TailL" : "TailR"));
                    WINGS.shader.safeGetUniform(var9).set((float)var8.lift(), (float)var8.wrist(), (float)var8.sweep(), (float)var8.spread());
                }
            }

            WINGS.shader
                .safeGetUniform("FlightState")
                .set((float)var4.motion.glide(), (float)var4.motion.pulse(), (float)var4.motion.open(), (float)var4.motion.boost());
            int var14 = GalaxyEffectSettings.quality();
            double var15 = var4.motion.open();
            double var16 = Math.max(0.0, var4.motion.clock());
            boolean var11 = var14 > 0 && var15 > 0.025;
            double var12 = 4.0 * var15 * (1.0 - var15);
            WINGS.draw(
                var0,
                var1,
                var2,
                var3,
                var5,
                var14,
                var14 > 0 ? (float)(var16 * 1.2 % 192.0) : 0.0F,
                var11 ? 5 : 1,
                (float)(var15 * (1.0 + 0.62 * var12 * var12))
            );
        }
    }

    private static final class Asset {
        final ResourceLocation id;
        final ResourceLocation atlas;
        final ResourceLocation field;
        ShaderInstance shader;
        OrbitalModel model;
        final MachineResidency.Asset<OrbitalModel> resident;
        OrbitalMachineShell.Spec spec;
        int parts;

        Asset(ResourceLocation id, Inventory expected) {
            this(id, expected, false);
        }

        Asset(ResourceLocation id, Inventory expected, boolean mip) {
            this.id = id;
            this.atlas = GTLEnhancedcore.id("textures/" + id.getPath() + ".png");
            this.field = GTLEnhancedcore.id("textures/" + id.getPath() + "_field.png");
            this.resident = new MachineResidency.Asset<>(input -> new OrbitalModel(input, id, expected), next -> {
                this.model = next;
                if (this.spec != null) {
                    this.spec.clientReady = next != null;
                }
            }, 2, mip ? Spec.mip(this.atlas, 7) : Spec.atlas(this.atlas), mip ? Spec.mip(this.field, 7) : Spec.atlas(this.field));
        }

        void register(RegisterShadersEvent event, OrbitalMachineShell.Spec spec) {
            this.spec = spec;
            this.shader = null;

            try {
                ResourceProvider source = event.getResourceProvider();
                event.registerShader(new ShaderInstance(source, this.id, DefaultVertexFormat.POSITION_TEX_COLOR_NORMAL), loaded -> {
                    this.parts = GL20.glGetUniformLocation(loaded.getId(), "Parts[0]");
                    if (this.parts < 0) {
                        GTLEnhancedcore.LOGGER.error("Missing orbital shader Parts uniform {}", this.id);
                    } else {
                        this.shader = loaded;
                        this.resident.enable();
                    }
                });
            } catch (RuntimeException | IOException var4) {
                GTLEnhancedcore.LOGGER.error("Loading orbital shader {}", this.id, var4);
            }
        }

        boolean ready() {
            return this.shader != null && this.resident.model() != null;
        }

        void draw(GiantMachinePass scope, Matrix4f view, Matrix3f normal, Matrix4f proj, float light, int state, float frame, int passes, float glow) {
            if (passes != 0) {
                scope.bind(this.shader, this.resident.texture(0), proj, light);
                int active = GlStateManager._getActiveTexture();
                GlStateManager._activeTexture(33985);
                int previous = GL11.glGetInteger(32873);
                int rgb = GL11.glGetInteger(32777);
                int alpha = GL11.glGetInteger(34877);

                try {
                    this.shader.setSampler("Sampler1", this.resident.texture(1));
                    this.shader.safeGetUniform("ModelViewMat").set(view);
                    this.shader.safeGetUniform("NormalToWorld").set(normal);
                    this.shader.safeGetUniform("State").set((float) state);
                    this.shader.safeGetUniform("Frame").set(frame);
                    if (this.spec == OrbitalMachineShell.Spec.STRIPPER) {
                        Minecraft mc = Minecraft.getInstance();
                        float ticks = mc.level == null ? 0.0F : (float)(mc.level.getGameTime() & 511L) + mc.getFrameTime();
                        this.model.solarUniforms(this.shader, GalaxyEffectSettings.quality() > 0 ? ticks * 0.012271847F : 0.0F);
                    }

                    for (int p = 0; p < 4; p++) {
                        if ((passes & 1 << p) != 0) {
                            this.shader.safeGetUniform("Pass").set((float) p);
                            this.shader.safeGetUniform("Exposure").set(p == 0 ? light : light * glow);
                            this.shader.apply();
                            RenderSystem.depthMask(p == 0);
                            if (p == 0) {
                                RenderSystem.disableBlend();
                            } else {
                                RenderSystem.enableBlend();
                                GL20.glBlendEquationSeparate(32774, 32774);
                                RenderSystem.blendFuncSeparate(1, 1, 0, 1);
                            }

                            this.model.draw(this.parts, p);
                        }
                    }
                } finally {
                    this.shader.clear();
                    this.shader.setSampler("Sampler1", null);
                    GlStateManager._activeTexture(33985);
                    GlStateManager._bindTexture(previous);
                    GlStateManager._activeTexture(active);
                    GL20.glBlendEquationSeparate(rgb, alpha);
                }
            }
        }
    }

    private record FissionLight(Placement site, long tick, float[] sky, float[] block) {
    }

    private static final class StationDraw {
        final OrbitalStationMotion clock = new OrbitalStationMotion();
        Placement site;
        long checked = Long.MIN_VALUE;
        boolean clear;

        boolean unobstructed(ClientLevel level, Placement placement, BlockPos[] space) {
            long tick = level.getGameTime();
            if (!placement.equals(this.site)) {
                this.site = placement;
                this.checked = Long.MIN_VALUE;
                this.clock.reset(Long.MIN_VALUE);
            }

            if (this.checked == Long.MIN_VALUE || tick < this.checked || tick - this.checked >= 5L) {
                this.clear = FactoryAttachmentRenderer.clear(level, placement, space);
                this.checked = tick;
            }

            return this.clear;
        }
    }

    private record WingDraw(Matrix4f view, Matrix3f normal, Matrix4f projection, Wings wings, float light) {
    }
}
