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
                var motion=flight.motion;
                float air=smooth((float)motion.speed()/.63f);
                float glide=smooth((float)motion.glide());
                float release=smooth((float)motion.brake()/.94f);
                float clear=(1f-.82f*release)*(1f-smooth((float)motion.contact()));
                // Long trails belong to forward speed. Vertical assist should
                // leave just a short wisp, not two rigid rails across both fans.
                float reach=(.126f+.36f*air+.514f*glide)*(.22f+.78f*clear);
                float strength=smooth(((float)motion.boost()-.045f)/.75f)*(.33f+.67f*air)*clear;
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
                    draw(buffer,matrix,camera,track,head,i,chase,strength,reach);
            }
        } finally { FRAME.clear(); }
    }
    private static float smooth(float v){v=Mth.clamp(v,0F,1F);return v*v*(3F-2F*v);}
    // Time-aware tangent shared by adjacent intervals. Limit it to the slower
    // chord and collapse it on a reversal so a short sample cannot form a loop.
    private static Vec3 tangent(Vec3 v,Vec3 w) {
        double a=v.length(), b=w.length();
        if (a<1.e-5 || b<1.e-5) return Vec3.ZERO;
        double cos=Mth.clamp(v.dot(w)/(a*b),-1.,1.);
        double speed=.5*Math.min(1.25*Math.min(a,b),2.*a*b/(a+b));
        return v.scale(1./a).add(w.scale(1./b)).scale(speed*Math.min(1.,1.+cos));
    }

    private static void draw(VertexConsumer buffer,Matrix4f matrix,Vec3 eye,Track track,Sample head,int i,boolean chase,float power,float reach) {
        int lane=i%LANES;
        double limit=(chase?2.55:5.25)*(lane==0?1:.68)*reach;
        var from=head;
        double length=0.;
        Strip prev=null;
        Vec3 incoming=null;
        for(int k=track.points.size()-1;k>=0 && length<limit;k--) {
            var to=track.points.get(k);
            double dt=from.time-to.time;
            if (dt<.0001) continue;
            var start=from.tips[i];
            var delta=to.tips[i].subtract(start);
            double size=delta.length();
            if(size<.002) continue;
            var velocity=delta.scale(1./dt);
            var a=(incoming==null ? velocity : incoming).scale(dt);
            var end=velocity;
            if(k>0) {
                var older=track.points.get(k-1);
                var next=older.tips[i].subtract(to.tips[i]).scale(1./(to.time-older.time));
                end=tangent(velocity,next);
            }
            var b=end.scale(dt);
            // Cubic through actual wingtip positions. Truncate by arc length,
            // retaining the exact leading vertex even below the sampling period.
            var c=delta.scale(3.).subtract(a.scale(2.)).subtract(b);
            var d=a.add(b).subtract(delta.scale(2.));
            int pieces=Math.min(96,Math.max(2,(int)Math.ceil(size/.14)));
            for(int j=prev==null?0:1;j<=pieces;j++) {
                double t=j/(double)pieces;
                var p=start.subtract(eye).add(a.scale(t)).add(c.scale(t*t)).add(d.scale(t*t*t));
                var direction=a.add(c.scale(2.*t)).add(d.scale(3.*t*t));
                var axis=direction.cross(p);
                if(axis.lengthSqr()<1.e-10) axis=prev==null?new Vec3(1,0,0):prev.axis;
                axis=axis.normalize();
                if(prev!=null) {
                    double dist=p.distanceTo(prev.p);
                    if(dist<.0001) continue;
                    if(length+dist>limit) p=prev.p.lerp(p,(limit-length)/dist);
                    length+=dist;
                    if(axis.dot(prev.axis)<0) axis=axis.reverse();
                    axis=prev.axis.normalize().lerp(axis,.66).normalize();
                }
                float u=(float)Math.min(1.,length/limit);
                float w=(.095f-.031f*lane)*(.24f+.76f*smooth(u*3.7f))*(1f-.77f*u);
                float age=(float)(head.time-from.time+t*dt);
                float fade=smooth(1F-u)*smooth((5.5F-age)/1.6F)*smooth((float)(p.length()-.8)/1.6f);
                var point=new Strip(p,axis.scale(w),power*(lane==0?.83f:.62f)*fade,u);
                if(prev!=null) {
                    int color=TINTS[lane];
                    vertex(buffer,matrix,prev,-1,color); vertex(buffer,matrix,point,-1,color);
                    vertex(buffer,matrix,point,1,color); vertex(buffer,matrix,prev,1,color);
                }
                prev=point;
                if (length>=limit) break;
            }
            from=to;
            incoming=end;
        }
    }
    private static void vertex(VertexConsumer buffer,Matrix4f matrix,Strip s,int sign,int color){
        var p=s.p.add(s.axis.scale(sign));
        buffer.vertex(matrix,(float)p.x,(float)p.y,(float)p.z).color(color>>16&255,color>>8&255,color&255,(int)(255*s.alpha))
              .uv(s.u,sign<0?0:1).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(LightTexture.FULL_BRIGHT).normal(0,1,0).endVertex();
    }
}
