package com.gtl.enhancedcore.client.sky;

import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.SplittableRandom;

import static com.gtl.enhancedcore.client.sky.OrbitalDocks.*;
import static java.lang.Math.*;

/**
 * A contact pair and two large, secondary ejecta. Closed cells share cuts in rest space.
 * Bake on the resource worker, never on a collision or while scrubbing the director.
 * The same mesh is used during approach, crushing, separation and subsequent tumbling.
 */
final class OrbitalImpactors {
    private record Face(List<Vector3f> points, boolean cut) {}
    private final OrbitalDocks mesh;
    private final SplittableRandom rng = new SplittableRandom(0x54A3BE98L);
    private Vector3f pivot;
    private float seed;
    private int body;
    private Vector3f[] sites;
    private int site;
    private final Vector3f[] contacts = {new Vector3f(),new Vector3f()};
    private final Vector3f candidate = new Vector3f();
    private final Vector3f roll = new Vector3f();

    OrbitalImpactors(OrbitalDocks mesh) { this.mesh = mesh; }

    Vector3f[] bake() {
        for (body = 0; body < 4; body++) {
            roll.set(body == 0 ? .13f : .45f, -.81f, .56f).normalize();
            int count = (mesh.quality == 0 ? 12 : body < 2 ? 31 : 19);
            // An off-centre core, then a mildly jittered distribution on an ellipsoid.
            sites = new Vector3f[count];
            sites[0] = v(.11,-.16,.06);
            for (int i = 1; i < count; i++) {
                double h = 1.-2.*(i-.5)/(count-1), a = i*2.3999632297 + body + rng.nextDouble(-.31,.31);
                double r = sqrt(1.-h*h);
                sites[i] = v(r*cos(a),h,r*sin(a)).mul((float) rng.nextDouble(.62,.98));
            }
            for (site = 0; site < count; site++) {
                var cell = boxFaces();
                for (int j = 0; j < count; j++) if (j != site)
                    cell = clip(cell, sites[site], sites[j]);
                Vector3f center = new Vector3f();
                int n = 0;
                for (var face : cell) for (var p : face.points) { center.add(p); n++; }
                if (n < 4) throw new IllegalStateException("Empty meteoroid cell");
                pivot = rest(center.div(n));
                seed = (float) rng.nextDouble(.01,.99);
                for (var face : cell) triangulate(face);
            }
        }
        mesh.seal(IMPACTORS, 0, false);
        return contacts;
    }

    private static List<Face> boxFaces() {
        var faces = new ArrayList<Face>(6);
        for (var d : List.of(X,Y,Z)) {
            var u = d == X ? Y : d == Y ? Z : X;
            var v = d == X ? Z : d == Y ? X : Y;
            for (int sign : new int[] {-1,1}) {
                var a = mul(d,sign);
                faces.add(new Face(List.of(new Vector3f(a).sub(u).sub(v), new Vector3f(a).add(u).sub(v),
                        new Vector3f(a).add(u).add(v), new Vector3f(a).sub(u).add(v)), false));
            }
        }
        return faces;
    }

    // Keep the side nearer to p, then close the cut with a polygon in the bisector plane.
    private static List<Face> clip(List<Face> faces, Vector3f p, Vector3f other) {
        var normal = new Vector3f(other).sub(p).normalize();
        float plane = .5f * (normal.dot(p)+normal.dot(other));
        var kept = new ArrayList<Face>(faces.size()+1);
        var cap = new ArrayList<Vector3f>();
        for (var face : faces) {
            var poly = new ArrayList<Vector3f>(face.points.size()+1);
            var a = face.points.getLast();
            float da = normal.dot(a)-plane;
            for (var b : face.points) {
                float db = normal.dot(b)-plane;
                if ((da > 0) != (db > 0)) {
                    var q = new Vector3f(a).lerp(b, da/(da-db));
                    poly.add(q);
                    boolean seen = false;
                    for (var r : cap) if (q.distanceSquared(r) < 1.e-10f) { seen = true; break; }
                    if (!seen) cap.add(q);
                }
                if (db <= 0) poly.add(b);
                a = b;
                da = db;
            }
            if (poly.size() >= 3) kept.add(new Face(poly,face.cut));
        }
        if (cap.size() > 2) {
            var origin = mean(cap);
            var right = new Vector3f(normal).cross(abs(normal.y) < .8 ? Y : X).normalize();
            var up = new Vector3f(normal).cross(right);
            cap.sort(Comparator.comparingDouble(q -> atan2(q.dot(up)-origin.dot(up),q.dot(right)-origin.dot(right))));
            kept.add(new Face(cap,true));
        }
        return kept;
    }

    private static Vector3f mean(List<Vector3f> points) {
        var result = new Vector3f();
        for (var p : points) result.add(p);
        return result.div(points.size());
    }

    // Warp the entire volume, including both sides of internal faults, with the same
    // continuous function. Never vary the displacements with cell id or camera position.
    private Vector3f rest(Vector3f p) {
        double x = p.x, y = p.y, z = p.z;
        double r = max(abs(x),max(abs(y),abs(z)));
        if (r < 1.e-6) return new Vector3f();
        double shape = 1. + .098*sin(2.7*x + 4.2*y + body)*cos(3.09*z - y)
                + .048*sin(7.1*x - 5.*z + body)*cos(6.1*y + 1.7*z)
                + .032*cos(12.3*y + 9.1*x)*sin(7.83*z - x + 3.*body)
                - .12*exp(-11.*(pow(y + .33,2)+pow(x-.17,2)));
        var q = mul(p, (.91*r / p.length() + .09) * shape);
        q.y *= body % 2 == 0 ? .85f : .94f;
        q.z *= .87f;
        return q;
    }

    private void triangulate(Face f) {
        int cuts = mesh.quality == 0 ? 2 : (body < 2 ? mesh.quality + 3 : 3);
        var center = mean(f.points);
        var hub = rest(center);
        var a = f.points.getLast();
        for (var b : f.points) {
            // Internal walls only subdivide at their common edges. Exterior facets
            // have additional rows for the limestone ridges and large depressions.
            if (f.cut) {
                var from = rest(a);
                for (int k = 1; k <= cuts; k++) {
                    var to = rest(new Vector3f(a).lerp(b,k/(float)cuts));
                    triangle(hub,from,to,true);
                    from = to;
                }
            } else {
                var row = new Vector3f[] {hub};
                for (int j = 1; j <= cuts; j++) {
                    var next = new Vector3f[j+1];
                    for (int k = 0; k <= j; k++)
                        next[k] = rest(new Vector3f(center).lerp(new Vector3f(a).lerp(b,k/(float)j),j/(float)cuts));
                    for (int k = 0; k < j; k++) {
                        triangle(row[k],next[k],next[k+1],false);
                        if (k > 0) triangle(row[k-1],row[k],next[k],false);
                    }
                    row = next;
                }
            }
            a = b;
        }
    }

    private void triangle(Vector3f a,Vector3f b,Vector3f c,boolean cut) {
        var n = new Vector3f(b).sub(a).cross(new Vector3f(c).sub(a));
        if (n.lengthSquared() < 1.e-15f) return;
        n.normalize();
        if (n.dot(a) < n.dot(pivot)) n.negate();
        mesh.ID = cut ? 1 : 0;
        vertex(a,n); vertex(b,n); vertex(c,n); vertex(c,n);
    }

    private void vertex(Vector3f p,Vector3f n) {
        // Exact support point at first contact, in the common collision frame.
        // Both rocks and their seam turn together with the event variant. Determine
        // this from the actual tessellation once, on the asset worker, for every LOD.
        if (body < 2 && mesh.ID == 0) {
            candidate.set(p).rotateAxis(2.91f*body+.04f,roll.x,roll.y,roll.z).rotateZ(.316f);
            var point = contacts[body];
            if (body == 0 ? candidate.x > point.x : candidate.x < point.x) point.set(candidate);
        }
        mesh.vertex(p,n,pivot.z,site == 0 ? 1 : 0,body,seed,pivot.x,pivot.y);
    }
}
