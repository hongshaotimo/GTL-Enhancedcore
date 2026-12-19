package com.gtl.enhancedcore.common.structure;

/** Pure horizontal broad phase. The client uses the effective (client/server minimum) chunk
 * radius. Cover a partial camera chunk and the chunk-map tracking skirt, including corners.
 * Do not make a tall machine disappear just because the camera is above its controller. */
public final class MachineViewRange {
    private MachineViewRange() {}

    public static double reach(int chunks) {
        return 16.0 * (Math.max(2, chunks) + 2);
    }

    public static boolean intersects(int chunks, double cameraX, double cameraZ,
                                     double minX, double minZ, double maxX, double maxZ) {
        double r = reach(chunks);
        return maxX >= cameraX - r && minX <= cameraX + r
                && maxZ >= cameraZ - r && minZ <= cameraZ + r;
    }

    /** BER/LDLib uses a scalar from the controller before the renderer sees its actual bounds.
     * This is a conservative admission radius, NOT an optical fade or a second frustum. */
    public static int controllerDistance(int chunks, int worldHeight, int overhang) {
        double dx = reach(chunks) + Math.max(0, overhang);
        return (int)Math.ceil(Math.sqrt(2.0 * dx * dx + (double)worldHeight * worldHeight)) + 1;
    }
}
