package com.gtl.enhancedcore.client.renderer;

import com.gtl.enhancedcore.common.structure.ShellImage.Kind;

import com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine;
import com.gregtechceu.gtceu.api.machine.trait.RecipeLogic;
import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.client.config.GalaxyEffectSettings;
import com.gtl.enhancedcore.client.item.AstralFlightRig;
import com.gtl.enhancedcore.common.structure.OrbitalMachineShell;
import com.gtl.enhancedcore.common.structure.DraconicModel;
import com.gtl.enhancedcore.common.machine.FactoryPresentation;
import com.gtl.enhancedcore.common.structure.OrbitalMachineShell.Spec;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.LightLayer;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterShadersEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.lwjgl.opengl.*;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Map;

@Mod.EventBusSubscriber(modid=GTLEnhancedcore.MOD_ID, bus=Mod.EventBusSubscriber.Bus.MOD, value=Dist.CLIENT)
public final class OrbitalRenderer {
    private static final Matrix4f FRAME=new Matrix4f();
    private static final Matrix3f WORLD_NORMAL=new Matrix3f();
    private static final Map<Spec, Asset> MACHINES=Map.of(
            Spec.STRIPPER,new Asset(Spec.STRIPPER.id,new OrbitalModel.Inventory(65,1,125,306230)),
            Spec.DRAGON,new Asset(Spec.DRAGON.id,new OrbitalModel.Inventory(23,8,15,432802)),
            Spec.FUSION,new Asset(Spec.FUSION.id,new OrbitalModel.Inventory(35,10,34,449446)),
            Spec.FACTORY,new Asset(Spec.FACTORY.id,new OrbitalModel.Inventory(21,5,16,188592)),
            Spec.BOILER,new Asset(Spec.BOILER.id,new OrbitalModel.Inventory(31,16,15,63628),true),
            Spec.FISSION,new Asset(Spec.FISSION.id,new OrbitalModel.Inventory(30,24,6,25028),true),
            Spec.SAMPLER,new Asset(Spec.SAMPLER.id,new OrbitalModel.Inventory(3,1,2,5484),true),
            Spec.GREENHOUSE,new Asset(Spec.GREENHOUSE.id,new OrbitalModel.Inventory(15,9,6,14766),true),
            Spec.CHEMICAL,new Asset(Spec.CHEMICAL.id,new OrbitalModel.Inventory(17,13,4,16328),true));
    private static final Asset WINGS=new Asset(GTLEnhancedcore.id("astral_wings"),new OrbitalModel.Inventory(13,1,12,83584));
    private static final Map<OrbitalMachineShell, FissionLight> FISSION_LIGHT = new java.util.WeakHashMap<>();
    private static final int[][][] FISSION_PROBES = {{{0,10,-1}}, {{0,10,9}}, {{-7,7,4},{7,7,4}}, {{0,13,4}}};
    private static final int[][][] SAMPLER_PROBES = {{{0,4,1}}, {{0,6,9}}, {{-2,4,2},{2,4,2}}, {{0,13,4}}};
    private static final int[][][] GREENHOUSE_PROBES = {{{0,5,-1}}, {{0,5,13}}, {{-8,4,6},{8,4,6}}, {{0,9,6}}};
    private static final int[][][] CHEMICAL_PROBES = {{{0,5,-1}}, {{0,4,9}}, {{2,9,5}}, {{-2,9,5}}};
    private static final Map<OrbitalMachineShell, StationDraw> STATIONS = new java.util.WeakHashMap<>();
    private static final class StationDraw {
        final OrbitalStationMotion clock = new OrbitalStationMotion();
        DraconicModel.Placement site;
        long checked = Long.MIN_VALUE;
        boolean clear;
        boolean unobstructed(ClientLevel level, DraconicModel.Placement placement, BlockPos[] space) {
            long tick = level.getGameTime();
            if (!placement.equals(site)) {
                site = placement;
                checked = Long.MIN_VALUE;
                clock.reset(FactoryPresentation.NO_PULSE);
            }
            if (checked == Long.MIN_VALUE || tick < checked || tick - checked >= 5) {
                clear = FactoryAttachmentRenderer.clear(level, placement, space);
                checked = tick;
            }
            return clear;
        }
    }

    private record WingDraw(Matrix4f view, Matrix3f normal, Matrix4f projection, AstralFlightRig.Wings wings, float light) {}
    private static final ArrayList<WingDraw> WING_DRAWS = new ArrayList<>();
    private static boolean deferWings;

    private OrbitalRenderer() {}

    public static boolean wingModelReady() {
        return WINGS.model!=null && WINGS.shader!=null && WINGS.parts>=0;
    }
    static void beginWingFrame() {
        com.gtl.enhancedcore.client.item.AstralWingTrails.beginWorldFrame();
        WING_DRAWS.clear();
        deferWings = MachineShaders.shaderPack();
    }

    static void flushWingFrame() {
        deferWings = false;
        if (WING_DRAWS.isEmpty()) return;
        try (var scope = new GiantMachinePass()) {
            for (var wing : WING_DRAWS) drawWing(scope, wing.view, wing.normal, wing.projection, wing.wings, wing.light);
        } finally {
            WING_DRAWS.clear();
        }
    }

    public static MachineResidency.Asset<?> previewAsset(Spec spec) { return MACHINES.get(spec).resident; }

    static void prefetch(OrbitalMachineShell[] shells) {
        for (var shell : shells)
            if (shell.machine.isFormed() && shell.spec.appliesTo(shell.machine)) MACHINES.get(shell.spec).resident.request();
        for (var spec : Spec.ALL)
            if (spec.supportsShellView() && ShellClient.has(Kind.ORBITAL, spec.ordinal())) MACHINES.get(spec).resident.request();
    }

    private static final class Asset {
        final ResourceLocation id, atlas, field;
        ShaderInstance shader;
        OrbitalModel model;
        final MachineResidency.Asset<OrbitalModel> resident;
        Spec spec;
        int parts;
        Asset(ResourceLocation id, OrbitalModel.Inventory expected) { this(id, expected, false); }
        Asset(ResourceLocation id, OrbitalModel.Inventory expected, boolean mip) {
            this.id=id;
            atlas=GTLEnhancedcore.id("textures/"+id.getPath()+".png");
            field=GTLEnhancedcore.id("textures/"+id.getPath()+"_field.png");
            resident = new MachineResidency.Asset<>(input -> new OrbitalModel(input, id, expected), next -> {
                model = next;
                if (spec != null) spec.clientReady = next != null;
            }, 2, mip ? MachineTexture.Spec.mip(atlas, 7) : MachineTexture.Spec.atlas(atlas),
                    mip ? MachineTexture.Spec.mip(field, 7) : MachineTexture.Spec.atlas(field));
        }
        void register(RegisterShadersEvent event, Spec spec) {
            this.spec = spec;
            shader = null;
            try {
                var source = event.getResourceProvider();
                event.registerShader(new ShaderInstance(source, id, DefaultVertexFormat.POSITION_TEX_COLOR_NORMAL), loaded -> {
                    parts = GL20.glGetUniformLocation(loaded.getId(), "Parts[0]");
                    if (parts < 0) {
                        GTLEnhancedcore.LOGGER.error("Missing orbital shader Parts uniform {}", id);
                        return;
                    }
                    shader = loaded;
                    resident.enable();
                });
            } catch (IOException | RuntimeException error) {
                GTLEnhancedcore.LOGGER.error("Loading orbital shader {}", id, error);
            }
        }
        boolean ready() { return shader != null && resident.model() != null; }
        void draw(GiantMachinePass scope, Matrix4f view, Matrix3f normal, Matrix4f proj, float light,
                  int state, float frame, int passes, float glow) {
            if (passes==0) return;
            scope.bind(shader,resident.texture(0),proj,light);
            int active=GlStateManager._getActiveTexture();
            GlStateManager._activeTexture(GL13.GL_TEXTURE1);
            int previous=GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
            int rgb=GL11.glGetInteger(GL20.GL_BLEND_EQUATION_RGB), alpha=GL11.glGetInteger(GL20.GL_BLEND_EQUATION_ALPHA);
            try {
                shader.setSampler("Sampler1",resident.texture(1));
                shader.safeGetUniform("ModelViewMat").set(view);
                shader.safeGetUniform("NormalToWorld").set(normal);
                shader.safeGetUniform("State").set((float)state);
                shader.safeGetUniform("Frame").set(frame);
                if (spec == Spec.STRIPPER) {
                    var mc = Minecraft.getInstance();
                    float ticks = mc.level == null ? 0 : (mc.level.getGameTime() & 511) + mc.getFrameTime();
                    model.solarUniforms(shader, GalaxyEffectSettings.quality() > 0 ? ticks * .0122718463f : 0f);
                }
                for (int p=0;p<4;p++) if ((passes & (1<<p))!=0) {
                    shader.safeGetUniform("Pass").set((float)p);
                    shader.safeGetUniform("Exposure").set(p==0?light:light*glow);
                    shader.apply(); RenderSystem.depthMask(p==0);
                    if (p==0) RenderSystem.disableBlend();
                    else {
                        RenderSystem.enableBlend(); GL20.glBlendEquationSeparate(GL14.GL_FUNC_ADD,GL14.GL_FUNC_ADD);
                        RenderSystem.blendFuncSeparate(GL11.GL_ONE,GL11.GL_ONE,GL11.GL_ZERO,GL11.GL_ONE);
                    }
                    model.draw(parts,p);
                }
            } finally {
                shader.clear(); shader.setSampler("Sampler1",null);
                GlStateManager._activeTexture(GL13.GL_TEXTURE1); GlStateManager._bindTexture(previous);
                GlStateManager._activeTexture(active); GL20.glBlendEquationSeparate(rgb,alpha);
            }
        }
    }
    @SubscribeEvent public static void shaders(RegisterShadersEvent e) {
        FISSION_LIGHT.clear();
        STATIONS.clear();
        MACHINES.forEach((spec,asset)->asset.register(e,spec)); WINGS.register(e,null);
    }
    static void world(RenderLevelStageEvent event, Matrix4f view, OrbitalMachineShell[] shells, float light) {
        var eye=event.getCamera().getPosition(); var proj=event.getProjectionMatrix();
        float partial=Minecraft.getInstance().isPaused()?0:event.getPartialTick();
        boolean effects=GalaxyEffectSettings.quality()>0;
        try (var scope=new GiantMachinePass()) {
            for (var shell:shells) {
                if (shell.spec.supportsShellView()) ShellClient.pair(shell);
                var m=shell.machine;
                if (shell.spec == Spec.SAMPLER || shell.spec == Spec.GREENHOUSE || shell.spec == Spec.CHEMICAL) {
                    station(event, scope, shell, view, proj, effects, partial, light);
                    continue;
                }
                var logic = shell.spec != Spec.DRAGON && m instanceof WorkableMultiblockMachine w ? w.getRecipeLogic() : null;
                boolean enabled = logic != null && logic.isWorkingEnabled();
                if (shell.spec == Spec.FISSION) {
                    if (org.gtlcore.gtlcore.api.machine.IGTLRenderDisabled.isRenderDisabled(m)) {
                        shell.resetFissionAnimation();
                        continue;
                    }
                    if (!effects) shell.resetFissionAnimation();
                    if (!effects || logic != null && logic.isWaiting()) enabled = false;
                }
                float frame = shell.frame(enabled && logic.isWorking(), enabled && logic.getStatus() == RecipeLogic.Status.IDLE,
                        m.getLevel().getGameTime(), partial);
                var layout=shell.layout();
                if (layout==null || !GiantMachinePass.visible(event,m,layout.bounds())) continue;
                var asset=MACHINES.get(shell.spec);
                if (!asset.ready()) continue;
                var basis=layout.glbBasis();
                GiantMachinePass.worldFrame(FRAME, view, eye, layout.placement().origin(), basis);
                if (shell.spec == Spec.BOILER) {
                    // Age is continuous through standby; wrap by the shader's scan period
                    // before converting to float so the scan does not lose precision in old worlds.
                    double age = ((m.getLevel().getGameTime() + (double) partial) * 1.2) % (2.0 * Math.PI / 0.063);
                    drawBoiler(asset, scope, FRAME, WORLD_NORMAL.set(basis), proj, light,
                            effects, frame, shell.boilerGain(), (float) age);
                    continue;
                }
                if (shell.spec == Spec.FISSION) {
                    var level = (ClientLevel) m.getLevel();
                    var sample = fissionLight(shell, level, layout.placement());
                    fissionUniforms(asset, level.dimensionType().hasSkyLight() ? level.getSkyDarken(partial) : 0,
                            sample.sky, sample.block);
                    int mode = effects && frame >= 0 ? 1 : 0;
                    float pose = mode == 0 ? 0 : frame;
                    int passes = asset.model.prepare(FRAME, proj, mode, pose);
                    asset.draw(scope, FRAME, WORLD_NORMAL.set(basis), proj, light, effects ? mode : -1, pose, passes & 1, 1);
                    continue;
                }
                int state=frame>=0 && effects?1:0;
                // Quality controls light and decorative particles. Keep rigid parts on the physical clock.
                if (frame<0) frame=0;
                if (shell.spec==Spec.FACTORY && effects && !shell.factoryRunning()) state=0;
                int passes=asset.model.prepare(FRAME,proj,state,frame);
                if (shell.spec==Spec.DRAGON && !effects) {
                    state=-1;
                    passes&=1;
                }
                if (passes!=0) asset.draw(scope,FRAME,WORLD_NORMAL.set(basis),proj,light,state,frame,passes,1);
            }
            for (var image : ShellClient.images(Kind.ORBITAL)) {
                if (!image.visible(event)) continue;
                var spec = Spec.ALL.get(image.shape.variant());
                var asset = MACHINES.get(spec);
                if (!asset.ready()) continue;
                var modelView = image.frame(view, eye);
                float frame = image.orbit.frame(image.running(), image.motion.has(
                        com.gtl.enhancedcore.common.structure.ShellImage.IDLE), image.time(), partial);
                int state = frame >= 0 && effects ? 1 : 0;
                if (frame < 0) frame = 0;
                if (spec == Spec.FACTORY && effects && !image.orbit.factoryRunning()) state = 0;
                int passes = asset.model.prepare(modelView, proj, state, frame);
                if (spec == Spec.DRAGON && !effects) {
                    state = -1;
                    passes &= 1;
                }
                if (passes != 0) asset.draw(scope, modelView, WORLD_NORMAL.set(image.basis),
                        proj, light, state, frame, passes, 1);
            }
        }
    }
    private static void drawBoiler(Asset asset, GiantMachinePass scope, Matrix4f view, Matrix3f normal,
                                   Matrix4f proj, float light, boolean effects, float frame, float gain, float age) {
        float phaseGain = effects ? gain : 0.0f;
        int mode = phaseGain > 0.0f ? 1 : 0;
        float pose = mode == 0 ? 0.0f : frame;
        int passes = asset.model.prepare(view, proj, mode, pose, phaseGain);
        if (passes == 0) return;
        asset.shader.safeGetUniform("Age").set(age);
        asset.shader.safeGetUniform("PhaseGain").set(phaseGain);
        // Shader -1 means no emission. Passing -1 to prepare would instead
        // turn on every selective node because prepare interprets it as bits.
        asset.draw(scope, view, normal, proj, light, effects ? mode : -1, pose, passes, 1.0f);
    }

    private static void station(RenderLevelStageEvent event, GiantMachinePass scope, OrbitalMachineShell shell,
                                Matrix4f view, Matrix4f proj, boolean effects, float partial, float light) {
        if (!(shell.machine instanceof WorkableMultiblockMachine machine)
                || !(machine.getLevel() instanceof ClientLevel level)
                || !machine.isFormed() || org.gtlcore.gtlcore.api.machine.IGTLRenderDisabled.isRenderDisabled(machine)) {
            STATIONS.remove(shell);
            return;
        }
        var layout = shell.layout();
        var asset = MACHINES.get(shell.spec);
        if (layout == null || !asset.ready()) {
            STATIONS.remove(shell);
            return;
        }
        if (!GiantMachinePass.visible(event, machine, layout.bounds())) return;
        var state = STATIONS.computeIfAbsent(shell, ignored -> new StationDraw());
        boolean nursery = shell.spec == Spec.GREENHOUSE;
        var logic = machine.getRecipeLogic();
        boolean enabled = logic != null && logic.isWorkingEnabled();
        boolean actual = enabled && logic.isWorking() && !logic.isWaiting();
        long tick = level.getGameTime();
        OrbitalStationMotion.Pose pose;
        if (nursery) {
            boolean sky = effects && state.clock.greenhouseSky(level, machine.getPos());
            pose = state.clock.greenhouse(tick, partial, effects, sky && actual,
                    sky && enabled && logic.getStatus() == RecipeLogic.Status.IDLE);
            // Post-composite paths cannot put hardware behind a glass pane reliably.
            // Do not let a late draw overpaint native glazing.
            asset.shader.safeGetUniform("ExteriorOnly").set(
                    event.getStage() == RenderLevelStageEvent.Stage.AFTER_LEVEL ? 1f : 0f);
        } else if (shell.spec == Spec.CHEMICAL) {
            var presentation = FactoryPresentation.of(machine);
            long pulse = presentation == null ? FactoryPresentation.NO_PULSE : presentation.lastWorkTick();
            boolean paid = pulse != FactoryPresentation.NO_PULSE && pulse <= tick + 6 && pulse >= tick - 7;
            pose = state.clock.chemical(tick, partial, effects, actual && paid,
                    enabled && logic.getStatus() == RecipeLogic.Status.IDLE);
        } else {
            var presentation = FactoryPresentation.of(machine);
            long pulse = presentation == null ? FactoryPresentation.NO_PULSE : presentation.lastWorkTick();
            if (!state.unobstructed(level, layout.placement(), asset.model.visualAir)) {
                state.clock.reset(pulse);
                return;
            }
            var travel = presentation == null ? com.gtl.enhancedcore.common.structure.FactoryFittings.Travel.PARK
                    : presentation.travel(com.gtl.enhancedcore.common.structure.FactoryFittings.SAMPLER, tick, partial);
            boolean paid = pulse != FactoryPresentation.NO_PULSE && pulse >= tick - 12 && pulse <= tick + 6;
            pose = new OrbitalStationMotion.Pose(effects && enabled && (actual || paid) ? 1 : 0,
                    travel.frame(192), 1);
        }
        var site = fissionLight(shell, level, layout.placement());
        fissionUniforms(asset, level.dimensionType().hasSkyLight() ? level.getSkyDarken(partial) : 0,
                site.sky, site.block);
        var basis = layout.glbBasis();
        GiantMachinePass.worldFrame(FRAME, view, event.getCamera().getPosition(), layout.placement().origin(), basis);
        int passes = asset.model.prepare(FRAME, proj, pose.mode(), pose.frame(), pose.gain());
        drawStation(scope, asset, FRAME, basis, proj, light, effects ? pose.mode() : -1, pose.frame(), passes);
    }

    private static void drawStation(GiantMachinePass scope, Asset asset, Matrix4f view, Matrix4f basis,
                                    Matrix4f proj, float light, int state, float frame, int passes) {
        if ((passes & 1) == 0) return;
        int face = GL11.glGetInteger(GL11.GL_FRONT_FACE);
        try {
            // Start the pass before choosing the winding. Its default is double-sided,
            // but these SHM surfaces have a well-defined outward orientation.
            scope.bind(asset.shader, asset.resident.texture(0), proj, light);
            if (!asset.id.equals(Spec.GREENHOUSE.id)) {
                RenderSystem.enableCull();
                GL11.glFrontFace(basis.determinant3x3() < 0 ? GL11.GL_CW : GL11.GL_CCW);
            }
            asset.draw(scope, view, WORLD_NORMAL.set(basis), proj, light, state, frame, passes & 1, 1);
        } finally {
            GL11.glFrontFace(face);
            RenderSystem.disableCull();
        }
    }

    private record FissionLight(com.gtl.enhancedcore.common.structure.DraconicModel.Placement site, long tick,
                                float[] sky, float[] block) {}
    private static FissionLight fissionLight(OrbitalMachineShell shell, ClientLevel level,
                                    com.gtl.enhancedcore.common.structure.DraconicModel.Placement site) {
        long tick = level.getGameTime();
        var cached = FISSION_LIGHT.get(shell);
        if (cached != null && cached.site.equals(site) && tick >= cached.tick && tick - cached.tick < 5) return cached;
        float[] sky = new float[4], block = new float[4];
        boolean skylight = level.dimensionType().hasSkyLight();
        int[][][] probes = switch (shell.spec) {
            case SAMPLER -> SAMPLER_PROBES;
            case GREENHOUSE -> GREENHOUSE_PROBES;
            case CHEMICAL -> CHEMICAL_PROBES;
            default -> FISSION_PROBES;
        };
        for (int group = 0; group < probes.length; group++) {
            int count = 0;
            for (var probe : probes[group]) {
                var pos = BlockPos.of(site.pos(probe[0], probe[1], probe[2]));
                if (!level.hasChunkAt(pos)) continue;
                if (skylight) sky[group] += level.getBrightness(LightLayer.SKY, pos);
                block[group] += level.getBrightness(LightLayer.BLOCK, pos);
                count++;
            }
            if (count != 0) {
                sky[group] /= 15f * count;
                block[group] /= 15f * count;
            }
        }
        var sample = new FissionLight(site, tick, sky, block);
        FISSION_LIGHT.put(shell, sample);
        return sample;
    }
    private static void fissionUniforms(Asset asset, float daylight, float[] sky, float[] block) {
        asset.shader.safeGetUniform("Daylight").set(daylight);
        asset.shader.safeGetUniform("SiteSky").set(sky[0], sky[1], sky[2], sky[3]);
        asset.shader.safeGetUniform("SiteBlock").set(block[0], block[1], block[2], block[3]);
    }

    public static void preview(Spec spec, Matrix4f view, Matrix4f basis, Matrix4f proj) {
        var asset=MACHINES.get(spec);
        if (asset.ready()) try (var scope=new GiantMachinePass()) {
            if (spec == Spec.BOILER) {
                drawBoiler(asset, scope, view, new Matrix3f(basis), proj, 1.0f,
                        GalaxyEffectSettings.quality() > 0, 0.0f, 0.0f, 42.0f);
                return;
            }
            if (spec == Spec.SAMPLER || spec == Spec.GREENHOUSE || spec == Spec.CHEMICAL) {
                fissionUniforms(asset, 1, new float[]{1, 1, 1, 1}, new float[4]);
                // The native retained JEI callback is after scene rendering; keep
                // greenhouse internals from drawing over the transparent window.
                if (spec == Spec.GREENHOUSE) asset.shader.safeGetUniform("ExteriorOnly").set(1f);
                int passes = asset.model.prepare(view, proj, 0, 0);
                drawStation(scope, asset, view, basis, proj, 1,
                        GalaxyEffectSettings.quality() > 0 ? 0 : -1, 0, passes);
                return;
            }
            if (spec == Spec.FISSION) {
                fissionUniforms(asset, 1, new float[]{1, 1, 1, 1}, new float[4]);
                int passes = asset.model.prepare(view, proj, 0, 0);
                asset.draw(scope, view, new Matrix3f(basis), proj, 1,
                        GalaxyEffectSettings.quality() > 0 ? 0 : -1, 0, passes & 1, 1);
                return;
            }
            int passes=asset.model.prepare(view,proj,0,0);
            boolean quiet=spec==Spec.DRAGON && GalaxyEffectSettings.quality()==0;
            asset.draw(scope,view,new Matrix3f(basis),proj,1,quiet?-1:0,0,quiet?(passes&1):passes,1);
        }
    }
    public static void wings(Matrix4f view, Matrix3f normal, AstralFlightRig.Wings wings, float light) {
        if (MachineShaders.shadow()) return;
        var projection = RenderSystem.getProjectionMatrix();
        if (deferWings) {
            // Oculus' entity gbuffer overwrites the immediate custom GLSL pass during its final composite.
            WING_DRAWS.add(new WingDraw(view, normal, new Matrix4f(projection), wings, light));
            return;
        }
        try (var scope = new GiantMachinePass()) {
            drawWing(scope, view, normal, projection, wings, light);
        }
    }

    private static void drawWing(GiantMachinePass scope, Matrix4f view, Matrix3f normal, Matrix4f projection,
                                 AstralFlightRig.Wings wings, float light) {
        if (!WINGS.ready()) return;
        WINGS.model.prepareWings(wings);
        // Per draw, including deferred and quality=0. Nothing here changes machine shaders.
        for (int side=-1;side<=1;side+=2) {
            for (int fan=0; fan<AstralFlightRig.FANS; fan++) {
                var c=wings.pose(side,fan).curve();
                String uniform = fan==0 ? (side<0 ? "FlightL" : "FlightR")
                        : fan==1 ? (side<0 ? "SparL" : "SparR") : (side<0 ? "TailL" : "TailR");
                WINGS.shader.safeGetUniform(uniform).set(
                        (float)c.lift(), (float)c.wrist(), (float)c.sweep(), (float)c.spread());
            }
        }
        WINGS.shader.safeGetUniform("FlightState").set((float)wings.motion.glide(),
                (float)wings.motion.pulse(), (float)wings.motion.open(), (float)wings.motion.boost());
        int quality=GalaxyEffectSettings.quality();
        double open=wings.motion.open(), age=Math.max(0., wings.motion.clock());
        boolean glow=quality>0 && open>.025;
        double unfurl=4.*open*(1.-open);
        WINGS.draw(scope, view, normal, projection, light, quality, quality>0 ? (float) (age * 1.2 % 192) : 0f,
                glow ? 5 : 1, (float)(open*(1.+.62*unfurl*unfurl)));
    }
}
