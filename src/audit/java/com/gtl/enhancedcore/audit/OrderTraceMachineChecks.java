package com.gtl.enhancedcore.audit;

import static com.gtl.enhancedcore.audit.OrderTraceChecks.*;

import appeng.api.crafting.PatternDetailsHelper;
import appeng.api.networking.crafting.*;
import appeng.api.networking.security.IActionSource;
import appeng.api.stacks.*;
import appeng.core.definitions.AEBlocks;
import appeng.me.cluster.implementations.CraftingCPUCluster;
import appeng.menu.MenuOpener;
import appeng.menu.locator.MenuLocators;
import appeng.menu.me.crafting.CraftingStatusMenu;
import com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability;
import com.gregtechceu.gtceu.api.machine.*;
import com.gregtechceu.gtceu.api.machine.feature.IMachineLife;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableElectricMultiblockMachine;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.api.recipe.RecipeHelper;
import com.gregtechceu.gtceu.api.registry.GTRegistries;
import com.gtl.enhancedcore.common.performance.PatternBufferAccess;
import com.gtl.enhancedcore.common.recipe.iv.*;
import com.gtl.enhancedcore.common.ordertrace.TraceView;
import com.gtl.enhancedcore.GTLEnhancedcore;
import com.lowdragmc.lowdraglib.gui.modular.ModularUIContainer;
import java.util.*;
import java.util.concurrent.Future;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.*;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.*;
import net.minecraftforge.registries.ForgeRegistries;
import org.gtlcore.gtlcore.common.machine.multiblock.part.ae.MEPatternBufferPartMachine;

/** Full, registered structures on the dedicated scratch world. No recipe or structure overrides. */
final class OrderTraceMachineChecks {
    static final WorkableElectricMultiblockMachine[] machines = new WorkableElectricMultiblockMachine[2];
    static final MEPatternBufferPartMachine[] buffers = new MEPatternBufferPartMachine[2];
    static final int SLOT = 186;
    static final boolean REJECT = RUN.contains("reject");
    static final boolean FIXED = RUN.contains("fixed");
    static final boolean ONE = REJECT || FIXED;
    static AEKey byproduct;
    static ItemStack catalyst;
    static final List<AEKey> outputs = new ArrayList<>();
    static final List<ItemStack> patterns = new ArrayList<>();
    static final List<Long> amounts = new ArrayList<>();
    static ICraftingCPU classic;
    static int since;
    static volatile int stage;
    static volatile BlockPos first, source;
    static volatile UUID blockedOrder;
    static UUID persisted;
    static void reload(ServerPlayer player) {
        var level=player.serverLevel();
        if(ticks==1) player.teleportTo(level,8.5,64,12.5,Set.of(),180,18);
        if(ticks<110 || stage>0) return;
        first=new BlockPos(160,82,17);source=first.east(2);
        var be=level.getBlockEntity(POS.south());
        if(!(be instanceof appeng.api.parts.IPartHost host)) return;
        terminal=(appeng.parts.reporting.ItemTerminalPart) host.getPart(net.minecraft.core.Direction.SOUTH);
        if(terminal==null || terminal.getGridNode()==null || !terminal.getGridNode().isActive()) return;
        var b=(MEPatternBufferPartMachine)MetaMachine.getMachine(level,source);
        if (b==null || b.getGrid()==null || !b.getMainNode().isActive()) return;
        var jobs=IvBuffers.jobs(b);
        var cpus=b.getGrid().getCraftingService().getCpus();
        record("reload "+jobs.size()+" jobs, "+cpus.stream().filter(c->c.isBusy()).count()+" busy CPUs");
        for(var j:jobs) record("reload task "+j.id+" slot="+(j.slot+1)+" operations="+j.save().getCompound("orderTrace").getLong("operations"));
        var old=jobs.stream().filter(j->j.id.equals(persisted)).findFirst().orElseThrow();
        require(old.slot==SLOT && old.trace!=null && old.save().getCompound("orderTrace").getUUID("order").equals(blockedOrder),"durable join");
        require(MenuOpener.open(CraftingStatusMenu.TYPE,player,MenuLocators.forPart(terminal)),"reload menu");
        stage=1;
    }
    static Block block(String id) { return Objects.requireNonNull(ForgeRegistries.BLOCKS.getValue(new ResourceLocation(id))); }
    static void cable(ServerLevel level, BlockPos pos) {
        if (level.getBlockState(pos).is(AEBlocks.CREATIVE_ENERGY_CELL.block())) return;
        require(level.isEmptyBlock(pos), "connection " + pos + " " + level.getBlockState(pos));
        level.setBlockAndUpdate(pos, AEBlocks.CREATIVE_ENERGY_CELL.block().defaultBlockState());
    }
    static void build(ServerPlayer player) {
        var level = player.serverLevel();
        for (int x = 0; x <= 14; x++) level.setChunkForced(x, 0, true);
        for (int x = 9; x <= 14; x++) for (int z = 1; z <= 4; z++) level.setChunkForced(x,z,true);
        level.setBlockAndUpdate(POS.above(), AEBlocks.CRAFTING_STORAGE_256K.block().defaultBlockState());
        for (int x = 9; x <= 212; x++) cable(level, new BlockPos(x,64,8));
        for (int i=0;i<2;i++) {
            var def=(MultiblockMachineDefinition)GTRegistries.MACHINES.get(GTLEnhancedcore.id("plasma_machine_tool"));
            var shape=def.getMatchingShapes().getFirst().getBlocks();
            var origin=new BlockPos(152+i*32,80,17);
            BlockPos ctrl=null;
            for(int x=0;x<shape.length;x++)for(int y=0;y<shape[x].length;y++)for(int z=0;z<shape[x][y].length;z++){
                var info=shape[x][y][z];
                if(info!=null&&info.getBlockState().is(def.getBlock()))ctrl=origin.offset(x,y,z);
            }
            require(ctrl!=null,"preview");
            int solids=0;
            for(int x=0;x<shape.length;x++)for(int y=0;y<shape[x].length;y++)for(int z=0;z<shape[x][y].length;z++){
                var info=shape[x][y][z]; var pos=origin.offset(x,y,z);
                if(info==null||info.getBlockState().isAir())continue;
                var state=info.getBlockState();
                if(pos.getZ()==ctrl.getZ()&&!pos.equals(ctrl)&&Math.abs(pos.getX()-ctrl.getX())<=3&&
                        Math.abs(pos.getY()-ctrl.getY())<=2) {
                    String part=pos.equals(ctrl.east(2))?"gtladditions:me_super_pattern_buffer":
                            pos.equals(ctrl.west())?(i == 1 && RUN.startsWith("fieldlongbatch")
                                    ? "gtceu:lv_energy_input_hatch" : "gtceu:iv_energy_input_hatch"):
                            pos.equals(ctrl.west(2))?"gtceu:auto_maintenance_hatch":
                            pos.equals(ctrl.below())?"gtceu:iv_parallel_hatch":"gtceu:robust_machine_casing";
                    state=block(part).defaultBlockState();
                }
                level.setBlock(pos,state,2|16);solids++;
                var machine=MetaMachine.getMachine(level,pos);
                if(machine instanceof IMachineLife life)life.onMachinePlaced(player,ItemStack.EMPTY);
                if(machine instanceof WorkableElectricMultiblockMachine host)machines[i]=host;
                if(machine instanceof MEPatternBufferPartMachine b){buffers[i]=b;b.getMainNode().setOwningPlayer(player);}
            }
            require(buffers[i]!=null && machines[i]!=null,"parts");
            var facing=machines[i].getFrontFacing();
            buffers[i].setFrontFacing(facing);
            var edge=buffers[i].getPos().relative(facing);
            for(int n=1;n<=6;n++) for(int dx=-6;dx<=6;dx++){
                var at=ctrl.relative(facing,n).east(dx).below();
                if(level.isEmptyBlock(at))level.setBlockAndUpdate(at,Blocks.POLISHED_ANDESITE.defaultBlockState());
            }
            for(int x=0;x<=6;x++)cable(level,edge.east(x));
            var vertical=edge.east(6);
            for(int y=64;y<vertical.getY();y++)cable(level,new BlockPos(vertical.getX(),y,vertical.getZ()));
            for(int z=9;z<vertical.getZ();z++)cable(level,new BlockPos(vertical.getX(),64,z));
            record("machine="+i+" blocks="+solids+" pos="+ctrl+" front="+facing+" source="+buffers[i].getPos()+" capacity="+PatternBufferAccess.usableSlots(buffers[i]));
        }
        first=machines[0].getPos();source=buffers[0].getPos();
    }
    static void set(int index, int slot, ItemStack item) {
        var b=buffers[index];
        b.getTerminalPatternInventory().setItemDirect(slot,item);
        ICraftingProvider.requestUpdate(b.getMainNode());
        record("registered slot "+(slot+1)+" published="+b.getAvailablePatterns().size()+" iv="+IvBuffers.isolated(b));
    }
    static void choose(ServerPlayer p) {
        var m=machines[0];var opts=new ArrayList<GTRecipe>();
        for(var type:m.getRecipeTypes())for(var rec:IvBuffers.recipes(p.serverLevel(),type)){
            var a=rec.inputs.get(ItemRecipeCapability.CAP);
            var b=rec.outputs.get(ItemRecipeCapability.CAP);
            if(a==null||a.size()!=(FIXED?2:1)||b==null||(REJECT?b.size()!=2:b.size()!=1)||rec.inputs.size()!=1||rec.outputs.size()!=1||
                    !rec.conditions.isEmpty()||!IvBuffers.supported(rec,m)||a.getFirst().chance<a.getFirst().maxChance||
                    b.getFirst().chance<b.getFirst().maxChance||rec.duration<60||RecipeHelper.getInputEUt(rec)<1||
                    RecipeHelper.getInputEUt(rec)>2048||rec.id.toString().length()>60)continue;
            if(REJECT && b.get(1).chance<b.get(1).maxChance)continue;
            if(FIXED && (!rec.id.getPath().startsWith("extruder/") || a.get(1).chance!=0))continue;
            var in=ItemRecipeCapability.CAP.of(a.getFirst().content);
            var out=ItemRecipeCapability.CAP.of(b.getFirst().content);
            if(in.getItems().length==0||out.getItems().length==0||in.getItems()[0].isEmpty()||out.getItems()[0].isEmpty()||
                    in.getItems()[0].is(out.getItems()[0].getItem())||IvRecipeInputs.itemAmount(in)>512)continue;
            opts.add(rec);
        }
        opts.sort(Comparator.comparingLong((GTRecipe r)->Math.abs(r.duration-400)+
                (RecipeHelper.getInputEUt(r)>512?-200:0)).thenComparing(r->r.id));
        for(var rec:opts){
            var in=ItemRecipeCapability.CAP.of(rec.inputs.get(ItemRecipeCapability.CAP).getFirst().content);
            var out=ItemRecipeCapability.CAP.of(rec.outputs.get(ItemRecipeCapability.CAP).getFirst().content);
            var raw=AEItemKey.of(in.getItems()[0]);var product=AEItemKey.of(out.getItems()[0]);
            if(stock.containsKey(product)||outputs.contains(raw)||outputs.contains(product)||OUTPUT.equals(product)||SECOND.equals(product))continue;
            var amount=IvRecipeInputs.itemAmount(in);var quantity=IvRecipeInputs.itemAmount(out);
            if (FIXED) {
                var tool=ItemRecipeCapability.CAP.of(rec.inputs.get(ItemRecipeCapability.CAP).get(1).content);
                if(tool.getItems().length!=1 || tool.getItems()[0].isEmpty())continue;
                catalyst=tool.getItems()[0].copyWithCount(1);
                buffers[0].getSharedCatalystInventory().setStackInSlot(0,catalyst.copy());
                record("shared tool "+catalyst+" actual="+IvBuffers.sharedCatalysts(buffers[0]));
            }
            if(REJECT) {
                var secondary=ItemRecipeCapability.CAP.of(rec.outputs.get(ItemRecipeCapability.CAP).get(1).content);
                if(secondary.getItems().length==0 || secondary.getItems()[0].isEmpty()) continue;
                var other=AEItemKey.of(secondary.getItems()[0]);
                if(other.equals(product)||other.equals(raw)||stock.containsKey(other))continue;
                byproduct=other;
                record("actual secondary output "+other+" x"+IvRecipeInputs.itemAmount(secondary)+" omitted from pattern");
            }
            var pattern=PatternDetailsHelper.encodeProcessingPattern(new GenericStack[]{new GenericStack(raw,amount)},
                    new GenericStack[]{new GenericStack(product,quantity)});
            patterns.add(pattern);outputs.add(product);amounts.add(quantity);
            stock.put(raw,10000000L);
            int slot=SLOT+patterns.size()-1;
            set(0,slot,pattern.copy());
            require(IvBuffers.reference(buffers[0],slot)!=null,"installed");
            record("recipe="+rec.id+" ticks="+rec.duration+" "+raw+" x"+amount+" => "+product+" x"+quantity+" slot="+(slot+1));
            if(patterns.size()==(ONE?1:2))break;
        }
        require(patterns.size()==(ONE?1:2),"recipes");
    }
    static boolean reject(AEKey key) { return REJECT && key.equals(byproduct) && stage < 2; }
    static void submit(ServerPlayer player, ICraftingService service, IActionSource src, int index, long count) {
        plans.add(service.beginCraftingCalculation(player.serverLevel(), new ICraftingSimulationRequester() {
            @Override public IActionSource getActionSource() {return src;}
            @Override public appeng.api.networking.IGridNode getGridNode() {return terminal.getGridNode();}
        }, outputs.get(index),
                amounts.get(index)*count, CalculationStrategy.REPORT_MISSING_ITEMS));
    }
    static void post(ICraftingService service, IActionSource src, int index, ICraftingCPU cpu) throws Exception {
        var plan=plans.get(index).get();
        var result=service.submitJob(plan,null,cpu,true,src);
        record("submit " + plan.getClass().getSimpleName() + " " + plan.finalOutput() + " " + result.successful() + " " + (cpu==null?"auto":cpu.getClass().getSimpleName()));
        require(result.successful(),"submit "+result.errorCode());
    }
    static void server(ServerPlayer player, ICraftingService service, IActionSource src) throws Exception {
        if(step==2 && ticks>90) {
            // Save/reload also exercises the normal survival route with the feet supported at both ends.
            if (RUN.startsWith("fieldpersist")) {
                var below = player.blockPosition().below();
                if (player.serverLevel().isEmptyBlock(below))
                    player.serverLevel().setBlockAndUpdate(below, Blocks.POLISHED_ANDESITE.defaultBlockState());
                player.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
                require(!player.getAbilities().mayfly && !player.getAbilities().flying, "walking player");
                record("survival before order, flight disabled");
            }
            classic=service.getCpus().stream().filter(c->c instanceof CraftingCPUCluster).findFirst().orElse(null);
            for(int i=0;i<2;i++) {
                var m=machines[i];var b=buffers[i];
                record("machine " + i + " formed=" + m.isFormed() + " owner=" + (IvBuffers.controller(b)==m)
                        + " online=" + b.getMainNode().isActive() + " sameGrid=" + (b.getGrid()==storage.getGrid()));
                require(m.isFormed()&&IvBuffers.controller(b)==m&&b.getGrid()==storage.getGrid()&&b.getMainNode().isActive(),"formation");
                var e=m.getEnergyContainer();e.changeEnergy(e.getEnergyCapacity());
            }
            require(classic!=null,"classic CPU");
            machines[0].setWorkingEnabled(REJECT);
            choose(player);
            step++;since=ticks;
        } else if(step==3 && ticks>since+30) {
            for(var key:outputs)record("patterns "+key+" "+service.getCraftingFor(key).size());
            submit(player,service,src,0,ONE?2000:16000);
            if(!ONE)submit(player,service,src,1,16);
            step++;
        } else if(step==4 && plans.stream().allMatch(Future::isDone)) {
            post(service,src,0,classic);
            if(!ONE)post(service,src,1,null);
            step++;since=ticks;
        } else if(FIXED && step==5 && ticks>since+25) {
            var j=IvBuffers.jobs(buffers[0]).getFirst();
            blockedOrder=j.save().getCompound("orderTrace").getUUID("order");
            buffers[0].getSharedCatalystInventory().setStackInSlot(0,ItemStack.EMPTY);
            machines[0].setWorkingEnabled(true);
            record("removed fixed material after actual acceptance "+blockedOrder);
            step=30;since=ticks;
        } else if(FIXED && step==30 && ticks>since+25) {
            var j=IvBuffers.jobs(buffers[0]).getFirst();
            record("tool blocker "+j.error+" / "+j.waitingDetail);
            require(j.error.endsWith("iv_catalyst"),"fixed state");
            require(MenuOpener.open(CraftingStatusMenu.TYPE,player,MenuLocators.forPart(terminal)),"fixed menu");
            step=31;stage=1;
        } else if(FIXED && step==31) {
            if(stage==2) {
                buffers[0].getSharedCatalystInventory().setStackInSlot(0,catalyst.copy());
                stage=3;
            }
        } else if(REJECT && step==5 && ticks>since+65) {
            var jobs=IvBuffers.jobs(buffers[0]);
            record("output hold jobs="+jobs.size()+" machine message="+IvBuffers.state(buffers[0]).message);
            var j=jobs.getFirst();
            require(j.pending.containsKey(byproduct) && j.error.endsWith(".output"),"rejected "+j.pending+" "+j.waitingDetail);
            record("pending "+j.pending+" after "+j.completedOperations+" detail="+j.waitingDetail);
            blockedOrder=j.save().getCompound("orderTrace").getUUID("order");
            require(MenuOpener.open(CraftingStatusMenu.TYPE,player,MenuLocators.forPart(terminal)),"rejection menu");
            step=20;stage=1;
        } else if(!ONE && step==5 && ticks>since+30) {
            var jobs=IvBuffers.jobs(buffers[0]);
            record("first tasks="+jobs.size()+" slots="+jobs.stream().map(j->j.slot+" "+j.error+" receipt="+(j.trace!=null)).toList()
                    +" buffer="+IvBuffers.state(buffers[0]).message);
            require(jobs.size()>=2&&jobs.stream().allMatch(j->j.trace!=null),"receipts");
            var original=jobs.stream().filter(j->j.slot==SLOT).findFirst().orElseThrow();
            blockedOrder=original.save().getCompound("orderTrace").getUUID("order");
            var copy=IvJob.load(original.save());
            require(copy.id.equals(original.id)&&copy.save().getCompound("orderTrace").equals(original.save().getCompound("orderTrace")),"receipt reload");
            record("blocked normal CPU order="+blockedOrder+" task="+original.id);
            set(0,SLOT,ItemStack.EMPTY);
            set(1,6,patterns.getFirst().copy());
            step++;since=ticks;
        } else if(step==6 && ticks>since+25){
            submit(player,service,src,0,8000);
            step++;
        } else if(step==7 && plans.get(2).isDone()) {
            post(service,src,2,null);step++;since=ticks;
        } else if(step==8 && ticks>since+18){
            var jobs=IvBuffers.jobs(buffers[1]);
            record("second tasks="+jobs.size()+" buffer="+IvBuffers.state(buffers[1]).message);
            require(!jobs.isEmpty()&&jobs.getFirst().trace!=null,"second receipt");
            set(0,SLOT,patterns.getFirst().copy());
            step++;since=ticks;
        } else if(step==9 && ticks>since+16){
            require(MenuOpener.open(CraftingStatusMenu.TYPE,player,MenuLocators.forPart(terminal)),"open");
            if(NET) OrderTraceLinkChecks.second(player);
            step++;since=ticks;stage=1;
        } else if (REJECT && step==20) {
            if(stage==2 && stock.getOrDefault(byproduct,0L)>0) {
                record("real ME delivered byproduct "+stock.get(byproduct));stage=3;
            }
        } else if (!ONE && step>=10) {
            if (NET) { OrderTraceLinkChecks.server(player); return; }
            if (RUN.startsWith("fieldlong") || RUN.contains("guard")) {
                var energy=machines[1].getEnergyContainer();
                if(energy.getEnergyStored()<energy.getEnergyCapacity()/2)energy.changeEnergy(energy.getEnergyCapacity());
                if (RUN.startsWith("fieldlong")) { OrderTraceProgressChecks.server(player,service,src); return; }
                OrderTraceGuardChecks.server(player, service, src);
                return;
            }
            if(stage==6) {
                var job=IvBuffers.jobs(buffers[0]).stream().filter(j->j.slot==SLOT).findFirst().orElseThrow();
                record("remote toggle enabled="+machines[0].getRecipeLogic().isWorkingEnabled()+" elapsed="+job.elapsed+" completed="+job.completedOperations);
                stage=7;
            }
            if(stage==8) {
                machines[0].setWorkingEnabled(false);
                record("second stop");stage=9;
            }
            if(stage==2) {
                require(player.containerMenu instanceof CraftingStatusMenu && player.distanceToSqr(first.getCenter())>1000,"manager gate");
                player.setItemInHand(InteractionHand.OFF_HAND,new ItemStack(ForgeRegistries.ITEMS.getValue(GTLEnhancedcore.id("assembly_manager"))));
                stage=3;
            }
            if(stage==4) {
                record("landing "+player.position()+" facing="+player.getLookAngle()+" flight="+player.getAbilities().flying);
                if (RUN.startsWith("fieldpersist")) {
                    var ground = player.blockPosition().below();
                    require(!player.getAbilities().mayfly && !player.getAbilities().flying &&
                            player.serverLevel().getBlockState(ground).isFaceSturdy(player.serverLevel(),ground,Direction.UP),
                            "no flight or fall");
                    record("PASS survival landed on solid ground");
                }
                require(player.containerMenu==player.inventoryMenu && player.distanceToSqr(first.getCenter())<36 &&
                        player.getLookAngle().dot(first.getCenter().subtract(player.getEyePosition()).normalize())>.98,"travel");
                stage=5;
            }
            if (ticks%40==0) {
                var jobs=IvBuffers.jobs(buffers[1]);
                record("menus "+player.containerMenu.getClass().getSimpleName()+" B "+(jobs.isEmpty()?"finished":
                        jobs.getFirst().completedOperations+" elapsed="+jobs.getFirst().elapsed+" "+jobs.getFirst().error));
            }
        }
        if(step>2)for(var m:machines) {var e=m.getEnergyContainer();if(e.getEnergyStored()<e.getEnergyCapacity()/2)e.changeEnergy(e.getEnergyCapacity());}
    }
    @net.minecraftforge.api.distmarker.OnlyIn(net.minecraftforge.api.distmarker.Dist.CLIENT)
    static boolean loaded(Minecraft mc) {
        return mc.level.getChunkSource().getChunk(first.getX()>>4,first.getZ()>>4,net.minecraft.world.level.chunk.ChunkStatus.FULL,false)!=null;
    }
    @net.minecraftforge.api.distmarker.OnlyIn(net.minecraftforge.api.distmarker.Dist.CLIENT)
    static void client(Minecraft mc) {
        if(stage==0)return;
        int n=++frames;
        if(ONE) {
            if(n==12) mouse(mc,115,25);
            if(n==25) {
                inspect(mc);shot(mc,"marked");
                var v=view(mc);
                require(v.order().equals(blockedOrder)&&v.severity()==TraceView.BLOCKED &&
                        v.issues().getFirst().reason().getString().equals(TraceView.text(FIXED?"fixed":"iv_output_storage").getString()),"blocker classified");
                if(FIXED)require(v.issues().getFirst().lines().stream().anyMatch(l->AEItemKey.of(catalyst).equals(l.icon())),"tool identity");
                entry(mc);
            } else if(n==36) {
                shot(mc,FIXED?"tool":"storage");
                if (!REJECT) stage=2;
            } else if (REJECT && n==39) {
                var s=(net.minecraft.client.gui.screens.inventory.AbstractContainerScreen<?>)mc.screen;
                mouse(mc,s.getGuiLeft()+60,s.getGuiTop()+75);
                for (int down=0;down<4;down++)
                    net.minecraftforge.client.ForgeHooksClient.onScreenMouseScrollPre(mc.mouseHandler,mc.screen,-1);
            } else if (REJECT && n==48) {
                record("delivery rows offset="+field(panel(mc),"localScroll"));
                shot(mc,"returned");
                stage=2;
            }
            else if(n==104) {
                inspect(mc);
                require(stage==3 && view(mc).order().equals(blockedOrder) && view(mc).severity()==TraceView.NORMAL,"ME unblocked");
                record(FIXED?"PASS specific fixed tool recovery":"PASS delivery recovery"); done=true;
            }
            return;
        }
        if (RELOAD && n>=25) {
            if(n==25) {
                inspect(mc);var v=view(mc);
                var id=v.cpus().entrySet().stream().filter(e->e.getValue().order().equals(blockedOrder)).findFirst().orElseThrow().getKey();
                ((CraftingStatusMenu)mc.player.containerMenu).selectCpu(id);
            } else if(n==45) {
                inspect(mc);var v=view(mc);
                require(v.order().equals(blockedOrder) && v.issues().stream().anyMatch(i->(i.actions()&TraceView.CONTROL)!=0 &&
                        i.lines().stream().anyMatch(l->l.text().getString().contains("187"))),"reload join");
                entry(mc);
            } else if(n==55) {
                shot(mc,"restored");local(mc,42,144);
            } else if(n==81) {
                require(mc.player.containerMenu instanceof ModularUIContainer ui && ((MetaMachine)ui.getModularUI().holder).getPos().equals(first),"reloaded control");
                record("PASS persistent order+job+machine");done=true;
            }
            return;
        }
        if (n >= 40 && RUN.startsWith("fieldlong")) { OrderTraceProgressChecks.client(mc,n); return; }
        if (n >= 40 && RUN.contains("guard")) { OrderTraceGuardChecks.client(mc, n); return; }
        if(n==20)mouse(mc,115,25);
        if(n==25){
            inspect(mc);
            shot(mc,"orders");
            var v=view(mc);
            record("order flags "+v.cpus().entrySet().stream().map(e->e.getKey()+"/"+e.getValue().severity()+" "+e.getValue().reason().getString()).toList());
            record("remote unloaded="+!loaded(mc));
            require(!loaded(mc) && v.cpus().values().stream().filter(s->s.severity()==TraceView.BLOCKED).count()==2 &&
                    v.cpus().values().stream().filter(s->s.severity()==0).count()==1,"independent orders");
            if(!blockedOrder.equals(v.order())){
                int serial=v.cpus().entrySet().stream().filter(e->e.getValue().order().equals(blockedOrder)).findFirst().orElseThrow().getKey();
                ((CraftingStatusMenu)mc.player.containerMenu).selectCpu(serial);
            }
        } else if(n==40){
            inspect(mc);shot(mc,"marked");
            require(view(mc).order().equals(blockedOrder)&&view(mc).severity()==TraceView.BLOCKED,"normal CPU");
            var s=(net.minecraft.client.gui.screens.inventory.AbstractContainerScreen<?>)mc.screen;
            mouse(mc,s.getGuiLeft()+13,s.getGuiTop()+24);
        } else if(n==46){
            shot(mc,"hover");local(mc,13,24);mouse(mc,115,25);
        } else if(n==55) {
            shot(mc,"details");require(panel(mc).open(),"details");
            record("open control");local(mc,42,144);
        } else if(n==78) mouse(mc,115,25);
        else if(n==82) {
            shot(mc,"control");record("menu "+mc.player.containerMenu);
            if(mc.player.containerMenu instanceof ModularUIContainer m){
                var host=m.getModularUI().holder;
                record("remote "+host.getClass()+" pos="+((MetaMachine)host).getPos()+" local="+loaded(mc));
                require(((MetaMachine)host).getPos().equals(first) && mc.player.distanceToSqr(first.getCenter())>1000,"controller");
                click(mc,126,187);
            }else{inspect(mc);done=true;}
        } else if(n==96) {
            shot(mc,"running");stage=6;escape(mc);
        } else if(n==112) mouse(mc,115,25);
        else if(n==120) {
            shot(mc,"return");inspect(mc);require(panel(mc).open(),"back details");
            escape(mc);
        } else if(n==130){
            shot(mc,"recovered");
            record("recovery same="+view(mc).order().equals(blockedOrder)+" severity="+view(mc).severity()+" CPUs="+view(mc).cpus().size());
            require(view(mc).order().equals(blockedOrder) && view(mc).severity()==0,"recovery");
            stage=8;
        } else if(n==146){
            inspect(mc);require(view(mc).severity()==TraceView.BLOCKED,"stopped again");entry(mc);
        } else if(n==156) local(mc,108,144);
        else if(n==177) mouse(mc,115,25);
        else if(n==181) {
            shot(mc,"source");
            var m=(ModularUIContainer)mc.player.containerMenu;
            record("source "+((MetaMachine)m.getModularUI().holder).getPos());
            escape(mc);
        } else if(n==201) mouse(mc,115,25);
        else if(n==207){
            shot(mc,"back2");inspect(mc);local(mc,178,144);
        } else if(n==219){
            shot(mc,"requires");record("manager gate "+field(panel(mc),"alert"));stage=2;
        } else if(n==236) {
            require(stage==3,"equipped");local(mc,178,144);
        } else if(n==270) {
            shot(mc,"arrival");stage=4;
        } else if(n==291) {
            shot(mc,"landing");require(stage==5,"travel");
            require(mc.hitResult instanceof net.minecraft.world.phys.BlockHitResult b && b.getBlockPos().equals(first),"controller crosshair");
            record("controller crosshair OK");done=true;
        }
    }
}
