package com.gtl.enhancedcore.client.renderer;

import com.gtl.enhancedcore.common.structure.ShellImage.Kind;

import com.gtl.enhancedcore.client.renderer.MachineTexture.Spec;
import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.client.config.GalaxyEffectSettings;
import com.gtl.enhancedcore.common.structure.ThroneHooks;
import com.gtl.enhancedcore.common.structure.ThroneShell;
import com.gtl.enhancedcore.common.throne.ThroneFrame;
import com.gtl.enhancedcore.common.throne.ThronePlan;
import com.gtl.enhancedcore.common.throne.ThroneVisual;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterShadersEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL20;
import org.lwjgl.system.MemoryStack;

@Mod.EventBusSubscriber(modid=GTLEnhancedcore.MOD_ID, value=Dist.CLIENT, bus=Mod.EventBusSubscriber.Bus.MOD)
public final class ThroneRenderer {
    private static final String ID=ThronePlan.HOST;
    private static final String[] PROGRAMS={ID,ID+"_star",ID+"_current"};
    private static final ResourceLocation[] MAPS={tex(""),tex("_granules"),tex("_current")};
    private static final ShaderInstance[] programs=new ShaderInstance[3];
    private static ThroneModel[] models;
    private static int parts,seats,heart;
    private static boolean ready;
    public static final MachineResidency.Asset<ThroneModel[]> RESIDENT = new MachineResidency.Asset<>(assets -> {
        var batch = new ThroneModel[ThronePlan.TYPES.size()];
        for (int k = 0; k < batch.length; k++) batch[k] = new ThroneModel(assets, k);
        return batch;
    }, next -> {
        models = next;
        ready = next != null;
        ThroneShell.setClientReady(ready);
    }, 3, Spec.mip(MAPS[0], 7), Spec.mip(MAPS[1], 11), Spec.mip(MAPS[2], 11));
    private record Draw(int kind, Matrix4f view, Matrix3f normal, boolean reverse, boolean inside,
                        ThroneFrame frame, ThroneVisual.Pose pose) {}
    private ThroneRenderer() {}
    private static ResourceLocation tex(String suffix) { return GTLEnhancedcore.id("textures/"+ID+suffix+".png"); }
    private static void clearShaders() {
        ready = false;
        Arrays.fill(programs, null);
    }
    @SubscribeEvent public static void register(RegisterShadersEvent event) {
        if (!ThroneHooks.enabled()) return;
        var resources=event.getResourceProvider();
        clearShaders();
        try {
            for (int j=0;j<programs.length;j++) {
                int id=j;
                event.registerShader(new ShaderInstance(resources,GTLEnhancedcore.id(PROGRAMS[j]),
                        DefaultVertexFormat.POSITION_TEX_COLOR_NORMAL), sh -> loaded(id,sh));
            }
        } catch (IOException | RuntimeException e) {
            clearShaders();
            GTLEnhancedcore.LOGGER.error("FA-1 shader registration failed",e);
        }
    }
    private static void loaded(int id, ShaderInstance sh) {
        programs[id]=sh;
        for (var p:programs) if (p==null) return;
        try {
            parts=GL20.glGetUniformLocation(programs[0].getId(),"Parts[0]");
            seats=GL20.glGetUniformLocation(programs[2].getId(),"Seats[0]");
            heart=GL20.glGetUniformLocation(programs[2].getId(),"Heart");
            if (parts<0 || seats<0 || heart<0 || programs[2].getUniform("Ready")==null)
                throw new IOException("incomplete FA-1 shader contract");
            RESIDENT.enable();
            ready = models != null;
        } catch (IOException | RuntimeException e) {
            clearShaders();
            GTLEnhancedcore.LOGGER.error("FA-1 shader contract failed",e);
        }
    }
    static void renderWorld(RenderLevelStageEvent e, Matrix4f view, ThroneShell[] shells, float exposure) {
        var mc=Minecraft.getInstance();
        if (!ready || mc.level==null) return;
        var eye=e.getCamera().getPosition();
        int q=GalaxyEffectSettings.quality();
        long now=mc.level.getGameTime();
        float sub=mc.isPaused()?0:e.getPartialTick();
        float sky=mc.level.dimensionType().hasSkyLight() ? mc.level.getSkyDarken(sub):.38f;
        float day=Math.min(exposure, .18f+.82f*Math.clamp((sky-.20f)/.80f,0f,1f));
        var visible=new ArrayList<Draw>(shells.length);
        for (var s:shells) {
            var l=s.layout();
            if (l==null || !GiantMachinePass.visible(e,s.machine,l.bounds())) continue;
            var m=new Matrix4f();
            GiantMachinePass.worldFrame(m,view,eye,l.placement().origin(),l.basis());
            var normal=new Matrix3f().set(l.basis());
            var f=s.frame(now);
            visible.add(new Draw(s.kind,m,normal,normal.determinant()<0,
                    l.placement().center().distanceToSqr(eye)<33.6*33.6,f,s.pose(f,now,sub,q)));
        }
        for (var image : ShellClient.images(Kind.THRONE)) {
            if (!image.visible(e)) continue;
            var normal = new Matrix3f().set(image.basis);
            var f = image.motion.throne();
            var pose = ThroneVisual.pose(now, sub, f.start(), f.until(), true, f.full(), q, f.eventTime(now, sub));
            visible.add(new Draw(image.shape.variant(), image.frame(view, eye), normal, normal.determinant() < 0,
                    image.center.distanceToSqr(eye) < 33.6*33.6, f, pose));
        }
        if (!visible.isEmpty()) draw(visible, e.getProjectionMatrix(), now, sub, day, q);
    }

    /** JEI never reads, advances or sends world state. Use a frozen, unloaded idle furnace. */
    public static void preview(int kind, Matrix4f view, Matrix4f basis, Matrix4f projection) {
        if (RESIDENT.model() == null || !ready) return;
        var frame = ThroneFrame.ZERO;
        int q = GalaxyEffectSettings.quality();
        var pose = ThroneVisual.pose(0, 0, frame.start(), frame.until(), true, false, q, -1);
        var normal = new Matrix3f().set(basis);
        var idle = new Draw(kind, view, normal, normal.determinant() < 0, false, frame, pose);
        draw(java.util.List.of(idle), projection, 0, 0, 1f, q);
    }

    private static void draw(java.util.List<Draw> visible, Matrix4f projection, long now, float sub, float day, int q) {
        int active=GlStateManager._getActiveTexture();
        GlStateManager._activeTexture(GL13.GL_TEXTURE1);
        int second=GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        GlStateManager._activeTexture(active);
        int oldCull=GL11.glGetInteger(GL11.GL_CULL_FACE_MODE), oldFront=GL11.glGetInteger(GL11.GL_FRONT_FACE);
        int rgb=GL11.glGetInteger(GL20.GL_BLEND_EQUATION_RGB), alpha=GL11.glGetInteger(GL20.GL_BLEND_EQUATION_ALPHA);
        try (var pass=new GiantMachinePass()) {
            for (int layer=0;layer<(q>0 ? 4:1);layer++) {
                int program=layer==0 ? 0 : layer==3 ? 2:1;
                var shader=programs[program];
                pass.begin(shader,projection,day);
                shader.setSampler("Sampler0",RESIDENT.texture(program));
                if (program==1) shader.setSampler("Sampler1",RESIDENT.texture(2));
                for (var d:visible) {
                    if (program==1 && (d.kind!=0 || d.pose.heart().heat()<.006f)) continue;
                    uniforms(d,shader,layer,now,sub,day,q);
                    shader.apply();
                    if (layer==3) upload(d,now,sub);
                    RenderSystem.depthMask(layer<2);
                    if (layer>=2) {
                        RenderSystem.enableBlend();
                        GL20.glBlendEquationSeparate(GL14.GL_FUNC_ADD,GL14.GL_FUNC_ADD);
                        RenderSystem.blendFuncSeparate(GL11.GL_ONE, GL11.GL_ONE, GL11.GL_ZERO, GL11.GL_ONE);
                    } else RenderSystem.disableBlend();
                    if (layer==3) RenderSystem.disableCull();
                    else {
                        RenderSystem.enableCull();
                        GL11.glFrontFace(d.reverse ? GL11.GL_CW:GL11.GL_CCW);
                        GL11.glCullFace(program==1 && d.inside ? GL11.GL_FRONT:GL11.GL_BACK);
                    }
                    models[d.kind].draw(d.pose,d.view,projection,layer,parts);
                }
            }
        } finally {
            GL11.glFrontFace(oldFront);
            GL11.glCullFace(oldCull);
            GL20.glBlendEquationSeparate(rgb,alpha);
            GlStateManager._activeTexture(GL13.GL_TEXTURE1);
            GlStateManager._bindTexture(second);
            GlStateManager._activeTexture(active);
        }
    }
    private static void uniforms(Draw d, ShaderInstance s, int layer, long now, float sub, float light, int q) {
        var p=d.pose;
        var f=d.frame;
        s.safeGetUniform("ModelViewMat").set(d.view);
        s.safeGetUniform("Seconds").set(p.seconds());
        s.safeGetUniform("Drive").set(p.moving()?1f:0f);
        s.safeGetUniform("Zenith").set(p.full()?1f:0f);
        s.safeGetUniform("Sockets").set((float)Integer.bitCount(ThronePlan.mask(f.seats())));
        s.safeGetUniform("Heat").set(p.heart().heat());
        s.safeGetUniform("Strike").set(p.strike());
        if (layer==0) {
            s.safeGetUniform("Day").set(light);
            s.safeGetUniform("Effects").set(p.optics()?1f:0f);
            s.safeGetUniform("NormalToWorld").set(d.normal);
            s.safeGetUniform("Isolate").set(-1f);
        } else {
            s.safeGetUniform("Press").set(p.press());
            s.safeGetUniform("Quality").set((float)q);
        }
        if (layer==0 || layer==3) s.safeGetUniform("Kind").set((float)d.kind);
        if (layer==1 || layer==2) s.safeGetUniform("Layer").set((float)(layer-1));
        if (layer==3) {
            s.safeGetUniform("Phase").set(p.phase());
            s.safeGetUniform("Seals").set((float)f.seals());
            s.safeGetUniform("Ready").set(f.ready()?1f:0f);
            s.safeGetUniform("Rite").set(f.eventTime(now,sub));
            float flash=0;
            for (int j=0; j<16; j++) flash=Math.max(flash,f.flash(j,now,sub));
            s.safeGetUniform("Flash").set(flash);
        }
    }
    private static void upload(Draw d,long now,float sub) {
        var f=d.frame;
        try (var stack=MemoryStack.stackPush()) {
            var data=stack.mallocFloat(64);
            for (int j=0;j<16;j++) {
                data.put(ThronePlan.type(f.seats(),j)).put((f.active()>>j)&1)
                        .put(ThronePlan.successor(f.seats(),j)).put(f.flash(j,now,sub));
            }
            GL20.glUniform4fv(seats,data.flip());
        }
        var h=d.pose.heart();
        GL20.glUniform4f(heart,0f,h.y(),h.z(),h.edge());
    }
}
