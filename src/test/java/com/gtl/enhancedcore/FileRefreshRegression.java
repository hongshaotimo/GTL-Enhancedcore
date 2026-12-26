package com.gtl.enhancedcore;

import com.gtl.enhancedcore.common.config.ConfigFiles;
import com.gtl.enhancedcore.common.config.FileRefresh;
import com.gtl.enhancedcore.common.config.TerminalDismantleConfig;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayDeque;
import java.util.concurrent.RejectedExecutionException;

/** Controlled I/O executor: no wall-clock assumptions or real game configuration. */
final class FileRefreshRegression {
    private static int assertions;

    static int run() throws Exception {
        assertions = 0;
        var queue = new ArrayDeque<Runnable>();
        var root = Files.createTempDirectory("gtle-file-refresh-");
        var file = root.resolve("settings");
        int[] reads = {0};
        boolean[] locked = {false};
        try {
            var reload = new FileRefresh<>(file, (path, size) -> {
                reads[0]++;
                if (locked[0]) throw new IOException("temporary lock");
                return size == -1 ? -1 : Integer.valueOf(Files.readString(path));
            }, null);
            check(!Files.exists(file) && reload.take() == null, "no eager I/O");
            for (int i = 0; i < 200; i++) {
                reload.request(queue::add);
                check(reload.take() == null, "owner never waits for an unscheduled read");
            }
            check(queue.size() == 1 && reads[0] == 0, "one queued task, zero game thread reads");
            queue.remove().run();
            check(reload.take() == -1 && !Files.exists(file), "missing file has owner-specific semantics");
            FileRefresh.createDefault(file, "123");
            FileRefresh.createDefault(file, "999");
            check(reload.readNow() == 123, "creating defaults never overwrites an existing file");
            reload.request(queue::add);
            queue.remove().run();
            check(reload.take() == null && reads[0] == 2, "unchanged revision skips parsing");
            Files.writeString(file, "1");
            reload.request(queue::add);
            queue.remove().run();
            ConfigFiles.writeAtomically(file, "456");
            reload.saved();
            check(reload.take() == null, "a late result cannot revert a manual save");
            reload.request(queue::add);
            queue.remove().run();
            check(reload.take() == 456, "disk verified after an explicit save");
            reload.request(queue::add);
            Files.writeString(file, "45");
            check(reload.readNow() == 45, "manual reload is immediate");
            Files.writeString(file, "45678");
            queue.remove().run();
            check(reload.take() == null, "detached worker cannot publish to the owner");
            locked[0] = true;
            reload.request(Runnable::run);
            try {
                reload.take();
                throw new AssertionError("sharing violation not reported");
            } catch (IOException expected) {
                assertions++;
            }
            locked[0] = false;
            reload.request(Runnable::run);
            check(reload.take() == 45678, "retry after an I/O error with no timestamp change");
            Files.writeString(file, "broken");
            reload.request(Runnable::run);
            try {
                reload.take();
                throw new AssertionError("invalid data accepted");
            } catch (NumberFormatException expected) {
                assertions++;
            }
            int count = reads[0];
            reload.request(Runnable::run);
            check(reload.take() == null && reads[0] == count, "invalid revision is not reparsed every tick");
            Files.writeString(file, "8");
            reload.request(task -> { throw new RejectedExecutionException(); });
            check(reload.take() == null && reads[0] == count, "shutdown never falls back to synchronous I/O");
            reload.request(Runnable::run);
            check(reload.take() == 8, "recovery after an invalid edit and rejected submission");

            Files.writeString(file, "maxConcurrentTasks=4");
            var server = new TerminalDismantleConfig.Loader(file, msg -> { throw new AssertionError(msg); });
            check(server.poll(0).maxConcurrentTasks() == 4, "startup before the first tick");
            Files.writeString(file, "maxConcurrentTasks=20");
            check(server.refresh(20, queue::add).maxConcurrentTasks() == 4, "keep previous snapshot until completion");
            queue.remove().run();
            check(server.current().maxConcurrentTasks() == 4, "workers cannot publish server state mid-tick");
            check(server.refresh(21, queue::add).maxConcurrentTasks() == 20, "next tick adopts complete settings");
            return assertions;
        } finally {
            Files.deleteIfExists(file);
            Files.deleteIfExists(root);
        }
    }

    private static void check(boolean valid, String message) {
        if (!valid) throw new AssertionError(message);
        assertions++;
    }
}
