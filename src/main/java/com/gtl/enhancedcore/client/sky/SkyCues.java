package com.gtl.enhancedcore.client.sky;

import static com.gtl.enhancedcore.client.sky.SkyCalendar.Kind.*;

/** Cue positions are the visual impact, not the start of a sound file. No per-frame allocation. */
final class SkyCues {
    enum Voice {
        FOLD(.16f), LOCK(.32f), CORONA(.56f), RUSH(.80f), SIGNAL(.13f),
        PRESSURE(1.72f), THUNDER(.24f), PLUME(.34f), HARBOR(.74f), PRISM(.22f);
        final float attack;
        Voice(float seconds) { attack = seconds; }
    }
    record Cue(Voice voice, float at, float gain, float speed) {
        float onset() { return at - voice.attack / speed; }
    }
    record Track(float seconds, Cue lead, Cue main) {}
    private static final Track[] EVENTS = new Track[SkyCalendar.Kind.values().length];
    private static final Track[] STAGES = new Track[11];

    private static void event(SkyCalendar.Kind event, float point, Voice voice, float gain, float speed) {
        float duration = event.duration / 20f;
        EVENTS[event.ordinal()] = new Track(duration, null, new Cue(voice, duration * point, gain, speed));
    }
    private static void lead(SkyCalendar.Kind event, float earlier, Voice voice, float gain, float speed) {
        Track t = EVENTS[event.ordinal()];
        EVENTS[event.ordinal()] = new Track(t.seconds, new Cue(voice, t.main.at - earlier, gain, speed), t.main);
    }
    private static void stage(int id, float time, Voice voice, float gain, float speed) {
        float duration = id == 9 ? 30 : id == 10 ? 21.5f : 15;
        STAGES[id] = new Track(duration, null, new Cue(voice, time * duration, gain, speed));
    }
    static {
        event(ECLIPSE, .50f, Voice.PRESSURE, .64f, .97f);
        event(COMET, .46f, Voice.CORONA, .44f, .80f);
        event(NOVA, .52f, Voice.THUNDER, .90f, .92f);
        event(CONJUNCTION, .51f, Voice.PRISM, .33f, 1.18f);
        event(AURORA, .48f, Voice.CORONA, .37f, .71f);
        event(LENS, .47f, Voice.PRESSURE, .61f, 1.15f);
        event(METEORS, .54f, Voice.RUSH, .82f, .77f);
        event(PULSAR, .52f, Voice.SIGNAL, .65f, .71f);
        event(PROMINENCE, .49f, Voice.PLUME, .73f, .80f);
        event(SHATTER, .56f, Voice.THUNDER, .74f, 1.07f);
        event(LAUNCH, .58f, Voice.PLUME, .68f, 1.08f);
        event(REENTRY, .48f, Voice.RUSH, .72f, .94f);
        event(FREIGHT, .56f, Voice.LOCK, .55f, .73f);
        event(ASSEMBLY, .70f, Voice.LOCK, .61f, .88f);
        event(TRAIN, .50f, Voice.RUSH, .44f, .68f);
        event(SERVICE, .64f, Voice.SIGNAL, .34f, 1.10f);
        event(SAIL, .64f, Voice.CORONA, .47f, .87f);
        event(EXPEDITION, .51f, Voice.PLUME, .62f, 1.19f);
        event(HARVEST, .56f, Voice.PRISM, .52f, .76f);
        event(VISITOR, .50f, Voice.SIGNAL, .50f, .64f);
        event(SMELT, .47f, Voice.THUNDER, .58f, 1.22f);
        event(CONVERGE, .52f, Voice.CORONA, .64f, 1.04f);
        event(SURVEY, .52f, Voice.SIGNAL, .52f, .94f);
        event(FOUNDRY, .56f, Voice.PLUME, .76f, .91f);
        event(HELIX, .52f, Voice.PRISM, .62f, 1.06f);
        event(BEACON, .61f, Voice.SIGNAL, .69f, .84f);
        // Only the three final wonders have a second cue. At normal speed even the
        // longest harbour resonance has completely decayed before the locks engage.
        event(HOMECOMING, .72f, Voice.LOCK, .89f, .68f);
        lead(HOMECOMING, 14f, Voice.HARBOR, .62f, .86f);
        event(CORONATION, .54f, Voice.PRISM, .74f, .88f);
        lead(CORONATION, 10f, Voice.CORONA, .43f, .83f);
        event(DEPARTURE, .779f, Voice.FOLD, .92f, .95f);
        lead(DEPARTURE, 11f, Voice.SIGNAL, .49f, .77f);
        stage(1, .58f, Voice.PLUME, .63f, 1.03f);
        stage(2, .66f, Voice.SIGNAL, .44f, 1.06f);
        stage(3, .76f, Voice.HARBOR, .54f, .97f);
        stage(4, .72f, Voice.LOCK, .52f, .89f);
        stage(5, .75f, Voice.RUSH, .56f, .84f);
        stage(6, .76f, Voice.LOCK, .75f, .74f);
        stage(7, .75f, Voice.CORONA, .52f, .84f);
        stage(8, .69f, Voice.PLUME, .68f, .89f);
        stage(9, .635f, Voice.FOLD, .82f, .88f);
        stage(10, .335f, Voice.PRISM, .73f, .71f);
    }

    private Track track;
    private float previous;
    private boolean led, struck;

    static Track select(SkyCalendar.Kind kind, int stage, float ceremony) {
        return kind != NONE ? EVENTS[kind.ordinal()] : ceremony < 1f ? STAGES[stage] : null;
    }

    void reset() { track = null; }

    /** Consume the displayed timeline once, including muted passages. Jumps, re-entry
     * and a paused client never play a backlog. Only an explicit take can start at peak. */
    Cue advance(Track current, float phase, boolean startAtPeak) {
        if (current == null) { reset(); return null; }
        float now = current.seconds * phase;
        Cue hit = current.main;
        if (track != current || now < previous - 1f) {
            track = current;
            previous = now;
            led = current.lead == null || now >= current.lead.onset();
            struck = now >= hit.onset();
            return startAtPeak && struck && now <= hit.at + .65f ? hit : null;
        }
        if (now <= previous) return null;
        boolean jump = now - previous > 1.25f;
        previous = now;
        if (!struck && now >= hit.onset()) {
            struck = true;
            led = true;
            return jump ? null : hit;
        }
        if (!led && now >= current.lead.onset()) {
            led = true;
            return jump ? null : current.lead;
        }
        return null;
    }
}
