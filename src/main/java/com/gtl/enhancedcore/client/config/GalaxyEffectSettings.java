package com.gtl.enhancedcore.client.config;

import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.common.config.FileRefresh;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;
import net.minecraft.Util;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.fml.loading.FMLPaths;

/** 0=off, 1=low, 2=balanced, 3=high. Reloads locally without a server round trip. */
public final class GalaxyEffectSettings {
    private static final long PERIOD = 2_000_000_000L;
    private static long nextRead;
    private static int quality = 2;
    private static FileRefresh<Integer> watcher;
    private static String lastFailure;

    private GalaxyEffectSettings() {}

    static void initialize() {
        Path file = FMLPaths.CONFIGDIR.get().resolve("GTL-Enhancedcore/galaxy_effects.properties");
        watcher = new FileRefresh<>(file, GalaxyEffectSettings::read,
                () -> "# 0=off, 1=low, 2=balanced, 3=high\nquality=2\n");
        nextRead = System.nanoTime() + PERIOD;
        MinecraftForge.EVENT_BUS.addListener(GalaxyEffectSettings::tick);
        try {
            quality = watcher.readNow();
        } catch (IOException | RuntimeException failure) {
            report(failure);
        }
    }

    public static int quality() {
        return quality;
    }

    private static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        try {
            Integer loaded = watcher.take();
            if (loaded != null) {
                quality = loaded;
                lastFailure = null;
            }
            long now = System.nanoTime();
            if (now - nextRead >= 0) {
                nextRead = now + PERIOD;
                watcher.request(Util.ioPool());
            }
        } catch (IOException | RuntimeException failure) {
            report(failure);
        }
    }

    private static int read(Path file, long size) throws IOException {
        Properties p = new Properties();
        try (var in = Files.newInputStream(file)) {
            p.load(in);
        }
        return Math.max(0, Math.min(3, Integer.parseInt(p.getProperty("quality", "2").trim())));
    }

    private static void report(Exception failure) {
        String description = failure.toString();
        if (description.equals(lastFailure)) return;
        lastFailure = description;
        GTLEnhancedcore.LOGGER.warn("Cannot read galaxy_effects.properties, retaining quality {}", quality, failure);
    }
}
