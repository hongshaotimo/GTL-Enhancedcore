package com.gtl.enhancedcore.client.sky;

import com.gtl.enhancedcore.common.config.SkyConfig.Layer;
import org.joml.Vector3f;

import static com.gtl.enhancedcore.client.sky.SkyCalendar.Kind.*;
import static com.gtl.enhancedcore.client.sky.VaultFrame.*;

/** Incident light in linear colour. One evaluation per rendered sky, independent of frame rate.
 * All times are seconds relative to the optical peak, including for a paused or scrubbed take. */
final class SkyResponse {
    final Vector3f axis = new Vector3f(0, 1, 0);
    final Vector3f flux = new Vector3f();
    float shade, power, radius, sharpness, wave, totality;
    private float sunlit;

    private static float ramp(float x) {
        x = Math.clamp(x, 0f, 1f);
        return x*x*(3-2*x);
    }

    // Same asymmetric half-width envelope as strike() in phenomena.glsl.
    private static float beat(float time, float attack, float decay) {
        float u = time / (time < 0 ? attack : decay);
        return Math.abs(u) >= 4 ? 0 : (float) Math.exp(-.69314718f*u*u);
    }

    // Light reflected by the terrain builds over several ticks. Keep the hard
    // sub-frame contact in the local HDR shaders, never in the whole lightmap.
    private static float echo(float age, float rise, float halfLife) {
        if (age < rise) return ramp(age/rise);
        return beat(age-rise, rise, halfLife);
    }

    private void light(float r, float g, float b, float gain) {
        flux.add(r*gain, g*gain, b*gain);
    }

    // A widening front on the celestial sphere. 1-dot avoids acos and remains stable
    // both at the epicentre and when the source is behind the camera.
    private void front(float age, float seconds, float intensity) {
        float q = Math.clamp(age / seconds, 0f, 1f);
        radius = 1.26f*q*q;
        sharpness = 1 / (.046f+.134f*q);
        wave = intensity * ramp(q*7) * ramp((1-q)*5);
    }

    void update(VaultFrame f) {
        evaluate(f, f.shows(Layer.RESONANCE));
    }

    // Only used when surface light is disabled. Never publish this to the terrain or pack.
    void updateOrbit(VaultFrame f) {
        evaluate(f, f.shows(Layer.ORBITAL_LIGHT));
    }

    private void evaluate(VaultFrame f, boolean enabled) {
        flux.zero();
        sunlit = f.daylight();
        shade = power = radius = sharpness = wave = totality = 0;
        if (!enabled) return;
        var k = f.show().kind();
        var track = SkyCues.select(k, f.stage(), f.ceremony());
        if (track == null) return;
        float phase = k == NONE ? f.ceremony() : f.show().phase();
        float t = phase*track.seconds()-track.main().at();
        float visibility = k == NONE ? ramp(phase*9)*ramp((1-phase)*10) : f.show().strength();
        if (k.nightOnly()) visibility *= ramp((.01f-f.sun().y)*9);
        if (k.solar() || k == NONE && f.stage() == SAILS) visibility *= ramp((f.sun().y-.022f)*5);
        visibility *= (1-.81f*f.rain())*(1-.56f*f.storm())*(1-.75f*f.flash());
        if (visibility <= .001f) return;
        float travel = 0, lateral = 0, height = 0;
        switch (k) {
            case ECLIPSE -> {
                // Long penumbra, cooler totality, a thin copper horizon in every direction.
                totality = 1-ramp((Math.abs(phase-.5f)-.008f)/.168f);
                shade = totality*.91f;
                light(1,.32f,.09f,.21f*totality);
            }
            case NOVA -> {
                shade = .323f*beat(t+.274f,.91f,.279f);
                light(.754f,.812f,.981f,echo(t+.031f,.468f,.519f));
                light(1.16f,.938f,.687f,.45f*echo(t-.237f,.727f,1.67f));
                light(.339f,.47f,.85f,.281f*beat(t-1.5f,.93f,6.91f));
                front(t+.035f,2.7f,1.11f);
            }
            case METEORS -> {
                light(.41f,.641f,.92f,.19f*beat(t+3.64f,.54f,1.26f)+.26f*beat(t-2.29f,.44f,1.55f));
                light(1,.511f,.224f,.829f*beat(t-.089f,.189f,.514f)+.27f*beat(t+.29f,.86f,1.34f));
                travel = Math.clamp((.082f+.255f*t+.017f*t*t),-.6f,.72f);
            }
            case PULSAR -> {
                light(.597f,.796f,1.15f,.83f*beat(t-.084f,.248f,.591f));
                light(.432f,.578f,.813f,.453f*beat(t-.58f,.53f,4.84f));
                front(t+.22f,4.35f,2.08f);
            }
            case COMET -> light(.19f,.63f,1,.29f*beat(t,11,18));
            case CONJUNCTION -> light(.58f,.63f,1,.245f*beat(t,10,14));
            case AURORA -> {
                light(.068f,1,.61f,.32f*beat(t,19,23));
                travel = .51f*(float)Math.sin(t*.205);
            }
            case LENS -> {
                shade = .35f*beat(t,5,4);
                light(.58f,.29f,1,.48f*beat(t,1.5f,5));
            }
            case PROMINENCE -> light(1.31f,.468f,.167f,.799f*beat(t-.057f,.272f,.87f)+.31f*beat(t,.6f,2.43f));
            case SHATTER -> {
                // The leading edge belongs to first contact, the longer tail to hot dust.
                light(.82f,.76f,.692f,beat(t-.092f,.228f,.326f));
                light(1,.545f,.266f,.489f*echo(t-.035f,.539f,1.181f));
                light(.762f,.293f,.109f,.219f*beat(t-1.32f,1.12f,2.34f));
                front(t,2.62f,1.03f);
                if (f.defending() && t > 1.5f) {
                    boolean flyby = f.lineage() == SkyLineage.EXPLORATION;
                    boolean dual = f.stage() >= CLOSURE;
                    float first = flyby ? 7.65f : OrbitalDefense.FIRST;
                    float second = flyby ? 10.94f : OrbitalDefense.SECOND;
                    boolean next = dual && t > .5f*(first+second);
                    float local = t - (next ? second : first);
                    float pass = next ? .78f : 1;
                    float shift = ramp((t-1.5f)/4);
                    float blend = dual ? ramp((t-7.7f)/1.6f) : 0;
                    lateral = shift * (flyby ? OrbitalDefense.WELL_X : OrbitalDefense.LEFT
                            + blend * (OrbitalDefense.RIGHT - OrbitalDefense.LEFT));
                    height = shift * (flyby ? OrbitalDefense.WELL_Y : OrbitalDefense.horizon(lateral));
                    float amount = f.portFade();
                    if (flyby) {
                        light(.571f,.826f,1.18f,amount*(.558f*beat(t-first,.51f,1.43f)
                                + (dual ? .393f*beat(t-second,.53f,1.22f) : 0)));
                        light(.619f,.695f,1.01f,.206f*amount*beat(t-9.4f,3.42f,4.36f));
                        front(local+.27f,1.9f,amount*.52f*pass);
                    } else if (f.lineage() == SkyLineage.SOLAR) {
                        light(1.25f,1.056f,.614f,amount*(.744f*echo(t-first+.04f,.371f,.49f)
                                + (dual ? .583f*echo(t-second+.04f,.372f,.44f) : 0)));
                        light(.983f,.622f,.284f,amount*(.36f*beat(t-first-.27f,.4f,1.17f)
                                + (dual ? .28f*beat(t-second-.27f,.4f,1.17f) : 0)));
                        if (local > 0) front(local,1.98f,amount*pass);
                    } else {
                        light(1.27f,.689f,.351f,amount*(.729f*echo(t-first+.041f,.343f,.424f)
                                + (dual ? .57f*echo(t-second+.041f,.326f,.369f) : 0)));
                        light(1,.768f,.517f,amount*pass*.345f*beat(local+.208f,.117f,.146f));
                        light(1.07f,.49f,.19f,amount*pass*.293f*beat(local-.173f,.239f,.79f));
                        if (local > 0) front(local,1.56f,amount*pass);
                    }
                }
            }
            case LAUNCH, REENTRY -> {
                light(1,.548f,.212f,.569f*beat(t,.152f,.719f)+.308f*beat(t,.83f,2.47f));
                travel = Math.clamp(t*.094f,-.48f,.48f);
            }
            case FREIGHT, ASSEMBLY, TRAIN, SERVICE, EXPEDITION -> {
                light(.26f,.81f,1,.30f*beat(t,1.4f,2.8f));
                light(1,.49f,.12f,.25f*beat(t+.12f,.46f,1.09f));
            }
            case SAIL, HARVEST -> light(1,.56f,.136f,.83f*beat(t,3.2f,6.12f));
            case VISITOR -> light(.46f,.28f,1,.51f*beat(t,1.36f,4.7f));
            case SMELT, FOUNDRY -> {
                light(1,.225f,.042f,.63f*beat(t,2.34f,4.42f));
                light(1,.68f,.29f,.36f*beat(t,.43f,1.13f));
            }
            case HOMECOMING -> {
                // Warm running lights as the cradle opens. Impact, then the
                // forward and aft shoes take the weight at +.14 and +.31 s.
                float arrival = beat(t+14,1.72f,3.29f);
                float brakes = beat(t+3.5f,2.34f,1.93f);
                travel = -.114f*arrival+.054f*brakes;
                light(1,.406f,.088f,.419f*arrival+.286f*brakes+.647f*beat(t,.257f,1.32f));
                light(1,.78f,.476f,.592f*beat(t-.146f,.28f,.55f));
                light(1,.303f,.061f,.467f*echo(t-.29f,.518f,3.16f));
                front(t-.064f,3.24f,.817f);
            }
            case CORONATION -> {
                // Hold a soft penumbra during capture. Reflected energy arrives
                // before the broad, warmer plasma front rolls over the sky.
                shade = .296f*beat(t+1.14f,5.6f,1.03f);
                light(1,.531f,.187f,.279f*beat(t+10,1.75f,3.07f));
                light(1,.827f,.52f,1.174f*beat(t-.094f,.369f,.852f));
                light(1,.441f,.102f,.97f*echo(t-.035f,1.072f,4.41f));
                front(t-.049f,5.31f,1.51f);
            }
            case DEPARTURE -> {
                // Each escort pair leaves a dim trace. The flagship crosses at
                // the principal cue, then the trailing slit closes 1.13 s later.
                float escorts = beat(t+27.93f,1.6f,1.87f)+beat(t+18.62f,1.6f,1.87f)+beat(t+9.31f,1.6f,1.87f);
                shade = .218f*beat(t+.41f,1.68f,.283f);
                light(.22f,.516f,1,.298f*escorts+.99f*beat(t-.051f,.32f,.652f));
                light(.462f,.767f,1,.66f*beat(t-1.13f,.383f,.69f));
                light(.301f,.367f,.811f,.447f*echo(t-.883f,1.32f,3.7f));
                front(t-.064f,3.72f,1.41f);
            }
            case CONVERGE, HELIX -> {
                light(1,.53f,.13f,.71f*beat(t,1.5f,4.42f));
                light(1,.91f,.46f,.38f*.71f*beat(t,.64f,1.53f));
                front(t+.4f,4.82f,1.25f);
            }
            case SURVEY, BEACON -> {
                light(.14f,.47f,1,.69f*beat(t,.64f,2.34f));
                light(.49f,.12f,.93f,.45f*.69f*beat(t-1.47f,1.7f,4.29f));
                front(t+.21f,4.05f,1.49f);
            }
            case NONE -> milestone(f.stage(),t);
        }
        if (flux.lengthSquared()+shade*shade < 1e-8f) {
            flux.zero();
            shade = wave = totality = 0;
            return;
        }
        axis.set(f.bearing());
        if (!axis.isFinite() || axis.y < -.04f) {
            axis.set(0,1,0);
            flux.zero();
            shade = wave = totality = 0;
            return;
        }
        if (lateral != 0 || height != 0) {
            float h = (float)Math.hypot(axis.x,axis.z);
            axis.add((-axis.z*lateral-axis.x*axis.y*height)/h, h*height,
                    (axis.x*lateral-axis.z*axis.y*height)/h).normalize();
        } else if (k == METEORS) {
            // Follow the bright bolide in the same rotated tangent plane as squall().
            float turn = .43f+f.show().variant()*.49f;
            float x = (float)Math.cos(turn)*travel, y = (float)Math.sin(turn)*travel;
            float h = (float)Math.hypot(axis.x,axis.z);
            axis.add((-axis.z*x-axis.x*axis.y*y)/h, h*y, (axis.x*x-axis.z*axis.y*y)/h).normalize();
        } else if (travel != 0) axis.rotateY(travel);
        visibility *= ramp((axis.y+.04f)*6);
        flux.mul(visibility);
        shade *= visibility;
        totality *= visibility;
        power = Math.max(shade,Math.max(flux.x,Math.max(flux.y,flux.z)));
    }

    private void milestone(int stage, float t) {
        switch (stage) {
            case FIRST_FLIGHT, FLEET -> light(1,.53f,.21f,.56f*beat(t,.93f,2.15f));
            case OUTPOST, PORT -> light(.22f,.84f,1,.54f*beat(t,.81f,2.13f));
            case RING, SPAN, CLOSURE -> {
                light(.19f,.61f,1,(stage == CLOSURE ? .91f : .43f)*beat(t,.68f,1.72f));
                front(t+.16f,2.99f,1.13f);
            }
            case SAILS -> light(1,.66f,.21f,.93f*beat(t,1.58f,2.3f));
            case IGNITION -> {
                shade = .35f*beat(t+1.54f,1.36f,.88f);
                light(.61f,.86f,1,.68f*beat(t,.41f,.93f));
                light(1,.423f,.072f,1.28f*beat(t-1.08f,1.45f,5.24f));
                front(t+.32f,5.36f,1.46f);
            }
            case GATE -> {
                light(.29f,.18f,1,.82f*beat(t,1.04f,4.29f));
                light(.24f,.89f,1,.47f*beat(t,.62f,1.6f));
                front(t+.3f,4.54f,1.15f);
            }
        }
    }

    // Vanilla's small light table only. Preserve block light and the unlit underground row.
    void colour(int block, int sky, Vector3f rgb) {
        if (sky <= 0 || block >= 15 || power == 0) return;
        float exposure = sky/15f;
        exposure *= exposure*(1-ramp(block/15f));
        float dim = shade*exposure;
        // Daylight is already close to white. Redistribute its channels before adding
        // the reflected light, otherwise the solar branch clips to neutral grey.
        float gain = exposure*.29f*(1-totality)*(1-.82f*sunlit);
        float balance = exposure*sunlit*(1-totality)*.235f;
        rgb.mul(1-.89f*dim-balance*(power-flux.x), 1-.81f*dim-balance*(power-flux.y),
                1-.65f*dim-balance*(power-flux.z)).add(
                gain*flux.x, gain*flux.y, gain*flux.z);
    }
}
