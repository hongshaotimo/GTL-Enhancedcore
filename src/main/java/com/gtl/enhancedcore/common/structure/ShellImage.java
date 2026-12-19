package com.gtl.enhancedcore.common.structure;

import com.gtl.enhancedcore.common.throne.ThroneFrame;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.phys.AABB;
import org.joml.Matrix4f;

/** Immutable render data only. Neither a virtual block entity nor an authority for game play.
 * Kinds and their payload order are the wire ABI of shell_view v1. */
public record ShellImage(Shape shape, Motion motion) {
    public enum Kind {
        LOOM, STATION, TERMINAL, PRESS, ORBITAL, MERIDIAN, CHART, EYE, GATE, WEATHER, THRONE,
        COLLAPSE, FORGE;
        private static final Kind[] INDEX = values();
        static Kind decode(int id) {
            if (id >= INDEX.length) throw new IllegalArgumentException("Unknown shell kind");
            return INDEX[id];
        }
    }

    public record Shape(long identity, BlockPos controller, Kind kind, int variant,
                        BlockPos origin, int axes, AABB bounds) {
        public Shape {
            if (identity <= 0 || variant < 0 || variant > (kind == Kind.THRONE ? 5 : kind == Kind.ORBITAL ? 3 : 0)
                    || !validAxes(axes) || bounds.getXsize() <= 0 || bounds.getYsize() <= 0 || bounds.getZsize() <= 0
                    || bounds.getXsize() > 2048 || bounds.getYsize() > 2048 || bounds.getZsize() > 2048)
                throw new IllegalArgumentException("Invalid visual shell");
        }

        public Matrix4f basis() {
            var basis = new Matrix4f().zero().m33(1);
            for (int col = 0; col < 3; col++) {
                int v = axes >> (3 * col) & 7;
                basis.set(col, v % 3, v >= 3 ? -1f : 1f);
            }
            return basis;
        }

        static int encode(Matrix4f basis) {
            int bits = 0;
            for (int col = 0; col < 3; col++) {
                int axis = -1;
                for (int row = 0; row < 3; row++) {
                    float value = basis.get(col, row);
                    if (value == 0f) continue;
                    if (axis >= 0 || Math.abs(value) != 1f) return -1;
                    axis = row + (value < 0 ? 3 : 0);
                }
                if (axis < 0) return -1;
                bits |= axis << (3 * col);
            }
            return validAxes(bits) ? bits : -1;
        }

        private static boolean validAxes(int bits) {
            if (bits < 0 || bits >= 512) return false;
            int mask = 0;
            for (int col = 0; col < 3; col++) {
                int axis = bits >> (3 * col) & 7;
                if (axis > 5) return false;
                mask |= 1 << (axis % 3);
            }
            return mask == 7;
        }
    }

    public static final int RUN = 1, OFF = 2, IDLE = 4, COMPRESS = 8;

    /** phase/event are effect clocks, count is a visible variant, mode mask or array count.
     * Gate and Throne carry the same fixed-point and seat/flash clocks as the local renderers. */
    public record Motion(int flags, long phase, long event, int count, GateFrame gate, ThroneFrame throne) {
        public static final Motion STILL = new Motion(0, 0, 0, 0, null, null);
        public static Motion simple(int flags, long phase, long event, int count) {
            return (flags == 0 && phase == 0 && event == 0 && count == 0) ? STILL
                    : new Motion(flags, phase, event, count, null, null);
        }
        public boolean has(int flag) { return (flags & flag) != 0; }
        boolean equivalent(Motion prior) {
            if (this == prior) return true;
            if (prior == null || prior.flags != flags) return false;
            if (gate != null) return prior.gate != null && gate.equals(prior.gate.at(gate.time()));
            if (throne != null) return prior.throne != null && !throne.shouldSend(prior.throne);
            return equals(prior);
        }
    }

    /** Origin-relative 1/16th-block extents avoid floats at the world border. Round outwards. */
    void write(FriendlyByteBuf b) {
        var s = shape;
        b.writeLong(s.identity); b.writeBlockPos(s.controller); b.writeByte(s.kind.ordinal());
        b.writeByte(s.variant); b.writeBlockPos(s.origin); b.writeShort(s.axes);
        var v = s.bounds;
        b.writeShort((int)Math.floor((v.minX - s.origin.getX()) * 16));
        b.writeShort((int)Math.floor((v.minY - s.origin.getY()) * 16));
        b.writeShort((int)Math.floor((v.minZ - s.origin.getZ()) * 16));
        b.writeShort((int)Math.ceil((v.maxX - s.origin.getX()) * 16));
        b.writeShort((int)Math.ceil((v.maxY - s.origin.getY()) * 16));
        b.writeShort((int)Math.ceil((v.maxZ - s.origin.getZ()) * 16));
        var m = motion;
        b.writeByte(m.flags);
        if (s.kind == Kind.GATE) {
            var f = m.gate;
            b.writeLong(f.time()); b.writeBoolean(f.working()); b.writeByte(f.hold());
            b.writeShort(f.charge()); b.writeShort(f.previous());
        } else if (s.kind == Kind.THRONE) {
            var f = m.throne;
            b.writeLong(f.time()); b.writeLong(f.start()); b.writeLong(f.until()); b.writeLong(f.seats());
            b.writeShort(f.active()); b.writeLong(f.flashes()); b.writeBoolean(f.full());
            b.writeBoolean(f.ready()); b.writeByte(f.seals()); b.writeShort(f.rite()); b.writeBoolean(f.ticking());
        } else {
            b.writeVarLong(m.phase); b.writeVarLong(m.event); b.writeVarInt(m.count);
        }
    }

    static ShellImage read(FriendlyByteBuf b) {
        long id = b.readLong();
        var controller = b.readBlockPos();
        var kind = Kind.decode(b.readUnsignedByte());
        int variant = b.readUnsignedByte();
        var p = b.readBlockPos();
        int axes = b.readUnsignedShort();
        var bounds = new AABB(p.getX() + b.readShort() / 16.0, p.getY() + b.readShort() / 16.0,
                p.getZ() + b.readShort() / 16.0, p.getX() + b.readShort() / 16.0,
                p.getY() + b.readShort() / 16.0, p.getZ() + b.readShort() / 16.0);
        var s = new Shape(id, controller, kind, variant, p, axes, bounds);
        int flags = b.readUnsignedByte();
        Motion m = switch (kind) {
            case GATE -> new Motion(flags, 0, 0, 0, new GateFrame(b.readLong(), b.readBoolean(),
                    b.readUnsignedByte(), b.readUnsignedShort(), b.readUnsignedShort()), null);
            case THRONE -> new Motion(flags, 0, 0, 0, null,
                    new ThroneFrame(b.readLong(), b.readLong(), b.readLong(), b.readLong(),
                            b.readUnsignedShort(), b.readLong(), b.readBoolean(), b.readBoolean(),
                            b.readUnsignedByte(), b.readShort(), b.readBoolean()));
            default -> Motion.simple(flags, b.readVarLong(), b.readVarLong(), b.readVarInt());
        };
        return new ShellImage(s, m);
    }
}
