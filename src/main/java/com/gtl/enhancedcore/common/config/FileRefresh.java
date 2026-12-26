package com.gtl.enhancedcore.common.config;

import java.io.IOException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.FileTime;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import java.util.function.Supplier;

/**
 * Single-owner file watcher. Only the I/O task sees the filesystem during play.
 * Its reader must be side-effect free and return an immutable value. All updates
 * are applied by the owner, including failures and manual reloads.
 */
public final class FileRefresh<T> {
    @FunctionalInterface
    public interface Reader<T> {
        /** Size is -1 for a missing file when automatic recreation is disabled. */
        T read(Path path, long size) throws IOException;
    }

    private record Stamp(FileTime modified, long size, Object key) {
        private static Stamp read(Path path) throws IOException {
            BasicFileAttributes a = Files.readAttributes(path, BasicFileAttributes.class);
            return new Stamp(a.lastModifiedTime(), a.size(), a.fileKey());
        }
    }

    private record Result<T>(Stamp stamp, T value, Exception failure) {}

    private static final Stamp MISSING = new Stamp(null, -1, null);
    private final Path path;
    private final Reader<T> reader;
    private final Supplier<String> defaults;
    private Stamp previous;
    private CompletableFuture<Result<T>> pending;

    public FileRefresh(Path path, Reader<T> reader, Supplier<String> defaults) {
        this.path = path;
        this.reader = reader;
        this.defaults = defaults;
    }

    public static void createDefault(Path path, String text) throws IOException {
        Files.createDirectories(path.toAbsolutePath().getParent());
        try {
            Files.writeString(path, text, StandardOpenOption.CREATE_NEW);
        } catch (FileAlreadyExistsException ignored) {
            // An editor or another loader won the race. Read its version instead.
        }
    }

    /** Startup or explicit reload only. Invalidate any older queued result. */
    public T readNow() throws IOException {
        pending = null;
        return accept(read(null));
    }

    /** An explicit save takes precedence over an in-flight read. */
    public void saved() {
        pending = null;
        // A concurrent editor could already have replaced the file again.
        // Read back the disk version once, on the next scheduled check.
        previous = null;
    }

    public void request(Executor io) {
        if (pending != null) return;
        Stamp seen = previous;
        try {
            pending = CompletableFuture.supplyAsync(() -> read(seen), io);
        } catch (RejectedExecutionException ignored) {
            // Minecraft is shutting down. Never fall back to a game thread.
        }
    }

    /** Non-blocking. Returns null while idle, unchanged or still reading. */
    public T take() throws IOException {
        if (pending == null || !pending.isDone()) return null;
        var done = pending;
        pending = null;
        return accept(done.getNow(null));
    }

    private T accept(Result<T> result) throws IOException {
        if (result == null) return null;
        previous = result.stamp;
        if (result.failure instanceof IOException io) throw io;
        if (result.failure instanceof RuntimeException ex) throw ex;
        return result.value;
    }

    private Result<T> read(Stamp seen) {
        Stamp stamp = null;
        try {
            try {
                stamp = Stamp.read(path);
            } catch (NoSuchFileException missing) {
                if (defaults == null) {
                    stamp = MISSING;
                } else {
                    createDefault(path, defaults.get());
                    stamp = Stamp.read(path);
                }
            }
            if (stamp.equals(seen)) return null;
            return new Result<>(stamp, reader.read(path, stamp.size), null);
        } catch (IOException failure) {
            // A temporary sharing violation can clear with no timestamp change.
            return new Result<>(null, null, failure);
        } catch (RuntimeException invalid) {
            // A malformed file need only be parsed once per revision.
            return new Result<>(stamp, null, invalid);
        }
    }
}
