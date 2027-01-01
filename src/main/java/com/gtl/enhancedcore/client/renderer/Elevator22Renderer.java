// Reconstructed from the project’s 7.8.24 release (e6053e4b); see docs/核心源码恢复.md.
package com.gtl.enhancedcore.client.renderer;

import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine;
import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.client.config.GalaxyEffectSettings;
import com.gtl.enhancedcore.client.renderer.MachineResidency.Asset;
import com.gtl.enhancedcore.client.renderer.MachineTexture.Spec;
import com.gtl.enhancedcore.client.renderer.ShellClient.Visual;
import com.gtl.enhancedcore.common.structure.DraconicVolumes;
import com.gtl.enhancedcore.common.structure.Elevator22Clock;
import com.gtl.enhancedcore.common.structure.Elevator22Collider;
import com.gtl.enhancedcore.common.structure.Elevator22Site;
import com.gtl.enhancedcore.common.structure.MachineViewRange;
import com.gtl.enhancedcore.common.structure.ShellImage.Kind;
import com.gtl.enhancedcore.common.structure.ShellImage.Motion;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import java.io.IOException;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterShadersEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber.Bus;
import org.joml.Matrix4f;
import org.joml.Vector3f;

@EventBusSubscriber(
    modid = "gtl_enhancedcore",
    value = {Dist.CLIENT},
    bus = Bus.MOD
)
public final class Elevator22Renderer {
    private static final int K = 13;
    private static final int GRAIN = 26;
    private static final Asset<Elevator22Mesh> ASSET = new Asset<>(Elevator22Mesh::new, Elevator22Renderer::publish, 27, maps());
    private static ShaderInstance shader;
    private static Elevator22Mesh published;
    private static Elevator22Renderer.Submission last;

    public static Elevator22Renderer.Submission lastSubmission() {
        return last;
    }

    private static void publish(Elevator22Mesh mesh) {
        Elevator22Mesh old = published;
        published = mesh;
        if (old != null && old != mesh) {
            old.close();
        }

        if (mesh == null) {
            last = null;
        }
    }

    private static Spec[] maps() {
        Spec[] a = new Spec[27];

        for (int j = 0; j < a.length; j++) {
            String m = j == 26 ? "grain" : Elevator22Mesh.MAT[j % 13].toLowerCase(Locale.ROOT) + (j >= 13 ? "_orm" : "");
            a[j] = new Spec(GTLEnhancedcore.id("textures/formed/space_elevator_mkii/" + m + ".png"), 0, 0, j < 13 ? '豃' : '聘', 8, false);
        }

        return a;
    }

    @SubscribeEvent
    public static void register(RegisterShadersEvent ev) {
        shader = null;

        try {
            ev.registerShader(new ShaderInstance(ev.getResourceProvider(), GTLEnhancedcore.id("space_elevator_se22"), DefaultVertexFormat.POSITION_TEX_COLOR_NORMAL), r -> {
                shader = r;
                ASSET.enable();
            });
        } catch (RuntimeException | IOException var2) {
            GTLEnhancedcore.LOGGER.warn("SE2-2 renderer unavailable, preserving native cable", var2);
        }
    }

    static boolean remotePresent() {
        for (Visual image : ShellClient.images(Kind.FORGE)) {
            if (image.motion.phase() == 727L) {
                return true;
            }
        }

        return false;
    }

    public static boolean replacesCable(BlockEntity holder) {
        if (shader != null && ASSET.complete() && Elevator22Collider.ready() && holder.getLevel() != null && holder.getLevel().isClientSide) {
            if (MetaMachine.getMachine(holder.getLevel(), holder.getBlockPos()) instanceof WorkableMultiblockMachine m && Elevator22Site.matches(m)) {
                for (Elevator22Site s : DraconicVolumes.of(holder.getLevel()).elevator22s()) {
                    if (s.machine == m) {
                        return s.formed();
                    }
                }

                return false;
            } else {
                return false;
            }
        } else {
            return false;
        }
    }

    private static boolean inFootprint(RenderLevelStageEvent ev, AABB b) {
        Vec3 camera = ev.getCamera().getPosition();
        return MachineViewRange.intersects(
            Minecraft.getInstance().options.getEffectiveRenderDistance(), camera.x, camera.z, b.minX, b.minZ, b.maxX, b.maxZ
        );
    }

    static void world(RenderLevelStageEvent ev, Matrix4f view, Elevator22Site[] sites, float light) {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        last = null;
        if (shader != null && level != null && Elevator22Collider.ready()) {
            Vec3 cam = ev.getCamera().getPosition();
            long now = level.getGameTime();
            float pt = mc.isPaused() ? 0.0F : ev.getPartialTick();

            try (GiantMachinePass pass = new GiantMachinePass()) {
                for (Elevator22Site s : sites) {
                    if (s.formed() && !s.machine.getHolder().self().isRemoved() && inFootprint(ev, s.bounds)) {
                        Elevator22Mesh mesh = ASSET.model();
                        if (mesh != null) {
                            Motion q = s.motion();
                            site(
                                ev,
                                pass,
                                mesh,
                                view,
                                cam,
                                s.site.center(),
                                s.site.basis(),
                                s.frame(now, pt),
                                q.has(2) ? 0 : GalaxyEffectSettings.quality(),
                                s.site.origin(),
                                light,
                                false
                            );
                            ShellClient.claim(s.machine.getPos());
                        }
                    }
                }

                for (Visual image : ShellClient.images(Kind.FORGE)) {
                    Motion q = image.motion;
                    if (q.phase() == 727L
                        && Elevator22Clock.valid(q.flags(), q.count())
                        && inFootprint(ev, image.shape.bounds())
                        && image.availableBeyondBase()) {
                        Elevator22Mesh mesh = ASSET.model();
                        if (mesh != null) {
                            BlockPos pos = image.shape.origin();
                            if (level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4) == null) {
                                pos = BlockPos.containing(cam.x, image.center.y, cam.z);
                            }

                            site(ev, pass, mesh, view, cam, image.center, image.basis, Elevator22Clock.at(q, now, pt), image.quality(), pos, light, true);
                        }
                    }
                }
            }
        }
    }

    private static double radius(Matrix4f project, int chunks) {
        double f = project.m32() / (project.m22() + 1.0);
        double d = Math.max(64.0, chunks * 16.0);
        if (!Double.isFinite(f) || f <= 0.0 || f > 8192.0) {
            f = d + 96.0;
        }

        double x = 1.0 / Math.max(0.3, (double)Math.abs(project.m00()));
        double y = 1.0 / Math.max(0.3, (double)Math.abs(project.m11()));
        return Math.clamp(Math.max(f, d) * Math.sqrt(1.0 + x * x + y * y) + 4.0, 96.0, 6144.0);
    }

    private static Matrix4f place(Matrix4f target, Matrix4f view, Vec3 eye, Vec3 origin, Matrix4f basis, double altitude) {
        GiantMachinePass.worldFrame(
            target,
            view,
            eye,
            origin.x + altitude * basis.m10(),
            origin.y + altitude * basis.m11(),
            origin.z + altitude * basis.m12(),
            basis
        );
        return target;
    }

    private static AABB box(AABB b, Vec3 origin, Matrix4f basis, double altitude) {
        Vector3f lo = new Vector3f();
        Vector3f hi = new Vector3f();
        basis.transformAab(
            new Vector3f((float)b.minX, (float)b.minY, (float)b.minZ),
            new Vector3f((float)b.maxX, (float)b.maxY, (float)b.maxZ),
            lo,
            hi
        );
        return new AABB(lo.x, lo.y, lo.z, hi.x, hi.y, hi.z)
            .move(origin.x + altitude * basis.m10(), origin.y + altitude * basis.m11(), origin.z + altitude * basis.m12());
    }

    private static boolean frustum(RenderLevelStageEvent e, AABB a) {
        return a.getYsize() > 0.0 && e.getFrustum().isVisible(a);
    }

    private static void site(
        RenderLevelStageEvent ev,
        GiantMachinePass pass,
        Elevator22Mesh m,
        Matrix4f view,
        Vec3 cam,
        Vec3 root,
        Matrix4f basis,
        Elevator22Clock.Frame pose,
        int quality,
        BlockPos lightPos,
        float light,
        boolean detached
    ) {
        double height = (cam.x - root.x) * basis.m10()
            + (cam.y - root.y) * basis.m11()
            + (cam.z - root.z) * basis.m12();
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        double r = radius(ev.getProjectionMatrix(), mc.options.getEffectiveRenderDistance());
        int start = m.first(height - r);
        int after = m.after(height + r);
        int[] routeVisible = new int[Math.max(0, after - start)];
        int nRoute = 0;
        int drawn = 0;
        int min = -1;
        int max = -1;
        int carMask = 0;
        int effectMask = 0;
        Matrix4f frame = new Matrix4f();
        boolean drawing = false;
        float sky = level.dimensionType().hasSkyLight()
            ? level.getSkyDarken(mc.isPaused() ? 0.0F : ev.getPartialTick()) * level.getBrightness(LightLayer.SKY, lightPos) / 15.0F
            : 0.0F;
        float block = level.getBrightness(LightLayer.BLOCK, lightPos) / 15.0F;
        Vector3f sun = view.transformDirection(new Vector3f(-0.3F, 0.83F, 0.41F)).normalize();

        for (int i = start; i < after; i++) {
            Elevator22Mesh.Segment seg = m.shells[i];
            if (seg.solid() != null && frustum(ev, box(seg.solid().box(), root, basis, 0.0))) {
                if (!drawing) {
                    begin(pass, ev.getProjectionMatrix(), light, sun, sky, block);
                    drawing = true;
                }

                place(frame, view, cam, root, basis, i * 128.0);
                drawRigid(m, m.groups[0].mesh(), seg.solid().ranges(), frame, i * 128);
                drawn++;
                if (min < 0) {
                    min = i;
                }

                max = i;
            }

            if (quality > 0 && pose.amount() > 0.0F && seg.route() != null && frustum(ev, box(seg.route().box(), root, basis, 0.0))) {
                routeVisible[nRoute++] = i;
            }
        }

        for (int car = 1; car <= 2; car++) {
            float y = pose.p(car);
            if (!(Math.abs(y + 60.0F - height) > r + 100.0)) {
                if (frustum(ev, box(m.cars[car], root, basis, y))) {
                    if (!drawing) {
                        begin(pass, ev.getProjectionMatrix(), light, sun, sky, block);
                        drawing = true;
                    }

                    place(frame, view, cam, root, basis, y);
                    Elevator22Mesh.Rigid g = m.groups[car];
                    drawRigid(m, g.mesh(), g.ranges(), frame, 0.0F);
                    carMask |= 1 << car - 1;
                }

                if (quality > 0 && pose.amount() > 0.0F && frustum(ev, box(m.effects[car], root, basis, y))) {
                    effectMask |= 1 << car - 1;
                }
            }
        }

        if (nRoute > 0 || effectMask != 0) {
            if (!drawing) {
                begin(pass, ev.getProjectionMatrix(), light, sun, sky, block);
            }

            float baseY = (float)(Math.floor(Math.clamp(height, -6144.0, 30720.0) / 128.0) * 128.0);
            place(frame, view, cam, root, basis, baseY);
            m.startField();

            for (int q = 0; q < nRoute; q++) {
                for (Elevator22Mesh.Range range : m.shells[routeVisible[q]].route().ranges()) {
                    Elevator22Mesh.Field fx = m.route.get(range.material());
                    m.addField(fx, range.first(), range.count(), baseY, frame, pose);
                }
            }

            for (Elevator22Mesh.Field fx : m.moving) {
                if ((effectMask & 1 << fx.car() - 1) != 0 && (quality > 1 || fx.material() != 19)) {
                    m.addField(fx, 0, fx.indices().length, baseY, frame, pose);
                }
            }

            if (m.uploadField()) {
                shader.safeGetUniform("ModelViewMat").set(frame);
                shader.safeGetUniform("SectionY").set(0.0F);
                shader.safeGetUniform("Mode").set(3);
                shader.apply();
                m.drawField(false);

                try {
                    RenderSystem.enableBlend();
                    RenderSystem.blendFuncSeparate(1, 771, 1, 771);
                    RenderSystem.depthMask(false);
                    m.drawField(true);
                } finally {
                    RenderSystem.disableBlend();
                    RenderSystem.depthMask(true);
                }
            }
        }

        last = new Elevator22Renderer.Submission(start, after, drawn, min, max, carMask, detached, height);
    }

    private static void begin(GiantMachinePass pass, Matrix4f projection, float light, Vector3f sun, float sky, float block) {
        pass.begin(shader, projection, light);
        shader.safeGetUniform("SunVS").set(sun);
        shader.safeGetUniform("LightEnv").set(sky, block, 0.0F);
        shader.setSampler("GrainMap", ASSET.texture(26));
        RenderSystem.disableBlend();
        RenderSystem.depthMask(true);
    }

    private static void drawRigid(Elevator22Mesh m, ShmMesh mesh, Elevator22Mesh.Range[] ranges, Matrix4f frame, float sec) {
        shader.safeGetUniform("ModelViewMat").set(frame);
        shader.safeGetUniform("SectionY").set(sec);

        for (Elevator22Mesh.Range row : ranges) {
            int mat = row.material();
            float[] color = m.pigment[mat];
            boolean metal = mat < 13;
            shader.safeGetUniform("Mode").set(metal ? 0 : 1);
            shader.safeGetUniform("Emission").set(color[0], color[1], color[2], color[3]);
            shader.setSampler("BaseMap", ASSET.texture(metal ? mat : 0));
            shader.setSampler("OrmMap", ASSET.texture(metal ? mat + 13 : 13));
            shader.apply();
            mesh.riftRange(row.first(), row.count());
        }
    }

    public static Asset<?> previewAsset() {
        return ASSET;
    }

    public static void preview(Matrix4f frame, Matrix4f basis, Matrix4f projection) {
        if (shader != null) {
            Elevator22Mesh m = ASSET.model();
            if (m != null) {
                try (GiantMachinePass pass = new GiantMachinePass()) {
                    begin(pass, projection, 1.0F, new Vector3f(-0.3F, 0.83F, 0.41F).normalize(), 1.0F, 0.0F);

                    for (int i = 0; i < 2; i++) {
                        Elevator22Mesh.Slice s = m.shells[i].solid();
                        if (s != null) {
                            drawRigid(m, m.groups[0].mesh(), s.ranges(), frame, 0.0F);
                        }
                    }

                    for (int ix = 1; ix <= 2; ix++) {
                        Elevator22Mesh.Rigid g = m.groups[ix];
                        drawRigid(m, g.mesh(), g.ranges(), frame, 0.0F);
                    }
                }
            }
        }
    }

    public record Submission(int first, int after, int drawnSegments, int minId, int maxId, int cars, boolean detached, double height) {
    }
}
