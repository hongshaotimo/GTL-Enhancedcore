package com.gtl.enhancedcore.common.throne;

import java.util.Objects;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import java.util.function.Supplier;

/** Per-controller server-thread state. There is never a client request to pay, advance or mint. */
public final class ThroneRitual {
    public static final int SHRINK = 140, END = 240;
    public enum Issue { RETRY, CREATED, EXISTING }
    public enum Step { WAIT, ADVANCED, MINTED, RESUMED, FINISHED }
    public record Save(int seals, int tick, UUID token) {
        public Save {
            if ((seals & ~15) != 0 || tick < -1 || tick >= END ||
                ((tick >= 0) != (token != null)) ||
                (tick < 0 && seals == 15) || (tick >= 0 && tick < SHRINK && seals != 15) ||
                (tick >= SHRINK && seals != 0)) throw new IllegalArgumentException("Invalid FA-1 state");
        }
    }
    private int seals;
    private int tick = -1;
    private UUID token;
    private boolean busy;
    private long lastFrame = Long.MIN_VALUE;
    private final Supplier<UUID> nonce;

    public ThroneRitual() { this(UUID::randomUUID); }
    public ThroneRitual(Supplier<UUID> nonce) { this.nonce = Objects.requireNonNull(nonce); }
    public int seals() { return seals; }
    public int tick() { return tick; }
    public boolean pending() { return tick >= 0 && tick < SHRINK; }
    public boolean used(int slot) { return (seals & (1 << slot)) != 0; }
    public Save save() { return new Save(seals, tick, token); }
    public void load(Save s) {
        if (busy) throw new IllegalStateException("Reentrant FA-1 load");
        seals = s.seals(); tick = s.tick(); token = s.token();
        lastFrame = Long.MIN_VALUE;
    }

    /** consumeOne checks that the same entity is still alive and in place, then removes exactly one item. */
    public boolean offer(int slot, String item, boolean allowed, BooleanSupplier consumeOne) {
        if (busy || !allowed || tick != -1 || slot < 0 || slot >= 4 || used(slot)
                || !ThronePlan.OFFERS.get(slot).equals(item)) return false;
        busy = true;
        try {
            int next = seals | 1 << slot;
            UUID serial = next == 15 ? Objects.requireNonNull(nonce.get()) : null;
            if (!consumeOne.getAsBoolean()) return false;
            seals = next;
            if (seals == 15) { token = serial; tick = 0; }
            return true;
        } finally { busy = false; }
    }

    /** Call once before scanning new offerings. Recovery does not recheck the paid recipe. */
    public Step advance(long gameTime, boolean formed, boolean gate, Function<UUID, Issue> sink) {
        if (busy || !formed || tick < 0 || lastFrame == gameTime || (pending() && !gate)) return Step.WAIT;
        lastFrame = gameTime;
        if (tick == SHRINK - 1) {
            busy = true;
            try {
                Issue r = Objects.requireNonNull(sink.apply(token));
                if (r == Issue.RETRY) return Step.WAIT;
                tick = SHRINK;
                seals = 0;
                return r == Issue.CREATED ? Step.MINTED : Step.RESUMED;
            } finally { busy = false; }
        }
        if (++tick >= END) {
            tick = -1;
            token = null;
            return Step.FINISHED;
        }
        return Step.ADVANCED;
    }
}
