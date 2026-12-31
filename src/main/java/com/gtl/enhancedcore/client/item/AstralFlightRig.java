package com.gtl.enhancedcore.client.item;

import static java.lang.Math.*;

/**
 * AW-6 kinematics. X spans the shoulders, Y is up, positive Z is behind the
 * wearer. The clock and all filters advance once per player tick. Views, model
 * layers, emissive passes and trails interpolate the very same state.
 */
public final class AstralFlightRig {
    public static final int FANS = 3;
    public static final int COUNT = 2 * FANS;
    private static final double[] FOLDED_ROLL = {-.265, -.414, -.357};
    private static final double[] FOLDED_SWEEP = {.808, .937, .986};
    private static final double[] DELAY = {1.15, 0., 2.25};
    private static final double[] SPAN_X = {.56, .875, .985};
    private static final double[] SPAN_Y = {.8284926071, .4841229183, -.1725543393};

    private AstralFlightRig() {}

    private static double unit(double x) { return max(0, min(1, x)); }
    private static double signed(double x) { return max(-1, min(1, x)); }
    private static double ease(double x) { x = unit(x); return x*x*(3-2*x); }
    private static double mix(double a, double b, double t) { return a+(b-a)*t; }
    private static double step(double a, double to, double rate) {
        return abs(to-a) <= rate+1e-9 ? to : a + copySign(rate, to-a);
    }
    private static double wrap(double angle) { return angle - 360.*floor((angle+180.)/360.); }
    private static double hinge(double x) { return x<=0 ? 0 : x<.9 ? x*x/1.8 : x-.45; }

    /** Closed form critically damped response, in ticks. Retain velocity through
     * a reversal. A bounded cubic joins the two tick poses at render time. */
    private static final class Spring {
        private final double rate, decay, limit;
        private double old, value, oldVelocity, velocity;

        Spring(double rate, double limit) {
            this.rate = rate;
            this.decay = exp(-rate);
            this.limit = limit;
        }

        void tick(double target) {
            old = value;
            oldVelocity = velocity;
            double d = old-target;
            double k = velocity+rate*d;
            double dx = (d+k)*decay-d;
            if (abs(dx)>limit) {
                velocity = copySign(limit,dx);
                value += velocity;
            } else {
                velocity = (velocity-rate*k)*decay;
                value += dx;
            }
            if (abs(value-target)<1.e-4 && abs(velocity)<1.e-4) {
                value = target;
                velocity = 0;
            }
        }

        double at(double t) {
            if (t==1) return value;
            if (t==0 || old==value) return old;
            double d = value-old;
            double a = min(2., max(0., oldVelocity/d));
            double b = min(2., max(0., velocity/d));
            return mix(old, value, t*t*(3.-2.*t) + t*(1.-t)*((1.-t)*a-t*b));
        }
    }

    public static final class Dynamics {
        private final Spring pitch = new Spring(.58, 5.8);
        private final Spring sweep = new Spring(.78, .104);
        private final Spring bank = new Spring(.69, .132);
        private final Spring lateralLean = new Spring(.57, .15);
        private final Spring incline = new Spring(.59, .19);
        private final Spring speed = new Spring(.56, .148);
        private final Spring load = new Spring(.59, .19);
        private final Spring impulse = new Spring(1.04, .171);
        private final Spring flare = new Spring(.92, .143);
        private final Spring slip = new Spring(.68, 3.4);
        private int airTicks, walking;
        private boolean started, deployed, planted;
        private double clock, lastPhase, phase, extension, oldExtension, edge, oldEdge;
        private double heading, headingLag, turnSpeed, previousOffset, lastYaw, yaw, lastTouch, touch;
        private Motion cached;
        private float cachedFraction;

        public void tick(boolean airborne, boolean flying, boolean boosting, double forward, double lateral,
                         double up, double yawDelta, double viewFromBody, double approach) {
            cached = null;
            oldExtension = extension;
            oldEdge = edge;
            lastPhase = phase;
            lastTouch = touch;
            double previousYaw = yaw;
            airTicks = airborne ? min(airTicks+1, 14) : 0;
            boolean deploy = airborne && (flying || boosting || airTicks>=13 || deployed);
            if (deploy && !started) {
                oldExtension = extension = 1;
                lastPhase = phase = clock = 44;
            } else if (deploy && !deployed && extension<.25) {
                clock = lastPhase = phase = 0;
            } else {
                clock++;
                phase += 1. + .18*max(0.,incline.value) - .17*speed.value;
            }
            if (deployed && !airborne) {
                touch = unit(-incline.value*1.25);
                planted = oldExtension>.7;
                walking=0;
            } else touch = step(touch, 0., .087);
            deployed = deploy;
            extension = step(extension, deploy ? 1. : airborne ? .115 : 0., deploy ? 1./17. : 1./20.);
            edge = step(edge, boosting && airborne ? 1. : 0., boosting ? 1./10. : 1./12.);

            double horizontal = hypot(forward,lateral);
            double distance = hypot(horizontal,up);
            double across = lateral/max(.13,horizontal);
            double along = forward/max(.13,horizontal);
            double inclineRatio = up/max(.22,distance);
            double moving = deploy ? ease((horizontal-.018)/.465) : 0.;
            double fraction = ease((along-.01)/.76);
            double jet = ease(edge);
            double ordinary = .30*moving;
            double powered = .52+.48*ease((horizontal-.18)/.60);
            double forwardLoad = fraction*mix(ordinary,powered,jet)*ease(horizontal/.27);
            double climb = deploy ? signed(up/.43) : 0.;
            flare.tick(deploy ? approach : 0.);
            speed.tick(deploy ? unit(horizontal/1.14) : 0.);
            incline.tick(climb);
            lateralLean.tick(across*moving);
            double drive = deploy ? jet*(1.-approach) : 0.;
            load.tick(drive);
            // Separate load transfer from the assist switch. A quick re-press
            // should not snap the braking fan shut in a single client tick.
            impulse.tick(signed((drive-load.value)*3.04));

            // Cruise, acceleration and braking have one continuous attitude.
            // The spar changes angle before the heavier chest and trailing feet.
            double angle = 61.+6.8*ease((horizontal-.95)/2.6)-18.*inclineRatio;
            double reverse = moving*ease(-along)*mix(6.,13.,jet);
            // Bring the feet below the hips before contact. The leading edge
            // opens in advance of the chest and checks the roll into a flare.
            pitch.tick(deploy ? (-min(72.,angle)*forwardLoad+reverse)*(1.-approach) : 0.);
            sweep.tick(deploy ? forwardLoad*(1.-approach) : 0.);
            double bearing = toDegrees(atan2(lateral, forward));
            double turn = started && horizontal>.09 ? wrap(yawDelta - wrap(bearing-heading)) : 0.;
            heading = bearing;
            double curve = .54*signed(yawDelta/6.4)+.67*signed(turn/6.);
            double steer = curve*ease((along+.08)/.80);
            double strafe = -.58*across*(1.-unit(abs(steer)*1.64));
            bank.tick(signed(steer+strafe)*moving*mix(.6,1.,jet)*(1.-.91*approach));

            // Minecraft turns the walk cycle around when strafing changes into
            // reverse. Cancel that yaw in shoulder space, including between ticks.
            // Keep only bounded drift relative to the view and actual trajectory.
            slip.tick(deploy ? 10.5*across*moving : 0.);
            if (deploy) {
                // Integrate the error in view space, holding angular velocity
                // through a reversal. Bound the first step of a mouse flick.
                double error = headingLag+yawDelta;
                if (abs(error)>186.) error=wrap(error);
                double rate=1.59, decay=exp(-rate);
                double k=turnSpeed-rate*error;
                headingLag=(error-k)*decay;
                double step=error-headingLag;
                if (abs(step)>19.) {
                    turnSpeed=copySign(19.,step);
                    headingLag=error-turnSpeed;
                } else turnSpeed=(turnSpeed-rate*k)*decay;
                if (abs(headingLag)+abs(turnSpeed)<.0001) headingLag=turnSpeed=0.;
            } else {
                headingLag=turnSpeed=0.;
            }
            double bodyStep=wrap(yawDelta-viewFromBody+previousOffset);
            double plantedYaw=wrap(previousYaw-bodyStep);
            // A stationary landing must not rotate the feet back to the last
            // walking direction. Return control as soon as the player steps or
            // looks over a shoulder. Never write to the entity's yaw.
            if (airborne) planted=false;
            if (planted) {
                boolean looking=abs(wrap(plantedYaw-viewFromBody))>44.;
                if (walking>0 && horizontal<.012 && !looking) walking=0;
                if (walking>0 || horizontal>.018 || looking) {
                    // Vanilla may still be turning toward the first step. Aim
                    // with it until its own walking yaw has caught up.
                    walking++;
                    double aim=wrap(viewFromBody-10.5*across)*(1.-ease((walking-2.)/11.));
                    yaw=step(plantedYaw,aim,6.8);
                    if (walking>=13 && yaw==0.) planted=false;
                } else yaw=plantedYaw;
            } else if (!airborne) {
                yaw=0.;
            } else {
                yaw=wrap(viewFromBody-slip.value-headingLag)*levelOf(ease(extension));
            }
            // Vanilla interpolates body yaw by the shortest arc. Unwrap our
            // correction in that same frame, including across +/-180 degrees.
            lastYaw=started ? yaw+bodyStep-wrap(bodyStep+yaw-previousYaw) : yaw;
            previousOffset=viewFromBody;
            started=true;
        }

        public Motion sample(float partial) {
            float t=Math.clamp(partial,0F,1F);
            if (cached!=null && t==cachedFraction) return cached;
            cachedFraction=t;
            double open=ease(mix(oldExtension,extension,t));
            double level=levelOf(open);
            double engine=ease(mix(oldEdge,edge,t));
            double glide=unit(sweep.at(t))*level;
            double acceleration=signed(impulse.at(t));
            acceleration*=ease(5.*abs(acceleration));
            double push=max(0.,acceleration)*level;
            double brake=max(max(0.,-acceleration),.75*flare.at(t))*level;
            cached=new Motion(clock-1.+t,open,engine,glide,pitch.at(t)*level,bank.at(t)*level,
                    mix(lastYaw,yaw,t),incline.at(t),speed.at(t),push,brake,
                    mix(lastPhase,phase,t),lateralLean.at(t)*level,mix(lastTouch,touch,t));
            return cached;
        }
    }

    private static double levelOf(double open) {
        // The largest ordinary hop has open=0.0366. Its camera never moves.
        double v=unit((open-.046)/.928);
        return mix(v,ease(v),.30);
    }

    // A slow recovery, brief suspension, then a faster downstroke. The initial
    // opening has its own energetic catch before blending into the free cycle.
    private static double beat(double time, double phase) {
        double launch = ease((time-1.)/8.) - 2.*ease((time-9.)/10.5) + ease((time-19.5)/15.);
        double p = 2.*PI*(phase-30.)/54.;
        double cycle = .90*sin(p) - .18*sin(2.*p) + .036*sin(3.*p);
        return launch + cycle*ease((time-22.)/14.);
    }

    public record Motion(double clock, double open, double boost, double glide, double pitch, double bank,
                         double yaw, double climb, double speed, double push, double brake, double phase,
                         double lateral, double contact) {
        public static final Motion REST = new Motion(0,0,0,0,0,0,0,0,0,0,0,0,0,0);
        public double roll() { return -15.5*bank; }
        public double level() { return levelOf(open); }
        public double stream() { return ease(-pitch/65.); }
        public double stroke(double delay) {
            double power = (1.-.873*glide)*(1.-.17*speed);
            double pressure = 1.+.23*max(0.,climb)-.24*max(0.,-climb);
            return beat(clock-delay,phase-delay)*power*pressure;
        }
        public double heave() {
            // Rise after the power stroke. The view never bobs with the feathers.
            return level()*(.041-.052*stroke(3.25)+.043*push+.051*brake
                    -.065*sin(PI*contact));
        }
        public double pulse() {
            double light = ease((clock-3.)/6.)-ease((clock-10.)/12.);
            return level()*unit(light+.70*push+.34*brake);
        }
    }

    /**
     * Flex along the actual direction of this spar. The first hinge carries the
     * wrist, the second recovers several ticks later. q is the rank in a fan,
     * zero for its leading quill and one for its innermost trailing blade.
     * Keep this map and astral_wings.vsh identical, including the shortening.
     */
    public record Curve(int part, double lift, double wrist, double sweep, double spread) {
        public double[] bend(double x, double y, double z, double q) {
            double ax=SPAN_X[part], ay=SPAN_Y[part], r=abs(x);
            double s=ax*r+ay*y;
            double arm=hinge(s-.32), tip=hinge(s-1.48);
            double fan=spread*q*hinge(s-.88);
            double shorten=.5*(lift*lift*arm+(wrist*(2.*lift+wrist)+sweep*sweep)*tip);
            double bend=sweep*tip+fan;
            return new double[]{x-signum(x)*(ax*shorten+ay*bend), y-ay*shorten+ax*bend,
                    z+lift*arm+wrist*tip-.52*fan};
        }
    }

    public record Pose(double x, double y, double z, double socketPitch, double yaw, double roll, double pitch,
                       double sx, double sy, double sz, Curve curve) {
        public double[] tip(double px, double py, double pz) {
            var q=curve.bend(px,py,pz,0.);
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

    public static final class Wings {
        public final Motion motion;
        private final Pose[] poses = new Pose[COUNT];

        public Wings(Motion motion) {
            this.motion = motion;
            for (int fan=0;fan<FANS;fan++) {
                double arm=motion.stroke(DELAY[fan]);
                double wrist=motion.stroke(DELAY[fan]+3.55);
                double tip=motion.stroke(DELAY[fan]+5.35);
                poses[fan] = sample(-1,fan,motion,arm,wrist,tip);
                poses[FANS+fan] = sample(1,fan,motion,arm,wrist,tip);
            }
        }

        public Pose pose(int side, int part) {
            return poses[(side<0?0:FANS)+part];
        }
    }

    private static Pose sample(int side, int fan, Motion m, double arm, double wrist, double tip) {
        double o=m.open, glide=m.glide, turn=-side*m.bank;
        double inside=max(0.,turn), outside=max(0.,-turn);
        double idle=sin(m.clock*PI/58.-fan*.43);
        double joint=unit((o-.028*fan)/(fan==2?.70:.90));
        double swing=mix(joint,ease(joint),.43);
        double slide=unit((o-.020-.031*fan)/.91);
        double reach=mix(slide,ease(slide),.21);
        double thrust=m.push, stop=m.brake;
        double lift=.026*m.climb+.043*stop-.024*thrust;
        double roll, sweep, rake, gain;
        // Three different depths remain visible in profile. The crown carries
        // the recovery, the long middle blade carries lift and the tail trims.
        if (fan==0) {
            roll=.016-.329*glide+.079*arm+lift;
            sweep=.227+.128*glide+.029*wrist+.093*inside-.045*outside+.043*stop;
            rake=.197+.205*glide+.038*tip;
            gain=.72;
        } else if (fan==1) {
            roll=.010-.243*glide+.107*arm+lift;
            sweep=.185+.217*glide+.038*wrist+.136*inside-.080*outside-.054*stop;
            rake=.057+.219*glide+.053*tip;
            gain=1.;
        } else {
            double flare=.066*max(0.,-m.climb)*(1.-.68*glide)+.031*stop;
            roll=max(-.045,.031+.018*glide+.059*arm+.41*lift+.072*inside+.032*m.contact+flare);
            sweep=.296+.366*glide+.023*wrist+.109*inside-.069*outside+.117*stop;
            rake=-.026-.068*glide+.048*tip;
            gain=.79;
        }
        double flex=gain*(1.-.26*glide);
        double elbow=.019+.147*flex*arm+.043*m.climb+.061*inside-.061*thrust;
        double bend=-.021+flex*(.217*wrist-.278*arm)+.046*thrust+.028*glide;
        double pull=.093*flex*(tip-arm)-.027*glide+.02*side*m.bank;
        double fanAngle=.068*glide+.040*inside-.041*outside-.090*stop+.043*thrust+.045*flex*(tip-wrist);
        var curve=new Curve(fan,mix(.048,elbow,o),mix(-.037,bend,o),
                mix(-.09,pull,o),mix(.167,fanAngle,o));
        double yaw=-side*mix(FOLDED_SWEEP[fan]+.016*idle, sweep+.042*thrust, swing);
        // Lift the tail early on takeoff and keep it above the turf on retraction.
        double clearance=fan==2 ? .097*4.*o*(1.-o) : 0.;
        double twist=side*(mix(FOLDED_ROLL[fan]+.013*idle, roll, swing)+clearance);
        double pitch=mix(.13, rake, swing);
        double span=mix(.323, 1.-.028*inside+.014*outside, reach);
        return new Pose(side*64./340., -94./340., 137./340., toRadians(-m.pitch), yaw, twist, pitch,
                span, span, mix(.59, 1., reach), curve);
    }
}
