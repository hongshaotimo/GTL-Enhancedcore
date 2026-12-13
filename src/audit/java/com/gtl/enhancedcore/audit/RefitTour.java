package com.gtl.enhancedcore.audit;

import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine;
import com.gtl.enhancedcore.client.config.GalaxyEffectSettings;
import com.gtl.enhancedcore.client.renderer.MachineShaders;
import com.gtl.enhancedcore.common.machine.galaxy.StellarVortexSpaceStationMachine;
import com.gtl.enhancedcore.common.structure.DraconicVolumes;
import net.irisshaders.iris.Iris;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL11;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

/** One disposable client per machine. Coordinates below match the handoff's Blender camera targets. */
final class RefitTour {
    private interface Step { boolean run(Minecraft mc, Path dir) throws Exception; }
    private final ArrayDeque<Step> steps = new ArrayDeque<>();
    private final BiConsumer<ServerLevel,Integer> exercise;
    private final boolean station;
    private final BlockPos controller;
    private final String scope;
    private final long[] intervals = new long[8192];
    private int age, samples;
    private long lastFrame;
    private CompletableFuture<Void> pending;
    private String current;

    private RefitTour(boolean station, BiConsumer<ServerLevel,Integer> exercise, String scope) {
        this.station = station;
        this.exercise = exercise;
        this.scope = scope;
        controller = station ? new BlockPos(0,88,-42) : new BlockPos(0,182,-32);
        MinecraftForge.EVENT_BUS.addListener(this::frame);
    }

    RefitTour(int stationX) {
        this(false, (level, step) -> { throw new AssertionError(step); }, "32 chunks, three looms, mixed full array and seam captures");
        mixedViews("", stationX);
        if (Boolean.getBoolean("gtl.aggregation.requireShaderPack")) {
            enablePack();
            mixedViews("pack-", stationX);
        }
    }

    private void mixedViews(String prefix, int stationX) {
        shot(prefix+"three",-256,0,0,0,-435,8,true);
        shot(prefix+"pair",250,0,0,0,-420,8,true);
        // Subpixel camera offsets expose competing surfaces without sweeping across the texture.
        for (int i=0; i<6; i++) shot(prefix+"plate-"+i,22,-64,-24.4,-2.7+i*.0004,-4.6,3.35,false);
        for (int i=0; i<6; i++) shot(prefix+"dock-"+i,stationX+137.061,-74.339,-37.676,-2.7+i*.0004,5.9,3.3,false);
        for (int i=0; i<6; i++) shot(prefix+"track-"+i,stationX+176,-55,-13,6+i*.0004,-3,2,false);
    }

    RefitTour(boolean station, BiConsumer<ServerLevel,Integer> exercise) {
        this(station, exercise, "refit ports, state, shell, client unload/return and captures");
        double h = station ? -40 : 54, f = station ? -42 : -32;
        shot("ports",0,f,h,0,station ? -11 : -7,0,false);
        click(controller);
        click(controller.offset(-4,station ? -1 : 1,0));
        if (station) click(controller.offset(4,-1,0));
        if (!station) action(-1);
        full("idle");
        action(0);
        if (station) {
            status(false,0); action(95); status(true,0); full("zero");
            shot("B01-empty",52.59,-32.06,-40.96,-1.2,5.6,.65,false);
            action(140); status(true,1);
            shot("B01-lit",52.59,-32.06,-40.96,-1.2,5.6,.65,false);
            action(190); status(true,63); full("sixty-three");
            shot("B64-empty",-51.24,31.88,57.17,-1.2,5.6,.65,false);
            action(240); status(true,64);
            shot("B64-lit",-51.24,31.88,57.17,-1.2,5.6,.65,false);
        } else status(true,0);
        full("active");
        if (!station) action(80);
        details("");
        quality(0); full("effects-off"); quality(station ? 3 : 2);
        if (station) {
            action(300); status(false,64); full("source-off"); action(340); status(true,64);
            action(380); status(false,64); action(400); status(true,64);
        } else {
            action(160); status(false,0); full("stopped"); action(0); status(true,0);
        }
        // Unload only on the client: the existing isolated fixture keeps the server ticking.
        move(new Vec3(.5,136,-1100),new Vec3(.5,128,.5));
        steps.add((mc,dir) -> age > 25 && DraconicVolumes.of(mc.level).looms().length == 0
                && DraconicVolumes.of(mc.level).stations().length == 0);
        move(new Vec3(.5,140,-385),new Vec3(.5,128,.5));
        status(true,station ? 64 : 0);
        capture("reloaded",true);
        if (Boolean.getBoolean(station ? "gtl.stellar.requireShaderPack" : "gtl.aggregation.requireShaderPack")) {
            enablePack();
            full("pack-active");
            details("pack-");
            action(station ? 300 : 160); status(false,station ? 64 : 0);
            full("pack-idle");
            if (station) { action(340); status(true,64); }
        } else if (!station) { action(160); status(false,0); }
        action(station ? 430 : 210);
    }

    private void enablePack() {
        steps.add((mc,dir) -> {
            var config = Iris.getIrisConfig();
            config.setShadersEnabled(true);
            config.save();
            Iris.reload();
            return true;
        });
        steps.add((mc,dir) -> age > 50 && MachineShaders.shaderPack());
    }

    private void details(String prefix) {
        if (station) {
            shot(prefix+"B15",137.061,-74.339,-37.676,-1.2,5.6,.65,true);
            shot(prefix+"cradle",137.061,-74.339,-37.676,-2.7,5.9,3.3,false);
            shot(prefix+"west",-137,-74,-37.68,1.6,6,1.2,false);
            shot(prefix+"rail",176,-55,-13,6,-3,2,false);
            shot(prefix+"under",-176,-55,-13,-6,-3,-3,false);
            shot(prefix+"arcade",160.015,61.862,57.467,-5.5,-3.5,3.5,false);
            shot(prefix+"bridge",10,-42,-40,2,-6,1,false);
        } else {
            shot(prefix+"clamp",22,-64,-24.4,-2.7,-4.6,3.35,true);
            shot(prefix+"spoke",-20,-10,54,-3.5,4.9,4,false);
            shot(prefix+"prism",50.17,-5.05,-22.57,-.8,-1.5,7.4,false);
            shot(prefix+"service",4,-32,54,1.2,-6.8,1.3,false);
            double[][] feet = {{67,-13,-23.5},{44,52,-23.5},{-22,64,-24.5},{-67,13,-23.5},{-44,-52,-23.5},{22,-64,-24.5}};
            for (int i=0; i<feet.length; i++) {
                var p = feet[i];
                shot(prefix+"arm-"+(i+1),p[0],p[1],p[2],p[0]*.075,p[1]*.075,i==5 ? -2 : 3,false);
            }
        }
    }

    private void full(String name) {
        shot(name,0,0,0,0,station ? -300 : -165,station ? 58 : 37,true);
    }

    private void shot(String name, double x,double y,double z,double dx,double dy,double dz, boolean timed) {
        var target = new Vec3(.5+x,128.5+z,.5+y);
        move(target.add(dx,dz,dy),target);
        capture(name,timed);
    }

    private void move(Vec3 eye, Vec3 target) {
        var delta = target.subtract(eye);
        float yaw = (float)Math.toDegrees(Math.atan2(-delta.x,delta.z));
        float pitch = (float)-Math.toDegrees(Math.atan2(delta.y,delta.horizontalDistance()));
        server(p -> p.connection.teleport(eye.x,eye.y-p.getEyeHeight(),eye.z,yaw,pitch));
    }

    private void click(BlockPos pos) {
        var target = Vec3.atCenterOf(pos);
        move(target.add(0,0,-3.6),target);
        steps.add((mc,dir) -> {
            if (age < 16) return false;
            var hit = mc.player.pick(5,1,false);
            if (!(hit instanceof BlockHitResult block) || !block.getBlockPos().equals(pos) || block.getDirection()!=Direction.NORTH)
                throw new AssertionError("port ray " + pos + " hit " + hit);
            mc.gameMode.useItemOn(mc.player, InteractionHand.MAIN_HAND, block);
            return true;
        });
        steps.add((mc,dir) -> {
            if (age < 10) return false;
            System.out.println("REFIT click="+pos+" screen="+mc.screen+" menu="+mc.player.containerMenu.getClass().getSimpleName());
            if (mc.screen != null) mc.player.closeContainer();
            return true;
        });
    }

    private void server(Consumer<ServerPlayer> work) {
        steps.add((mc,dir) -> {
            var server = mc.getSingleplayerServer();
            var id = mc.player.getUUID();
            pending = CompletableFuture.runAsync(() -> work.accept(server.getPlayerList().getPlayer(id)), server);
            return true;
        });
    }

    private void action(int at) {
        server(p -> {
            exercise.accept(p.serverLevel(),at);
            System.out.println("REFIT server step="+at);
        });
    }

    private void status(boolean active, int count) {
        steps.add((mc,dir) -> {
            if (age < 30 || !(MetaMachine.getMachine(mc.level, controller) instanceof WorkableMultiblockMachine m) || !m.isFormed()) return false;
            if (station) {
                var s = (StellarVortexSpaceStationMachine)m;
                if (s.isFieldActive()!=active || s.getAstralArrayCount()!=count) return false;
            } else if (m.getRecipeLogic().isWorking()!=active) return false;
            System.out.println("REFIT synced active="+active+" arrays="+count);
            return true;
        });
    }

    private void quality(int q) {
        steps.add((mc,dir) -> {
            if (age == 1) Files.writeString(dir.resolve("config/GTL-Enhancedcore/galaxy_effects.properties"),"quality="+q+"\n");
            return GalaxyEffectSettings.quality()==q;
        });
    }

    private void frame(TickEvent.RenderTickEvent event) {
        if (lastFrame == 0 || event.phase!=TickEvent.Phase.END || samples == intervals.length) return;
        long now = System.nanoTime();
        intervals[samples++] = now-lastFrame;
        lastFrame = now;
    }

    private void capture(String name, boolean timed) {
        steps.add((mc,dir) -> {
            current = name;
            if (age < (timed ? 45 : 25)) return false;
            if (timed && lastFrame==0) {
                samples = 0;
                lastFrame = System.nanoTime();
                return false;
            }
            if (timed && (age < 90 || samples < 40)) return false;
            lastFrame = 0;
            if (timed) {
                Arrays.sort(intervals,1,samples); // First interval starts within a frame.
                int used = GL.getCapabilities().GL_NVX_gpu_memory_info ? (GL11.glGetInteger(0x9048)-GL11.glGetInteger(0x9049))/1024 : -1;
                System.out.printf(Locale.ROOT,"REFIT time=%s frames=%d median_ms=%.3f p95_ms=%.3f device_used_MiB=%d%n",
                        name,samples-1,intervals[(samples+1)/2]/1e6,intervals[(int)Math.ceil((samples-1)*.95)]/1e6,used);
            }
            System.out.println("REFIT shot="+name+" camera="+mc.gameRenderer.getMainCamera().getPosition()+" pack="+MachineShaders.shaderPack()+" quality="+GalaxyEffectSettings.quality());
            try (var image=Screenshot.takeScreenshot(mc.getMainRenderTarget())) { image.writeToFile(dir.resolve(name+".png")); }
            return true;
        });
    }

    boolean tick(Minecraft mc, Path dir) throws Exception {
        if (pending != null) {
            if (!pending.isDone()) return false;
            pending.join(); pending=null;
        }
        if (steps.isEmpty()) {
            Files.writeString(dir.resolve(station ? "stellar.json" : "aggregation.json"),
                    "{\"status\":\"PASS\",\"scope\":\""+scope+"\"}");
            return true;
        }
        if (++age > 500) throw new AssertionError("Refit timeout after "+current+" steps left="+steps.size());
        if (steps.getFirst().run(mc,dir)) { steps.removeFirst(); age=0; }
        return false;
    }
}
