// Reconstructed from the project’s 7.8.24 release (e6053e4b); see docs/核心源码恢复.md.
package com.gtl.enhancedcore.common.structure;

import org.joml.Matrix4f;

public final class NeutronAna2Pose {
    private NeutronAna2Pose() {
    }

    public static float stroke(NeutronAna2Clock.Frame f) {
        double a = Math.sin((Math.PI * 6) * f.phase() / 240.0);
        return (float)(f.load() * (0.85 + 0.15 * a * a));
    }

    public static float offsetY(int group, NeutronAna2Clock.Frame f) {
        return group == 0 ? 0.0F : (group == 1 ? 3.0F : -3.0F) * stroke(f);
    }

    public static Matrix4f append(Matrix4f frame, int group, NeutronAna2Clock.Frame f) {
        return frame.translate(0.0F, offsetY(group, f), 0.0F);
    }

    public static float authoredOffsetY(int group, int frame) {
        float t = frame / 24.0F;
        float a = Math.clamp((t - 1.0F) / 2.0F, 0.0F, 1.0F);
        float b = Math.clamp((17.0F - t) / 2.0F, 0.0F, 1.0F);
        double r = Math.sin((Math.PI * 6) * (frame - 72) / 288.0);
        float dy = (float)(a * a * (3.0F - 2.0F * a) * b * b * (3.0F - 2.0F * b) * (2.55 + 0.45 * r * r));
        return group == 1 ? dy : -dy;
    }
}
