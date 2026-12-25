package com.gtl.enhancedcore.client.sky;

import org.joml.Vector3f;

import static com.gtl.enhancedcore.client.sky.OrbitalDocks.*;
import static java.lang.Math.*;

/** The three task groups share the shipyard vertex format and its depth buffer. Only the
 * active route draws, once per sky (never in each ground district or the local sun atlas).
 * Local +X points down the bore, +Z faces the observer. The integer part above tens
 * identifies a craft, units identify independently hinged / recoiling parts. */
final class OrbitalDefense {
    static final float FIRST = 6.36f, SECOND = 10.68f;
    static final float LEFT = -.206f, RIGHT = .018f, WELL_X = -.149f, WELL_Y = -.143f;
    static float horizon(float x) { return -.168f - x*(.31f+.98f*x); }

    private final OrbitalDocks yard;
    OrbitalDefense(OrbitalDocks yard) { this.yard = yard; }

    void bake() {
        for (int i=0; i<2; i++) battery(i);
        seal(SkyLineage.INDUSTRY);
        for (int i=0; i<2; i++) mirror(i);
        seal(SkyLineage.SOLAR);
        for (int i=0; i<3; i++) prism(i);
        seal(SkyLineage.EXPLORATION);
    }

    private void seal(SkyLineage path) {
        yard.seal(DEFENSE + path.ordinal(), VaultFrame.PORT, false);
    }

    // A tapered octagonal pressure shell. End plates, not intersecting full cylinders.
    private void taper(double a, double b, double r, double s, double flat, int m) {
        for (int i=0; i<8; ++i) {
            double u=(i+.5)*PI/4, v=u+PI/4;
            yard.face(v(a,r*cos(u),r*flat*sin(u)), v(a,r*cos(v),r*flat*sin(v)),
                    v(b,s*cos(v),s*flat*sin(v)), v(b,s*cos(u),s*flat*sin(u)), m);
        }
    }

    private void battery(int index) {
        yard.ID=index*10;
        yard.plate(-19,0,0,49,17,16,DARK);
        taper(-47,-37,4,15,.92,TITAN);
        taper(-37,-26,15,15,.92,TITAN);
        taper(-26,-24,15,16,.92,GOLD);
        taper(-24,-21,16,16,.92,AMBER);
        taper(-21,-16,16,14,.92,TITAN);
        taper(-16,-5,14,11,.92,DARK);
        yard.plate(-47,0,0,1.8,7,7,AMBER);
        for(int side : new int[]{-1,1}){
            yard.plate(-13,side*11,0,37,6,12,TITAN);
            yard.plate(-21,side*14,0,14,2.3,10,IVORY);
            yard.plate(-12,side*11,side*6,25,2,1.8,GOLD);
            yard.beam(v(-42,side*8,0),v(-27,side*20,0),2.4,DARK);
            yard.beam(v(-27,side*20,0),v(-8,side*13,0),1.3,GOLD);
            yard.plate(-27,side*20,0,6,2,4,AMBER);
            // Paired jacket doors slide apart, revealing the field coils.
            yard.ID=index*10+(side>0?2:3);
            yard.plate(-2,side*6,0,23,5,13,TITAN);
            yard.plate(-3,side*8,0,14,2,10,GOLD);
            yard.plate(-1,side*6,7,15,1.5,1,AMBER);
            yard.ID=index*10+1;
            yard.plate(26,side*4.8,0,80,4.7,6,DARK);
            yard.plate(35,side*2.8,0,62,1.2,4,AMBER);
            yard.plate(59,side*5.4,0,17,5,7,TITAN);
            yard.plate(66,side*5.4,0,3,5.8,7.8,IVORY);
            for(int coil=0;coil<5;coil++){
                double x=10+coil*8;
                yard.plate(x,side*5.8,0,5,5,8,TITAN);
                yard.plate(x+2,side*5,0,1.2,6,9,coil==4?WHITE:GOLD);
            }
            yard.ID=index*10;
        }
    }

    // Fluted solar vanes unfold in opposite directions around the emitter, with real air gaps.
    private void mirror(int index) {
        yard.ID=index*10;
        taper(-25,-8,1,8,.64,GOLD);
        taper(-8,0,8,2,.64,IVORY);
        yard.plate(-2,0,0,9,4,4,WHITE);
        for(int side : new int[]{-1,1}){
            yard.ID=index*10+(side>0?1:2);
            for(int feather=0;feather<3;feather++){
                double radius=21+feather*6;
                double step=(1.78-.28*feather)/8;
                for(int k=0;k<8;k++){
                    double t=.03+k*step;
                    double length=radius*sin(step*.5);
                    Vector3f edge=v(sin(t),side*cos(t),0), radial=v(-cos(t),side*sin(t),0);
                    Vector3f center=off(v(15,0,-2*feather),radial,radius);
                    yard.box(center,mul(edge,length),mul(radial,1.76-.14*feather),mul(Z,2.1),k==7?GOLD:IVORY);
                    yard.box(off(center,Z,2.45),mul(edge,length),mul(radial,.73),mul(Z,.41),
                            k==7?WHITE:(feather==1?AMBER:GOLD));
                }
            }
        }
    }

    // Broken diamond observatories with a free-spinning inner prism.
    private void prism(int index) {
        yard.ID=index*10;
        for(int side : new int[]{-1,1}){
            double r=side*12;
            Vector3f tail=v(-29,side*3,1), elbow=v(-9,r,0), tip=v(29,side*3,0);
            yard.beam(tail,elbow,2.5,TITAN);
            yard.beam(elbow,tip,2.7,IVORY);
            yard.beam(off(elbow,Z,3),off(tip,Z,3),.87,BLUE);
            yard.beam(v(-20,side*15,-4),v(10,side*11,-2),1.8,DARK);
            yard.plate(-10,r,0,7,6,6,TITAN);
            yard.plate(-9,r,3.4,4,4,1,BLUE);
        }
        yard.ID=index*10+1;
        taper(-14,1,.5,6,1,SAIL);
        taper(1,13,6,.5,1,BLUE);
        taper(-2,1,5.9,6.5,1,WHITE);
    }
}
