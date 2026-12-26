package com.gtl.enhancedcore.client.afterlight.stage;

import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.client.renderer.AfterlightModels;
import com.mojang.blaze3d.systems.RenderSystem;

import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/** Camera-only interlude. All frame numbers are positions in the original film. */
public final class AfterlightStage implements AutoCloseable {
    public static final int FIRST = 1205, END = 3596;
    private static final int WARM = 600;
    private ExecutorService worker;
    private Future<StageReel> opening;
    private StageReel reel;
    private StageCanvas canvas;
    private Scene current, next;
    private int rendered;
    private boolean closed, warm;

    /** Returns zero for the video sections and for a background without its machine. */
    public int renderedShot() {
        return rendered;
    }

    /** Call once per display frame, including the opening. True means we supplied the frame. */
    public boolean draw(int frame, int width, int height, float light, float opacity) {
        rendered = 0;
        if (closed || frame < WARM) return false;
        RenderSystem.assertOnRenderThread();
        if (frame >= END) {
            close();
            return false;
        }
        if (width < 1 || height < 1) return false;
        try {
            if (!prepare()) return false;
            int index = 0;
            while (index + 1 < reel.shots.length && frame >= reel.shots[index + 1].start) index++;
            if (current == null || current.shot != reel.shots[index]) {
                if (current != null) current.close();
                if (next != null && next.shot != reel.shots[index]) {
                    next.close();
                    next = null;
                }
                current = next == null ? new Scene(reel.shots[index]) : next;
                next = null;
            }
            boolean ready = current.prepare();
            if (frame < FIRST) {
                // Make the expensive initial shader specialisation happen behind the film.
                if (!warm && ready && frame >= FIRST - 240) {
                    current.render(FIRST, width, height, 1, 1, false);
                    warm = true;
                }
                return false;
            }
            if (index + 1 < reel.shots.length && frame >= current.shot.start + 3) {
                if (next == null) next = new Scene(reel.shots[index + 1]);
                next.prepare();
            }
            // An unfinished scene uses the film's still. Do not draw sky and shell under it,
            // especially during the translucent escape transition.
            if (!ready || !current.render(frame, width, height, light, opacity, true)) return false;
            rendered = current.shot.index;
            return true;
        } catch (RuntimeException | LinkageError failure) {
            GTLEnhancedcore.LOGGER.warn("Afterlight stage unavailable at frame {}", frame, failure);
            close();
            return false;
        }
    }

    private boolean prepare() {
        if (worker == null) {
            worker = Executors.newSingleThreadExecutor(Thread.ofPlatform().daemon().name("Afterlight set builder")
                    .priority(Thread.NORM_PRIORITY - 1).factory());
            opening = worker.submit(StageReel::new);
        }
        if (reel == null) {
            if (!opening.isDone()) return false;
            reel = result(opening);
            opening = null;
            canvas = new StageCanvas();
        }
        return canvas.prepare(reel);
    }

    private static <T> T result(Future<T> ready) {
        try {
            return ready.get();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Stage preparation interrupted", e);
        } catch (ExecutionException e) {
            throw new IllegalStateException("Stage preparation failed", e.getCause());
        }
    }

    private final class Scene implements AutoCloseable {
        final StageReel.Shot shot;
        final StageCanvas.Hull hull = new StageCanvas.Hull();
        Future<StageShell> building;
        StageShell uploading;
        AfterlightModels model;
        boolean complete;

        Scene(StageReel.Shot shot) {
            this.shot = shot;
            StageReel source = reel;
            building = worker.submit(() -> new StageShell(source, shot));
            try {
                model = new AfterlightModels(shot.index);
            } catch (RuntimeException | LinkageError failure) {
                failed(failure);
            }
        }

        boolean prepare() {
            if (building != null && building.isDone()) {
                try {
                    uploading = result(building);
                } catch (RuntimeException error) {
                    GTLEnhancedcore.LOGGER.warn("Afterlight shell unavailable for shot {}", shot.index, error);
                }
                building = null;
            }
            if (uploading != null && canvas.upload(hull, uploading)) {
                complete = true;
                uploading = null;
            }
            return model != null && model.prepare() && complete;
        }

        boolean render(int frame, int w, int h, float light, float opacity, boolean display) {
            try {
                return canvas.draw(shot, hull, model, frame, w, h, light, opacity, display);
            } catch (RuntimeException | LinkageError failure) {
                failed(failure);
                return false;
            }
        }

        private void failed(Throwable failure) {
            model = null;
            GTLEnhancedcore.LOGGER.warn("Afterlight model unavailable for shot {}", shot.index, failure);
        }

        @Override public void close() {
            if (building != null) building.cancel(true);
            model = null; // The shared residency cache owns all formed models.
            uploading = null;
            hull.close();
        }
    }

    @Override public void close() {
        if (closed) return;
        closed = true;
        rendered = 0;
        if (worker != null) worker.shutdownNow();
        if (current != null) current.close();
        if (next != null) next.close();
        if (canvas != null) canvas.close();
        opening = null;
        worker = null;
        reel = null;
        canvas = null;
        current = next = null;
    }
}
