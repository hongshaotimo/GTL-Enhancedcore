package com.gtl.enhancedcore.client.sky;

import org.joml.Vector3f;

import java.util.Locale;

import static com.gtl.enhancedcore.client.sky.SkyCalendar.Kind.*;

/**
 * A deterministic client ephemeris. One slot owns a single focus, including its fade.
 * No chunk queries, event entities, per-frame random numbers, save writes or packets.
 * Game time advances the choreography. Local solar time only chooses a suitable sky.
 */
final class SkyCalendar {
    enum Kind {
        NONE(0, 1), ECLIPSE(0, 244), COMET(0, 210), NOVA(0, 176), CONJUNCTION(0, 166),
        AURORA(0, 190), LENS(0, 132),
        LAUNCH(1, 48), REENTRY(2, 37), FREIGHT(3, 122), ASSEMBLY(4, 96), TRAIN(5, 76),
        SERVICE(6, 82), SAIL(7, 112), EXPEDITION(8, 100), HARVEST(9, 103), VISITOR(10, 121),
        SMELT(4, 78), CONVERGE(4, 87), SURVEY(4, 92),
        HOMECOMING(9, 107), CORONATION(9, 115), DEPARTURE(9, 98),
        METEORS(0, 54), PULSAR(0, 66), PROMINENCE(0, 58), SHATTER(0, 74),
        FOUNDRY(6, 64), HELIX(6, 72), BEACON(6, 68);

        final String id;
        final int stage, duration;
        Kind(int stage, int seconds) {
            id = name().toLowerCase(Locale.ROOT);
            this.stage = stage;
            duration = seconds * 20;
        }

        SkyLineage lineage() {
            return switch (this) {
                case SMELT, FOUNDRY, HOMECOMING -> SkyLineage.INDUSTRY;
                case CONVERGE, HELIX, CORONATION -> SkyLineage.SOLAR;
                case SURVEY, BEACON, DEPARTURE -> SkyLineage.EXPLORATION;
                default -> SkyLineage.COMMON;
            };
        }

        boolean solar() { return this == ECLIPSE || this == PROMINENCE || this == SAIL || this == CORONATION; }
        boolean nightOnly() {
            return switch (this) {
                case COMET, CONJUNCTION, AURORA, LENS, METEORS, PULSAR, SHATTER,
                     FOUNDRY, HELIX, BEACON, HOMECOMING, DEPARTURE -> true;
                default -> false;
            };
        }
    }

    // The same constants are injected into the three GLSL stages during asset preparation.
    static String defines() {
        var text = new StringBuilder();
        for (var kind : Kind.values())
            text.append("#define SKY_").append(kind.name()).append(' ').append(kind.ordinal()).append('\n');
        return text.toString();
    }

    record Show(Kind kind, float phase, float variant, float strength, float passage, float relic, float source) {
        static final Show QUIET = new Show(NONE, 0, 0, 0, .5f, 0, 0);

        // Northern/western empty lanes leave the ring, starport and southern planet legible.
        Vector3f direction() {
            return switch (kind) {
                case COMET -> polar(132 + 37 * (passage - .5) + 12 * (phase - .5),
                        36 + 12 * variant + 7 * Math.sin(Math.PI * passage) - 6 * phase);
                case LENS -> polar(106 + 35 * variant - 12 * phase, 32 + 18 * variant);
                case AURORA -> polar(155, 32);
                case METEORS -> polar(-141 + 18 * variant, 47);
                case PULSAR -> polar(118 + 20 * variant, 51);
                case SHATTER -> polar(-64 + 25 * variant, 38 + 10 * variant);
                case REENTRY -> polar(-101 - 19 * variant, 42);
                case LAUNCH -> polar(-83 + 15 * variant, 28);
                case HARVEST -> new Vector3f(-.978f, .812f, .55f).normalize();
                case VISITOR -> new Vector3f(.404f, .723f, -1f).normalize();
                default -> remnant();
            };
        }

        Vector3f remnant() { return polar(97 + 43 * source, 39 + 20 * source); }

        String bearing(VaultFrame.Observer site) {
            return switch (kind) {
                case ECLIPSE, SAIL, CORONATION, PROMINENCE -> "sun";
                case CONJUNCTION -> "moon";
                case FREIGHT, SERVICE, EXPEDITION, SMELT, CONVERGE, SURVEY, FOUNDRY,
                     HELIX, BEACON, HOMECOMING, DEPARTURE -> site.bearing(VaultFrame.PORT, 0, false);
                case ASSEMBLY, TRAIN -> site.bearing(VaultFrame.RING, 0, false);
                case VISITOR -> site.heading(new Vector3f(.404f, .723f, -1f).normalize(5100));
                default -> VaultFrame.Observer.compass(direction());
            };
        }
    }

    private static Vector3f polar(double yaw, double elevation) {
        double a = Math.toRadians(yaw), e = Math.toRadians(elevation);
        return new Vector3f((float) (-Math.sin(a) * Math.cos(e)), (float) Math.sin(e),
                (float) (Math.cos(a) * Math.cos(e)));
    }

    private static final int SLOT = 12_000;
    private static final int NOVA_PERIOD = 72;
    private static final Kind[] ACTIVITIES = {LAUNCH, REENTRY, FREIGHT, ASSEMBLY, TRAIN, SERVICE, SAIL,
            EXPEDITION, HARVEST, VISITOR};
    private final long seed;
    private final int novaSlot;
    private final float source;

    SkyCalendar(long skyKey) {
        seed = mix(skyKey);
        novaSlot = 24 + choice(mix(seed + 145), 40);
        source = fraction(mix(seed + 15));
    }

    private static long mix(long x) {
        x = (x ^ (x >>> 30)) * 0xbf58476d1ce4e5b9L;
        x = (x ^ (x >>> 27)) * 0x94d049bb133111ebL;
        return x ^ (x >>> 31);
    }
    private static int choice(long key, int count) { return (int) ((key >>> 1) % count); }
    private static float fraction(long key) { return (key >>> 40) * 0x1p-24f; }
    private static float ease(float x) {
        x = Math.clamp(x, 0f, 1f);
        return x * x * (3 - 2 * x);
    }

    static Show preview(Kind kind, float phase, float variant) {
        return make(kind, phase, variant, .5f, 0, variant);
    }

    private static Show make(Kind kind, float phase, float variant, float passage, float relic, float source) {
        float fade = ease(phase / .09f) * ease((1 - phase) / .12f);
        return new Show(kind, phase, variant, fade, passage, relic, source);
    }

    private long center(long slot) {
        return slot * SLOT + 6000 + choice(mix(seed + slot * 13 + 3), 3001) - 1500;
    }

    // One quiet, long-lived landmark. It brightens over two game days before the outburst.
    // Reconstruct from time alone, even on first joining a running server.
    private float relic(long slot, long ticks, float partial) {
        long cycle = Math.floorDiv(slot - novaSlot, NOVA_PERIOD);
        long last = center(novaSlot + cycle * NOVA_PERIOD);
        long next = center(novaSlot + (cycle + 1) * NOVA_PERIOD);
        float since = ticks - last + partial;
        float before = ticks - next + partial;
        float established = cycle > 0 ? 1 : cycle < 0 ? 0 : ease(since / 1350);
        float signal = cycle < 0 ? ease(1 + before / 48000) : ease(1 + since / 48000) * (1 - ease(since / 1350));
        return .32f * established + .68f * Math.max(signal, ease(1 + before / 48000));
    }

    Show at(long ticks, float partial, long solarTime, boolean movingSun, int stage, boolean traffic) {
        return at(ticks, partial, solarTime, movingSun, stage, traffic, SkyLineage.COMMON);
    }

    Show at(long ticks, float partial, long solarTime, boolean movingSun, int stage, boolean traffic,
            SkyLineage path) {
        long slot = Math.floorDiv(ticks, SLOT);
        long center = center(slot);
        long clock = Math.floorMod(solarTime, 24000);
        if (movingSun) clock = Math.floorMod(clock + center - ticks, 24000);
        boolean dark = clock >= 13900 && clock < 22100;
        boolean light = clock >= 1400 && clock < 10600;
        long roll = mix(seed + 101 * slot + 7);
        float memory = relic(slot, ticks, partial);
        float delta = ticks - center + partial;
        Kind kind = NONE;
        float variant = fraction(mix(roll));
        float passage = .5f;

        // Each return keeps the same colour and orbit over 3–5 nights. Only the short
        // visible part of the passage owns a slot, leaving the other half-day free.
        long returnIndex = Math.floorDiv(slot, 26);
        long orbit = mix(seed + 471 * returnIndex + 46);
        int nights = 3 + choice(orbit, 3);
        int visit = Math.floorMod(slot, 26) - (returnIndex == 0 ? 1 : choice(mix(orbit), 15));
        if (Math.floorMod(slot - novaSlot, NOVA_PERIOD) == 0) {
            kind = NOVA;
            variant = source;
        } else if (dark && visit >= 0 && visit < nights * 2) {
            kind = COMET;
            variant = fraction(mix(orbit + 2));
            passage = (visit / 2) / (float) (nights - 1);
        } else if (light) {
            int sky = choice(roll, 10);
            if (sky == 0) kind = ECLIPSE;
            else if (sky == 1) kind = PROMINENCE;
        } else if (dark) {
            // Six phenomena share the old seven chances. Other slots remain available
            // for shipyards, the earliest stages and nights with no production at all.
            kind = switch (choice(roll, 16)) {
                case 0 -> LENS;
                case 1 -> CONJUNCTION;
                case 2 -> PULSAR;
                case 3, 4 -> AURORA;
                case 5 -> METEORS;
                case 6 -> SHATTER;
                default -> NONE;
            };
        }

        if (kind == NONE && traffic && stage > 0 && choice(mix(roll + 1), 10) < (stage == 1 ? 4 : 8)) {
            // Civil traffic shares the same opportunities across teams. Never unlock an
            // object early just because a later team is standing nearby.
            int count = Math.min(stage, ACTIVITIES.length);
            int index = choice(mix(roll + 2), count);
            if (slot > 0 && index == choice(mix(mix(seed + 101 * (slot - 1) + 7) + 2), count))
                index = (index + 1) % count;
            kind = ACTIVITIES[index];
            if (kind == SAIL && !light) kind = TRAIN;
            // Only replace a scheduled traffic slot. Keep the natural sky common across teams.
            if (path != SkyLineage.COMMON && stage >= VaultFrame.RING) {
                // Common night phenomena consume more slots than daytime ones. Balance
                // the remaining opportunities without moving the sun or displacing a comet.
                boolean solar = path == SkyLineage.SOLAR;
                boolean rare = stage >= VaultFrame.IGNITION && (solar ? light : dark)
                        && choice(mix(roll + 41), solar ? 9 : 4) == 0;
                if (rare) kind = path.operation(true);
                else if (dark && stage >= VaultFrame.CLOSURE && choice(mix(roll + 53), 3) == 0)
                    kind = path.exhibition();
                else if (choice(mix(roll + 47), 4) == 0) kind = path.operation(false);
            }
        }
        if (kind != NONE && Math.abs(delta) < kind.duration * .5f)
            return make(kind, .5f + delta / kind.duration, variant, passage, memory, source);
        return memory > 0 ? new Show(NONE, 0, 0, 0, .5f, memory, source) : Show.QUIET;
    }
}
