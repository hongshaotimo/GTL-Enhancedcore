package com.gtl.enhancedcore.audit;

import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine;
import com.gtl.enhancedcore.client.renderer.AggregationRenderer;
import com.gtl.enhancedcore.client.renderer.MachineShaders;
import com.gtl.enhancedcore.client.renderer.StellarVortexRenderer;
import com.gtl.enhancedcore.common.structure.DraconicVolumes;
import net.irisshaders.iris.Iris;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.core.BlockPos;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.fml.common.Mod;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.CompletableFuture;

/** Reads a private copy only. No placement, formation, world generation commands or forced tickets. */
@Mod("enhancedcore_audit")
public final class AggregationReloadChecks {
    private final BlockPos controller = new BlockPos(Integer.getInteger("loom.x"),Integer.getInteger("loom.y"),Integer.getInteger("loom.z"));
    private int ticks = -1;
    private CompletableFuture<Void> move;
    public AggregationReloadChecks() { MinecraftForge.EVENT_BUS.addListener(this::tick); }
    private void tick(TickEvent.ClientTickEvent event) {
        if (!Boolean.getBoolean("loom.replay") || ticks == -2 || event.phase!=TickEvent.Phase.END) return;
        var mc=Minecraft.getInstance();
        var dir=mc.gameDirectory.toPath().toAbsolutePath().normalize();
        try {
            if (!dir.startsWith(Path.of("C:/IDEA/GTL-Enhancedcore/_work/loom-reload-20261212")) || !Files.isRegularFile(dir.resolve("replay.marker"))) throw new AssertionError("isolated copy required");
            if (mc.getOverlay()!=null) return;
            if (ticks==-1) {
                if (mc.screen==null) return;
                ticks=0;
                mc.createWorldOpenFlows().loadLevel(mc.screen,"loom-copy");
                return;
            }
            if (mc.player==null || mc.level==null || mc.getSingleplayerServer()==null) return;
            if (move!=null) { if(!move.isDone()) return; move.join(); move=null; }
            if (++ticks==1) {mc.setScreen(null);mc.options.hideGui=true;}
            if(ticks==40 || ticks==100 || ticks==155 || ticks==230 || ticks==320 || ticks==395 || ticks==475) {
                var m=(WorkableMultiblockMachine)MetaMachine.getMachine(mc.level,controller);
                var v=DraconicVolumes.of(mc.level);
                var shader=field(AggregationRenderer.class,"shader",null);
                var looms=v.looms();
                boolean tracked=java.util.Arrays.stream(looms).anyMatch(shell -> shell.machine == m);
                var stationShader=field(StellarVortexRenderer.class,"shader",null);
                if (shader==null || stationShader==null || shader==stationShader)
                    throw new AssertionError("Missing independent loom or station shader");
                if ((ticks==155 || ticks==230 || ticks==395 || ticks==475)
                        && (m==null || !m.isFormed() || !m.getRecipeLogic().isWorking() || !tracked || looms.length==0))
                    throw new AssertionError("Running loom not tracked at tick "+ticks);
                if (ticks==155 && !MachineShaders.shaderPack() || ticks==230 && MachineShaders.shaderPack())
                    throw new AssertionError("Shader pack stage mismatch");
                System.out.println("LOOM tick="+ticks+" machine="+(m!=null)+" formed="+(m!=null&&m.isFormed())+" working="+(m!=null&&m.getRecipeLogic().isWorking())+" tracked="+tracked+" volumes="+looms.length+" shader="+(shader!=null)+" stationShader="+(stationShader!=null)+" pack="+MachineShaders.shaderPack()+" shadow="+MachineShaders.shadow()+" pos="+mc.gameRenderer.getMainCamera().getPosition()+" screen="+mc.screen);
                try(var image=Screenshot.takeScreenshot(mc.getMainRenderTarget())) {image.writeToFile(dir.resolve("view-"+ticks+".png"));}
            }
            if (ticks==105 || ticks==235 || ticks==325 || ticks==400) {
                var server=mc.getSingleplayerServer();var id=mc.player.getUUID();int t=ticks;
                move=CompletableFuture.runAsync(()->{
                    var player=server.getPlayerList().getPlayer(id);
                    var m=(WorkableMultiblockMachine)MetaMachine.getMachine(server.overworld(),controller);
                    System.out.println("LOOM server formed="+(m!=null&&m.isFormed())+" working="+(m!=null&&m.getRecipeLogic().isWorking())+" status="+(m==null?null:m.getMultiblockState().error));
                    if(t==235) player.connection.teleport(522,53,-609,0,0);
                    else if(t==400) player.connection.teleport(controller.getX()+.5,controller.getY(),controller.getZ()-10,0,6);
                    else player.connection.teleport(controller.getX()+18,controller.getY()-76,controller.getZ()-119,6.8F,-8);
                },server);
            }
            if(ticks==160 && MachineShaders.shaderPack()) {
                var config=Iris.getIrisConfig();config.setShadersEnabled(false);config.save();Iris.reload();
            }
            if(ticks==480) {
                Files.writeString(dir.resolve("replay.json"),"{\"status\":\"PASS\",\"scope\":\"independent shaders, active loom, pack switch, chunk return\"}");ticks=-2;mc.stop();
            }
        }catch(Throwable t){t.printStackTrace();ticks=-2;mc.stop();}
    }
    private static Object field(Class<?> type,String name,Object obj) throws Exception {
        var f=type.getDeclaredField(name);f.setAccessible(true);return f.get(obj);
    }
}
