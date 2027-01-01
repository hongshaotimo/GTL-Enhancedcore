package com.gtl.enhancedcore.client.performance.bloom;

import com.gtl.enhancedcore.UpstreamPreviewContractRegression;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.jar.JarFile;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PathPackResources;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceMetadata;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;

/** No game or graphics context: exercise the actual alias guard and both upstream call sites. */
public final class RubberPlanksAliasRegression {
    private RubberPlanksAliasRegression() {}

    public static int run() throws IOException {
        contract();
        String storage = "assets/gtceu/textures/block/storage/rubber_planks.png";
        byte[] packaged = Files.readAllBytes(Path.of("src/main/resources", storage));
        try (var gt = new JarFile("libs/gtceu-1.20.1-1.4.4.jar");
                var original = gt.getInputStream(gt.getEntry("assets/gtceu/textures/block/rubber_planks.png"))) {
            check(gt.getEntry(storage).getSize() == 0);
            check(packaged.length == 445 && Arrays.equals(packaged, original.readAllBytes()));
        }

        var input = new ResourceLocation("gtceu", "block/storage/rubber_planks");
        var alias = new ResourceLocation("gtceu", "block/gtlbloom_pbr_alias/block/storage/rubber_planks");
        var user = new PathPackResources("user", Path.of("."), false);
        int[] calls = new int[2];
        var selected = new Resource(user, () -> {
            calls[0]++;
            return new Tracked(packaged);
        }, () -> {
            calls[1]++;
            return ResourceMetadata.EMPTY;
        });
        check(RubberPlanksAlias.guard(input, input, selected) == selected);
        check(RubberPlanksAlias.guard(alias, alias, selected) == selected);
        check(RubberPlanksAlias.guard(new ResourceLocation("other", input.getPath()), alias, selected) == selected);
        check(RubberPlanksAlias.guard(input, new ResourceLocation("other", alias.getPath()), selected) == selected);
        var guarded = RubberPlanksAlias.guard(input, alias, selected);
        check(guarded != selected && guarded.source() == user && calls[0] == 0 && calls[1] == 0);
        check(guarded.metadata() == ResourceMetadata.EMPTY && calls[1] == 1 && calls[0] == 0);
        try (var first = guarded.open(); var second = guarded.open()) {
            check(calls[0] == 2 && Arrays.equals(packaged, first.readAllBytes()));
            check(Arrays.equals(packaged, second.readAllBytes()));
        }

        var empty = new Tracked(new byte[0]);
        var fallback = new Tracked(packaged);
        try (var opened = RubberPlanksAlias.open(empty, () -> fallback)) {
            check(empty.closed == 1 && fallback.closed == 0 && opened == fallback);
        }
        check(empty.closed == 1 && fallback.closed == 1);
        byte[] malformed = {0, -1, 42};
        var nonempty = new Tracked(malformed);
        try (var opened = RubberPlanksAlias.open(nonempty, () -> { throw new AssertionError("not empty"); })) {
            check(nonempty.closed == 0 && Arrays.equals(malformed, opened.readAllBytes()));
        }
        check(nonempty.closed == 1);

        IOException read = new IOException("read");
        IOException close = new IOException("close");
        try {
            RubberPlanksAlias.open(new InputStream() {
                @Override public int read() throws IOException { throw read; }
                @Override public void close() throws IOException { throw close; }
            }, () -> { throw new AssertionError("failed read is not EOF"); });
            throw new AssertionError("lost read failure");
        } catch (IOException ex) {
            check(ex == read && ex.getSuppressed().length == 1 && ex.getSuppressed()[0] == close);
        }
        var noPack = new Tracked(new byte[0]);
        IOException missing = new IOException("missing");
        try {
            RubberPlanksAlias.open(noPack, () -> { throw missing; });
            throw new AssertionError("lost fallback failure");
        } catch (IOException ex) {
            check(ex == missing && noPack.closed == 1);
        }
        return 19;
    }

    private static void contract() throws IOException {
        String single = "net/minecraft/client/renderer/texture/atlas/sources/SingleFile";
        String location = "Lnet/minecraft/resources/ResourceLocation;";
        var node = new ClassNode();
        try (var in = RubberPlanksAliasRegression.class.getResourceAsStream("/" + single + ".class")) {
            new ClassReader(in).accept(node, 0);
        }
        check(node.fields.stream().anyMatch(f -> f.name.equals("resourceId") && f.desc.equals(location)));
        String output = "net/minecraft/client/renderer/texture/atlas/SpriteSource$Output";
        String run = "(Lnet/minecraft/server/packs/resources/ResourceManager;L" + output + ";)V";
        String add = "(" + location + "Lnet/minecraft/server/packs/resources/Resource;)V";
        int adds = 0;
        for (var method : node.methods) {
            if (!method.name.equals("run") || !method.desc.equals(run)) continue;
            for (var op : method.instructions) {
                if (op instanceof MethodInsnNode m && m.owner.equals(output) && m.name.equals("add")
                        && m.desc.equals(add)) adds++;
            }
        }
        check(adds == 1);

        var aliases = new ClassNode();
        try (var core = new JarFile(UpstreamPreviewContractRegression.implementationJar("gtlcore-").toFile());
                var in = core.getInputStream(core.getEntry("org/gtlcore/gtlcore/client/bloom/EmissiveAliases.class"))) {
            new ClassReader(in).accept(aliases, 0);
        }
        int sources = 0;
        for (var method : aliases.methods) {
            if (!method.name.equals("appendSources")) continue;
            for (var op : method.instructions) {
                if (op instanceof MethodInsnNode m && m.owner.equals(single) && m.name.equals("<init>")
                        && m.desc.equals("(" + location + "Ljava/util/Optional;)V")) sources++;
            }
        }
        check(sources == 1);
    }

    private static final class Tracked extends ByteArrayInputStream {
        int closed;
        Tracked(byte[] data) { super(data); }
        @Override public int available() { return 0; } // Not evidence of EOF.
        @Override public void close() { closed++; }
    }

    private static void check(boolean condition) {
        if (!condition) throw new AssertionError("Rubber planks alias contract");
    }
}
