package com.gtl.enhancedcore.client.afterlight;

import com.sun.jna.Library;
import com.sun.jna.Native;
import com.sun.jna.Platform;
import com.sun.jna.Pointer;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import net.minecraftforge.fml.loading.FMLPaths;

/** Pinned 64-bit dav1d 1.5.5 ABI. The player has no network or executable search path. */
final class FilmLibrary {
    private FilmLibrary() {}

    public interface Api extends Library {
        int dav1d_version_api();
        void dav1d_default_settings(Pointer settings);
        int dav1d_open(Pointer context, Pointer settings);
        void dav1d_close(Pointer context);
        Pointer dav1d_data_create(Pointer packet, long bytes);
        void dav1d_data_unref(Pointer packet);
        int dav1d_send_data(Pointer context, Pointer packet);
        int dav1d_get_picture(Pointer context, Pointer picture);
        void dav1d_picture_unref(Pointer picture);
    }

    private static Api cached;

    static InputStream stream(String name) throws IOException {
        // Never use a resource pack, a server-provided path or the working directory for native code.
        InputStream in = FilmLibrary.class.getResourceAsStream(name);
        if (in == null) throw new IOException("Missing Afterlight asset " + name);
        return in;
    }

    private record Binary(String platform, String extension, String hash) {}

    private static Binary binary() throws IOException {
        if (Native.POINTER_SIZE == 8) {
            if (Platform.isWindows() && Platform.isIntel())
                return new Binary("win-64", ".dll", "8597d6c5672b0251de1041898aa78b2dc6a39a0030b217a930df44463b30b188");
            if (Platform.isLinux() && Platform.isIntel())
                return new Binary("linux-64", ".so", "2ae5c0b92f88310f097f9dc38bcf5c07ed72c58306acac6ac492f7ee871c10e0");
            if (Platform.isLinux() && Platform.isARM())
                return new Binary("linux-aarch64", ".so", "bbbbd7e3e9ad6b9071f88bf6cf8ead3df6413797ae7bc3ad377aeae25861574a");
            if (Platform.isMac() && Platform.isIntel())
                return new Binary("osx-64", ".dylib", "877a9e0526f6f941a352e21d32f4749e9050dd847563c76777eaddbecc0c00f7");
            if (Platform.isMac() && Platform.isARM())
                return new Binary("osx-arm64", ".dylib", "2b6833520534d88bbebcacc91a15a270e67902e8c268e044d2ee7695e98b0385");
        }
        throw new IOException("Unsupported Afterlight platform " + Platform.RESOURCE_PREFIX);
    }

    private static boolean matches(Path path, Binary spec) throws IOException {
        if (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS) || Files.size(path) > 3 * 1024 * 1024)
            return false;
        try {
            byte[] bytes = MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(path));
            return HexFormat.of().formatHex(bytes).equals(spec.hash);
        } catch (NoSuchAlgorithmException e) {
            throw new IOException(e);
        }
    }

    static synchronized Api open() throws IOException {
        if (cached != null) return cached;
        Binary spec = binary();
        Path directory = FMLPaths.GAMEDIR.get().resolve(".cache/gtl_enhancedcore/afterlight").toAbsolutePath();
        String stem = "dav1d-" + spec.hash.substring(0, 20);
        Path file = directory.resolve(stem + spec.extension);
        if (!matches(file, spec)) {
            Files.createDirectories(directory);
            // Do not load a damaged file or overwrite another process's loaded library.
            Path stage = Files.createTempFile(directory, stem, spec.extension);
            try (var input = stream("/META-INF/gtl-afterlight/" + spec.platform + ".bin");
                 var output = Files.newOutputStream(stage, StandardOpenOption.WRITE)) {
                input.transferTo(output);
            }
            if (!matches(stage, spec)) throw new IOException("Afterlight library digest mismatch");
            try {
                Files.move(stage, file);
            } catch (java.nio.file.FileAlreadyExistsException concurrent) {
                if (!matches(file, spec)) file = stage;
            }
        }
        Api result = Native.load(file.toString(), Api.class);
        if (result.dav1d_version_api() != 0x70000) throw new IOException("Unexpected dav1d ABI");
        return cached = result;
    }
}
