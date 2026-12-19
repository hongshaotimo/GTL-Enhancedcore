package com.gtl.enhancedcore.common.structure;

import org.joml.Matrix4f;
import java.util.Random;

/** Runs without Forge or a GPU using the exact packed runtime. */
public final class GateRigRegression {
    private static int checks;
    private static void check(boolean ok, String label) {
        if (!ok) throw new AssertionError(label);
        ++checks;
    }
    public static void main(String[] args) { System.out.println("Gate rig assertions: " + run()); }
    public static int run() {
        checks = 0;
        var rig=GateRig.get();
        check(rig!=null,"rig");
        check(rig.stationary.cells==61060 && rig.stationary.halves==269028,"fixed");
        var cells=new int[]{668,483,17407,17407,668,483};
        var halves=new int[]{3924,2600,85423,85423,3924,2600};
        var parts=rig.instances(0,0);
        check(parts.length==6,"moving count");
        for (int i=0;i<parts.length;i++) {
            var mesh=parts[i].mesh();
            check(mesh.cells==cells[i] && mesh.halves==halves[i],"layer "+i);
            System.out.println("Layer "+i+" AABB "+parts[i].min()+" to "+parts[i].max());
        }
        for (int i=16;i<22;i++) {
            var start=rig.pose(i,0,0,new Matrix4f());
            var end=rig.pose(i,16,0,new Matrix4f());
            check(start.equals(end,1.e-5f),"loop "+i);
            if (i==18 || i==19) {
                var open=rig.pose(i,0,1,new Matrix4f());
                check(Math.abs(Math.abs(start.m30()-open.m30())-37.2)<.001,"stroke "+i);
            }
            for (int t=0;t<=640;t++) {
                var m=rig.pose(i,GateFrame.seconds(t,.95f),.35f,new Matrix4f());
                check(Math.abs(m.determinant3x3()-1)<.001,"TRS "+i);
            }
        }
        var rng=new Random(20261215);
        var a=GateFrame.idle(0);
        for (int i=1;i<=10000;i++) {
            a=a.next(i,rng.nextInt(65)==0);
            int gap=rng.nextInt(220);
            var b=a;
            for (int j=1;j<=gap;j++) b=b.next(i+j,a.working());
            check(a.at(i+gap).equals(b),"late frame "+i);
        }
        a=GateFrame.idle(0).next(1,true);
        check(a.hold()==48 && a.charge()==25,"first pulse");
        a=a.next(2,false);
        check(a.at(17).charge()<450 && a.at(18).charge()==450 && a.at(48).hold()==1,"18 tick rise");
        check(a.at(49).charge()==432 && a.at(72).charge()==18 && a.at(73).charge()==0,"25 tick fall");
        var door=rig.instances(0,1);
        int probe=0;
        for (int x=-8;x<=8;x++) for (int y=-45;y<=45;y++) for (int z=-21;z<=21;z++) {
            if ((parts[2].mask(x,y,z)|parts[3].mask(x,y,z))!=0 && (door[2].mask(x,y,z)|door[3].mask(x,y,z))==0
                    && rig.stationary.mask(x,y,z)==0) {
                if (probe==0) System.out.println("Probe "+x+" "+y+" "+z);
                probe++;
            }
        }
        check(probe>500,"opening clearance");
        // Native AABB starts at integer block corners, not cell centers. Its upper face is exclusive.
        for (int x=-10;x<10;x++) for (int y=-110;y<-90;y++) for (int z=-10;z<10;z++) {
            check(rig.stationary.mask(x,y,z)==0,"free activation pit");
            for (var part:parts) check(part.mask(x,y,z)==0,"free activation pit motion");
        }
        System.out.println("PASS 7 layers; 640-tick phase; 18/48/25; 10000 late packets; vacated cells "+probe);
        return checks;
    }
}
