package com.gtl.enhancedcore.common.structure;

import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;

/**
 * Collision readers consume the same SHM1 header, counts and animation samples
 * as rendering. Generated SPM1 streams omit the vertex/index bodies; in an IDE
 * or an unpacked authoring tree the original complete SHM1 remains supported.
 * This is classpath-only, like all authoritative server collision assets.
 */
final class ModelPoseStream extends DataInputStream {
    private final boolean compact;

    private ModelPoseStream(InputStream source, boolean compact) {
        super(source);
        this.compact = compact;
    }

    static ModelPoseStream open(String path) throws IOException {
        if (!path.endsWith(".bin.gz")) throw new IOException("Unexpected model resource " + path);
        String sidecar = path.substring(0, path.length() - ".bin.gz".length()) + ".pose.gz";
        var stream = ModelPoseStream.class.getResourceAsStream(sidecar);
        if (stream == null) return new ModelPoseStream(
                PackedShm.open(ModelPoseStream.class.getResourceAsStream(path)), false);
        var pose = PackedShm.open(stream);
        try {
            if (pose.readInt() != 0x53504d31) throw new IOException("Invalid pose index " + sidecar);
            return new ModelPoseStream(pose, true);
        } catch (IOException | RuntimeException failure) {
            try { pose.close(); } catch (IOException close) { failure.addSuppressed(close); }
            throw failure;
        }
    }

    void skipGeometry(int vertices, int indices) throws IOException {
        if (!compact) skipNBytes(24L + 28L * vertices + 4L * indices);
    }
}
