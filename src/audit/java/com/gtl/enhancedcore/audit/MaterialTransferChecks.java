package com.gtl.enhancedcore.audit;

import com.google.gson.GsonBuilder;
import com.mojang.blaze3d.platform.GlStateManager;
import com.sun.management.ThreadMXBean;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceProvider;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL21;
import org.lwjgl.opengl.GL30;
import org.lwjgl.system.MemoryUtil;

import java.io.IOException;
import java.lang.management.ManagementFactory;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicReference;

/** Runs inside the hidden, muted Forge resource test. No worlds or persistent game settings. */
public final class MaterialTransferChecks {
    private static final String BASE = "com.gtl.enhancedcore.client.renderer.";
    private static final ThreadMXBean BEAN = (ThreadMXBean) ManagementFactory.getThreadMXBean();

    private MaterialTransferChecks() {}

    private static void require(boolean ok, String what) {
        if (!ok) throw new AssertionError(what);
    }

    private static Method method(Class<?> type, String name, Class<?>... args) throws Exception {
        Method m = type.getDeclaredMethod(name, args);
        m.setAccessible(true);
        return m;
    }

    private static int number(Object obj, String name) throws Exception {
        var f = obj.getClass().getDeclaredField(name);
        f.setAccessible(true);
        return f.getInt(obj);
    }

    private record Slot(String path, AutoCloseable texture) {}

    public static void capture(Path root, ResourceProvider resources) throws Exception {
        Path todo = root.resolve("material-sample.txt");
        if (!Files.isRegularFile(todo)) return;
        require(Files.isRegularFile(root.resolve("materials.marker")) &&
                        Files.readAllLines(root.resolve("options.txt")).stream()
                                .filter(s -> s.startsWith("soundCategory_master:")).toList()
                                .equals(List.of("soundCategory_master:0.0")),
                "Dedicated silent resource fixture required");
        var paths = Files.readAllLines(todo);
        require(new HashSet<>(paths).size() == paths.size() && !paths.isEmpty(), "Empty or repeated input");
        var result = new LinkedHashMap<String, Object>();
        try {
            var film = Class.forName(BASE + "FilmIndices");
            result.put("indices", checkIndices(film));
        } catch (ClassNotFoundException before) {
            require(!Boolean.getBoolean("gtle.indices"), "Expected index buffer implementation");
        }
        Class<?> texture = Class.forName(BASE + "MachineTexture");
        Class<?> spec = Class.forName(BASE + "MachineTexture$Spec");
        var mip = method(spec, "mip", ResourceLocation.class, int.class);
        var ctor = texture.getDeclaredConstructor(ResourceProvider.class, spec);
        ctor.setAccessible(true);
        var upload = method(texture, "upload", long.class);
        var workerMethod = method(Class.forName(BASE + "DecoderArchive"), "runWorker", Runnable.class);
        var pending = new ArrayBlockingQueue<Slot>(2);
        var failure = new AtomicReference<Throwable>();
        var rounds = new ArrayList<Map<String, Long>>();
        var large = new ArrayList<Map<String, Object>>();
        var profile = Boolean.getBoolean("gtle.alloctrace");
        var levels = new TreeMap<String, List<String>>();
        int previous = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        require(GL11.glGetInteger(GL21.GL_PIXEL_PACK_BUFFER_BINDING) == 0 &&
                GL11.glGetInteger(GL11.GL_PACK_ROW_LENGTH) == 0 &&
                GL11.glGetInteger(GL11.GL_PACK_SKIP_PIXELS) == 0 &&
                GL11.glGetInteger(GL11.GL_PACK_SKIP_ROWS) == 0, "Unexpected GL readback state");
        int alignment = GL11.glGetInteger(GL11.GL_PACK_ALIGNMENT);
        GL11.glPixelStorei(GL11.GL_PACK_ALIGNMENT, 1);
        var pixels = MemoryUtil.memAlloc(4 * 262144);
        Runnable decode = () -> {
            try {
                // Two queued, unshared objects force scratch reuse before the renderer consumes them.
                for (int pass = 0; pass < 3; ++pass) {
                    long bytes = 0, nanos = 0, cpu = 0;
                    for (String path : paths) {
                        if (Thread.interrupted()) throw new InterruptedException();
                        var file = new ResourceLocation("gtl_enhancedcore", path);
                        require(resources.getResource(file).isEmpty(), "Overridden sample " + path);
                        var request = mip.invoke(null, file, 31);
                        long before = BEAN.getCurrentThreadAllocatedBytes(), startCpu = BEAN.getCurrentThreadCpuTime();
                        long start = System.nanoTime();
                        var instance = (AutoCloseable) ctor.newInstance(resources, request);
                        nanos += System.nanoTime() - start;
                        cpu += BEAN.getCurrentThreadCpuTime() - startCpu;
                        long allocated = BEAN.getCurrentThreadAllocatedBytes() - before;
                        bytes += allocated;
                        if (allocated > 65536) large.add(Map.of("pass", pass, "file", path, "allocated", allocated));
                        boolean handed = false;
                        try {
                            if (pass == 0) {
                                pending.put(new Slot(path, instance));
                                handed = true;
                            }
                        } finally {
                            if (!handed) instance.close();
                        }
                    }
                    rounds.add(Map.of("nanos", nanos, "cpu", cpu, "bytes", bytes));
                }
            } catch (Throwable t) {
                failure.set(t);
            }
        };
        var worker = Thread.ofPlatform().name("RLE transfer audit").unstarted(() -> {
            try {
                workerMethod.invoke(null, decode);
            } catch (Throwable t) {
                failure.set(t);
            }
        });
        long totalPixels = 0;
        try {
            try (var recording = profile ? new jdk.jfr.Recording() : null) {
                if (recording != null) {
                    recording.enable("jdk.ObjectAllocationOutsideTLAB").withStackTrace();
                    recording.enable("jdk.ObjectAllocationInNewTLAB").withStackTrace();
                    recording.enable("jdk.ObjectAllocationSample").withStackTrace().with("throttle", "off");
                    recording.start();
                }
                worker.start();
                var digest = MessageDigest.getInstance("SHA-256");
                for (String path : paths) {
                    Slot slot;
                    while ((slot = pending.poll(1, TimeUnit.SECONDS)) == null) {
                        if (failure.get() != null) throw new AssertionError(failure.get());
                        require(worker.isAlive(), "Short delivery");
                    }
                    try (var tex = slot.texture()) {
                        require(path.equals(slot.path()), "Unordered delivery");
                        int calls = 0;
                        while (!(boolean) upload.invoke(tex, Long.MAX_VALUE)) require(++calls < 64, "Stalled upload");
                        int id = number(tex, "id"), mips = number(tex, "levels");
                        int width = number(tex, "width"), height = number(tex, "height");
                        require(id > 0 && mips > 0 && width * height <= 262144, path);
                        GlStateManager._bindTexture(id);
                        var checks = new ArrayList<String>();
                        try {
                            for (int level = 0; level <= mips; ++level) {
                                int count = Math.max(1, width >> level) * Math.max(1, height >> level);
                                pixels.clear().limit(4 * count);
                                GL11.glGetTexImage(GL11.GL_TEXTURE_2D, level, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, pixels);
                                require(GL11.glGetError() == GL11.GL_NO_ERROR, path + " mip " + level);
                                digest.update(pixels);
                                checks.add(HexFormat.of().formatHex(digest.digest()));
                                totalPixels += count;
                            }
                        } finally {
                            GlStateManager._bindTexture(previous);
                        }
                        levels.put(path, checks);
                    }
                }
                worker.join();
                if (failure.get() != null) throw new AssertionError(failure.get());
                require(rounds.size() == 3, "Incomplete decode check");
                if (recording != null) {
                    recording.stop();
                    recording.dump(root.resolve("rle.jfr"));
                }
            }
        } finally {
            worker.interrupt();
            worker.join();
            for (Slot slot : pending) slot.texture().close();
            GL11.glPixelStorei(GL11.GL_PACK_ALIGNMENT, alignment);
            MemoryUtil.memFree(pixels);
        }
        result.put("textures", paths.size());
        result.put("pixelsAllLevels", totalPixels);
        result.put("rounds", rounds);
        result.put("large", large);
        result.put("levels", levels);
        Files.writeString(root.resolve("material-transfer.json"), new GsonBuilder().create().toJson(result));
    }

    // Replay identical views, changed and shortened suffixes, then change the opaque prefix.
    private static Map<String, Long> checkIndices(Class<?> film) throws Exception {
        final int capacity = 27728;
        int[] indices = new int[3 * capacity];
        for (int i = 0; i < indices.length; ++i) indices[i] = Math.floorMod(i * 73, 65717);
        var ctor = film.getDeclaredConstructor(int.class);
        ctor.setAccessible(true);
        Object staging = ctor.newInstance(indices.length);
        Method begin = method(film, "begin");
        Method triangle = method(film, "triangle", int[].class, int.class);
        Method append = method(film, "appendSorted", int[].class, long[].class, int.class);
        Method upload = method(film, "upload");
        int previous = GL11.glGetInteger(GL30.GL_VERTEX_ARRAY_BINDING);
        int vao = GL30.glGenVertexArrays();
        int ebo = GL15.glGenBuffers();
        var readback = MemoryUtil.memAllocInt(indices.length);
        long full = 0, changed = 0, skipped = 0;
        int cases = 0;
        try {
            GlStateManager._glBindVertexArray(vao);
            GL15.glBindBuffer(GL15.GL_ELEMENT_ARRAY_BUFFER, ebo);
            GL15.glBufferData(GL15.GL_ELEMENT_ARRAY_BUFFER, 4L * indices.length, GL15.GL_DYNAMIC_DRAW);
            var random = new Random(20261227L);
            int[] counts = {capacity, capacity, 0, 1, 511, 512, 768, 7488, 27728};
            for (int group = 0; group < 5; ++group) {
                for (int n : counts) {
                    int rigid = group != 0 ? Math.min(9, n) : 0;
                    long[] oracle = new long[n - rigid];
                    for (int i = 0; i < oracle.length; ++i) {
                        int id = group == 4 ? n - 1 - i : i + rigid;
                        int depth = switch (group) {
                            case 0 -> id;
                            case 1 -> (i % 41) - 20;
                            case 2 -> Integer.MIN_VALUE;
                            default -> random.nextInt();
                        };
                        oracle[i] = ((long) depth << 32) | (id & 0xffffffffL);
                    }
                    long[] input = oracle.clone();
                    Arrays.sort(oracle);
                    // Interrupted writes must never be mistaken for data already on the GPU.
                    begin.invoke(staging);
                    triangle.invoke(staging, indices, 90);
                    for (int twice = 0; twice < 2; ++twice) {
                        begin.invoke(staging);
                        for (int i = 0; i < rigid; ++i) triangle.invoke(staging, indices, i * 3);
                        long[] ordered = input.clone();
                        append.invoke(staging, indices, ordered, ordered.length);
                        require(Arrays.equals(ordered, oracle), "Depth key or tie-break mismatch");
                        int total = n * 12;
                        int prefix = number(staging, "validBytes");
                        full += total;
                        changed += Math.max(0, total - prefix);
                        if (twice == 1 && total != 0) {
                            require(prefix >= total, "Repeated order marked dirty");
                            skipped++;
                        }
                        upload.invoke(staging);
                        if (n > 0) {
                            readback.clear().limit(n * 3);
                            GL15.glGetBufferSubData(GL15.GL_ELEMENT_ARRAY_BUFFER, 0L, readback);
                            for (int i = 0; i < n; ++i) {
                                int from = (i < rigid ? i : (int) oracle[i - rigid]) * 3;
                                for (int j = 0; j < 3; ++j) {
                                    if (readback.get(i * 3 + j) != indices[from + j])
                                        throw new AssertionError("Unexpected GPU triangle " + i + " of " + n);
                                }
                            }
                        }
                        require(GL11.glGetError() == GL11.GL_NO_ERROR, "Index readback");
                        ++cases;
                    }
                }
            }
        } finally {
            GlStateManager._glBindVertexArray(previous);
            GL15.glDeleteBuffers(ebo);
            GL30.glDeleteVertexArrays(vao);
            MemoryUtil.memFree(readback);
        }
        return Map.of("draws", (long) cases, "bytesFull", full, "bytesChanged", changed, "reused", skipped);
    }
}
