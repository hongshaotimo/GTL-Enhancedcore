package com.gtl.enhancedcore.audit;

import com.google.gson.GsonBuilder;
import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.MultiblockMachineDefinition;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gregtechceu.gtceu.common.data.GTMachines;
import com.gregtechceu.gtceu.api.registry.GTRegistries;
import com.gregtechceu.gtceu.integration.jei.multipage.MultiblockInfoCategory;
import com.gregtechceu.gtceu.integration.jei.multipage.MultiblockInfoWrapper;
import com.gtl.enhancedcore.client.preview.AddTierPreviewSelection;
import com.gtl.enhancedcore.client.preview.FormedMachinePreview;
import com.gtl.enhancedcore.client.preview.LazyMultiblockPreviewWidget;
import com.gtl.enhancedcore.common.machine.CompressedFusionSeriesMachine;
import com.gtl.enhancedcore.common.machine.FusionSeriesMachine;
import com.gtl.enhancedcore.common.machine.NanoForgeSeriesMachine;
import com.gtladd.gtladditions.api.machine.feature.IStructureTierMachine;
import com.lowdragmc.lowdraglib.gui.util.ClickData;
import com.lowdragmc.lowdraglib.gui.widget.ButtonWidget;
import com.lowdragmc.lowdraglib.jei.ModularWrapper;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.*;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.fml.common.Mod;
import org.gtlcore.gtlcore.client.preview.FullscreenPreviewScreen;
import org.gtlcore.gtlcore.common.item.UltimateTerminalBehavior.AutoBuildSetting;

/** The packaged three-series UI/state transition test, fresh real game only. */
@Mod("enhancedcore_audit")
public final class SeriesItemUpgradeClientChecks {
    private static final String KEY="gtl.seriesItemUpgrade.audit";
    private static final List<String> IDS=List.of("fusion_reactor_series","compressed_fusion_reactor_series","nano_forge_series");
    private static final List<String> FAMILIES=List.of("fusion","compressed","nano");
    private static final double[] WIDTHS={31,49,67,101};
    private static final long[] QUEST_IDS={0x3F8F416C5B04949BL,0x4E8131F6758D31D0L,0x2246066DF35D3BDBL};
    private static final List<String> CHECKS=List.of("creative unlock and construction","survival material gate",
            "empty-hand active tier advancement","JEI compact and fullscreen");
    private static final String WORLD="series-item-upgrade-audit";
    private int step,entered,wait,selected;
    private long limit;
    private boolean done,full;
    private Path output;
    private CompletableFuture<Map<String,Object>> serverResult;
    private CompletableFuture<Map<String,Object>> teamResult;
    private final Map<String,Object> results=new LinkedHashMap<>();
    private final List<Map<String,Object>> views=new ArrayList<>();
    private LazyMultiblockPreviewWidget lazy;
    private mezz.jei.api.runtime.IJeiRuntime jei;

    public SeriesItemUpgradeClientChecks(){ MinecraftForge.EVENT_BUS.addListener(this::tick); }

    private void tick(TickEvent.ClientTickEvent ev){
        if(done || ev.phase!=TickEvent.Phase.END || !Boolean.getBoolean(KEY)) return;
        var mc=Minecraft.getInstance(); output=mc.gameDirectory.toPath();
        if(!Files.isRegularFile(output.resolve("series-item-upgrade.marker"))) return;
        try {
            if(step==0){
                if(!(mc.screen instanceof TitleScreen)||mc.getOverlay()!=null)return;
                require(!Files.exists(output.resolve("saves").resolve(WORLD)), "World must be new");
                step=1; limit=System.nanoTime()+360_000_000_000L;
                mc.createWorldOpenFlows().createFreshLevel(WORLD,new LevelSettings(WORLD,GameType.CREATIVE,false,
                        Difficulty.PEACEFUL,true,new GameRules(),WorldDataConfiguration.DEFAULT),
                        new WorldOptions(20261218L,false,false),r->r.registryOrThrow(Registries.WORLD_PRESET)
                            .getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions());
                return;
            }
            if(System.nanoTime()>limit) throw new IllegalStateException("Timeout at step "+step+" stage "+selected);
            if(step==1){
                if(mc.player==null||mc.getSingleplayerServer()==null||mc.getOverlay()!=null||++entered<30)return;
                var s=mc.getSingleplayerServer();
                serverResult=s.submit(()->serverChecks(s));
                step=2; return;
            }
            if(step==2){
                if(!serverResult.isDone()||mezz.jei.common.Internal.getOptionalJeiRuntime().isEmpty())return;
                results.putAll(serverResult.join());
                if(Boolean.getBoolean("gtl.seriesItemUpgrade.serverOnly")){step=4;wait=0;return;}
                jei=mezz.jei.common.Internal.getJeiRuntime();
                var wr=new MultiblockInfoWrapper(def(2));
                lazy=(LazyMultiblockPreviewWidget)((ModularWrapper<?>)wr).getWidget();
                var manager=jei.getRecipeManager();
                jei.getRecipesGui().showRecipes(manager.getRecipeCategory(MultiblockInfoCategory.RECIPE_TYPE),List.of(wr),List.of());
                step=3;return;
            }
            if(step==4){
                if(Boolean.getBoolean("gtl.seriesItemUpgrade.serverOnly")&&++wait<80)return;
                var server=mc.getSingleplayerServer();
                if(teamResult==null){teamResult=server.submit(()->teamChecks(server));return;}
                if(!teamResult.isDone())return;
                results.putAll(teamResult.join());
                finish(null); return;
            }
            if(!lazy.isReady())return;
            var target=lazy.readyTransferWidget();
            var controls=target.getPreviewControls();
            var scene=controls.scene();
            var shown=AddTierPreviewSelection.shown(target);
            require(shown!=null,"Cannot see ADD selection on the rendered widget");
            if(selected==0) selected=1;
            require(shown.getLast()==selected,"Native ADD selected unexpected tier "+shown);
            if(wait++<45 || scene.getRenderer().isCompiling())return;
            wait=0;
            var access=(FormedMachinePreview.SceneAccess)scene.getRenderer();
            var box=access.enhanced$tierFrame();
            require(box!=null,"No assembled overlay for stage "+selected);
            require(Math.abs(box.getZsize()-WIDTHS[selected-1])<.01 || Math.abs(box.getXsize()-WIDTHS[selected-1])<.01,
                    "Wrong stage envelope "+selected+": "+box);
            require(scene.getCenter().distanceSquared(box.getCenter().toVector3f())<.01f,"Wrong camera target");
            try(var image=Screenshot.takeScreenshot(mc.getMainRenderTarget())){
                image.writeToFile(output.resolve("nano-"+selected+(full?"-full":"-jei")+".png"));
            }
            views.add(Map.of("tier",selected,"fullscreen",full,"fitZoom",scene.getZoom(),"bounds",box.toString()));
            if(!full){
                click(controls.expandButton());
                require(mc.screen instanceof FullscreenPreviewScreen,"No real full screen");
                full=true;
            }else{
                ((FullscreenPreviewScreen)mc.screen).onClose();
                full=false;
                if(selected==4){step=4;return;}
                var delta=(ButtonWidget)field(target,"gtladditions$upgradeButton");
                var next=target.widgets.stream().filter(ButtonWidget.class::isInstance).map(ButtonWidget.class::cast)
                        .filter(x->x.getSelfPositionX()==delta.getSelfPositionX()
                                && x.getSelfPositionY()==delta.getSelfPositionY()-20).findFirst().orElseThrow();
                click(next);selected++;
            }
        } catch(Throwable ex){ finish(ex); }
    }

    private static Map<String,Object> serverChecks(MinecraftServer server){
        var r=new LinkedHashMap<String,Object>();
        var rows=new ArrayList<Object>();r.put("machines",rows);
        var quests=dev.ftb.mods.ftbquests.quest.ServerQuestFile.INSTANCE;
        var world=server.overworld(); var player=server.getPlayerList().getPlayers().getFirst();
        var blackHole=quests.getQuest(0x7F3BFE2393EDFBC8L);
        r.put("blackHoleGateLoadedAndClosed",blackHole!=null && !quests.getOrCreateTeamData(player).areDependenciesComplete(blackHole));
        for(int i=0;i<IDS.size();i++){
            var row=new LinkedHashMap<String,Object>();rows.add(row);row.put("id",IDS.get(i));
            try{
                var p=new BlockPos(i*128,112,128);
                var definition=def(i);
                int max=i==2?4:5;
                var quest=quests.getQuest(QUEST_IDS[i]);
                require(quest!=null && quest.getTasks().size()==max,"FTB advancement log was not loaded");
                for(int t=1;t<=max;t++) require(server.getAdvancements().getAdvancement(advId(i,t))!=null,"Missing advancement "+t);
                row.put("loadedAdvancementTasks",quest.getTasks().size());
                require(!quests.getOrCreateTeamData(player).isCompleted(quest),"Higher stages are not gated");
                player.setGameMode(GameType.CREATIVE);
                player.teleportTo(world,p.getX()+.5,p.getY(),p.getZ()+3.5,180,0);
                player.getInventory().clearContent();
                world.setBlock(p,definition.defaultBlockState(),3);
                var machine=(MultiblockControllerMachine) MetaMachine.getMachine(world,p);
                var trait=((IStructureTierMachine)machine).getStructureTierTrait();
                for(int tier=0;tier<=2;tier++)for(int cell:trait.getLayout().cells(tier)){
                    var pos=trait.getLayout().position(cell,machine,machine.isFlipped());
                    world.setChunkForced(pos.getX()>>4,pos.getZ()>>4,true);
                    world.getChunkAt(pos);
                }
                var settings=new AutoBuildSetting();
                settings.setNoHatchMode(false);
                if(i==0) {
                    placeOrdinaryFixture(world,machine,trait);
                } else trait.autoBuild(player,settings);
                if(!machine.checkPattern()){
                    var e=machine.getMultiblockState().error;
                    throw new AssertionError("Base pattern did not match: "+(e==null?"unreported":
                            e.getErrorInfo().getString()+" at "+e.getPos()+" found "+(e.getPos()==null?"(no cell)":world.getBlockState(e.getPos()))));
                }
                if(!machine.isFormed()) machine.onStructureFormed();
                require(operational(machine)&&trait.getStructureTier()==1,"Base not operational");
                require(trait.requirement(2).getConditions().size()==1,"Extra upgrade condition");
                var right=inspect(player,p);
                require(right&& hasAdvancement(server,player,i,1)&&!hasAdvancement(server,player,i,2),"Incorrect base marker");
                player.setGameMode(GameType.SURVIVAL);
                var rejected=trait.unlock(player);
                require(trait.getUnlockedTier()==1 && player.getInventory().isEmpty(),"Survival no-items charged or unlocked");
                row.put("survivalMissing",rejected.stream().map(x->x.getString()).toList());
                player.getInventory().setItem(1,new ItemStack(Items.DIAMOND,9));
                var inv=inventory(player);
                player.setGameMode(GameType.CREATIVE);
                var started=trait.unlock(player);
                require(trait.getUnlockedTier()==2 && trait.getStructureTier()==1 && inventory(player).equals(inv),
                        "Creative one-tier free unlock failed: "+started);
                require(!hasAdvancement(server,player,i,2),"Unlocked-only promoted advancement");
                inspect(player,p);
                require(!hasAdvancement(server,player,i,2),"Inspected an unformed next tier");
                trait.unlock(player); require(trait.getUnlockedTier()==2,"Unformed next tier advanced twice");
                trait.activate(player.blockPosition());require(trait.getStructureTier()==1,"Activated without new blocks");
                trait.autoBuild(player,settings);
                var activated=trait.activate(player.blockPosition());
                require(trait.getStructureTier()==2 && operational(machine),"Built tier 2 did not activate: "
                        +activated.getMessages().stream().map(x->x.getString()).toList()+
                        " missing "+activated.getCells().size()+" chunks "+activated.getChunks().size());
                require(inventory(player).equals(inv),"Creative activation or building consumed items");
                inspect(player,p);
                require(hasAdvancement(server,player,i,2)&&!hasAdvancement(server,player,i,3),"Formed marker crossed a tier");
                row.put("stage2Active",trait.getStructureTier());row.put("creativeInventoryUnchanged",true);

                row.put("status","PASS");
            }catch(Throwable e){ row.put("status","FAIL");row.put("error",e.toString());e.printStackTrace();}
        }
        return r;
    }

    private static Map<String,Object> teamChecks(MinecraftServer s){
        var p=s.getPlayerList().getPlayers().getFirst();
        var q=dev.ftb.mods.ftbquests.quest.ServerQuestFile.INSTANCE;
        var team=q.getOrCreateTeamData(p);
        Map<String,Object> rows=new LinkedHashMap<>();
        for(int i=0;i<FAMILIES.size();i++){
            var tasks=q.getQuest(QUEST_IDS[i]).getTasksAsList();
            rows.put(FAMILIES.get(i),java.util.stream.IntStream.range(0,tasks.size())
                    .mapToObj(ix->team.isCompleted(tasks.get(ix))).toList());
        }
        Map<String,Object> paid=new LinkedHashMap<>();
        for(int i=0;i<IDS.size();i++) {
            var pos=new BlockPos(i*128,112,128);
            var found=MetaMachine.getMachine(s.overworld(),pos);
            if(!(found instanceof MultiblockControllerMachine m) || !operational(m)) continue;
            var trait=((IStructureTierMachine)m).getStructureTierTrait();
            if(trait.getStructureTier()!=2) continue;
            try {
                p.teleportTo(s.overworld(),pos.getX()+.5,pos.getY(),pos.getZ()+3.5,180,0);
                p.setGameMode(GameType.SURVIVAL);
                p.getInventory().clearContent();
                int slot=1,total=0;
                p.getInventory().setItem(0,new ItemStack(Items.DIAMOND,9));
                for(var cost:trait.requirement(3).getCosts()) {
                    var item=cost.getIngredient().getItems()[0].getItem();
                    int left=Math.toIntExact(cost.getAmount());
                    total+=left;
                    while(left>0) {
                        require(slot<p.getInventory().items.size(),"Bill larger than test inventory");
                        var stack=new ItemStack(item);
                        int n=Math.min(left,stack.getMaxStackSize());
                        stack.setCount(n);p.getInventory().setItem(slot++,stack);left-=n;
                    }
                }
                var paidReply=trait.unlock(p);
                require(trait.getUnlockedTier()==3&&trait.getStructureTier()==2
                        &&p.getInventory().getItem(0).getCount()==9
                        &&p.getInventory().items.subList(1,slot).stream().allMatch(ItemStack::isEmpty),
                        "Survival debit mismatch: "+paidReply.stream().map(x->x.getString()).toList());
                inspect(p,pos);
                require(!hasAdvancement(s,p,i,3),"Survival unlock submitted a premature advancement");
                paid.put(FAMILIES.get(i),Map.of("paidItems",total,"activeTier",2,"unlockedTier",3));
            } catch (Throwable ex) {paid.put(FAMILIES.get(i),ex.toString());}
            finally {p.getInventory().clearContent();p.setGameMode(GameType.CREATIVE);}
        }
        return Map.of("ftbRecordedAfterTicks",rows,"survivalExactPayment",paid);
    }
    private static void placeOrdinaryFixture(ServerLevel world,MultiblockControllerMachine machine,
                            com.gtladd.gtladditions.common.machine.trait.StructureTierTrait trait) {
        var layout=trait.getLayout();
        List<String> rows;
        try (var in=new java.io.BufferedReader(new java.io.InputStreamReader(new java.util.zip.GZIPInputStream(
                Files.newInputStream(Path.of("series-fixture.pattern.gz"))),
                java.nio.charset.StandardCharsets.US_ASCII))) {
            rows=in.lines().toList();
        } catch (java.io.IOException e) { throw new IllegalStateException(e); }
        int height=Integer.parseInt(rows.getFirst().split(" ")[1]);
        var codec=com.gtladd.gtladditions.api.pattern.StructureTierLayout.Companion;
        int energy=0, fluids=0;
        for(int tier=0;tier<=1;tier++)for(int cell:layout.cells(tier)){
            char symbol=rows.get(1+codec.aisle(cell)*height+codec.row(cell)).charAt(codec.column(cell));
            var pos=layout.position(cell,machine,machine.isFlipped());
            if(symbol=='S'||symbol==' '||pos.equals(machine.getPos())) continue;
            if(symbol=='E' && energy++==0) {
                // ZPM is a valid native energy hatch at LuV and ZPM; keep the same physical socket through activation.
                world.setBlock(pos,GTMachines.ENERGY_INPUT_HATCH[GTValues.ZPM].defaultBlockState(),2|16);
                continue;
            }
            if(symbol=='I' && fluids++<2) {
                world.setBlock(pos,GTMachines.FLUID_IMPORT_HATCH[GTValues.LV].defaultBlockState(),2|16);
                continue;
            }
            String block=switch(symbol){
                case 'A'->"minecraft:air";
                case 'K'->"gtceu:superconducting_coil";
                case 'B'->"gtceu:clean_machine_casing";
                case 'T'->"gtceu:solid_machine_casing";
                case 'G'->"gtceu:fusion_glass";
                case 'C','E','I','O'->"gtceu:fusion_casing";
                default->throw new IllegalStateException("Unexpected base "+symbol);
            };
            var type=net.minecraftforge.registries.ForgeRegistries.BLOCKS.getValue(new ResourceLocation(block));
            require(type!=null,"Fixture block not registered "+block);
            world.setBlock(pos,type.defaultBlockState(),2|16);
        }
    }

    private static ResourceLocation advId(int machine,int tier) {
        return new ResourceLocation("gtl_enhancedcore","series_quests/"+FAMILIES.get(machine)+"_t"+tier);
    }
    private static boolean hasAdvancement(MinecraftServer s,ServerPlayer p,int machine,int tier){
        return p.getAdvancements().getOrStartProgress(s.getAdvancements().getAdvancement(advId(machine,tier))).isDone();
    }
    private static boolean inspect(ServerPlayer player,BlockPos p){
        player.setShiftKeyDown(true);
        var event=new PlayerInteractEvent.RightClickBlock(player,InteractionHand.MAIN_HAND,p,
                new BlockHitResult(Vec3.atCenterOf(p),Direction.SOUTH,p,false));
        MinecraftForge.EVENT_BUS.post(event);
        player.setShiftKeyDown(false);
        return event.isCanceled();
    }
    private static List<CompoundTag> inventory(ServerPlayer p){
        return p.getInventory().items.stream().map(stack->stack.save(new CompoundTag())).toList();
    }

    private static boolean operational(MultiblockControllerMachine m){
        return switch(m){
            case FusionSeriesMachine f->f.operational();
            case CompressedFusionSeriesMachine f->f.operational();
            case NanoForgeSeriesMachine f->f.operational();
            default->false;
        };
    }
    private static MultiblockMachineDefinition def(int i){
        return (MultiblockMachineDefinition)GTRegistries.MACHINES.get(new ResourceLocation("gtl_enhancedcore",IDS.get(i)));
    }
    private static Object field(Object o,String name)throws Exception{
        for(Class<?> c=o.getClass();c!=null;c=c.getSuperclass()){
            try{var x=c.getDeclaredField(name);x.setAccessible(true);return x.get(o);}
            catch(NoSuchFieldException ignored){}
        }
        throw new NoSuchFieldException(name);
    }
    @SuppressWarnings("unchecked")
    private static void click(ButtonWidget button)throws Exception{
        ((java.util.function.Consumer<ClickData>)field(button,"onPressCallback")).accept(new ClickData());
    }
    private static void require(boolean ok,String what){if(!ok)throw new AssertionError(what);}
    private void finish(Throwable problem){
        done=true;results.put("views",views);results.put("checks",CHECKS);
        if(problem!=null){results.put("previewError",problem.toString());problem.printStackTrace();}
        var rows=(List<?>)results.getOrDefault("machines",List.of());
        boolean machinePass=rows.size()==3 && rows.stream().allMatch(x->"PASS".equals(((Map<?,?>)x).get("status")));
        results.put("status",problem==null&&machinePass?"PASS":"FAIL");
        try{Files.writeString(output.resolve("series-item-upgrade.json"),new GsonBuilder().setPrettyPrinting().create().toJson(results));}
        catch(Exception ex){ex.printStackTrace();}
        Minecraft.getInstance().stop();
    }
}
