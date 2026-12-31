package com.gtl.enhancedcore.audit;

import com.gtl.enhancedcore.client.gui.ChangelogScreen;
import com.gtl.enhancedcore.client.item.AstralFlightVisuals;
import com.gtl.enhancedcore.client.item.AstralWingLayer;
import com.gtl.enhancedcore.client.renderer.OrbitalRenderer;
import com.gtl.enhancedcore.common.data.GTLEnhancedcoreItems;
import com.gtl.enhancedcore.common.item.AstralFlightNetwork;
import com.gtl.enhancedcore.common.item.AstralWings;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.fml.common.Mod;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/** A single muted client take, through the actual survival equip and flight path. */
@Mod("enhancedcore_audit")
public final class AstralSixChecks {
    private static final String WORLD = "wing-stage";
    private final boolean extended = Boolean.getBoolean("gtl.astral.six.extended");
    private final boolean approach = extended && Boolean.getBoolean("gtl.astral.six.approach");
    private final boolean orbit = approach && Boolean.getBoolean("gtl.astral.six.orbit");
    private final int end = orbit ? 1660 : approach ? 1212 : extended ? 952 : 492;
    private int stage, tick, last = -1, frames;
    private Path root;
    private final long start = System.nanoTime();
    private boolean finished, hovering, soaring, banking, grounded, released;
    private boolean landed, fast, doubled;
    private ArmorStand sideCamera;
    private volatile Throwable frameError;
    private final ThreadPoolExecutor png = new ThreadPoolExecutor(7,7,10,TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(16),new ThreadPoolExecutor.CallerRunsPolicy());
    // ClientTick listeners may run before the pose controller. Read the actual
    // interpolated yaw used by the player layer at the start of each render.
    private final StringBuilder rendered = new StringBuilder(
            "tick,partial,body,correction,shoulder,view,pitch,roll,glide,open,boost,brake,push,heave\n");
    private final StringBuilder csv = new StringBuilder(
            "time,frame,y,ground,flying,open,boost,pitch,bank,clock,glide,steer,correction,rise,speed,push,brake,heave,viewYaw,bodyYaw,dx,dy,dz,viewPitch,stepYaw,assisted,phase,lateral,contact\n");

    public AstralSixChecks() {
        if (!Boolean.getBoolean("gtl.astral.six.check")) return;
        MinecraftForge.EVENT_BUS.addListener(this::update);
        MinecraftForge.EVENT_BUS.addListener(this::render);
    }

    private void update(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END || finished) return;
        var mc = Minecraft.getInstance();
        try {
            if (System.nanoTime()-start>390_000_000_000L)
                throw new AssertionError("Timeout at stage "+stage+" tick "+tick);
            if (mc.getOverlay()!=null) return;
            if (stage==0) {
                if (mc.screen instanceof ChangelogScreen) { mc.screen.onClose(); return; }
                if (!(mc.screen instanceof TitleScreen)) return;
                root=mc.gameDirectory.toPath().toAbsolutePath().normalize();
                if (!Files.isRegularFile(root.resolve("six.marker")) || Files.exists(root.resolve("saves/"+WORLD))
                        || !Files.readAllLines(root.resolve("options.txt")).contains("soundCategory_master:0.0"))
                    throw new IllegalStateException("Expected a fresh muted world");
                Files.createDirectory(root.resolve("take"));
                var rules=new GameRules();
                rules.getRule(GameRules.RULE_DAYLIGHT).set(false,null);
                rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false,null);
                stage++;
                mc.createWorldOpenFlows().createFreshLevel(WORLD,
                        new LevelSettings("Six wings",GameType.SURVIVAL,false,Difficulty.PEACEFUL,true,
                                rules,WorldDataConfiguration.DEFAULT),new WorldOptions(20261226L,false,false),
                        reg -> reg.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT)
                                .value().createWorldDimensions());
                return;
            }
            var p=mc.player;
            var server=mc.getSingleplayerServer();
            if (p==null || mc.gameMode==null || server==null) return;
            var id=p.getUUID();
            if (stage==1) {
                mc.setScreen(null);
                mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
                server.execute(()->{
                    var s=server.getPlayerList().getPlayer(id);
                    s.setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(GTLEnhancedcoreItems.ASTRAL_WINGS.get()));
                    s.setItemSlot(EquipmentSlot.FEET,new ItemStack(Items.DIAMOND_BOOTS));
                    s.teleportTo(s.serverLevel(),.5,-60,.5,0,0);
                    s.serverLevel().setDayTime(12800);
                });
                stage++;
                return;
            }
            if (stage==2) {
                if (!p.onGround() || !p.getMainHandItem().is(GTLEnhancedcoreItems.ASTRAL_WINGS.get())) return;
                mc.gameMode.useItem(p,InteractionHand.MAIN_HAND);
                stage++;
                return;
            }
            var o=mc.options;
            if (stage==3) {
                if (!AstralWings.isEquipped(p) || !p.getAbilities().mayfly || !OrbitalRenderer.wingModelReady()) return;
                mc.setScreen(null);
                o.hideGui=true;
                stage++;
                return;
            }
            tick++;
            if (mc.screen!=null) mc.setScreen(null);
            switch (tick) {
                case 20 -> { o.keyUp.setDown(true); o.keySprint.setDown(true); }
                case 39 -> o.keyJump.setDown(true);
                case 41 -> o.keyJump.setDown(false);
                case 61 -> { o.keyUp.setDown(false); o.keySprint.setDown(false); }
                case 76, 80 -> o.keyJump.setDown(true);
                case 77 -> o.keyJump.setDown(false);
                case 104 -> o.keyJump.setDown(false);
                case 154 -> { o.keyUp.setDown(true); o.keySprint.setDown(true); }
                case 213 -> { o.keyUp.setDown(false); o.keySprint.setDown(false); }
                case 240 -> o.setCameraType(CameraType.THIRD_PERSON_FRONT);
                case 256 -> o.setCameraType(CameraType.FIRST_PERSON);
                case 261 -> { o.setCameraType(CameraType.THIRD_PERSON_BACK); AstralFlightNetwork.requestSpeedCycle(); }
                case 267 -> o.keyUp.setDown(true);
                case 280 -> o.setCameraType(CameraType.THIRD_PERSON_FRONT);
                case 298 -> { o.keyUp.setDown(false); AstralFlightNetwork.requestSpeedReset(); }
                case 311 -> o.setCameraType(CameraType.THIRD_PERSON_BACK);
                case 324 -> { o.keyUp.setDown(true); o.keySprint.setDown(true); }
                case 384 -> { o.keyUp.setDown(false); o.keySprint.setDown(false); }
                case 421 -> o.keyShift.setDown(true);
                case 462 -> o.keyShift.setDown(false);
            }
            if (extended) maneuvers(mc);
            if (approach) approach(mc);
            if (orbit) orbit(mc);
            if (tick==end-12) server.execute(()->server.getPlayerList().getPlayer(id).setItemSlot(EquipmentSlot.CHEST,ItemStack.EMPTY));
            if (tick==end) {
                if (!grounded || !hovering || !soaring || !banking || !released || !fast || !landed || !doubled || AstralWings.isEquipped(p)
                        || p.getAbilities().mayfly || !p.onGround() || frames<120) throw new AssertionError("Incomplete flight sequence");
                finish(mc,null);
                return;
            }
            if (tick>421 && p.onGround()) o.keyShift.setDown(false);
            if (tick>=184 && tick<202) p.setYRot(p.getYRot()+5.6F);
            if (tick>221 && tick<236) p.setXRot((tick-221)*1.35F);
            if (tick>=236 && tick<=250) p.setXRot((250-tick)*1.35F);
            var open=AstralWingLayer.cameraOpen(p,1);
            var boost=AstralFlightVisuals.poseProgress(p,1);
            var angle=AstralFlightVisuals.pitchDegrees(p,1);
            var roll=AstralFlightVisuals.rollDegrees(p,1);
            var sample=AstralFlightVisuals.sample(p,1);
            grounded|=tick>50 && tick<80 && p.onGround() && open<.05 && p.getItemBySlot(EquipmentSlot.FEET).is(Items.DIAMOND_BOOTS);
            hovering|=tick>115 && tick<150 && p.getAbilities().flying && open>.99 && boost==0 && angle==0;
            soaring|=tick>155 && tick<212 && boost>.99 && angle< -30 && angle> -78;
            banking|=tick>184 && tick<211 && Math.abs(roll)>3;
            released|=tick>225 && tick<240 && boost<.01 && open>.99;
            doubled|=tick>80 && tick<100 && p.getAbilities().flying && !p.onGround();
            fast|=tick>275 && tick<298 && boost>.99 && !o.keySprint.isDown() && p.getAbilities().getFlyingSpeed()>.09F;
            landed|=tick>445 && tick<480 && grounded && hovering && p.onGround() && !p.getAbilities().flying
                    && open<.01 && AstralWings.isEquipped(p);
            csv.append(tick+","+frames+","+p.getY()+","+p.onGround()+","+p.getAbilities().flying+","
                    +open+","+boost+","+angle+","+roll+","+sample.clock()+","+sample.glide()+","+sample.bank()+","
                    +sample.yaw()+","+sample.climb()+","+sample.speed()+","+sample.push()+","+sample.brake()+","
                    +sample.heave()+","+p.getYRot()+","+p.yBodyRot+","+ (p.getX()-p.xo)+","+(p.getY()-p.yo)+","+(p.getZ()-p.zo)
                    +","+p.getXRot()+","+(p.getYRot()-p.yRotO)+","+AstralFlightVisuals.isBoosting(p)
                    +","+sample.phase()+","+sample.lateral()+","+sample.contact()+"\n");
        } catch (Throwable error) { finish(mc,error); }
    }

    // The second take uses only normal key bindings, view rotation and the speed packet.
    private void maneuvers(Minecraft mc) {
        var p=mc.player;
        var o=mc.options;
        switch (tick) {
            case 488,492 -> o.keyJump.setDown(true);
            case 489,521 -> o.keyJump.setDown(false);
            case 501,668 -> o.keyUp.setDown(true);
            case 540,617,669 -> o.keySprint.setDown(true);
            case 560,690 -> o.keyShift.setDown(true);
            case 574,702 -> o.keyShift.setDown(false);
            case 580,708 -> o.keyJump.setDown(true);
            case 594,720 -> o.keyJump.setDown(false);
            case 609 -> {o.keySprint.setDown(false); o.keyUp.setDown(false);}
            case 616 -> o.keyUp.setDown(true);
            case 643,742 -> {o.keySprint.setDown(false); o.keyUp.setDown(false);}
            case 749 -> AstralFlightNetwork.requestSpeedCycle();
            case 755 -> o.keyRight.setDown(true);
            case 775 -> {o.keyRight.setDown(false); o.keyDown.setDown(true);}
            case 799 -> {o.keyDown.setDown(false); o.keyLeft.setDown(true);}
            case 817 -> {o.keyLeft.setDown(false); AstralFlightNetwork.requestSpeedReset();}
            case 883 -> o.keyShift.setDown(true);
            case 927 -> o.keyShift.setDown(false);
        }
        if (tick>=542 && tick<606)
            p.setYRot(p.getYRot()+(float)(4.4*Math.sin(2*Math.PI*(tick-542)/64.)));
        if (tick>=555 && tick<605)
            p.setXRot((float)(14*Math.sin(2*Math.PI*(tick-555)/50.)));
        if (tick==605) p.setXRot(0);
        if (tick>=679 && tick<701) p.setYRot(p.getYRot()-6.8F);
        if (tick>=701 && tick<726) p.setYRot(p.getYRot()+6.8F);
        if (tick==530 && !p.getAbilities().flying) throw new AssertionError("Second takeoff failed");
    }

    // Continue the same flight after the stationary landing. Check the
    // transition into walking, a sudden heading change and a banked descent.
    private void approach(Minecraft mc) {
        var p=mc.player;
        var o=mc.options;
        switch(tick) {
            case 942,1016,1111 -> o.keyUp.setDown(true);
            case 959 -> o.keyUp.setDown(false);
            case 969,973 -> o.keyJump.setDown(true);
            case 970,1002 -> o.keyJump.setDown(false);
            case 1005,1010 -> AstralFlightNetwork.requestSpeedCycle();
            case 1042 -> p.setYRot(p.getYRot()+146F);
            case 1096 -> { o.keyUp.setDown(false); AstralFlightNetwork.requestSpeedReset(); }
            case 1112 -> o.keySprint.setDown(true);
            case 1124 -> o.keyShift.setDown(true);
            case 1157 -> { o.keySprint.setDown(false); o.keyUp.setDown(false); }
            case 1180 -> o.keyShift.setDown(false);
        }
        if (tick>=1076 && tick<1092) p.setYRot(p.getYRot()-9F);
        if (tick>=1133 && tick<1155) p.setYRot(p.getYRot()+5.6F);
        if (tick==1030 && (!p.getAbilities().flying || p.getAbilities().getFlyingSpeed()<.19F))
            throw new AssertionError("Fast approach setup failed");
        if (tick==1198 && (!p.onGround() || p.getAbilities().flying || !AstralWings.isEquipped(p)))
            throw new AssertionError("Final landing failed");
    }

    // A continuous high-altitude camera pass. All player inputs go through
    // vanilla movement and the ordinary wing speed request.
    private void orbit(Minecraft mc) {
        var o=mc.options;
        var p=mc.player;
        switch(tick) {
            case 1208,1212,1380 -> o.keyJump.setDown(true);
            case 1209,1277,1395 -> o.keyJump.setDown(false);
            case 1219 -> AstralFlightNetwork.requestSpeedCycle();
            case 1267 -> AstralFlightNetwork.requestSpeedReset();
            case 1330 -> o.keyUp.setDown(true);
            case 1346 -> o.keySprint.setDown(true);
            case 1420 -> {o.keyUp.setDown(false);o.keySprint.setDown(false);}
            case 1462 -> o.keyShift.setDown(true);
            case 1645 -> o.keyShift.setDown(false);
        }
        if (tick>=1370 && tick<1418) p.setYRot(p.getYRot()+(float)(2.4*Math.sin(Math.PI*(tick-1370)/48.)));
        if (tick==1350 && !p.getAbilities().flying) throw new AssertionError("Orbit takeoff failed");
    }

    private static double ramp(double u) {
        u=Math.clamp(u,0.,1.);
        return u*u*(3.-2.*u);
    }

    private void render(TickEvent.RenderTickEvent event) {
        if (finished || stage!=4 || tick<10) return;
        var mc=Minecraft.getInstance();
        if (mc.level==null || mc.player==null || mc.screen!=null) return;
        if (event.phase==TickEvent.Phase.START) {
            var actor=mc.player;
            float f=event.renderTickTime;
            var m=AstralFlightVisuals.sample(actor,f);
            float body=net.minecraft.util.Mth.rotLerp(f,actor.yBodyRotO,actor.yBodyRot);
            rendered.append(tick+","+f+","+body+","+m.yaw()+","+(body+m.yaw())+","+actor.getYRot()+","
                    +m.pitch()+","+m.roll()+","+m.glide()+","+m.open()+","+m.boost()+","+m.brake()+","+m.push()+","+m.heave()+"\n");
            // Extra inspection shot only. The stand is never added to either world.
            if ((tick>=316 && tick<416) || extended && (tick>=480 && tick<660 || tick>=826 && tick<906) || orbit && tick>=1228 && tick<1554) {
                var p=mc.player;
                if (sideCamera==null) sideCamera=new ArmorStand(mc.level,0,0,0);
                double t=tick+event.renderTickTime;
                double u=Math.clamp(Math.min((t-316)/47.,(416-t)/30.),0.,1.);
                double turn=u*u*(3-2*u);
                double yaw=p.getYRot()+119*turn;
                double reach=1.46+2.25*Math.sin(Math.PI*turn)+.42*turn;
                double lift=1.79;
                if (t>=480 && t<660) {
                    double weight=ramp((t-480)/42)*ramp((660-t)/44);
                    yaw=p.yRotO+(p.getYRot()-p.yRotO)*event.renderTickTime+
                            weight*(67+27*Math.cos((t-506)*Math.PI/75));
                    reach=1.6+weight*(1.18+.65*Math.sin((t-490)*Math.PI/61));
                    lift+=weight*.18;
                } else if (t>=1228) {
                    double a=ramp((t-1228)/52), b=ramp((t-1280)/106);
                    double c=ramp((t-1373)/86), d=ramp((t-1445)/109);
                    yaw=p.yRotO+(p.getYRot()-p.yRotO)*event.renderTickTime+
                            18*a-118*b-82*c-178*d;
                    reach=1.58-.54*a+1.20*Math.sin(Math.PI*b)-2.21*ramp((t-1340)/56)
                            +1.32*ramp((t-1412)/42)+1.43*d+1.42*Math.sin(Math.PI*d);
                    lift=1.85+.26*a-.68*b+.08*c+.34*d;
                } else if (t>=826) {
                    double weight=ramp((t-826)/23)*ramp((906-t)/28);
                    yaw+=weight*(-33+49*ramp((t-835)/47));
                    reach=1.35-3.67*weight;
                    lift-=.38*weight;
                }
                var target=p.getPosition(event.renderTickTime);
                if (t>=1228) {
                    double drift=.91*ramp((t-1330)/44)*ramp((t-1448)/45);
                    double heading=Math.toRadians(p.yRotO+(p.getYRot()-p.yRotO)*event.renderTickTime);
                    target=target.add(Math.sin(heading)*drift,0,-Math.cos(heading)*drift);
                }
                sideCamera.moveTo(target.x+Math.sin(Math.toRadians(yaw))*reach,
                        target.y+lift-sideCamera.getEyeHeight(),target.z-Math.cos(Math.toRadians(yaw))*reach,
                        (float)yaw,0F);
                // A living entity's camera direction interpolates the head independently.
                sideCamera.yHeadRotO=sideCamera.yHeadRot=(float)yaw;
                mc.setCameraEntity(sideCamera);
            }
            return;
        }
        if (sideCamera!=null && mc.getCameraEntity()==sideCamera) mc.setCameraEntity(mc.player);
        if (tick==last) return;
        last=tick;
        try {
            if (frameError!=null) throw new IllegalStateException("PNG capture failed",frameError);
            Path path=root.resolve("take/%04d.png".formatted(tick));
            var image=Screenshot.takeScreenshot(mc.getMainRenderTarget());
            png.execute(()->{
                try (image) { image.writeToFile(path); }
                catch (Throwable e) { frameError=e; }
            });
            frames++;
        } catch (Throwable error) { finish(mc,error); }
    }

    private void finish(Minecraft mc,Throwable error) {
        finished=true;
        if (error!=null) error.printStackTrace();
        try {
            png.shutdown();
            if (!png.awaitTermination(60,TimeUnit.SECONDS) || frameError!=null)
                throw new IllegalStateException("PNG queue failed",frameError);
            if (root==null) return;
            Files.writeString(root.resolve("rendered.csv"),rendered);
            Files.writeString(root.resolve("flight.csv"),csv);
            Files.writeString(root.resolve("flight.json"),"{\"status\":\""+(error==null?"PASS":"FAIL")+
                    "\",\"stage\":"+stage+",\"tick\":"+tick+",\"frames\":"+frames+",\"ground\":"+grounded+
                    ",\"hover\":"+hovering+",\"forward\":"+soaring+",\"turn\":"+banking+",\"release\":"+released+
                    ",\"doubleJump\":"+doubled+",\"autoBoost\":"+fast+",\"landing\":"+landed+"}");
        } catch (Exception e) { throw new IllegalStateException(e); }
        finally { mc.stop(); }
    }
}
