package com.gtl.enhancedcore.audit;

import com.google.gson.Gson;
import dev.ftb.mods.ftbquests.client.ClientQuestFile;
import dev.ftb.mods.ftbquests.client.gui.quests.QuestScreen;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.*;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.fml.common.Mod;

@Mod("enhancedcore_audit")
public final class LvChapterClientChecks {
    private static final long LV = 0x60BA9706123A0538L;
    private static final String WORLD = "lv-render-audit";
    private boolean created, done;
    private int ticks;
    private QuestScreen book;

    public LvChapterClientChecks() {
        MinecraftForge.EVENT_BUS.addListener(this::tick);
    }

    private void tick(TickEvent.ClientTickEvent event) {
        if (done || event.phase != TickEvent.Phase.END || !Boolean.getBoolean("gtl.lv.audit")) return;
        var mc = Minecraft.getInstance();
        Path root = mc.gameDirectory.toPath();
        if (!Files.isRegularFile(root.resolve("lv.marker"))) return;
        try {
            if (!created) {
                if (!(mc.screen instanceof TitleScreen) || mc.getOverlay() != null) return;
                if (Files.exists(root.resolve("saves").resolve(WORLD))) throw new IllegalStateException("Fresh world required");
                created = true;
                mc.createWorldOpenFlows().createFreshLevel(WORLD,new LevelSettings(WORLD,GameType.CREATIVE,false,
                        Difficulty.PEACEFUL,true,new GameRules(),WorldDataConfiguration.DEFAULT),
                        new WorldOptions(20261218L,false,false),r -> r.registryOrThrow(Registries.WORLD_PRESET)
                            .getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions());
                return;
            }
            if (mc.player == null || mc.getOverlay() != null || ClientQuestFile.INSTANCE == null) return;
            var file = ClientQuestFile.INSTANCE;
            switch (++ticks) {
                case 45 -> book = ClientQuestFile.openGui();
                case 55 -> book.selectChapter(file.getChapterOrThrow(LV));
                case 65 -> book.addZoom((8 - book.getZoom()) / 4.0);
                case 70 -> book.questPanel.scrollTo(.18, .95);
                case 100 -> shot(mc, "overview");
                case 105 -> book.addZoom((28 - book.getZoom()) / 4.0);
                case 110 -> book.questPanel.scrollTo(2.23, -3.65);
                case 145 -> shot(mc, "furnace");
                case 160 -> {
                    shot(mc, "motion");
                    done = true;
                    Files.writeString(root.resolve("lv.json"), new Gson().toJson(Map.of("status","PASS","zoom",book.getZoom())));
                    mc.stop();
                }
            }
        } catch (Throwable ex) {
            done = true;
            ex.printStackTrace();
            mc.stop();
        }
    }

    private static void shot(Minecraft mc, String name) throws Exception {
        try (var image = Screenshot.takeScreenshot(mc.getMainRenderTarget())) {
            image.writeToFile(mc.gameDirectory.toPath().resolve(name + ".png"));
        }
    }
}
