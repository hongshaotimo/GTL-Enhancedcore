package com.gtl.enhancedcore.common.machine;

import com.gregtechceu.gtceu.api.machine.IMachineBlockEntity;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.integration.ftbquests.NanoForgeQuestDisplay;
import java.util.List;
import java.util.Set;
import net.minecraft.network.chat.Component;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;

/** One public controller. The dependency IDs remain inert, never independently formable. */
@Mod.EventBusSubscriber(modid=GTLEnhancedcore.MOD_ID)
public final class NanoForgeProgression {
    private static final List<String> OLD=List.of("gtceu:nano_forge_1","gtceu:nano_forge_2","gtceu:nano_forge_3","gtceu:nano_core");
    private NanoForgeProgression() {}
    public static boolean isLegacy(String id) { return id!=null && OLD.contains(id); }
    public static int legacyTier(String id) { return id==null ? 0 : OLD.indexOf(id)+1; }
    public static Set<String> legacyIds() { return Set.copyOf(OLD); }
    public static final class Stub extends MultiblockControllerMachine {
        public Stub(IMachineBlockEntity holder) { super(holder); }
        @Override public boolean checkPattern() { return false; }
        @Override public boolean isFormed() { return false; }
        @Override public void onStructureFormed() {}
        @Override public void onLoad() {}
    }

    /** An optional one-way accomplishment marker. Machines and recipes never read it. */
    @SubscribeEvent(priority=EventPriority.HIGH)
    public static void inspect(PlayerInteractEvent.RightClickBlock event) {
        if (event.getHand()!=InteractionHand.MAIN_HAND || !event.getEntity().isShiftKeyDown()
                || !event.getItemStack().isEmpty() || !(event.getEntity() instanceof ServerPlayer player)
                || player instanceof FakePlayer || player.isSpectator() || !player.serverLevel().getServer().isSameThread()) return;
        var machine=MetaMachine.getMachine(event.getLevel(),event.getPos());
        String family;
        int formed;
        switch (machine) {
            case NanoForgeSeriesMachine nano when nano.operational() -> {
                family="nano"; formed=nano.technologyTier();
            }
            case FusionSeriesMachine fusion when fusion.operational() -> {
                family="fusion"; formed=fusion.getStructureTierTrait().getStructureTier();
            }
            case CompressedFusionSeriesMachine fusion when fusion.operational() -> {
                family="compressed"; formed=fusion.getStructureTierTrait().getStructureTier();
            }
            default -> { return; }
        }
        if (formed<1 || formed>(family.equals("nano") ? 4 : 5)) return;
        var server=player.serverLevel().getServer();
        for (int stage=1;stage<=formed;stage++) {
            var advancement=server.getAdvancements().getAdvancement(
                    GTLEnhancedcore.id("series_quests/"+family+"_t"+stage));
            if (advancement==null) continue;
            for (var key:advancement.getCriteria().keySet()) player.getAdvancements().award(advancement,key);
        }
        if (family.equals("nano") && ModList.get().isLoaded("ftbquests")) NanoForgeQuestDisplay.record(player,formed);
        event.setCanceled(true);
        event.setCancellationResult(net.minecraft.world.InteractionResult.CONSUME);
        player.displayClientMessage(Component.translatable("gui.gtl_enhancedcore.series_quests.recorded",formed),true);
    }
}
