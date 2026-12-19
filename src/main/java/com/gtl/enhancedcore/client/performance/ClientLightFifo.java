package com.gtl.enhancedcore.client.performance;

import it.unimi.dsi.fastutil.longs.LongArrayFIFOQueue;

/** Only the two primitive queues of an exact vanilla client light engine.
 * Preserve FastUtil's ring and growth. Avoid repeatedly shrinking and growing the
 * same buffers as consecutive section update batches enter the engine. */
public final class ClientLightFifo extends LongArrayFIFOQueue {
    private static final long serialVersionUID = 1L;
    static final int SEED = 511, RETAIN = SEED << 9, IDLE_TICKS = 40;

    public interface Owner {
        void enhancedcore$finishLightFifoTick();
    }

    // These are render-thread local just like FastUtil's ring state.
    private boolean touched;
    private int quietTicks;

    private ClientLightFifo() {
        super(SEED - 1); // FastUtil 8.5.9 allocates capacity + one sentinel.
    }

    public static ClientLightFifo replaceExact(LongArrayFIFOQueue vanilla) {
        return vanilla != null && vanilla.getClass() == LongArrayFIFOQueue.class && vanilla.isEmpty()
                ? new ClientLightFifo() : null;
    }

    @Override
    public long dequeueLong() {
        final int size = length;
        final int head = start;
        if (head == end) return super.dequeueLong(); // Native empty check and exception.
        if (size > SEED && !touched) touched = true;
        if (size > RETAIN) return super.dequeueLong(); // Native reduce for exceptional waves.
        long value = array[head];
        start = head + 1 == size ? 0 : head + 1;
        // Only reduce() is omitted: don't repeatedly allocate / copy while these waves are arriving.
        return value;
    }

    public void finishTick() {
        boolean busy = touched || start != end;
        touched = false;
        if (busy || length == SEED) {
            quietTicks = 0;
            return;
        }
        if (++quietTicks < IDLE_TICKS) return;
        // Empty only. trim() would reset length to 1 and lose the aligned growth series.
        array = new long[SEED];
        length = SEED;
        start = end = quietTicks = 0;
    }

    int capacity() {
        return length;
    }
}
