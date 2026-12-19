package com.gtl.enhancedcore.common.structure;

import com.gtl.enhancedcore.common.throne.ThroneFrame;
import io.netty.buffer.Unpooled;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.AABB;
import org.joml.Matrix4f;

/** Standalone mapped-classpath checks; does not need a game, world, or GL context. */
public final class ShellWireRegression {
    private static int tests;
    private ShellWireRegression() {}
    private static void check(boolean ok, String reason) {
        if (!ok) throw new AssertionError(reason);
        tests++;
    }

    public static void main(String[] args) { run(); }

    public static int run() {
        tests = 0;
        var p = new BlockPos(29999400, 120, -29999850);
        var b = new AABB(-161, -101, -98, 161, 113, 98).move(p.getX()+.5, 120.5, p.getZ()+.5);
        var gate = new GateFrame(22000, false, 27, 450, 450);
        var throne = new ThroneFrame(1200, 1137, 28400, 0x8899AABBCCDDEEFFL,
                65535, 0x123456789ABCDEF0L, true, true, 15, 145, true);
        var images = new ArrayList<ShellImage>();
        long id = 0;
        int orientations = 0;
        for (int axes = 0; axes < 512; axes++) {
            var basis = new Matrix4f().zero().m33(1);
            boolean signedPermutation = true;
            int rows = 0;
            for (int c = 0; c < 3; c++) {
                int a = axes >> (3 * c) & 7;
                if (a > 5) { signedPermutation = false; break; }
                rows |= 1 << (a % 3);
                basis.set(c, a % 3, a < 3 ? 1f : -1f);
            }
            if (!signedPermutation || rows != 7) continue;
            orientations++;
            check(ShellImage.Shape.encode(basis) == axes, "orientation encoding");
            for (var kind : ShellImage.Kind.values()) {
                int variant = kind == ShellImage.Kind.THRONE ? 5 : kind == ShellImage.Kind.ORBITAL ? 3 : 0;
                var shape = new ShellImage.Shape(++id, p.offset(100, -90, -95), kind, variant, p, axes, b);
                check(shape.basis().equals(basis), "basis reconstruction");
                var motion = switch (kind) {
                    case THRONE -> new ShellImage.Motion(0, 0, 0, 0, null, throne);
                    case GATE -> new ShellImage.Motion(ShellImage.OFF, 0, 0, 0, gate, null);
                    default -> ShellImage.Motion.simple(5, Long.MIN_VALUE, Long.MAX_VALUE, 159);
                };
                var image = new ShellImage(shape, motion);
                var buf = new FriendlyByteBuf(Unpooled.buffer());
                try {
                    image.write(buf);
                    var copy = ShellImage.read(buf);
                    check(copy.equals(image) && !buf.isReadable(), "image round trip " + kind);
                    check(copy.motion().equivalent(motion), "state change detection " + kind);
                    check(buf.writerIndex() <= 96, "image too large");
                } finally { buf.release(); }
                if (images.size() < ShellBridge.BATCH) images.add(image);
            }
        }
        check(orientations == 48, "all rotations and mirrors");
        check(ShellImage.Shape.encode(new Matrix4f().scale(2, 1, 1)) == -1, "unsupported scale");
        var removals = new ArrayList<Long>();
        for (long i = 0; i < ShellBridge.CAPACITY; i++) removals.add(1000L + i);
        var packet = new ShellBridge.Delta(new ResourceLocation("gtl_enhancedcore", "audit"), 405, removals, images);
        var buf = new FriendlyByteBuf(Unpooled.buffer());
        int bytes;
        try {
            ShellBridge.Delta.write(packet, buf);
            bytes = buf.readableBytes();
            check(bytes < 8192 && ShellBridge.Delta.read(buf).equals(packet) && !buf.isReadable(), "bounded full packet");
        } finally { buf.release(); }
        boolean rejected = false;
        try { new ShellBridge.Delta(packet.dimension(), 1, List.of(), java.util.Collections.nCopies(65, images.get(0))); }
        catch (IllegalArgumentException expected) { rejected = true; }
        check(rejected, "oversized update");
        var aa = new AstrographShell.Animation();
        var eye = new HarmonyShell.Animation();
        var remoteChart = new AstrographShell.Animation();
        var remoteEye = new HarmonyShell.Animation();
        for (int t = 0; t < 480; t++) {
            boolean run = (t % 90) < 49;
            aa.tick(t, true, run, t % 80 < 42, 300);
            float drive = eye.drive(t, .75f, true, run);
            if (t % 13 == 0) { remoteChart.copyFrom(aa); remoteEye.copyFrom(eye); }
            remoteChart.tick(t, true, run, t % 80 < 42, 300);
            check(remoteChart.drive() == aa.drive() && remoteChart.compression() == aa.compression()
                    && remoteChart.population() == aa.population(), "AA boundary discontinuity");
            check(remoteEye.drive(t, .75f, true, run) == drive, "EH boundary discontinuity");
        }
        for (var spec : OrbitalMachineShell.Animation.Drive.values()) {
            var local = new OrbitalMachineShell.Animation(spec);
            var distant = new OrbitalMachineShell.Animation(spec);
            for (int t = 0; t < 660; t++) {
                boolean run = t % 90 < 48;
                float f = local.frame(run, !run, t, .25f);
                if (t % 60 == 0) distant.copyFrom(local);
                check(Math.abs(f - distant.frame(run, !run, t, .25f)) < 1e-4f
                        && local.factoryRunning() == distant.factoryRunning(), "orbital handoff " + spec);
            }
        }
        System.out.println("ShellWireRegression PASS " + tests + " checks, " + orientations
                + " rotations, " + id + " images; test batch " + bytes + " bytes");
        return tests;
    }
}
