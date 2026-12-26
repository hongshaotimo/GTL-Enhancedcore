package com.gtl.enhancedcore.client.afterlight;

import com.gtl.enhancedcore.GTLEnhancedcore;
import java.io.IOException;
import java.util.ArrayDeque;
import java.util.Deque;

/** Only the worker reads the jar and the native decoder. The render thread never waits for a frame. */
final class FilmSpool implements AutoCloseable {
    private static final int CAPACITY = 7;
    private final Deque<FilmDecoder.Picture> queue = new ArrayDeque<>(CAPACITY);
    private final Thread worker;
    private int firstUseful;
    private volatile boolean cancelled;
    private volatile boolean failed;
    private volatile byte[] soundtrack;

    FilmSpool() {
        worker = new Thread(this::decode, "GTL Afterlight decoder");
        worker.setDaemon(true);
        worker.start();
    }

    private void decode() {
        try (var decoder = new FilmDecoder(FilmLibrary.open(), FilmLibrary.stream(FilmDecoder.FILM))) {
            if (cancelled) return;
            try (var music = FilmLibrary.stream("/assets/gtl_enhancedcore/sounds/afterlight/film.ogg")) {
                soundtrack = music.readNBytes(5 * 1024 * 1024);
                if (music.read() >= 0 || soundtrack.length == 0) throw new IOException("Invalid Afterlight audio");
            }
            for (int i = 0; i < FilmDecoder.STORED; i++) {
                synchronized (this) {
                    while (!cancelled && queue.size() == CAPACITY) wait();
                    if (cancelled) return;
                }
                var next = decoder.next();
                synchronized (this) {
                    if (cancelled) {
                        next.close();
                        return;
                    }
                    // A resource reload may have advanced through several cuts while decoding.
                    if (next.index() < firstUseful) next.close();
                    else queue.addLast(next);
                }
            }
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            if (!cancelled) failed = true;
        } catch (IOException | RuntimeException | LinkageError ex) {
            if (!cancelled) {
                failed = true;
                GTLEnhancedcore.LOGGER.warn("Afterlight decoder unavailable. The reward is unaffected.", ex);
            }
        }
    }

    boolean failed() { return failed; }
    byte[] soundtrack() { return soundtrack; }
    synchronized boolean ready() { return queue.size() == CAPACITY; }

    /** Preserve the current safety frame, skipping stale packets even after the queue refills. */
    synchronized void discardBefore(int first) {
        if (first <= firstUseful) return;
        firstUseful = first;
        while (!queue.isEmpty() && queue.getFirst().index() < first) queue.removeFirst().close();
        notifyAll();
    }

    synchronized FilmDecoder.Picture take(int wanted) {
        FilmDecoder.Picture picked = null;
        while (!queue.isEmpty() && queue.getFirst().index() <= wanted) {
            if (picked != null) picked.close();
            picked = queue.removeFirst();
        }
        if (picked != null) notifyAll();
        return picked;
    }

    @Override
    public synchronized void close() {
        if (cancelled) return;
        cancelled = true;
        notifyAll();
        while (!queue.isEmpty()) queue.removeFirst().close();
        soundtrack = null;
    }
}
