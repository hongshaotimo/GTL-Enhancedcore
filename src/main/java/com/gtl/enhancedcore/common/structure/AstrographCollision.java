package com.gtl.enhancedcore.common.structure;

import com.gtl.enhancedcore.GTLEnhancedcore;
import java.io.IOException;
import org.joml.Matrix4f;

/** AA-1 reuses the core's immutable sparse CTV1 reader, not FA-1 clock semantics. */
final class AstrographCollision {
    static final AstrographCollision INSTANCE = load();
    private final ThroneSurface fixed = surface("", 80289, 368043);
    private final ThroneSurface.Instance[][] phases = new ThroneSurface.Instance[AstrographMotion.PERIOD][5];

    private static AstrographCollision load() {
        try { return new AstrographCollision(); }
        catch (IOException e) {
            GTLEnhancedcore.LOGGER.error("Unable to load AA-1 collision resources", e);
            return null;
        }
    }

    private static ThroneSurface surface(String suffix, int cells, int halves) throws IOException {
        var shell = new ThroneSurface("arcanic_astrograph" + suffix);
        if (shell.cells != cells || shell.halves != halves) throw new IOException("Invalid AA-1 layer " + suffix);
        return shell;
    }

    private AstrographCollision() throws IOException {
        var moving = new ThroneSurface[] {
                surface("_d1_hour_east", 1243, 5008), surface("_d1_hour_west", 1243, 5008),
                surface("_d2_press_0", 704, 2848), surface("_d2_press_1", 504, 2088),
                surface("_d2_press_2", 332, 1384)
        };
        // Server loads only the tail of SHM1. Keep the same exported quaternion samples as the renderer.
        try (var in = ModelPoseStream.open(ThroneRig.ASSET + AstrographMotion.PATH)) {
            AstrographMotion.header(in);
            for (int i = 0; i < AstrographMotion.COUNT; i++) {
                int nv = in.readInt(), ni = in.readInt();
                if (nv <= 0 || ni <= 0) throw new IOException("Invalid AA-1 mesh");
                in.skipGeometry(nv, ni);
            }
            var motion = new AstrographMotion(in);
            for (int tick = 0; tick < phases.length; tick++) {
                for (int i = 0; i < moving.length; i++) {
                    var p = motion.pose(i, AstrographMotion.frame(tick, 0), new Matrix4f());
                    phases[tick][i] = moving[i].place(new Matrix4f().scaling(-1, 1, -1).mul(p).scale(-1, 1, -1));
                }
            }
        }
    }

    int mask(int x, int y, int z, long tick) {
        int mask = fixed.mask(x, y, z);
        for (var rotor : phases[Math.floorMod(tick, phases.length)]) {
            if (mask == 255) break;
            mask |= rotor.mask(x, y, z);
        }
        return mask;
    }
}
