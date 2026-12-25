package com.gtl.enhancedcore.client.sky;

import com.gtl.enhancedcore.common.config.GTLConfig;
import com.gtl.enhancedcore.common.config.SkyConfig;
import com.gtl.enhancedcore.common.config.SkyConfig.Layer;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.Set;

import static com.gtl.enhancedcore.common.config.SkyConfig.Layer.*;

/** Immutable client view of the sky section in the mod's existing common.toml. */
public record SkyOptions(boolean enabled, int quality, int scene, int volume, Set<Layer> layers, Set<String> events) {
    public static final int AUTO = -1, OFF = -1;
    public static final SkyOptions DEFAULTS = new SkyOptions(1, AUTO, true, true, true);
    private static volatile SkyOptions active = DEFAULTS;
    private static int mask = DEFAULTS.bits();
    public static SkyOptions active() { return active; }
    static int visibleLayers() { return mask; }

    public SkyOptions {
        if (quality < 0 || quality > 2 || scene < AUTO || scene > VaultFrame.GATE || volume < 0 || volume > 100)
            throw new IllegalArgumentException("Invalid sky options");
        layers = Set.copyOf(layers);
        events = Set.copyOf(events);
    }

    public SkyOptions(int quality, int scene, boolean clouds, boolean traffic, boolean shows) {
        this(quality != OFF, quality == OFF ? 1 : quality, scene, 50, defaults(clouds,traffic,shows), allEvents());
    }

    private static Set<Layer> defaults(boolean clouds, boolean traffic, boolean shows) {
        var set = EnumSet.allOf(Layer.class);
        if (!clouds) set.remove(CLOUDS);
        if (!traffic) set.remove(TRAFFIC);
        if (!shows) set.remove(SHOWS);
        return set;
    }

    private static Set<String> allEvents() {
        Set<String> set = new HashSet<>();
        for (var kind : SkyCalendar.Kind.values()) if (kind != SkyCalendar.Kind.NONE) set.add(kind.id);
        return set;
    }

    private int bits() {
        int bits=0;
        for (var layer:layers) bits |= layer.bit;
        return bits;
    }

    public boolean clouds() { return layers.contains(CLOUDS); }
    public boolean traffic() { return layers.contains(TRAFFIC); }
    public boolean defense() { return enabled && layers.contains(DEFENSE); }
    public boolean orbitalLight() { return enabled && layers.contains(ORBITAL_LIGHT); }
    public boolean orbitalTwilight() { return enabled && layers.contains(ORBITAL_TWILIGHT); }
    public boolean resonance() { return enabled && layers.contains(RESONANCE); }
    public boolean shows() { return layers.contains(SHOWS); }
    int gain() { return layers.contains(AUDIO) ? volume : 0; }

    boolean stageVisible(int stage) {
        return switch (stage) {
            case 1 -> layers.contains(SATELLITES);
            case 2,3 -> layers.contains(PORT);
            case 4,5,6 -> layers.contains(RING);
            case 7 -> layers.contains(SAILS);
            case 8 -> traffic();
            case 9 -> layers.contains(IGNITION);
            case 10 -> layers.contains(GATE);
            default -> true;
        };
    }

    boolean visible(SkyCalendar.Kind kind) {
        if (kind == SkyCalendar.Kind.NONE) return true;
        if (!events.contains(kind.id) || !layers.contains(kind.stage == 0 ? PHENOMENA : ACTIVITIES)) return false;
        return switch (kind) {
            case AURORA -> layers.contains(AURORA);
            case METEORS -> layers.contains(METEORS);
            case ECLIPSE, PROMINENCE -> layers.contains(SUN);
            case CONJUNCTION -> layers.contains(MOON);
            case FREIGHT, SERVICE, EXPEDITION, SMELT, FOUNDRY, HOMECOMING, CONVERGE, HELIX,
                 SURVEY, BEACON, DEPARTURE -> layers.contains(PORT);
            case ASSEMBLY, TRAIN -> layers.contains(RING);
            case SAIL, CORONATION -> layers.contains(SAILS) && layers.contains(SUN);
            case HARVEST -> layers.contains(IGNITION);
            case VISITOR -> layers.contains(GATE);
            default -> true;
        };
    }

    /** Called during setup and on Forge's client-thread reload callback. */
    public static void load() {
        if (!GTLConfig.COMMON_SPEC.isLoaded()) return;
        SkyConfig sky = GTLConfig.SKY;
        var layers = EnumSet.noneOf(Layer.class);
        sky.layers.forEach((layer,value) -> { if (value.get()) layers.add(layer); });
        var events = new HashSet<String>();
        sky.events.forEach((id,value) -> { if (value.get()) events.add(id); });
        var now = new SkyOptions(sky.enabled.get(),sky.quality.get(),sky.scene.get(),sky.volume.get(),layers,events);
        if (!active.equals(now)) {
            mask = now.bits();
            active = now;
            CivilSky.settingsChanged();
        }
    }

    public void save() {
        if (!GTLConfig.COMMON_SPEC.isLoaded()) throw new IllegalStateException("common.toml");
        SkyConfig sky = GTLConfig.SKY;
        if (sky.enabled.get() != enabled) sky.enabled.set(enabled);
        if (sky.quality.get() != quality) sky.quality.set(quality);
        if (sky.scene.get() != scene) sky.scene.set(scene);
        if (sky.volume.get() != volume) sky.volume.set(volume);
        sky.layers.forEach((layer,value) -> {
            if (value.get() != layers.contains(layer)) value.set(layers.contains(layer));
        });
        sky.events.forEach((id,value) -> {
            if (value.get() != events.contains(id)) value.set(events.contains(id));
        });
        GTLConfig.COMMON_SPEC.save();
        load();
    }
}
