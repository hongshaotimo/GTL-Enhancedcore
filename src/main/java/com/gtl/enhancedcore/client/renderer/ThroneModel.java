package com.gtl.enhancedcore.client.renderer;

import com.gtl.enhancedcore.common.structure.ThroneRig;
import com.gtl.enhancedcore.common.throne.ThroneVisual;
import java.io.IOException;
import org.joml.FrustumIntersection;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL20;
import org.lwjgl.system.MemoryStack;

final class ThroneModel {
    private final ShmMesh[] meshes;
    private final ThroneRig rig;
    private final FrustumIntersection clip = new FrustumIntersection();
    private final Matrix4f matrix = new Matrix4f(), vp = new Matrix4f();
    private final Vector3f lo = new Vector3f(), hi = new Vector3f();

    ThroneModel(MachineUpload<?> assets, int kind) throws IOException {
        this.rig = ThroneRig.of(kind);
        meshes = new ShmMesh[rig.count];
        // The meshes and collision tracks always refer to the same pinned resource, even with a resource pack.
        try (var in = ThroneRig.open(rig.model)) {
            rig.header(in);
            for (int i=0; i<meshes.length; ++i) meshes[i]=ShmMesh.read(in, assets);
        }
    }
    void draw(ThroneVisual.Pose pose, Matrix4f view, Matrix4f projection, int layer, int parts) {
        if (layer==0) clip.set(vp.set(projection).mul(view));
        try (var stack = MemoryStack.stackPush()) {
            var values = stack.mallocFloat(16);
            boolean identity = false;
            for (int i=layer==0 ? 0 : rig.fixed; i<rig.count; ++i) {
                var part=rig.tracks[i];
                int tag=part==null ? 0 : part.tag();
                if (layer==0) {
                    if (tag!=0 && (tag!=2 || !pose.optics() || pose.heart().edge()<.001f)) continue;
                } else if (tag!=(layer==3 ? 3:1)) continue;
                var mesh=meshes[i];
                if (layer==0) {
                    if (part==null) matrix.identity(); else part.matrix(rig.kind,pose,matrix);
                    matrix.transformAab(mesh.min(),mesh.max(),lo,hi);
                    if (!clip.testAab(lo,hi)) continue;
                    if (part!=null || !identity) {
                        matrix.get(0, values);
                        GL20.glUniformMatrix4fv(parts,false,values);
                        identity=part==null;
                    }
                }
                mesh.draw();
            }
        }
    }
}
