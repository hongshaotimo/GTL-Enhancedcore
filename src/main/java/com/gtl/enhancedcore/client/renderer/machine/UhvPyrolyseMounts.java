package com.gtl.enhancedcore.client.renderer.machine;

import com.google.gson.JsonParser;
import com.gregtechceu.gtceu.api.block.IMachineBlock;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gtl.enhancedcore.client.renderer.machine.UhvMachineRenderer.Axes;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.entity.BlockEntity;

/** Faces where the exact LPO-3 R1 hardware meets an ability-capable casing. */
final class UhvPyrolyseMounts {
    private static final String META = "/assets/gtl_enhancedcore/formed_metadata/large_pyrolyse_oven.mounts.json";

    private UhvPyrolyseMounts() {}

    record Face(BlockPos cell, BlockPos normal) {}
    record Group(Face[] faces) {
        boolean clear(BlockEntity owner, Axes axes) {
            var level = owner.getLevel();
            if (level == null) return false;
            for (var face : faces) {
                var c = face.cell();
                var pos = owner.getBlockPos().offset((int) axes.x(c.getX(), c.getY(), c.getZ()),
                        (int) axes.y(c.getX(), c.getY(), c.getZ()), (int) axes.z(c.getX(), c.getY(), c.getZ()));
                if (!level.hasChunkAt(pos)) return false;
                if (!(level.getBlockState(pos).getBlock() instanceof IMachineBlock)) continue;
                var part = MetaMachine.getMachine(level, pos);
                if (part == null) return false;
                var normal = face.normal();
                var side = Direction.getNearest(axes.x(normal.getX(), normal.getY(), normal.getZ()),
                        axes.y(normal.getX(), normal.getY(), normal.getZ()),
                        axes.z(normal.getX(), normal.getY(), normal.getZ()));
                if (part.getFrontFacing() == side || part.getCoverContainer().getCoverAtSide(side) != null) return false;
            }
            return true;
        }
    }

    static Group[] load(String resource, int count) throws IOException {
        var meta = UhvPyrolyseMounts.class.getResourceAsStream(META);
        if (meta == null) throw new IOException("Missing LPO-3 mount faces");
        try (var reader = new InputStreamReader(meta, StandardCharsets.UTF_8);
             var model = UhvPyrolyseMounts.class.getResourceAsStream(resource)) {
            if (model == null || count != 148) throw new IOException("Invalid LPO-3 mount inventory");
            var obj = JsonParser.parseReader(reader).getAsJsonObject();
            String sha = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(model.readAllBytes()));
            if (obj.get("partCount").getAsInt() != count || !sha.equals(obj.get("sha256").getAsString()))
                throw new IOException("LPO-3 mount faces must match the approved UHM order");
            var all = new Group[count];
            for (var v : obj.getAsJsonArray("groups")) {
                var item = v.getAsJsonObject();
                var raw = item.getAsJsonArray("faces");
                if (raw.isEmpty() || raw.size() > 32) throw new IOException("Invalid LPO-3 contact group");
                var faces = new Face[raw.size()];
                for (int i = 0; i < raw.size(); i++) {
                    var f = raw.get(i).getAsJsonArray();
                    var c = new BlockPos(f.get(0).getAsInt(), f.get(1).getAsInt(), f.get(2).getAsInt());
                    int x = f.get(3).getAsInt(), y = f.get(4).getAsInt(), z = f.get(5).getAsInt();
                    if (f.size() != 6 || Math.abs(x) + Math.abs(y) + Math.abs(z) != 1
                            || Math.abs(c.getX()) > 5 || c.getY() < -1 || c.getY() > 7 || c.getZ() < -4 || c.getZ() > 0)
                        throw new IOException("Invalid LPO-3 contact face");
                    faces[i] = new Face(c, new BlockPos(x, y, z));
                }
                var group = new Group(faces);
                for (var value : item.getAsJsonArray("parts")) {
                    int index = value.getAsInt();
                    if (index < 0 || index >= count || all[index] != null) throw new IOException("Duplicate LPO-3 part");
                    all[index] = group;
                }
            }
            return all;
        } catch (NoSuchAlgorithmException impossible) {
            throw new IOException("SHA-256 unavailable", impossible);
        }
    }
}
