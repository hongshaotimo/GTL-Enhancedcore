package com.gtl.enhancedcore.client.item;

import static java.lang.Math.*;

/**
 * Motion and shoulder-space kinematics for the three pairs of AW-6 blades.
 * X spans the shoulders, Y is up, positive Z is behind the wearer. The body,
 * all six sockets, their luminous skins and the trails use one interpolated sample.
 */
public final class AstralFlightRig {
    public static final int FANS = 3;
    public static final int COUNT = 2 * FANS;
    private static final double[] FOLDED_ROLL = {-.21, -.55, -.48};
    private static final double[] FOLDED_SWEEP = {.82, .95, 1.06};
    private static final double[] DELAY = {.84, 0., 1.72};

    private AstralFlightRig() {}

    private static double unit(double x) { return max(0, min(1, x)); }
    private static double signed(double x) { return max(-1, min(1, x)); }
    private static double ease(double x) { x = unit(x); return x*x*(3-2*x); }
    private static double mix(double a, double b, double t) { return a+(b-a)*t; }
    private static double step(double a, double to, double rate) {
        return abs(to-a) <= rate+1e-9 ? to : a + copySign(rate, to-a);
    }
    private static double lag(double a, double to, double gain) {
        return abs(to-a) < .0001 ? to : mix(a, to, gain);
    }
    private static double wrap(double angle) { return angle - 360.*floor((angle+180.)/360.); }
    private static double hinge(double x) { return x<=0 ? 0 : x<.9 ? x*x/1.8 : x-.45; }

    /** Only tick this once per game tick. Rendering, switching views and looking in
     * the inventory must never advance a stroke. The flight clock starts at liftoff. */
    public static final class Dynamics {
        private int airTicks;
        private boolean started, deployed;
        private double clock, extension, drive, follow, heading, roll, incline, alignment, speed, advance, incidence;
        private State previous = State.REST, current = State.REST;
        private Motion cached;
        private float cachedFraction;

        public void tick(boolean airborne, boolean flying, boolean boosting, double forward, double lateral,
                         double up, double yawDelta, double viewFromBody) {
            previous = current;
            cached = null;
            airTicks = airborne ? min(airTicks+1, 14) : 0;
            boolean deploy = airborne && (flying || boosting || airTicks >= 13 || deployed);
            if (!started && deploy) {
                extension = 1;
                clock = 40;
            } else if (deploy && !deployed && extension < .35) {
                clock = 0;
            } else {
                clock++;
            }
            deployed = deploy;
            extension = step(extension, deploy ? 1 : airborne ? .115 : 0, deploy ? 1./16 : 1./18);
            double horizontal = hypot(forward, lateral);
            double distance = hypot(horizontal, up);
            incline = lag(incline, airborne ? signed(up/.43) : 0, .31);
            speed = lag(speed, airborne ? unit(horizontal/1.15) : 0, .25);
            double slip = toDegrees(atan2(lateral, forward));
            double pathTurn = started && horizontal > .075 ? wrap(yawDelta - (slip-heading)) : 0;
            heading = slip;

            // The spars load before the chest follows. The same lag produces a
            // braking flare when thrust is released, including interrupted boosts.
            drive = step(drive, boosting && airborne ? 1 : 0, boosting ? 1./13 : 1./14);
            follow = lag(follow, drive, .39);
            if (boosting && distance > .012) {
                double along = forward/distance;
                double direction = ease(along/.88);
                double pitch = 59.5 + 7.5*ease((horizontal-.70)/2.8) - 18.*up/distance;
                // A sharp change in view can reverse the measured forward speed
                // instantly. Keep the blades and torso together through that turn.
                double target = -min(70., pitch)*direction + 10.*ease(-along);
                advance = step(advance, lag(advance, direction, .32), .32-.19*drive);
                incidence = step(incidence, lag(incidence, target, .32), 20.-12.5*drive);
                double steer = .52*signed(yawDelta/7.0) + .68*signed(pathTurn/6.5);
                double strafe = lateral/distance*(1.-unit(abs(steer)*1.65));
                double bank = signed(steer*direction - .66*strafe);
                roll = lag(roll, bank, .26);
                // Keep a little sideslip, but do not let vanilla walking yaw put
                // the whole wing span edge-on to the camera in a sustained turn.
                double align = viewFromBody - 13.*signed(slip/45.);
                alignment = step(alignment, lag(alignment, direction*56.*signed(align/56.), .44), 7.);
            } else {
                roll = lag(roll, 0, .27);
                // The body is still moving after key-up. Let carry ease out the
                // heading correction with the pitch instead of unwinding twice.
                double align = drive > 0 ? advance*56.*signed(viewFromBody/56.) : 0;
                alignment = step(alignment, lag(alignment, align, .30), 6.);
                if (drive == 0 && follow < .02) advance = incidence = 0;
            }
            current = new State(clock, extension, drive, follow, advance, incidence, roll, alignment, incline, speed);
            if (!started) previous = current;
            started = true;
        }

        public Motion sample(float partial) {
            float t = Math.clamp(partial, 0F, 1F);
            if (cached != null && t == cachedFraction) return cached;
            cachedFraction = t;
            var p = previous;
            var n = current;
            double time = n.clock - (1.-t);
            double open = ease(mix(p.extension, n.extension, t));
            double edge = mix(p.drive, n.drive, t);
            double load = mix(p.follow, n.follow, t);
            double engine = ease(edge);
            double carry = ease((load-.035)/.965);
            double along = mix(p.advance, n.advance, t);
            double force = signed((edge-load)*8.3) * sin(PI*(engine+carry)*.5);
            double pitch = mix(p.incidence, n.incidence, t)*carry;
            double bank = mix(p.roll, n.roll, t)*carry;
            double yaw = mix(p.alignment, n.alignment, t)*carry;
            double climb = mix(p.incline, n.incline, t);
            double speed = mix(p.speed, n.speed, t);
            cached = new Motion(time, open, engine, engine*along, pitch, bank, yaw, climb, speed,
                    max(0., force)*along, max(0., -force)*along);
            return cached;
        }
    }

    private record State(double clock, double extension, double drive, double follow, double advance,
                         double incidence, double roll, double alignment, double incline, double speed) {
        static final State REST = new State(0,0,0,0,0,0,0,0,0,0);
    }

    /** The first lift has a clear catch and a single, quicker power stroke.
     * Later strokes spend more time floating back up than pressing down. */
    private static double beat(double time) {
        double launch = ease((time-1.)/7.) - 2.*ease((time-8.)/9.) + ease((time-17.)/14.);
        double phase = 2.*PI*(time-27.)/50.;
        double cycle = .82*sin(phase) - .18*sin(2.*phase);
        return launch + cycle*ease((time-20.)/13.);
    }

    public record Motion(double clock, double open, double boost, double glide, double pitch, double bank,
                         double yaw, double climb, double speed, double push, double brake) {
        public static final Motion REST = new Motion(0,0,0,0,0,0,0,0,0,0,0);
        public double roll() { return -16.*bank; }
        public double level() { return ease((open-.055)/.91); }
        public double stream() { return ease(-pitch/64.); }
        public double stroke(double delay) {
            double power = (1.-.94*glide)*(1.-.18*speed);
            double load = 1. + .34*max(0.,climb) - .20*max(0.,-climb);
            return beat(clock-delay)*power*load;
        }
        public double heave() {
            // The centre of mass follows the downstroke; the camera does not bob.
            return level()*(.035 - .036*stroke(2.8) + .038*push + .056*brake);
        }
    }

    public record Curve(double lift, double wrist, double gather, double sweep) {
        public double[] bend(double x, double y, double z) {
            double r=abs(x), u=hinge(r-1.48);
            return new double[]{x-signum(x)*gather*u, y-sweep*u, z+lift*hinge(r-.15)+wrist*u};
        }
    }

    public record Pose(double x, double y, double z, double socketPitch, double yaw, double roll, double pitch,
                       double sx, double sy, double sz, Curve curve) {
        public double[] tip(double px, double py, double pz) {
            var q=curve.bend(px,py,pz);
            return affine(q[0],q[1],q[2]);
        }
        public double[] affine(double px, double py, double pz) {
            double a=px*sx, b=py*sy, c=pz*sz;
            double d=b*cos(pitch)-c*sin(pitch), e=c*cos(pitch)+b*sin(pitch);
            double h=a*cos(roll)-d*sin(roll), i=a*sin(roll)+d*cos(roll);
            double j=e*cos(yaw)-h*sin(yaw);
            return new double[]{x+h*cos(yaw)+e*sin(yaw),
                    y+i*cos(socketPitch)-j*sin(socketPitch), z+j*cos(socketPitch)+i*sin(socketPitch)};
        }
    }

    /** Compute the poses only once. The deferred renderer and the trail system
     * can keep this immutable frame even when another player renders in between. */
    public static final class Wings {
        public final Motion motion;
        private final Pose[] poses = new Pose[2*FANS];

        public Wings(Motion motion) {
            this.motion = motion;
            for (int side=-1; side<=1; side+=2) {
                Curve curve = curve(side, motion);
                for (int part=0; part<FANS; part++) {
                    poses[(side<0?0:FANS)+part] = sample(side, part, motion, curve);
                }
            }
        }

        public Pose pose(int side, int part) {
            return poses[(side<0?0:FANS)+part];
        }
    }

    private static Curve curve(int side, Motion m) {
        double arm=m.stroke(0.), hand=m.stroke(3.2);
        double inner=max(0., -side*m.bank);
        double fly=m.glide, o=m.open;
        return new Curve(mix(.06, .036+.155*arm+.052*m.climb+.05*inner-.11*m.push, o),
                mix(-.04, -.032+.26*hand-.29*arm+.04*fly+.105*m.push, o),
                mix(.38, .016+.034*max(0.,arm)+.036*fly+.047*inner, o),
                mix(.06, .036*arm+.012*side*m.bank+.019*fly, o));
    }

    private static Pose sample(int side, int fan, Motion m, Curve curve) {
        double o=m.open, glide=m.glide, turn=-side*m.bank;
        double inside=max(0.,turn), outside=max(0.,-turn);
        double idle=sin(m.clock*PI/49.-fan*.37);
        // Retract the tips before the sockets close. Avoid stacking two full
        // smoothsteps: most of the span would otherwise disappear at mid-fold.
        double pivot=unit((o-.028*fan)/(fan==2?.72:.92));
        double swing=mix(pivot, ease(pivot), .56);
        double slide=unit((o-.028-.025*fan)/.92);
        double reach=mix(slide, ease(slide), .28);
        double beat=m.stroke(DELAY[fan]), tip=m.stroke(DELAY[fan]+3.2);
        double lift=.032*m.climb+.052*m.brake-.032*m.push;
        // At the bottom of the stroke preserve a cupped profile in side view.
        // The lower vanes trail the main spar as it opens to arrest the glide.
        double cup=(1.-glide)*(.64-.36*signed(beat));
        double roll, sweep, rake;
        // Crown, main spar, and lower steering vanes. Set their attitude in the
        // banked flight plane. Only the socket itself travels with the spine.
        if (fan==0) {
            roll=.007-.315*glide+.067*beat+lift;
            sweep=.095+.210*glide+.058*beat+.087*inside-.041*outside+.09*cup;
            rake=.030+.33*glide+.057*tip+.112*cup;
        } else if (fan==1) {
            roll=.009-.247*glide+.094*beat+lift;
            sweep=.096+.302*glide+.085*beat+.139*inside-.077*outside+.179*cup;
            rake=.017+.257*glide+.067*tip;
        } else {
            roll=max(-.035, .026+.015*glide+.068*beat+.45*lift+.079*inside);
            sweep=.125+.523*glide+.043*beat+.112*inside-.061*outside+.193*cup+.11*m.brake;
            rake=.016-.104*glide+.047*tip;
        }
        double spread = .064*m.push-.094*m.brake;
        double yaw=-side*mix(FOLDED_SWEEP[fan]+.016*idle, sweep+spread, swing);
        double twist=side*mix(FOLDED_ROLL[fan]+.013*idle, roll, swing);
        double pitch=mix(.13, rake, swing);
        double span=mix(.335, 1.-.036*inside+.017*outside, reach);
        double counter=toRadians(-m.pitch)*swing;
        return new Pose(side*64./340., -94./340., 137./340., counter, yaw, twist, pitch,
                span, span, mix(.57, 1., reach), curve);
    }
}
