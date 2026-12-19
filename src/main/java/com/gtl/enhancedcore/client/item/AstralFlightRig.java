package com.gtl.enhancedcore.client.item;

import static java.lang.Math.*;

/** AW-4. Body space: X spans the shoulders, Y points to the head, +Z is dorsal.
 * The player's renderer already pitches the body. No second 90 degree turn here. */
public final class AstralFlightRig {
    private AstralFlightRig() {}
    public static final int COUNT=6;
    private static double unit(double x) {return max(0,min(1,x));}
    private static double ease(double x) {x=unit(x); return x*x*(3-2*x);}
    private static double mix(double a,double b,double t) {return a+(b-a)*t;}
    // Integral of a linear slope ramp. Every row of the wing uses this same deformation.
    private static double hinge(double x) {return x<=0?0:x<.9?x*x/1.8:x-.45;}
    public record Curve(double lift,double wrist,double gather,double sweep) {
        public double[] bend(double x,double y,double z) {
            double r=abs(x), u=hinge(r-1.48);
            return new double[]{x-signum(x)*gather*u, y-sweep*u, z+lift*hinge(r-.15)+wrist*u};
        }
    }
    public record Pose(double x,double y,double z,double yaw,double roll,double pitch,
                       double sx,double sy,double sz,Curve curve) {
        public double[] tip(double px,double py,double pz) {
            var q=curve.bend(px,py,pz);return affine(q[0],q[1],q[2]);
        }
        public double[] affine(double px,double py,double pz) {
            double a=px*sx,b=py*sy,c=pz*sz;
            double d=b*cos(pitch)-c*sin(pitch),e=c*cos(pitch)+b*sin(pitch);
            double h=a*cos(roll)-d*sin(roll),i=a*sin(roll)+d*cos(roll);
            return new double[]{x+h*cos(yaw)+e*sin(yaw),y+i,z+e*cos(yaw)-h*sin(yaw)};
        }
    }
    // One loaded recovery, one decisive stroke, and a long carry. The wrist lags the shoulder.
    public static double stroke(double ticks) {
        double f=ticks/40.-floor(ticks/40.);
        if (f<.30) return ease(f/.30);
        if (f<.51) return 1.-1.86*ease((f-.30)/.21);
        if (f<.79) return -.86*(1.-ease((f-.51)/.28));
        return 0.;
    }
    public static Pose sample(int side,int part,double age,double open,double boost,double bank,double rise,double speed) {
        if (abs(side)!=1 || part<0 || part>=COUNT) throw new IllegalArgumentException();
        double b=unit(boost), o=max(unit(open),ease(b)), turn=side*max(-1,min(1,bank));
        rise=max(-1,min(1,rise));speed=unit(speed);
        double idle=sin(age*PI/40.), arm=stroke(age), hand=stroke(age-3.3);
        double load=unit((arm+.15)*.87), power=(1.-.32*speed+.17*b+.085*max(0,rise))*(.86+.14*cos(age*PI/40.));
        // On foot the long primaries fold behind the secondaries. In flight the wrist
        // comes forward on the strike, relaxes under load, then flattens into a glide.
        var curve=new Curve(mix(.065,.105+power*.61*arm-.205*turn+.05*rise,o),
                            mix(-.085,-.12+power*(.49*hand-.73*arm)+.06*turn,o),
                            mix(.598,.016+.22*load+.035*b,o),
                            mix(.41,.056+.22*load+.045*turn+.035*b,o));
        double roll=side*mix(-.819+.013*idle,.072-.072*b+.082*arm+.042*rise-.045*turn,o);
        double yaw=-side*mix(.264+.018*idle,.13-.105*b,o);
        double pitch=mix(-.19,-.016+.241*b+.067*hand,o);
        double stretch=mix(.265,.672+.212*b,o);
        return new Pose(.175*side,-.322,.567,yaw,roll,pitch,stretch,
                mix(.271,.693+.159*b,o),mix(.445,.815+.138*b,o),curve);
    }
}
