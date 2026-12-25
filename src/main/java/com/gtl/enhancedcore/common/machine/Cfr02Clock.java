package com.gtl.enhancedcore.common.machine;
/** Render and physical followers use the same paid pulse integral. No production mechanics. */
public interface Cfr02Clock {
 long cfr02$time(); double cfr02$shift(); double cfr02$load(); boolean cfr02$drive(); int cfr02$tier();
 record Pose(double shift,double load){public double turns(long tick,float dt){double v=shift+(Math.floorMod(tick,720)+dt)/720.;return v-Math.floor(v);}}
 default Pose cfr02$pose(long tick,float dt) {
    long t=cfr02$time();double start=cfr02$load(),s=cfr02$shift(),d=tick>=t&&t!=Long.MIN_VALUE?tick-t+dt:0;
    double on=cfr02$drive()?Math.min(20,d):0,up=Math.min(on,9*(1-start)),peak=Math.min(1,start+up/9);
    double off=Math.min(Math.max(0,d-on),14*peak),v=Math.max(0,peak-off/14);
    double w=up*(start+peak)*.5+(on-up)*peak+off*(peak+v)*.5;
    s+=w/144.;return new Pose(s-Math.floor(s),v);
 }
}