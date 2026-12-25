package com.gtl.enhancedcore.client.sky;

import org.joml.Matrix4f;
import org.joml.Vector3f;

/** A camera-relative snapshot. No level, entity, or shader-pack object survives a frame. */
record VaultFrame(Matrix4f clip, Vector3f sun, Vector3f fog, double seconds, float rain, float storm, Observer observer,
        int stage, int detail, int layers, boolean clouds, boolean packed, float ceremony, float moon,
        float daylight, float flash, SkyCalendar.Show show, SkyLineage lineage, float portFade) {
    boolean shows(com.gtl.enhancedcore.common.config.SkyConfig.Layer layer) {
        return (layers & layer.bit) != 0;
    }
    // Shares the natural event's time slot and sightline. No defence before the team has a port.
    boolean defending() {
        return show.kind() == SkyCalendar.Kind.SHATTER && stage >= PORT && lineage != SkyLineage.COMMON
                && shows(com.gtl.enhancedcore.common.config.SkyConfig.Layer.DEFENSE);
    }

    /**
     * All orbital distances are expressed in units of three blocks. Take differences in double
     * before converting to float, even near the world border. The origin is shared by everyone.
     */
    record Observer(double x, double y, double z, float viewRange) {
        static final double CELL = 16384;
        static final double CENTRE_Z = 3072;

        double localX() { return Math.IEEEremainder(x, CELL); }
        double localZ() { return Math.IEEEremainder(z - CENTRE_Z, CELL); }

        float rise() { return (float) Math.clamp(y, -192., 760.); }

        // Terrain-following clouds repeat seamlessly. Their two frequency bands use a common period.
        float cloudEast() { return (float) Math.IEEEremainder(x / 5600., 1.); }
        float cloudSouth() { return (float) Math.IEEEremainder(z / 5600., 1.); }

        // The observer's position on the distant world's curved surface. The planet is much
        // further away than the dock. Changes of longitude never snap at an orbital cell edge.
        Vector3f planet() {
            double lon = x / 4200., lat = z / 4200.;
            return new Vector3f(.66f, .588f, .924f).normalize(9460f).sub((float) (4200. * Math.sin(lon)),
                    (float) Math.clamp(y, -400., 2400.), (float) (4200. * Math.sin(lat)));
        }

        private static final String[] COMPASS = {
                "south", "southeast", "east", "northeast", "north", "northwest", "west", "southwest"
        };

        String bearing(int stage, long ticks, boolean traffic) {
            if (stage == SAILS) return "sun";
            if (stage == IGNITION) return "southwest";
            if (stage == GATE) return "northeast";
            if (stage == FIRST_FLIGHT) return "south";
            Vector3f target;
            if (stage == 0) {
                target = planet();
            } else {
                if (stage == FLEET && traffic) {
                    // Lead ship, slot 3 of the convoy.
                    double angle = ticks * (.0087 / 20.) + .42 + .53 - 1.57;
                    target = new Vector3f((float) (1000. * Math.sin(angle)),
                            (float) (335. + 125. * Math.sin(angle - .962)), (float) (820. * Math.cos(angle)));
                } else if (stage >= RING) {
                    target = new Vector3f(0, 1603, 1193);
                } else {
                    target = new Vector3f(OrbitalDocks.HARBOUR);
                }
                return heading(target);
            }
            return compass(target);
        }

        String heading(Vector3f target) {
            return compass(target.sub((float) localX() / 3, rise() / 3, (float) ((localZ() + CENTRE_Z) / 3.)));
        }

        static String compass(Vector3f target) {
            if (Math.hypot(target.x, target.z) < .38 * target.y) return "overhead";
            int sector = (int) Math.round(Math.atan2(target.x, target.z) * 4 / Math.PI);
            return COMPASS[sector & 7];
        }
    }

    // A single world-space origin for the light and the acoustic cue. Never a screen coordinate.
    Vector3f bearing() {
        var k = show.kind();
        if (k.solar() || (k == SkyCalendar.Kind.NONE && stage == VaultFrame.SAILS))
            return new Vector3f(sun);
        if (k == SkyCalendar.Kind.CONJUNCTION) return new Vector3f(sun).negate();
        if (k == SkyCalendar.Kind.NONE) {
            if (stage == VaultFrame.FIRST_FLIGHT) return new Vector3f(-.15f,.48f,1f).normalize();
            if (stage == VaultFrame.GATE) return new Vector3f(.404f,.723f,-1f).normalize();
            if (stage == VaultFrame.IGNITION) return new Vector3f(-.978f,.812f,.55f).normalize();
        }
        var eye = observer;
        if (k == SkyCalendar.Kind.NONE && stage == FLEET) {
            double angle = seconds * .0087 + .42 + .53 - 1.57;
            return new Vector3f((float)(1000 * Math.sin(angle)), (float)(335 + 125 * Math.sin(angle - .962)),
                    (float)(820 * Math.cos(angle))).sub((float)eye.localX()/3,eye.rise()/3,
                    (float)(eye.localZ()+Observer.CENTRE_Z)/3).normalize();
        }
        Vector3f target = switch (k) {
            case ASSEMBLY, TRAIN -> new Vector3f(0,1603,1193);
            case FREIGHT, SERVICE, EXPEDITION, SMELT, CONVERGE, SURVEY, FOUNDRY, HELIX, BEACON,
                 HOMECOMING, DEPARTURE -> new Vector3f(OrbitalDocks.HARBOUR);
            case NONE -> stage >= VaultFrame.RING && stage <= VaultFrame.CLOSURE
                    ? new Vector3f(0,1603,1193) : new Vector3f(OrbitalDocks.HARBOUR);
            default -> null;
        };
        if (target == null) return show.direction();
        return target.sub((float)eye.localX()/3, eye.rise()/3,
                (float)(eye.localZ()+VaultFrame.Observer.CENTRE_Z)/3).normalize();
    }

    // Project directions, not nearby points. Minecraft bakes the translation of view bobbing
    // into the projection AFTER the perspective transform. Its fourth column must not enter
    // ray reconstruction. Keep rows X, Y and W (including any roll, zoom and tilt), and give
    // the private depth buffer its own near and far planes, using the rotated W row.
    static Matrix4f directions(Matrix4f projection, Matrix4f basis) {
        Matrix4f clip = new Matrix4f(projection).mul(basis);
        float a = 12001f / 11999f;
        return clip.m30(0).m31(0).m33(0)
                .m02(a * clip.m03()).m12(a * clip.m13()).m22(a * clip.m23()).m32(-24000f / 11999f);
    }

    static final int FIRST_FLIGHT = 1, OUTPOST = 2, PORT = 3, RING = 4, SPAN = 5, CLOSURE = 6, SAILS = 7, FLEET = 8,
                     IGNITION = 9, GATE = 10;
}
