package com.gtl.enhancedcore.client.renderer;

import com.gtl.enhancedcore.common.structure.PackedShm;
import com.google.gson.JsonParser;
import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.client.item.AstralFlightRig;
import com.gtl.enhancedcore.client.config.GalaxyEffectSettings;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.BlockPos;
import org.joml.*;
import java.lang.Math;
import org.lwjgl.opengl.GL20;
import org.lwjgl.system.MemoryStack;

import java.io.*;
import java.nio.charset.StandardCharsets;

/** SHM1 playback shared by the orbital machines and AW-6. Meshes stay in GPU storage. */
final class OrbitalModel {
    record Inventory(int meshes, int fixed, int instances, int triangles) {}
    private record Node(int mesh, int mode, int pass, String name, float[] p, float[] q, float[] s, Matrix4f pose) {}
    private final ShmMesh[] meshes;
    private final Node[] nodes;
    private final int fixed;
    final BlockPos[] visualAir;
    private final boolean[] visible;
    private final Matrix4f[][] batches;
    private final int[] counts;
    private final Matrix4f identity = new Matrix4f(), clip = new Matrix4f();
    private final FrustumIntersection frustum = new FrustumIntersection();
    private final Vector3f t = new Vector3f(), s = new Vector3f(), lo = new Vector3f(), hi = new Vector3f();
    private final Quaternionf q = new Quaternionf(), next = new Quaternionf();
    // SC-2: the original scattering volume follows the core translation and contraction.
    // Its optical radius is larger than the photosphere, including during standby.
    private Node corona;
    private final Vector4f sun = new Vector4f();
    private final Node[][] feathers = new Node[2][AstralFlightRig.COUNT];

    OrbitalModel(MachineUpload<?> assets, ResourceLocation id, Inventory expected) throws IOException {
        meshes = new ShmMesh[expected.meshes]; fixed = expected.fixed; nodes = new Node[expected.instances];
        visible = new boolean[fixed + nodes.length];
        batches = new Matrix4f[meshes.length][32]; counts = new int[meshes.length];
        var name = id.getPath();
        visualAir = name.equals("large_fragment_world_collection_machine") ? samplerAir(assets, name) : new BlockPos[0];
        com.google.gson.JsonArray timeline;
        try (var r = new InputStreamReader(assets.open(GTLEnhancedcore.id("formed_metadata/" + name + ".timeline.json")), StandardCharsets.UTF_8)) {
            var metadata = JsonParser.parseReader(r).getAsJsonObject();
            timeline = metadata.getAsJsonArray("nodes");
            if (!metadata.get("id").getAsString().equals(id.toString()) || metadata.get("samples").getAsInt() != 193
                    || metadata.get("ticks").getAsInt() != 160 || metadata.get("fps").getAsInt() != 24
                    || timeline.size() != visible.length) throw new IOException("Unexpected timeline " + id);
        }
        try (var in = PackedShm.open(assets.open(GTLEnhancedcore.id("models/formed/" + name + ".bin.gz")))) {
            if (in.readInt() != 0x53484d31 || in.readUnsignedShort() != meshes.length
                    || in.readUnsignedShort() != fixed || in.readUnsignedShort() != nodes.length) throw new IOException("Invalid SHM1 " + id);
            long indices = 0;
            for (int i = 0; i < meshes.length; i++) { meshes[i] = ShmMesh.read(in, assets); indices += meshes[i].indexCount(); }
            for (int i = 0; i < nodes.length; i++) {
                int parent = in.readShort(), mesh = in.readShort(), mode = in.readUnsignedByte(), pass = in.readUnsignedByte();
                var meta = timeline.get(fixed + i).getAsJsonObject();
                if (parent != -1 || mesh < fixed || mesh >= meshes.length || (mode & ~7) != 0
                        || (pass != 0 && pass != 2 && pass != 3) || meta.get("mesh").getAsInt() != mesh
                        || meta.get("tag").getAsInt() != pass || meta.get("mode").getAsInt() != mode) throw new IOException("Invalid node " + id + " #" + i);
                var node = nodes[i] = new Node(mesh, mode, pass, meta.get("name").getAsString(), track(in,3), track(in,4), track(in,3), new Matrix4f());
                if (name.equals("star_core_stripper") && pass == 3 && node.name.equals("散射域")) {
                    if (corona != null) throw new IOException("Duplicate SC-2 corona");
                    corona = node;
                }
                if (name.equals("astral_wings") && mode == 1) {
                    if (!node.name.matches("[LR]_P[0-9]+_1"))
                        throw new IOException("Invalid AW-6 fan " + node.name);
                    int side = node.name.startsWith("L_") ? 0 : 1;
                    int p = Integer.parseInt(node.name.substring(3, node.name.length() - 2));
                    if (p >= AstralFlightRig.COUNT || feathers[side][p] != null) throw new IOException("Duplicate wing part " + node.name);
                    if (pass != (p < AstralFlightRig.FANS ? 0 : 2)) throw new IOException("Invalid wing pass " + node.name);
                    feathers[side][p] = node;
                }
            }
            if (name.equals("star_core_stripper") && corona == null) throw new IOException("Missing SC-2 corona");
            if (indices != expected.triangles * 3L || in.read() != -1) throw new IOException("Geometry inventory mismatch " + id);
            if (name.equals("astral_wings")) for (var wing : feathers) for (var part : wing)
                if (part == null) throw new IOException("Missing wing part");
        }
    }

    private static BlockPos[] samplerAir(MachineUpload<?> assets, String name) throws IOException {
        try (var r = new InputStreamReader(assets.open(GTLEnhancedcore.id("formed_metadata/" + name + ".clearance.json")),
                StandardCharsets.UTF_8)) {
            var obj = JsonParser.parseReader(r).getAsJsonObject();
            var anchor = obj.getAsJsonArray("origin");
            var cells = obj.getAsJsonArray("cells");
            if (anchor.size() != 3 || anchor.get(0).getAsInt() != 6 || anchor.get(1).getAsInt() != 1
                    || anchor.get(2).getAsInt() != 0 || cells.size() != 83) throw new IOException("Invalid WFC-1 clearance");
            var air = new BlockPos[cells.size()];
            var seen = new java.util.HashSet<BlockPos>();
            for (int i = 0; i < air.length; i++) {
                var row = cells.get(i).getAsJsonArray();
                int x = row.get(0).getAsInt(), y = row.get(1).getAsInt(), z = row.get(2).getAsInt();
                air[i] = new BlockPos(x, y, z);
                if (row.size() != 3 || x < -6 || x > 6 || y < -1 || y > 12 || z < 0 || z > 8 || !seen.add(air[i]))
                    throw new IOException("Invalid WFC-1 clearance position");
            }
            return air;
        }
    }

    private static float[] track(DataInputStream in, int width) throws IOException {
        int keys = in.readUnsignedShort();
        if (keys != 1 && keys != 193) throw new IOException("Invalid SHM1 track length");
        float[] values = new float[keys * width];
        for (int i = 0; i < values.length; i++) {
            values[i] = in.readFloat(); if (!Float.isFinite(values[i])) throw new IOException("Nonfinite SHM1 key");
        }
        return values;
    }
    private static float lerp(float[] v, int a, int w, float f) { return v[a] + (v[a + w] - v[a]) * f; }
    private static void vec(float[] v, int key, float f, Vector3f dst) {
        int a = Math.min(3 * key, v.length - 3);
        if (a == v.length - 3) dst.set(v[a],v[a+1],v[a+2]);
        else dst.set(lerp(v,a,3,f),lerp(v,a+1,3,f),lerp(v,a+2,3,f));
    }
    private void animate(Node n, float frame, float gain) {
        int key = Math.max(0, (int)frame); float f = Math.max(0f, frame-key);
        vec(n.p,key,f,t); vec(n.s,key,f,s);
        int a = Math.min(n.q.length-4, key*4);
        q.set(n.q[a],n.q[a+1],n.q[a+2],n.q[a+3]);
        if (a+4 < n.q.length) q.slerp(next.set(n.q[a+4],n.q[a+5],n.q[a+6],n.q[a+7]), f);
        if (gain < 1.0f) {
            // X2R's jaw translations and optical X scale use the same key and rest blend.
            t.set(n.p[0] + gain * (t.x - n.p[0]), n.p[1] + gain * (t.y - n.p[1]), n.p[2] + gain * (t.z - n.p[2]));
            s.set(n.s[0] + gain * (s.x - n.s[0]), n.s[1] + gain * (s.y - n.s[1]), n.s[2] + gain * (s.z - n.s[2]));
            if (n.q.length != 4) q.slerp(next.set(n.q[0], n.q[1], n.q[2], n.q[3]), 1.0f - gain);
        }
        n.pose.translationRotateScale(t,q,s);
    }
    void solarUniforms(net.minecraft.client.renderer.ShaderInstance shader, float phase) {
        shader.safeGetUniform("StarBody").set(sun.x, sun.y, sun.z, sun.w);
        shader.safeGetUniform("StarPhase").set(phase);
    }

    int prepare(Matrix4f view, Matrix4f proj, int state, float frame) {
        return prepare(view, proj, state, frame, 1.0f);
    }
    int prepare(Matrix4f view, Matrix4f proj, int state, float frame, float gain) {
        frustum.set(clip.set(proj).mul(view));
        int passes = 0;
        for (int i=0;i<fixed;i++) if ((visible[i] = frustum.testAab(meshes[i].min(),meshes[i].max()))) passes |= 1;
        for (int i=0;i<nodes.length;i++) {
            var n=nodes[i]; boolean draw = n.mode==0 || (n.mode & state)!=0;
            if (n == corona) {
                animate(n, frame, gain);
                sun.set(t.x, t.y, t.z, s.x);
                // Scale before the frustum test so a visible rim survives an off-screen centre.
                n.pose.scale(2.12f);
                draw = GalaxyEffectSettings.quality() > 0 && s.x > .001f;
            } else if (draw) {
                animate(n,frame,gain);
            }
            if (draw) {
                var mesh=meshes[n.mesh];
                n.pose.transformAab(mesh.min(),mesh.max(),lo,hi);
                draw = frustum.testAab(lo,hi);
            }
            if ((visible[fixed+i] = draw)) passes |= 1 << n.pass;
        }
        return passes;
    }
    void prepareWings(AstralFlightRig.Wings wings) {
        java.util.Arrays.fill(visible,0,fixed,true);
        java.util.Arrays.fill(visible, fixed, visible.length, true);
        for (int side=0;side<2;side++) {
            for (int fan=0;fan<AstralFlightRig.FANS;fan++) {
                var p = wings.pose(side*2-1,fan);
                var pose = feathers[side][fan].pose.translation((float)p.x(),(float)p.y(),(float)p.z())
                        .rotateX((float)p.socketPitch())
                        .rotateY((float)p.yaw()).rotateZ((float)p.roll()).rotateX((float)p.pitch())
                        .scale((float)p.sx(),(float)p.sy(),(float)p.sz());
                feathers[side][fan+AstralFlightRig.FANS].pose.set(pose);
            }
        }
    }
    void draw(int uniform, int pass) {
        if (pass==0) for (int i=0;i<fixed;i++) if (visible[i]) batches[i][counts[i]++]=identity;
        for (int i=0;i<nodes.length;i++) if (visible[fixed+i] && nodes[i].pass==pass) {
            var n=nodes[i]; batches[n.mesh][counts[n.mesh]++]=n.pose;
        }
        try (var stack=MemoryStack.stackPush()) {
            var matrices=stack.mallocFloat(32*16);
            for (int i=0;i<counts.length;i++) {
                int count=counts[i]; if (count==0) continue;
                counts[i]=0;
                var mesh=meshes[i];
                for (int j=0;j<count;j++) batches[i][j].get(j*16,matrices);
                matrices.limit(count*16);
                GL20.glUniformMatrix4fv(uniform,false,matrices);
                mesh.draw(count);
                matrices.clear();
            }
        }
    }
}
