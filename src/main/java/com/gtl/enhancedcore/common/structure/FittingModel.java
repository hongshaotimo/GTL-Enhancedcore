package com.gtl.enhancedcore.common.structure;

import com.gregtechceu.gtceu.api.block.IMachineBlock;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gtl.enhancedcore.GTLEnhancedcore;
import java.io.DataInputStream;
import java.io.IOException;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import org.joml.Matrix4f;
import org.joml.Quaternionf;

/**
 * Immutable contacts for the hardware that shares the blocks' space. See metals/fittings.py.
 * Client and server read identical stream-order probes, pivots and poses. No GPU or level references.
 */
final class FittingModel {
    private static final Map<String, FittingModel> MODELS = new ConcurrentHashMap<>();
    private static final FittingModel EMPTY = new FittingModel(new Zone[0]);
    final Zone[] zones;

    private FittingModel(Zone[] zones) { this.zones = zones; }

    static FittingModel forMesh(String name) {
        return MODELS.computeIfAbsent(name, FittingModel::load);
    }

    private static FittingModel load(String name) {
        try (var in = ThroneRig.open("/data/gtl_enhancedcore/collision/" + name + ".fit.gz")) {
            if (in.readInt() != 0x46435431) throw new IOException("Expected FCT1");
            in.skipNBytes(32); // The build compares this fingerprint to the final, pre-pack mesh.
            int count = in.readUnsignedShort();
            if (count == 0 || count > 2048) throw new IOException("Invalid fitting count");
            var zones = new Zone[count];
            for (int i = 0; i < count; ++i) zones[i] = Zone.read(name, in);
            if (in.read() != -1) throw new IOException("Trailing FCT1 bytes");
            return new FittingModel(zones);
        } catch (IOException | RuntimeException e) {
            GTLEnhancedcore.LOGGER.error("Failed to load solid fittings for {}", name, e);
            return EMPTY;
        }
    }

    record Mount(BlockPos cell, BlockPos normal) {
        boolean clear(Level level, DraconicModel.Placement site) {
            var pos = BlockPos.of(site.pos(cell.getX(), cell.getY(), cell.getZ()));
            if (!level.hasChunkAt(pos)) return false;
            if (!(level.getBlockState(pos).getBlock() instanceof IMachineBlock)) return true;
            var part = MetaMachine.getMachine(level, pos);
            if (part == null) return false;
            var side = BlockPos.of(site.pos(normal.getX(), normal.getY(), normal.getZ())).subtract(site.origin());
            var face = Direction.getNearest(side.getX(), side.getY(), side.getZ());
            return part.getFrontFacing() != face && part.getCoverContainer().getCoverAtSide(face) == null;
        }
    }

    record Zone(int stage, BlockPos[] air, Mount[] mounts, Body[] bodies) {
        static Zone read(String key, DataInputStream in) throws IOException {
            int stage = in.readUnsignedByte();
            var air = new BlockPos[in.readUnsignedShort()];
            for (int i = 0; i < air.length; ++i)
                air[i] = new BlockPos(in.readShort(), in.readShort(), in.readShort());
            var mounts = new Mount[in.readUnsignedByte()];
            for (int i = 0; i < mounts.length; ++i)
                mounts[i] = new Mount(new BlockPos(in.readByte(), in.readByte(), in.readByte()),
                        new BlockPos(in.readByte(), in.readByte(), in.readByte()));
            int count = in.readUnsignedShort();
            if (stage < 1 || stage > 5 || count < 1 || count > 512) throw new IOException("FCT1 group");
            var bodies = new Body[count];
            for (int i = 0; i < count; ++i) bodies[i] = new Body(key, in);
            return new Zone(stage, air, mounts, bodies);
        }

        boolean clear(Level level, DraconicModel.Placement site) {
            var p = new BlockPos.MutableBlockPos();
            for (var local : air) {
                p.set(site.pos(local.getX(), local.getY(), local.getZ()));
                if (!level.hasChunkAt(p) || !level.getBlockState(p).isAir()) return false;
            }
            for (var mount : mounts) if (!mount.clear(level, site)) return false;
            return true;
        }
    }

    enum Kind { FIXED, UHM, SLIDE_X, SPIN_Y, SPIN_Z, CAP, GUIDE, FRONT, REAR, SHM, DAMPED }
    static final class Body {
        private final ThroneSurface surface;
        private final Kind kind;
        private final int rate, frames;
        private final float[] track;
        final ThroneSurface.Instance stationary;

        Body(String key, DataInputStream in) throws IOException {
            kind = Kind.values()[in.readUnsignedByte()];
            rate = in.readShort();
            frames = in.readUnsignedShort();
            int stride = kind == Kind.UHM ? 12 : kind == Kind.SLIDE_X ? 1
                    : kind == Kind.SHM || kind == Kind.DAMPED ? 10 : 0;
            if (stride == 0 ? frames != 0 : frames < 2 || frames > 4096)
                throw new IOException("Invalid fitting track");
            track = new float[stride * frames];
            for (int i = 0; i < track.length; ++i)
                if (!Float.isFinite(track[i] = in.readFloat())) throw new IOException("Non-finite fitting key");
            surface = new ThroneSurface(key, in, false);
            stationary = kind == Kind.FIXED ? surface.place(new Matrix4f()) : null;
        }

        private boolean hidden(int start) {
            for (int i = 0; i < 12; ++i) if (track[start + i] != 0) return false;
            return true;
        }

        private float value(int a, int b, int i, float blend) {
            return track[a+i] + (track[b+i] - track[a+i]) * blend;
        }

        private Quaternionf rotation(int i) {
            return new Quaternionf(track[i+3], track[i+4], track[i+5], track[i+6]);
        }

        ThroneSurface.Instance pose(double phase, int height, float gain) {
            if (stationary != null) return stationary;
            Matrix4f m = new Matrix4f();
            switch (kind) {
                case UHM -> {
                    double k = phase * rate % frames;
                    int a = (int)k * 12, b = (a + 12) % track.length;
                    if (hidden(a)) return null;
                    float f = hidden(b) ? 0 : (float)(k - (int)k);
                    m.set(value(a,b,0,f), value(a,b,4,f), value(a,b,8,f), 0,
                          value(a,b,1,f), value(a,b,5,f), value(a,b,9,f), 0,
                          value(a,b,2,f), value(a,b,6,f), value(a,b,10,f), 0,
                          value(a,b,3,f), value(a,b,7,f), value(a,b,11,f), 1);
                    if (Math.abs(m.determinant3x3()) < 1e-7f) return null;
                }
                case SHM, DAMPED -> {
                    float k = Math.min(Math.nextDown(frames - 1f), (float)phase * (frames - 1));
                    int a = (int)k * 10, b = a+10;
                    float f = k - (int)k;
                    float x = value(a,b,0,f), y = value(a,b,1,f), z = value(a,b,2,f);
                    var q = rotation(a).slerp(rotation(b), f);
                    if (kind == Kind.DAMPED) {
                        // The ABS gate uses an authored closed pose distinct from key zero.
                        if (frames == 97) {
                            if (rate == 1) y = .092f + (y-.092f) * gain;
                            if (rate == 2) q = new Quaternionf().rotationZ(.8552113335f).slerp(q, gain);
                        } else {
                            x = track[0] + gain * (x-track[0]);
                            y = track[1] + gain * (y-track[1]);
                            z = track[2] + gain * (z-track[2]);
                        }
                    }
                    m.translation(x,y,z).rotate(q).scale(value(a,b,7,f), value(a,b,8,f), value(a,b,9,f));
                    if (Math.abs(m.determinant3x3()) < 1e-7f) return null;
                }
                case SLIDE_X -> {
                    float k = Math.min(Math.nextDown(frames - 1f), (float)phase * (frames-1));
                    int i = (int)k;
                    m.translation(value(i, i+1, 0, k-i), 0, 0);
                }
                case SPIN_Y -> m.translation(0,0,-9).rotateY((float)(Math.PI*2*phase*rate)).translate(0,0,9);
                case SPIN_Z -> m.translation(0,5,-24).rotateZ((float)(Math.PI*2*phase*rate)).translate(0,-5,24);
                case CAP -> m.translation(0, height - 4, 0);
                case GUIDE -> {
                    float scale = (float)((height - .8) / 3.2);
                    m.translation(0, 1.9f*(1-scale), 0).scale(1, scale, 1);
                }
                case FRONT, REAR -> {
                    double v = .5 - .5*Math.cos(2*Math.PI*phase);
                    m.translation(0, (float)(-.52 + (kind == Kind.FRONT ? v : 1-v)*(height-2.96)), 0);
                }
            }
            return surface.place(m);
        }
    }
}
