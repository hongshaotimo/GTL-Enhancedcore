package com.gtl.enhancedcore.client.item;

import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.common.item.AstralBoostState;
import com.gtl.enhancedcore.common.item.AstralWings;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.google.gson.JsonParser;
import net.minecraft.client.renderer.RenderType;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.CameraType;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Mod.EventBusSubscriber(modid = GTLEnhancedcore.MOD_ID, value = Dist.CLIENT)
public final class AstralWingTrails {
    private static final int LANES = AstralWingLayer.TRAIL_LANES;
    private static final Map<AbstractClientPlayer, Track> TRACKS = new HashMap<>();
    private static final Map<AbstractClientPlayer, Capture> FRAME = new HashMap<>();
    private static ClientLevel level;
    private static final int[] TINTS = {0xffbcf4ff, 0xffffe6bb};
    private record Capture(Matrix4f local, AstralFlightRig.Wings flight) {}
    private record Sample(double time, Vec3 center, Vec3[] tips) {}
    private record Strip(Vec3 p, Vec3 axis, float alpha, float u) {}
    private static final class Track {
        final List<Sample> points=new java.util.ArrayList<>(30);
        void add(Sample head) {
            if (!points.isEmpty()) {
                var prev=points.getLast(); double dt=head.time-prev.time;
                if (dt<0 || dt>2.5 || head.center.distanceTo(prev.center)>AstralBoostState.MAX_STEP) points.clear();
                else if (dt<.20) return;
            }
            points.removeIf(p -> head.time-p.time>5.5);
            points.add(head);
        }
    }
    private static final class Anchors {
        static final int[] PARTS=new int[2*LANES];
        static final Vec3[] TIPS = read();
        private static Vec3[] read() {
            var path="/assets/gtl_enhancedcore/formed_metadata/astral_wings.anchors.json";
            try (var in=AstralWingTrails.class.getResourceAsStream(path);
                 var reader=new java.io.InputStreamReader(in,java.nio.charset.StandardCharsets.UTF_8)) {
                var out=new Vec3[2*LANES];
                var meta=JsonParser.parseReader(reader).getAsJsonObject();
                if (!"AW-6".equals(meta.get("revision").getAsString())) throw new IllegalArgumentException("Expected AW-6 anchors");
                for (var e : meta.getAsJsonArray("tips")) {
                    var a=e.getAsJsonObject(); var v=a.getAsJsonArray("local");
                    int index=(a.get("side").getAsInt()==-1?0:LANES)+a.get("lane").getAsInt();
                    if (out[index]!=null) throw new IllegalArgumentException("Duplicate AW-6 tip " + index);
                    PARTS[index]=a.get("part").getAsInt();
                    out[index]=new Vec3(v.get(0).getAsDouble(),v.get(1).getAsDouble(),v.get(2).getAsDouble());
                }
                for (var v:out) java.util.Objects.requireNonNull(v);
                return out;
            } catch (java.io.IOException e) { throw new java.io.UncheckedIOException(e); }
        }
    }
    private abstract static class TrailType extends RenderType {
        private TrailType() { super("astral_trail_unused",DefaultVertexFormat.NEW_ENTITY,VertexFormat.Mode.QUADS,0,false,false,()->{},()->{}); }
        static final RenderType GLOW = create("astral_aw6_trail",DefaultVertexFormat.NEW_ENTITY,VertexFormat.Mode.QUADS,16384,false,false,
                CompositeState.builder().setShaderState(RENDERTYPE_ENTITY_TRANSLUCENT_EMISSIVE_SHADER)
                        .setTextureState(new TextureStateShard(GTLEnhancedcore.id("textures/astral_wings_trail.png"),true,false))
                        .setTransparencyState(LIGHTNING_TRANSPARENCY).setCullState(NO_CULL).setWriteMaskState(COLOR_WRITE)
                        .setLightmapState(LIGHTMAP).setOverlayState(OVERLAY).createCompositeState(false));
    }


    private AstralWingTrails() {}

    // The inventory player and other off-world previews must never supply the next world frame.
    public static void beginWorldFrame() { FRAME.clear(); }
    // This is the same pose stack and partial tick that draw the feathers, also for remote players.
    static void capture(AbstractClientPlayer player, Matrix4f local, AstralFlightRig.Wings flight) {
        if (com.gtl.enhancedcore.client.renderer.MachineShaders.shadow() || !visible(player)) return;
        FRAME.put(player,new Capture(new Matrix4f(local),flight));
    }
    private static boolean visible(AbstractClientPlayer p) {
        return p.isAlive() && !p.isRemoved() && !p.isInvisible() && !p.isSpectator() && !p.isFallFlying()
                && !p.isPassenger() && !p.isVisuallySwimming() && !p.isAutoSpinAttack() && AstralWings.isEquipped(p);
    }
    @SubscribeEvent public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        var mc=Minecraft.getInstance();
        if (level!=mc.level) { TRACKS.clear(); FRAME.clear(); level=mc.level; }
        if (mc.isPaused()) return;
        AstralFlightVisuals.tick(mc);
        TRACKS.keySet().removeIf(p->p.level()!=level || !visible(p));
    }
    @SubscribeEvent public static void render(RenderLevelStageEvent event) {
        if (event.getStage()!=RenderLevelStageEvent.Stage.AFTER_ENTITIES || com.gtl.enhancedcore.client.renderer.MachineShaders.shadow()) return;
        var mc=Minecraft.getInstance();
        try {
            int quality=com.gtl.enhancedcore.client.config.GalaxyEffectSettings.quality();
            if (level==null || level!=mc.level || quality==0
                    || !com.gtl.enhancedcore.client.renderer.OrbitalRenderer.wingModelReady()) {
                TRACKS.clear(); return;
            }
            var camera=event.getCamera().getPosition(); var matrix=event.getPoseStack().last().pose();
            var inverse=new Matrix4f(matrix).invert();
            TRACKS.keySet().removeIf(p->!FRAME.containsKey(p));
            for (var entry:FRAME.entrySet()) {
                var p=entry.getKey(); var sample=entry.getValue(); var flight=sample.flight;
                boolean local=p==event.getCamera().getEntity();
                float strength=smooth(((float)flight.motion.boost()-.045f)/.75f);
                if (!visible(p) || p.level()!=level || (local && mc.options.getCameraType().isFirstPerson())
                        || strength<=0 || p.position().distanceToSqr(camera)>160*160) { TRACKS.remove(p); continue; }
                Matrix4f transform=new Matrix4f(inverse).mul(sample.local);
                var tips=new Vec3[LANES*2];var out=new Vector3f();
                for (int i=0;i<tips.length;i++) {
                    var a=Anchors.TIPS[i];var tip=flight.pose(i<LANES?-1:1,Anchors.PARTS[i]).tip(a.x,a.y,a.z);
                    transform.transformPosition((float)tip[0],(float)tip[1],(float)tip[2],out);
                    tips[i]=camera.add(out.x,out.y,out.z);
                }
                double time=p.tickCount+(double)event.getPartialTick();
                var head=new Sample(time,p.getPosition(event.getPartialTick()),tips);
                var track=TRACKS.computeIfAbsent(p,ignore->new Track());track.add(head);
                if (track.points.isEmpty() || time<=track.points.getFirst().time) continue;
                boolean chase=local && mc.options.getCameraType()==CameraType.THIRD_PERSON_BACK;
                var buffer=mc.renderBuffers().bufferSource().getBuffer(TrailType.GLOW);
                for(int i=0;i<tips.length;i++) if(quality>1 || i%LANES==0)
                    draw(buffer,matrix,camera,track,head,i,chase,strength);
            }
        } finally { FRAME.clear(); }
    }
    private static float smooth(float v){v=Mth.clamp(v,0F,1F);return v*v*(3F-2F*v);}
    private static void draw(VertexConsumer buffer,Matrix4f matrix,Vec3 eye,Track track,Sample head,int i,boolean chase,float power) {
        int lane=i%LANES;double limit=(chase?2.25:5.0)*(lane==0?1:.69);
        var from=head.tips[i];double length=0.;Strip prev=null;
        // Resample by distance, even at several blocks/tick. Keep u=0 on the actual vertex throughout release.
        for(int k=track.points.size()-1;k>=0 && length<limit;k--) {
            var old=track.points.get(k); var dir=old.tips[i].subtract(from);double size=dir.length();
            if(size<.002 || old.time>=head.time) continue;
            double take=Math.min(limit-length,size);int n=(int)Math.ceil(take/.16);
            var axis=dir.normalize().cross(eye.subtract(from).normalize());
            if(axis.lengthSqr()<1e-6) axis=prev==null?new Vec3(1,0,0):prev.axis;
            axis=axis.normalize();if(prev!=null && axis.dot(prev.axis)<0)axis=axis.reverse();
            for(int j=prev==null?0:1;j<=n;j++) {
                double d=j*take/n;var point=from.add(dir.scale(d/size)).subtract(eye);
                float u=(float)((length+d)/limit);float w=(.099f-.032f*lane)*(.26f+.74f*smooth(u*4f))*(1f-.74f*u);
                float alpha=power*(lane==0?.78f:.6f)*(1f-u*u)*smooth((float)(point.length()-.7)/1.4f);
                var next=new Strip(point,axis.scale(w),alpha,u);
                if(prev!=null) {
                    int color=TINTS[lane];vertex(buffer,matrix,prev,-1,color);vertex(buffer,matrix,next,-1,color);
                    vertex(buffer,matrix,next,1,color);vertex(buffer,matrix,prev,1,color);
                }
                prev=next;
            }
            length+=take;from=old.tips[i];
        }
    }
    private static void vertex(VertexConsumer buffer,Matrix4f matrix,Strip s,int sign,int color){
        var p=s.p.add(s.axis.scale(sign));
        buffer.vertex(matrix,(float)p.x,(float)p.y,(float)p.z).color(color>>16&255,color>>8&255,color&255,(int)(255*s.alpha))
              .uv(s.u,sign<0?0:1).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(LightTexture.FULL_BRIGHT).normal(0,1,0).endVertex();
    }
}
