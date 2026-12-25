package com.gtl.enhancedcore.client.config;

import com.gtl.enhancedcore.client.sky.CivilSky;
import com.gtl.enhancedcore.client.sky.SkyOptions;
import com.gtl.enhancedcore.common.config.SkyConfig;
import com.gtl.enhancedcore.common.config.SkyConfig.Layer;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** All tabs edit one local draft. Resizing, changing tabs and leaving never commit it. */
final class SkyOptionsScreen extends ConfigPage {
    private static final String[] PAGES = {"overview", "nature", "civilization", "events"};
    private static final String[] GROUPS = {"phenomena", "activities", "branches"};
    private static final String[][] EVENTS = {SkyConfig.PHENOMENA, SkyConfig.ACTIVITIES, SkyConfig.BRANCHES};
    private static final String[] PATHS = {"industry", "solar", "exploration"};
    private static final int[] COLORS = {0xfff5bd7e, 0xfff7dc8b, 0xff9edcf4};
    private static final Layer[] NATURE = {Layer.CLOUDS, Layer.HAZE, Layer.SUN, Layer.MOON, Layer.STARS,
            Layer.GALAXY, Layer.AURORA, Layer.METEORS, Layer.PLANET};
    private static final Layer[] CIVILIZATION = {Layer.PORT, Layer.RING, Layer.TRAFFIC, Layer.SATELLITES,
            Layer.SAILS, Layer.IGNITION, Layer.GATE, Layer.ORBITAL_TWILIGHT, Layer.DEFENSE, Layer.ORBITAL_LIGHT};
    private final Set<Layer> layers = EnumSet.noneOf(Layer.class);
    private final Set<String> events = new HashSet<>();
    private int quality, scene, volume, page, group, half, right;
    private boolean enabled;
    private String packNotice;

    SkyOptionsScreen(Screen parent) {
        super(parent, "sky");
        var now = SkyOptions.active();
        enabled = now.enabled();
        quality = now.quality();
        scene = now.scene();
        volume = now.volume();
        layers.addAll(now.layers());
        events.addAll(now.events());
    }

    private static Component state(boolean on) {
        return tr(on ? "sky.on" : "sky.off").copy().withStyle(on ? ChatFormatting.AQUA : ChatFormatting.GRAY);
    }

    private Component layerLabel(Layer layer) {
        String key = layer.name().toLowerCase(Locale.ROOT);
        var value = state(layers.contains(layer));
        if (layer == Layer.CLOUDS || layer == Layer.TRAFFIC || layer == Layer.SHOWS) return tr("sky." + key, value);
        return tr("sky.page.toggle", tr("sky.page." + key), value);
    }

    private Component eventLabel(String id) {
        return tr("sky.page.toggle", tr("sky.event." + id), state(events.contains(id)));
    }

    private Component sound() {
        return tr("sky.volume", volume == 0 ? tr("sky.off") : Component.literal(volume + "%"));
    }

    private Component phase() { return tr("sky.scene", tr("sky.stage." + scene)); }
    private Component grade() { return tr("sky.quality", tr("sky.q." + quality)); }

    @Override
    protected void init() {
        super.init();
        packNotice = CivilSky.packNotice();
        half = (bodyWidth - 6) / 2;
        right = left + half + 6;
        tabs(PAGES, 26, page);
        if (page == 0) overview();
        else if (page == 3) eventList();
        else {
            Layer[] entries = page == 1 ? NATURE : CIVILIZATION;
            for (int i = 0; i < entries.length; ++i) {
                boolean full = (entries.length & 1) != 0 && i == entries.length - 1;
                var toggle = layer(entries[i], i % 2 == 0 ? left : right, 52 + 24 * (i / 2),
                        full ? bodyWidth : half);
                if (entries[i] == Layer.DEFENSE || entries[i] == Layer.ORBITAL_LIGHT || entries[i] == Layer.ORBITAL_TWILIGHT)
                    toggle.setTooltip(Tooltip.create(tr("sky.page." + entries[i].name().toLowerCase(Locale.ROOT) + "_tip")));
            }
        }
        button("sky.apply", left, height - 28, half, () -> attempt(() -> {
            new SkyOptions(enabled, quality, scene, volume, Set.copyOf(layers), Set.copyOf(events)).save();
            onClose();
        }));
        button("back", right, height - 28, half, this::onClose);
    }

    private void tabs(String[] names, int y, int current) {
        for (int i = 0; i < names.length; ++i) {
            int index = i;
            int x = left + (bodyWidth + 3) * i / names.length;
            int end = left + (bodyWidth + 3) * (i + 1) / names.length;
            button("sky.page." + names[i], x, y, end - x - 3, () -> {
                if (names == PAGES) page = index;
                else group = index;
                rebuildWidgets();
            }).active = i != current;
        }
    }

    private Button layer(Layer layer, int x, int y, int w) {
        return button(layerLabel(layer), x, y, w, b -> {
            if (!layers.remove(layer)) layers.add(layer);
            b.setMessage(layerLabel(layer));
        });
    }

    private void overview() {
        button(tr("sky.page.master", state(enabled)), left, 52, half, b -> {
            enabled = !enabled;
            b.setMessage(tr("sky.page.master", state(enabled)));
        }).setTooltip(Tooltip.create(tr("sky.page.master_tip")));
        button(grade(), right, 52, half, b -> {
            quality = (quality + 1) % 3;
            b.setMessage(grade());
        });
        button(phase(), left, 76, bodyWidth, b -> {
            scene = scene == 10 ? -1 : scene + 1;
            b.setMessage(phase());
        }).setTooltip(Tooltip.create(tr("sky.guide")));
        layer(Layer.AUDIO, left, 100, half).setTooltip(Tooltip.create(tr("sky.sound_tip")));
        button(sound(), right, 100, half, b -> {
            volume = (volume / 25 + 1) % 5 * 25;
            b.setMessage(sound());
        }).setTooltip(Tooltip.create(tr("sky.sound_tip")));
        layer(Layer.PHENOMENA, left, 124, half).setTooltip(Tooltip.create(tr("sky.page.phenomena_tip")));
        layer(Layer.ACTIVITIES, right, 124, half).setTooltip(Tooltip.create(tr("sky.page.activities_tip")));
        layer(Layer.SHOWS, left, 148, half);
        layer(Layer.RESONANCE, right, 148, half).setTooltip(Tooltip.create(tr("sky.page.resonance_tip")));
    }

    private void eventList() {
        tabs(GROUPS, 50, group);
        String[] entries = EVENTS[group];
        for (int i = 0; i < entries.length; ++i) {
            String id = entries[i];
            int lane = i / 3;
            int x = group == 2 ? left + (bodyWidth + 4) * lane / 3 : i % 2 == 0 ? left : right;
            int y = group == 2 ? 94 + 25 * (i % 3) : 74 + 22 * (i / 2);
            int w = group == 2 ? left + (bodyWidth + 4) * (lane + 1) / 3 - x - 4 : half;
            var option = button(eventLabel(id), x, y, w, b -> {
                if (!events.remove(id)) events.add(id);
                b.setMessage(eventLabel(id));
            });
            Component name = tr("sky.event." + id);
            if (group == 2) name = tr("sky.page.path", tr("sky.branch." + PATHS[i / 3]), name);
            option.setTooltip(Tooltip.create(name));
        }
    }

    @Override
    public void render(GuiGraphics g, int x, int y, float partial) {
        super.render(g, x, y, partial);
        markTab(g, 26, PAGES.length, page);
        if (page == 3) {
            markTab(g, 50, GROUPS.length, group);
            if (group == 2) {
                for (int lane = 0; lane < PATHS.length; ++lane) {
                    int center = left + (bodyWidth + 4) * (lane * 2 + 1) / 6 - 2;
                    var name = tr("sky.branch." + PATHS[lane]);
                    g.drawCenteredString(font, clipped(name, (bodyWidth - 8) / 3), center, 79, COLORS[lane]);
                }
            }
        }
        if (statusVisible()) return;
        String hint = PAGES[page] + "_hint";
        if (!enabled) hint = "disabled_hint";
        else if (page == 3 && !layers.contains(group == 0 ? Layer.PHENOMENA : Layer.ACTIVITIES))
            hint = group == 0 ? "no_phenomena" : "no_activities";
        boolean warn = enabled && page == 0 && packNotice != null;
        var lines = font.split(tr(warn ? packNotice : "sky.page." + hint), bodyWidth);
        int y0 = page == 3 && group != 2 ? 186 : 176;
        for (int i = 0; i < Math.min(lines.size(), 2); i++)
            g.drawCenteredString(font, lines.get(i), width / 2, y0 + 10 * i, warn ? 0xffcd83 : 0xc8d7e5);
    }

    private void markTab(GuiGraphics g, int y, int count, int index) {
        int start = left + (bodyWidth + 3) * index / count;
        int end = left + (bodyWidth + 3) * (index + 1) / count - 3;
        g.fill(start + 1, y + 18, end - 1, y + 20, 0xff8ed8e6);
    }
}
