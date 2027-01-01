package com.gtl.enhancedcore.common.structure;

import net.minecraft.world.phys.Vec3;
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
        // DC-1 kept its revision and animation when the 518,810-triangle shell was replaced in 7.3.64.
        check(GateRig.TRIANGLES==596822 && GateRig.FIXED==16 && GateRig.PASSAGE==22,"DC-1 geometry");
        check(rig.stationary.cells==72452 && rig.stationary.halves==324888,"fixed");
        check(rig.stationary.mask(-20,70,50)==0x0a && rig.stationary.mask(-20,70,51)==0,"rear pediment edge");
        var cells=new int[]{672,483,17418,17418,672,483};
        var halves=new int[]{3957,2600,85441,85441,3957,2600};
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
            } else {
                float direction=i==16 || i==21 ? 1 : -1;
                check(Math.abs(rig.pose(i,4,0,new Matrix4f()).m01()-direction)<1.e-5f,"quarter turn "+i);
            }
            for (int t=0;t<=640;t++) {
                var m=rig.pose(i,GateFrame.seconds(t,.95f),.35f,new Matrix4f());
                check(Math.abs(m.determinant3x3()-1)<.001,"TRS "+i);
            }
        }
        for (int t=0;t<=640;t++) {
            float seconds=GateFrame.seconds(t,.95f), drive=Math.min(1,t/450f);
            var moving=rig.instances(seconds,drive);
            for (int i=0;i<moving.length;i++) {
                var visual=rig.pose(i+16,seconds,drive,new Matrix4f());
                var local=new Matrix4f().scaling(-1,1,-1).mul(visual).scale(-1,1,-1);
                check(local.mul(moving[i].inverse()).equals(new Matrix4f(),1.e-4f),"collision pose "+i);
                check(!moving[i].overlaps(-10,-110,-10,9,-91,9),"moving bounds clear of pit "+i);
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
        check(probe==3604,"opening clearance: "+probe);
        // GateClientChecks uses (-8,-45,14). Check the matching leaf and its mirror in collision space.
        var halfway=rig.instances(0,.5f);
        for (int i=2;i<=3;i++) {
            int sign=i==2 ? 1 : -1;
            check(parts[i].mask(sign*8,-45,14)==0xf0 && rig.stationary.mask(sign*8,-45,14)==0,"closed seal "+i);
            check(Math.abs(-halfway[i].inverse().m30()-sign*18.6)<.001
                    && Math.abs(-door[i].inverse().m30()-sign*37.2)<.001,"outward travel "+i);
            for (var part:door) check(part.mask(sign*8,-45,14)==0,"open seal "+i);
        }
        passage(rig.aperture,-halfway[2].inverse().m30(),-door[2].inverse().m30());
        // Native AABB starts at integer block corners, not cell centers. Its upper face is exclusive.
        for (int x=-10;x<10;x++) for (int y=-110;y<-90;y++) for (int z=-10;z<10;z++) {
            check(rig.stationary.mask(x,y,z)==0,"free activation pit");
            for (var part:parts) check(part.mask(x,y,z)==0,"free activation pit motion");
        }
        System.out.println("PASS 7 layers; 640-tick phase; 18/48/25; 10000 late packets; vacated cells "+probe);
        return checks;
    }

    private static void passage(GateRig.Aperture opening,double half,double full) {
        check(Math.abs(opening.plane()-20.1)<1.e-5 && Math.abs(opening.bottom()+109.29)<1.e-5
                && opening.top()==61 && Math.abs(opening.halfWidth()-42.65)<1.e-5,"passage sheet");
        check(!opening.inside(0,0,1.8,.3,0) && !opening.inside(0,-111.1,opening.bottom(),.3,full)
                && !opening.inside(0,61,62.8,.3,full),"closed or outside vertical span");
        check(opening.inside(18.45,0,1.8,.3,half) && !opening.inside(-18.47,0,1.8,.3,half)
                && opening.inside(-18.47,0,1.8,.3,full),"player radius at moving seam");
        // Interpolated edge between the actual Z00_Passage rows at Y=29 and 30 is X=33.59337.
        check(opening.inside(-33.59,29.5,31.3,.3,full) && !opening.inside(33.60,29.5,31.3,.3,full),
                "arch excludes the bounding-box corners");
        var front=new Vec3(0,0,-1);
        var back=new Vec3(0,0,1);
        check(GatePassage.touches(opening,full,.3,.9,front,back)
                && GatePassage.touches(opening,full,.3,.9,back,front),"both crossing directions");
        check(!GatePassage.touches(opening,full,.3,.9,null,back)
                && !GatePassage.touches(opening,full,.3,.9,back,back)
                && !GatePassage.touches(opening,0,.3,.9,front,back),"no crossing or closed gate");
    }
}
