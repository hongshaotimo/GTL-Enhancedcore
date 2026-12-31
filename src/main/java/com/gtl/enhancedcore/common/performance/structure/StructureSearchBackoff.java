package com.gtl.enhancedcore.common.performance.structure;

/** Per-controller scheduling only; contains no world, inventory or recipe references. */
public final class StructureSearchBackoff {
    private long revision;
    private long retryAt;
    private int failures;
    private boolean delayed;
    private volatile boolean urgent;

    private boolean building, buildProbe;
    private boolean searching;
    private boolean pending;
    private boolean available = true;
    private boolean requiresFormation;

    /** A change bypasses the stagger once. Failed, unchanged structures keep the normal backoff. */
    public boolean urgent() { return urgent; }

    public synchronized long begin(long now) {
        if (!available || building || searching || pending || (delayed && now - retryAt < 0)) return -1;
        urgent = false;
        searching = true;
        requiresFormation = true;
        return revision;
    }

    public synchronized void wake() {
        revision++;
        failures = 0;
        delayed = false;
        urgent = available && !building;
    }

    /** Only the automatic retry loop is suspended while a player is actually building. */
    public synchronized boolean beginTerminalBuild() {
        if (!available || building) return false;
        building = true;
        wake(); // retire any pending pre-build confirmation
        return true;
    }

    public synchronized void endTerminalBuild() {
        if (!building) return;
        building = false;
        buildProbe = true;
        wake();
    }

    /** A long terminal build can outlast the original placement tickets. Consume once. */
    public synchronized boolean takeBuildProbe() {
        boolean pendingProbe = buildProbe;
        buildProbe = false;
        return pendingProbe;
    }

    public synchronized void load() { available = true; searching = false; requiresFormation = true; wake(); }
    public synchronized void unload() { available = false; wake(); }

    /** Matcher success clears its error before the server thread restores machine capabilities. */
    public synchronized boolean requiresFormation() { return requiresFormation; }

    /** Called by the actual native callback, including a successful manual/event-driven rebuild. */
    public synchronized void formationCompleted() { buildProbe = false; requiresFormation = false; wake(); urgent = false; }

    public synchronized boolean current(long token) { return available && revision == token; }
    public synchronized void lockBusy() { searching = false; }

    public synchronized void failed(long now, long token) {
        searching = false;
        if (!available || revision != token) return;
        failures = Math.min(4, failures + 1);
        long seconds = Math.min(10, 1L << failures);
        retryAt = now + seconds * 1_000_000_000L;
        delayed = true;
    }

    public synchronized boolean queue(long token) {
        searching = false;
        if (!available || revision != token || pending) return false;
        pending = true;
        return true;
    }

    public synchronized void completed() { pending = false; }
    public synchronized int failures() { return failures; }
}
