package com.gtl.enhancedcore.audit;

import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.machine.MachineDefinition;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.common.data.GTMachines;
import com.gregtechceu.gtceu.common.machine.multiblock.part.FluidHatchPartMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.ItemBusPartMachine;
import com.gtl.enhancedcore.common.machine.GTLEnhancedcoreMachines;
import com.gtl.enhancedcore.common.machine.InfinitySingularityCompressorMachine;
import com.gtl.enhancedcore.common.structure.DraconicVolumes;
import com.gtl.enhancedcore.common.structure.ImpulseShell;
import com.gtl.enhancedcore.common.structure.StructureData;
import com.lowdragmc.lowdraglib.side.fluid.FluidStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.*;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;
import org.gtlcore.gtlcore.api.pattern.AdvancedBlockPattern;
import org.gtlcore.gtlcore.common.data.GTLMachines;
import org.gtlcore.gtlcore.common.item.UltimateTerminalBehavior;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.CompletableFuture;

/** Exercises real, unmodified production recipe ticks and real ports in a disposable integrated world. */
@Mod("enhancedcore_audit")
public final class ImpulseRuntimeChecks {
    private static final int DURATION = 24_000;
    private static final long EUT = GTValues.V[GTValues.UIV] * 2650L;
    private static final long IDLE = InfinitySingularityCompressorMachine.IDLE;
    private static final BlockPos ITEM = new BlockPos(0,64,-83), FLUID = new BlockPos(320,64,83);
    private static final String WORLD = "impulse-runtime";
    private final List<Press> presses = new ArrayList<>();
    private volatile boolean complete, failed;
    private final ModelReadiness model = new ModelReadiness("infinity_singularity_compressor");
    private int stage;
    private Path directory;
    private CompletableFuture<Void> build;
    private final Set<String> screenshots = new HashSet<>();

    public ImpulseRuntimeChecks() {
        MinecraftForge.EVENT_BUS.addListener(this::client);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.LOWEST, this::server);
    }

    private void client(TickEvent.ClientTickEvent e) {
        if (e.phase != TickEvent.Phase.END || stage < 0 || !Boolean.getBoolean("gtl.impulse.runtime")) return;
        var mc = Minecraft.getInstance();
        try {
            if (stage == 0) {
                if (mc.getOverlay() != null || mc.screen == null) return;
                directory = mc.gameDirectory.toPath().toAbsolutePath().normalize();
                require(directory.startsWith(Path.of("C:/IDEA/GTL-Enhancedcore/_work/impulse2-20261213"))
                        && Files.isRegularFile(directory.resolve("impulse.marker")), "Isolated instance only");
                require(!Files.exists(directory.resolve("saves").resolve(WORLD)), "Fresh world required");
                require(mc.options.getSoundSourceVolume(net.minecraft.sounds.SoundSource.MASTER) == 0, "Muted client required");
                stage = 1;
                mc.createWorldOpenFlows().createFreshLevel(WORLD, new LevelSettings(WORLD, GameType.CREATIVE, false,
                                Difficulty.PEACEFUL, true, new GameRules(), WorldDataConfiguration.DEFAULT),
                        new WorldOptions(1213L, false, false),
                        r -> r.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions());
                return;
            }
            if (mc.player == null || mc.getOverlay() != null) return;
            if (stage == 1) {
                model.prefetch(GTLEnhancedcoreMachines.getInfinitySingularityCompressor().getId());
                if (!model.uploaded()) return;
                require(ImpulseShell.clientReady(), "Model did not load");
                stage = 2;
                mc.options.hideGui = true;
                var id = mc.player.getUUID();
                var server = mc.getSingleplayerServer();
                build = CompletableFuture.runAsync(() -> setup(server.getPlayerList().getPlayer(id)), server);
                return;
            }
            if (!build.isDone()) return;
            build.join();
            if (!model.submitted()) return;
            var level = mc.level;
            if (MetaMachine.getMachine(level, ITEM) instanceof InfinitySingularityCompressorMachine m
                    && m.isFormed() && DraconicVolumes.of(level).presses().length > 0) {
                long elapsed = m.pressStart() == IDLE ? -1 : level.getGameTime() - m.pressStart();
                if (elapsed >= 60 && elapsed < 100) shot(mc, "08-live-item-first-press", elapsed);
                if (elapsed >= 195 && elapsed < 222) shot(mc, "09-live-item-final-press", elapsed);
                if (elapsed >= 300 && elapsed < 360) shot(mc, "10-live-item-recovery", elapsed);
                if (elapsed >= 700 && elapsed < 950) shot(mc, "11-live-item-next-cycle", elapsed);
            }
            if (complete && !failed) {
                Files.writeString(directory.resolve("impulse.json"), "{\"status\":\"PASS\",\"scope\":\"two full production recipes\"}");
                stage = -1;
                mc.stop();
            } else if (failed) throw new AssertionError("See server observations");
        } catch (Throwable failure) {
            failure.printStackTrace();
            stage = -1;
            mc.stop();
        }
    }

    private void shot(Minecraft mc, String name, long elapsed) throws java.io.IOException {
        if (!screenshots.add(name)) return;
        try (var image = Screenshot.takeScreenshot(mc.getMainRenderTarget())) { image.writeToFile(directory.resolve(name + ".png")); }
        log("screenshot=%s clientElapsed=%d eye=%s", name, elapsed, mc.gameRenderer.getMainCamera().getPosition());
    }

    private void setup(ServerPlayer p) {
        var level = p.serverLevel();
        level.setDayTime(4000);
        level.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false, level.getServer());
        p.getAbilities().flying = true;
        p.onUpdateAbilities();
        p.connection.teleport(.5,84,-54,0,0);
        presses.add(make(p, ITEM, Direction.NORTH, false, false));
        presses.add(make(p, FLUID, Direction.SOUTH, true, true));
        log("begin two production recipes at gameTime=%d EUt=%d", level.getGameTime(), EUT);
    }

    private Press make(ServerPlayer p, BlockPos origin, Direction front, boolean mirror, boolean fluid) {
        var level = p.serverLevel();
        var center = origin.above(16).relative(front.getOpposite(), 83);
        var chunk = new ChunkPos(center);
        for (int x=chunk.x-9;x<=chunk.x+9;x++) for (int z=chunk.z-9;z<=chunk.z+9;z++) level.setChunkForced(x,z,true);
        var def = GTLEnhancedcoreMachines.getInfinitySingularityCompressor();
        level.setBlockAndUpdate(origin,def.defaultBlockState());
        var m = (InfinitySingularityCompressorMachine) MetaMachine.getMachine(level,origin);
        m.setFrontFacing(front);
        m.setFlipped(mirror);
        AdvancedBlockPattern.getAdvancedBlockPattern(m.getPattern()).autoBuild(p,m.getMultiblockState(),
                new UltimateTerminalBehavior.AutoBuildSetting());
        require(m.getFrontFacing()==front && m.isFlipped()==mirror,"Auto-build changed orientation " + front + " " + mirror);
        var placement = ImpulseShell.placement(m);
        require(placement.origin().equals(center),"Work center " + placement.origin());
        var ports = new ArrayList<BlockPos>();
        int[] slice={282};
        try(var in = StructureData.class.getResourceAsStream("/data/gtl_enhancedcore/structures/hollow/qdys.pattern.gz")) {
            StructureData.read(in).forEachAisle(rows -> {
                for(int y=0;y<rows.length;y++) for(int x=0;x<rows[y].length();x++) if(rows[y].charAt(x)=='X') {
                    ports.add(BlockPos.of(placement.pos(141-x,y-30,slice[0]-141)));
                }
                slice[0]--;
            });
        } catch(Exception ex) {throw new IllegalStateException(ex);}
        require(ports.size()==8,"Eight ports");
        MachineDefinition input = fluid ? highest(GTLMachines.HUGE_FLUID_IMPORT_HATCH) : highest(GTMachines.ITEM_IMPORT_BUS);
        var output = highest(GTMachines.ITEM_EXPORT_BUS);
        var energy = highest(GTLMachines.LASER_INPUT_HATCH_16384);
        part(level,ports.get(0),GTLMachines.AUTO_CONFIGURATION_MAINTENANCE_HATCH,front);
        part(level,ports.get(1),energy,front);
        part(level,ports.get(2),input,front);
        part(level,ports.get(3),output,front);
        var lock = m.getPatternLock();
        lock.lock();
        try {
            require(m.checkPattern(),"Full structure " + front + " mirror="+ mirror + " error="+m.getMultiblockState().error);
            if (m.isFormed()) m.onStructureInvalid();
            m.onStructureFormed();
        } finally {lock.unlock();}
        DraconicVolumes.of(level).update();
        require(m.isFormed() && m.getParts().size()>=4,"Attached real ports, parts="+m.getParts().size());
        log("formed %s facing=%s mirror=%s controller=%s center=%s ports=%s parts=%d capacity=%d input=%s output=%s power=%s",fluid?"fluid":"item",front,mirror,origin,center,ports,m.getParts().size(),m.getEnergyContainer().getEnergyCapacity(),input.getId(),output.getId(),energy.getId());
        var source = MetaMachine.getMachine(level,ports.get(2));
        var out = ((ItemBusPartMachine)MetaMachine.getMachine(level,ports.get(3))).getInventory();
        if (fluid) {
            var f = ForgeRegistries.FLUIDS.getValue(new ResourceLocation("gtceu:nitrogen"));
            require(((FluidHatchPartMachine)source).tank.fill(FluidStack.create(f,1_000_000_000L),false)==1_000_000_000L,"Real fluid fill");
        } else {
            var items=((ItemBusPartMachine)source).getInventory();
            int count=10_000;
            for(int i=0;i<items.getSlots() && count>0;i++) {
                int n=Math.min(64,count);
                items.setStackInSlot(i,new ItemStack(Items.COMMAND_BLOCK,n));
                count-=n;
            }
            require(count==0,"Real item bus capacity");
            for(int i=0;i<out.getSlots();i++) out.setStackInSlot(i,new ItemStack(Items.COBBLESTONE,64));
        }
        return new Press(m, source, out, fluid);
    }

    private static void part(net.minecraft.server.level.ServerLevel level,BlockPos pos,MachineDefinition def,Direction front) {
        level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
        level.setBlockAndUpdate(pos,def.defaultBlockState());
        MetaMachine.getMachine(level,pos).setFrontFacing(front);
    }
    private static MachineDefinition highest(MachineDefinition[] variants) {
        for(int i=variants.length-1;i>=0;i--) if(variants[i]!=null) return variants[i];
        throw new AssertionError("No registered part");
    }

    private void server(TickEvent.LevelTickEvent e) {
        if (e.phase!=TickEvent.Phase.END || presses.size()!=2 || complete || failed || e.level != presses.getFirst().m.getLevel()) return;
        try {
            for (var press:presses) press.tick(e.level.getGameTime());
            complete=presses.stream().allMatch(p->p.done);
        } catch (Throwable failure) {failure.printStackTrace(); failed=true;}
    }

    private static final class Press {
        final InfinitySingularityCompressorMachine m;
        final MetaMachine source;
        final com.gregtechceu.gtceu.api.machine.trait.NotifiableItemStackHandler out;
        final boolean fluid;
        final String id;
        int age, previous, pause, cutoff, paidTicks, clockSamples;
        long paid, lastSupply, started=-1;
        boolean done;

        Press(InfinitySingularityCompressorMachine machine, MetaMachine source,
                com.gregtechceu.gtceu.api.machine.trait.NotifiableItemStackHandler out, boolean fluid) {
            this.m=machine; this.source=source; this.out=out; this.fluid=fluid; id=fluid?"gtceu:nitrogen":"minecraft:command_block";
        }

        long remaining() {
            if (fluid) {
                var tank=((FluidHatchPartMachine) source).tank;
                long amount=0;
                for(int i=0;i<tank.getTanks();i++) amount+=tank.getFluidInTank(i).getAmount();
                return amount;
            }
            var items=((ItemBusPartMachine)source).getInventory();
            long amount=0;
            for(int i=0;i<items.getSlots();i++) amount+=items.getStackInSlot(i).getCount();
            return amount;
        }

        void tick(long time) {
            if (done) return;
            ++age;
            var logic=m.getRecipeLogic();
            var power=m.getEnergyContainer();
            int progress=logic.getProgress();
            long stored=power.getEnergyStored();
            long debit=lastSupply-stored;
            require(debit>=0,"Unexpected energy insertion " + id + ": " + debit);
            if (debit>0) { paid+=debit; paidTicks++; }
            if (m.pressStart()!=IDLE) {
                require(time-m.pressStart()==progress, "Server clock not derived from recipe progress " + id);
                clockSamples++;
            }
            if (age==1 || age%1200==0) log("%s age=%d tick=%d state=%s progress=%d/%d energy=%d paid=%d input=%d formed=%s",id,age,time,logic.getStatus(),progress,logic.getDuration(),stored,paid,remaining(),m.isFormed());
            if (!fluid && age<81) {
                require(progress==0 && remaining()==10_000 && paid==0 && m.pressStart()==IDLE,"Blocked output admitted input");
                if(age==80) {
                    for(int i=0;i<out.getSlots();i++) out.setStackInSlot(i,ItemStack.EMPTY);
                    log("%s output admission blocked for 80 real ticks; cleared",id);
                }
            }
            if (progress>0 && started<0) {
                started=time;
                require(logic.getDuration()==DURATION,"Real duration " + logic.getDuration());
                require(remaining()==0,"Input was not fully consumed " + id + " remains="+remaining());
                log("%s started tick=%d progress=%d recipe=%s",id,time,progress,logic.getLastRecipe().id);
            }
            if (!fluid && (pause>0 || progress>=480 && pause==0)) {
                if(pause==0) {m.setWorkingEnabled(false);pause=1;log("%s paused at %d",id,progress);}
                else if(pause<41) {
                    require(progress==previous && debit==0 && m.pressStart()==IDLE,"Disabled machine advanced/debited");
                    if(++pause==41) {m.setWorkingEnabled(true);log("%s resumed at %d after 40 ticks",id,progress);}
                }
            }
            if (!fluid && cutoff==0 && progress>=850) {
                cutoff=1;
                power.removeEnergy(stored);
                log("%s discharged actual energy hatch at %d (fixture removal excluded)",id,progress);
            } else if(cutoff>0 && cutoff<41) {
                require(progress==previous && debit==0 && m.pressStart()==IDLE,"Unpowered machine advanced/debited");
                if(++cutoff==41) log("%s power restored at %d after 40 ticks",id,progress);
            }
            if (started>=0 && !out.isEmpty()) {
                var stack=out.getStackInSlot(0);
                var key=ForgeRegistries.ITEMS.getKey(stack.getItem());
                var tag=stack.getTag();
                require(stack.getCount()==1 && key.toString().equals("expatternprovider:infinity_cell")
                        && tag!=null && id.equals(tag.getCompound("record").getString("id"))
                        && (fluid?"ae2:f":"ae2:i").equals(tag.getCompound("record").getString("#c")),"Wrong output " + stack + " " + tag);
                for(int i=1;i<out.getSlots();i++) require(out.getStackInSlot(i).isEmpty(),"Extra output");
                require(paidTicks==DURATION && paid==EUT*DURATION && previous>=DURATION-1,
                        "Finish accounting " + id+" paidTicks="+paidTicks+" paid="+paid+" previous="+previous);
                log("%s FINISHED start=%d finish=%d paidTicks=%d paid=%d clockSamples=%d remaining=%d output=%s %s",id,started,time,paidTicks,paid,clockSamples,remaining(),key,tag);
                done=true;
                return;
            }
            require(age<30_000,"Recipe did not finish " + id);
            if (cutoff==0 || cutoff>=41) {
                require(power.getEnergyCapacity()>=EUT,"Real energy capacity too small " + power.getEnergyCapacity());
                power.addEnergy(power.getEnergyCanBeInserted());
            }
            lastSupply=power.getEnergyStored();
            previous=progress;
        }
    }

    private static void require(boolean ok,String text) {if(!ok) throw new AssertionError(text);}
    private static void log(String text,Object... values) {System.out.println("IMPULSE-RUNTIME " + String.format(Locale.ROOT,text,values));}
}
