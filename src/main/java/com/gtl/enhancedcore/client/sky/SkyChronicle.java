package com.gtl.enhancedcore.client.sky;

import dev.ftb.mods.ftbquests.client.ClientQuestFile;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.util.ObfuscationReflectionHelper;

import java.lang.ref.WeakReference;

/** Read-only view of the quest book already synchronised by FTB Quests. */
final class SkyChronicle {
    private static final boolean QUESTS = ModList.get().isLoaded("ftbquests");
    private static final long[][] MILESTONES = {
            {}, {0x0931ECBAAD9252C7L}, // first rocket
            {0x5CE474BD971D9A4BL, 0x14D60DF010FF0396L, 0x0889DB18E2C68D67L}, // EV launches
            {0x36F5A40D3976E512L, 0x67784DEB22D18308L, 0x7FD1D1D8ED72D40CL}, // IV - ZPM
            {0x0936769874A5F740L, 0x32A49A2CBFC934C8L}, // UHV hatch / titansteel
            {0x78F0147BABE80DDDL, 0x1AA874C1351E4A0DL}, // UEV hatch / adamantine
            {0x31AA3CEE0C967212L, 0x068D3872684D8A29L}, // UIV hatch / QGP
            {0x17F6AFC430A15CDAL, 0x6E3F07B3E9AB5882L, 0x365548266DF60F91L}, // UXV - spacetime
            {0x63887031FAFEF7E7L, 0x04AAE00320F3AF3DL}, // either orbital station
            {0x0610CD9378D8B0ADL, 0x5CA04083FCFD26A8L}, // artificial star
            {0x571E7270727E9C10L} // actual stargate travel
    };
    private long checkAt, start;
    private int stage = -1, override = -1;
    private Object owner;
    private boolean playing;
    private SkyCalendar calendar;
    private SkyLineage teamPath = SkyLineage.COMMON, previousPath = SkyLineage.COMMON, chosen = SkyLineage.COMMON;
    private long since = -100;
    private boolean changing;
    private WeakReference<BiomeManager> manager = new WeakReference<>(null);
    private SkyCalendar.Kind preview = SkyCalendar.Kind.NONE;
    private int still;
    private long previewStart, resume;
    private float variant;

    private SkyCalendar calendar(ClientLevel level) {
        BiomeManager biomes = level.getBiomeManager();
        if (manager.get() != biomes) {
            // 1.20.1 BiomeManager.biomeZoomSeed: public, obfuscated biome salt sent at login.
            // Read once on world change. Never query the server, chunks or actual world seed.
            long salt;
            try {
                salt = ObfuscationReflectionHelper.<Long, BiomeManager>getPrivateValue(
                        BiomeManager.class, biomes, "f_47863_");
            } catch (ObfuscationReflectionHelper.UnableToFindFieldException
                    | ObfuscationReflectionHelper.UnableToAccessFieldException ex) {
                salt = 0;
            }
            manager = new WeakReference<>(biomes);
            calendar = new SkyCalendar(salt);
            resume = 0;
        }
        return calendar;
    }

    void preview(SkyCalendar.Kind kind, int percent, long ticks, int palette) {
        preview = kind;
        still = percent;
        previewStart = ticks;
        variant = (palette + .5f) / 4;
        playing = false;
    }

    void exhibit(SkyLineage path, int level, long now) {
        show(level, now, false);
        chosen = path;
    }

    private void route(SkyLineage value, long ticks) {
        if (teamPath == value) return;
        previousPath = teamPath;
        teamPath = value;
        since = ticks;
        changing = stage >= VaultFrame.PORT;
    }

    SkyLineage path(long ticks, int current) {
        if (preview.lineage() != SkyLineage.COMMON) return preview.lineage();
        if (override >= 0) return chosen;
        if (current < VaultFrame.PORT) return SkyLineage.COMMON;
        return changing && ticks >= since && ticks < since + 40 ? previousPath : teamPath;
    }

    float portFade(long ticks, float partial) {
        if (!changing || override >= 0 || preview != SkyCalendar.Kind.NONE) return 1;
        if (ticks < since || ticks >= since + 80) {
            changing = false;
            return 1;
        }
        float v = Math.min(1f, Math.abs(ticks - since + partial - 40) / 40f);
        return v * v * (3 - 2 * v);
    }

    SkyCalendar.Show activity(ClientLevel level, long ticks, float partial, int current, SkyOptions opts) {
        var clock = calendar(level);
        if (preview != SkyCalendar.Kind.NONE) {
            float phase = still > 0 ? still / 100f : (ticks - previewStart + partial) / preview.duration;
            if (phase >= 0 && phase < 1) return SkyCalendar.preview(preview, phase, variant);
            preview = SkyCalendar.Kind.NONE;
        }
        if (playing) resume = ticks + 80;
        if (override >= 0 || ticks < resume) return SkyCalendar.Show.QUIET;
        var show = clock.at(ticks, partial, level.getDayTime(),
                level.getGameRules().getBoolean(GameRules.RULE_DAYLIGHT), current, opts.layers().contains(
                        com.gtl.enhancedcore.common.config.SkyConfig.Layer.ACTIVITIES), path(ticks, current));
        // Keep the server-independent slot empty when its show is hidden. Never re-roll.
        if (!opts.visible(show.kind())) return SkyCalendar.Show.QUIET;
        if (show.relic() > 0 && !opts.visible(SkyCalendar.Kind.NOVA))
            show = new SkyCalendar.Show(show.kind(),show.phase(),show.variant(),show.strength(),
                    show.passage(),0,show.source());
        if (ticks >= resume + 120 || resume == 0) return show;
        float f = (ticks - resume + partial) / 120;
        return new SkyCalendar.Show(show.kind(), show.phase(), show.variant(), show.strength() * f,
                show.passage(), show.relic() * f, show.source());
    }

    private static final class Book {
        static int read(SkyChronicle sky, long ticks) {
            var file = ClientQuestFile.INSTANCE;
            if (file == null || file.selfTeamData == null) return -1;
            var team = file.selfTeamData;
            if (sky.owner != team) {
                sky.owner = team;
                sky.stage = -1;
                sky.teamPath = SkyLineage.COMMON;
                sky.changing = false;
            }
            sky.route(SkyLineage.fromHistory(id -> file.getQuest(id) == null ? 0
                    : team.getCompletedTime(id).map(java.util.Date::getTime).orElse(0L)), ticks);
            for (int i = MILESTONES.length - 1; i > 0; --i)
                for (long key : MILESTONES[i]) {
                    var task = file.getQuest(key);
                    if (task != null && team.isCompleted(task)) return i;
                }
            return 0;
        }
    }

    void reset() {
        owner = null;
        teamPath = previousPath = chosen = SkyLineage.COMMON;
        changing = false;
        manager.clear();
        resume = 0;
        preview = SkyCalendar.Kind.NONE;
        checkAt = 0;
        stage = -1;
        override = -1;
        playing = false;
    }

    void show(int value, long now, boolean animate) {
        preview = SkyCalendar.Kind.NONE;
        resume = 0;
        chosen = SkyLineage.COMMON;
        changing = false;
        stage = override = value;
        playing = animate && value >= 0;
        start = now;
        checkAt = 0;
    }

    int stage(long ticks, SkyOptions options) {
        if (override != -1) return override;
        boolean fixed = options.scene() != SkyOptions.AUTO;
        if (ticks >= checkAt || ticks < checkAt - 20) {
            checkAt = ticks + 20;
            int n = fixed ? options.scene() : QUESTS ? Book.read(this, ticks) : 0;
            if (fixed && QUESTS) Book.read(this, ticks);
            if (n >= 0 && stage != n) {
                playing = !fixed && stage >= 0 && n > stage && options.shows() && options.stageVisible(n);
                start = ticks;
                stage = n;
            }
        }
        return Math.max(stage, 0);
    }

    float progress(long ticks, float partial) {
        if (!playing) return 1;
        float duration = stage == VaultFrame.IGNITION ? 600 : stage == VaultFrame.GATE ? 430 : 300;
        float elapsed = ticks - start + partial;
        if (elapsed >= duration || elapsed < 0) {
            playing = false;
            return 1;
        }
        return elapsed / duration;
    }
}
