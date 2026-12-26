package com.gtl.enhancedcore.client.renderer;

import java.io.IOException;
import java.io.InputStream;
import java.security.DigestInputStream;
import java.security.MessageDigest;

/** Hash every encoded byte, including VP8L's optional RIFF alignment byte.
 * DigestInputStream normally delegates skip() to its source without updating the digest. */
public final class MaterialDigestInputStream extends DigestInputStream {
    public MaterialDigestInputStream(InputStream in, MessageDigest digest) {
        super(in, digest);
    }

    @Override public long skip(long count) throws IOException {
        if (count <= 0) return 0;
        if (count == 1) return read() < 0 ? 0 : 1;
        byte[] scratch = new byte[(int) Math.min(count, 8192)];
        long consumed = 0;
        while (consumed < count) {
            int n = read(scratch, 0, (int) Math.min(scratch.length, count - consumed));
            if (n <= 0) break;
            consumed += n;
        }
        return consumed;
    }
}
