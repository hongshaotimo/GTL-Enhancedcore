package com.gtl.enhancedcore.common.are;
/** Unwrapped authored angle: two revolutions per 160 ticks. Nose has minus half that angle. */
public final class Are1Motion {
 public static float degrees(float f){float u=Math.max(0,Math.min(1,(f-20)/40)), w=Math.max(0,Math.min(1,(f-220)/40));return 4.5f*(20*u*u+Math.max(0,Math.min(160,f-60))+40*w-20*w*w);}
}
