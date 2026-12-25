package com.gtl.enhancedcore.client.sky;

import com.mojang.logging.LogUtils;
import java.util.regex.Pattern;

/**
 * Extend only unambiguous world-sky expressions. The replacement is local to one program in
 * memory. No shader zip edits, extra world passes, hard-coded texture slots, or writes to depth.
 */
public final class SkyComposite {
    public static final String SAMPLER = "gtlOrbitalLayer";
    public static final String FLUX = "gtlCelestialFlux";
    public static final String AXIS = "gtlCelestialAxis";
    private SkyComposite() {}
    private static final String HEADER = "\nuniform sampler2D " + SAMPLER + ";\n";
    private static final Pattern MAIN = Pattern.compile("\\bvoid\\s+main\\s*\\(");

    public static String adapt(String name, String source) {
        if (source == null || name == null || !name.startsWith("deferred") || source.contains(SAMPLER)
                || !SkyCompatibility.allowPack()) return source;
        String pack, hook, uv, dst, through, scale, occult;
        boolean before = false;
        int declaration = 0;
        if (name.equals("deferred4") && source.contains("worldSunVector") && source.contains("texcoord")
                && source.contains("physicalSun") && source.contains("RenderStars") && source.contains("skyColor")
                && source.contains("AtmosphereAbsorption")) {
            pack = "WeatherSystem";
            hook = "sceneData\\s*\\+=\\s*sunmoon\\s*\\*\\s*skyColor\\.a\\s*\\*\\s*AtmosphereAbsorption\\s*\\([^;]+;";
            dst = "sceneData";
            uv = "texcoord";
            through = "skyColor.a";
            scale = "mix(0.96, 7.35, smoothstep(-0.09,0.25,worldSunVector.y))";
            occult = ".81";
        } else if (name.equals("deferred5") && source.contains("screenCoord") && source.contains("RenderSun")
                && source.contains("RenderStars") && source.contains("worldSunVector")
                && source.contains("skyCaptureCoord")) {
            pack = "Derivative";
            hook = "sceneData\\s*\\+=\\s*sunmoon\\s*\\*\\s*transmittance\\s*;";
            dst = "sceneData";
            uv = "screenCoord";
            through = Pattern.compile("\\bsunmoon\\s*\\*=\\s*cloudData\\.a\\s*;").matcher(source).find() ? "cloudData.a"
                                                                                                         : "1.0";
            scale = "mix(0.96, 7.35, smoothstep(-0.09,0.25,worldSunVector.y))";
            occult = ".82";
        } else if (name.equals("deferred3") && source.contains("sun_dir") && source.contains("draw_sky")
                && source.contains("underground_sky_fade") && source.contains("rain_sky")
                && source.contains("atmosphere_transmittance")) {
            pack = "Photon";
            hook = "sky\\s*=\\s*mix\\s*\\(\\s*sky\\s*,\\s*rain_sky[^;]+;";
            uv = "gl_FragCoord.xy / vec2(textureSize(colortex3, 0))";
            dst = "sky";
            through = "1.0";
            scale = "mix(0.60, 2.5, smoothstep(-0.09,0.27,sun_dir.y))";
            occult = ".85";
            var fn = Pattern.compile("\\bvec3\\s+draw_sky\\s*\\(").matcher(source);
            if (!fn.find() || !source.contains("colortex3")) return source;
            declaration = fn.start();
        } else if (name.equals("deferred1") && source.contains("timeBrightness") && source.contains("cloudSampleZ")
                && source.contains("cloudMaxDistance") && source.contains("texCoord")
                && source.contains("cloudViewLength")) {
            pack = "BSL";
            hook = "float\\s+cloudSampleZ\\s*=\\s*z\\s*;";
            before = true;
            uv = "texCoord";
            dst = "color.rgb";
            through = "1.0";
            scale = "mix(0.34, 0.83, timeBrightness)";
            occult = ".86";
        } else
            return source;
        var anchor = Pattern.compile(hook).matcher(source);
        if (!anchor.find()) return source;
        int location = before ? anchor.start() : anchor.end();
        if (anchor.find()) return source;
        if (declaration == 0) {
            var main = MAIN.matcher(source);
            if (!main.find()) return source;
            declaration = main.start();
        }
        if (declaration >= location) return source;
        // This code runs under a per-fragment depth branch. Never use implicit texture derivatives
        // here. Bound transmission and radiance before the pack's temporal/exposure/bloom passes.
        // Negative alpha identifies low atmospheric scatter outside the terrain, below the horizon.
        String code = """

                if (textureSize(gtlOrbitalLayer, 0).x > 1) {
                    vec4 gtlOrbital = textureLod(gtlOrbitalLayer, %1$s, 0.0);
                    float gtlTransmit = clamp(float(%2$s), 0.0, 1.0);
                    if (all(lessThan(abs(gtlOrbital), vec4(64.0))) && gtlTransmit >= 0.0) {
                        float gtlLower = clamp(-gtlOrbital.a, 0.0, 1.0);
                        vec3 gtlLight = clamp(gtlOrbital.rgb, 0.0, 4.0) * (%3$s);
                        float gtlCover = clamp(gtlOrbital.a, 0.0, 1.0) * gtlTransmit;
                        vec3 gtlBase = max(%4$s, vec3(0.0));
                        float gtlDisc = clamp(gtlOrbital.a - 1.0, 0.0, 1.0);
                        float gtlAbsorb = mix(%5$s * gtlCover * gtlTransmit, 1.0, gtlDisc * smoothstep(0.1, 0.85, gtlTransmit));
                        vec3 gtlSky = gtlBase * (1.0 - gtlAbsorb) + gtlLight * gtlTransmit;
                        %4$s = mix(gtlSky, max(gtlBase, gtlLight), gtlLower);
                    }
                }
                """.formatted(uv, through, scale, dst, occult);
        LogUtils.getLogger().info("Civilization sky: {} program {}", pack, name);
        if (before) code = "\nif(z >= 1.0){" + code + "}\n";
        String sky = source.substring(0, declaration) + HEADER + source.substring(declaration, location) + code
                + source.substring(location);
        return ground(pack, sky);
    }

    // A second, independent signature. Only use incident light before block light/emission.
    // Keep the original sky-only integration if a pack revision lacks any of these inputs.
    private static String ground(String pack, String source) {
        if (pack.equals("BSL") || source.contains(FLUX) || source.contains(AXIS)
                || !source.contains("isEyeInWater")) return source;
        boolean photon = pack.equals("Photon");
        String pattern, target, exposure, normal, scale, extra;
        int declaration = source.indexOf(HEADER);
        if (photon) {
            var fn = Pattern.compile("\\bvec3\\s+get_diffuse_lighting\\s*\\(").matcher(source);
            if (!fn.find() || !source.contains("skylight_falloff") || !source.contains("light_levels.y")
                    || !source.contains("get_blocklight_falloff") || !source.contains("material.albedo")) return source;
            declaration = Math.min(declaration, fn.start());
            pattern = "\\blighting\\s*\\+=\\s*skylight\\s*\\*\\s*skylight_falloff\\s*;";
            target = "lighting";
            normal = "normal";
            exposure = "skylight_falloff";
            scale = "0.74 * clamp(ao, 0.0, 1.0)";
            extra = "";
        } else {
            if (!source.contains("mcLightmap.g") || !source.contains("worldNormal")
                    || !source.contains("gbuffer7") || !source.contains("skylight")
                    || !Pattern.compile("\\bsceneData\\s*\\+=\\s*shadow\\s*\\*\\s*diffuse\\s*;").matcher(source).find())
                return source;
            pattern = "\\bsceneData\\s*\\*=\\s*ao\\s*;";
            target = "sceneData";
            normal = "worldNormal";
            exposure = "mcLightmap.g";
            scale = "0.48 * clamp(ao, 0.0, 1.0)";
            extra = "shadow *= gtlDim;";
        }
        var anchor = Pattern.compile(pattern).matcher(source);
        if (declaration < 0 || !anchor.find()) return source;
        int at = anchor.end();
        if (at < declaration || anchor.find()) return source;
        int local = photon ? source.lastIndexOf("get_diffuse_lighting",at) : source.lastIndexOf("void main",at);
        if (local < 0) return source;
        String scope = source.substring(local,at);
        if (!Pattern.compile("\\bvec3\\s+"+normal+"\\b").matcher(scope).find()
                || !Pattern.compile("\\bfloat\\s+ao\\b").matcher(scope).find()
                || !scope.contains(exposure)) return source;
        if (!photon && (!Pattern.compile("\\bvec3\\s+shadow\\s*=").matcher(scope).find()
                || !Pattern.compile("\\bvec2\\s+mcLightmap\\s*=").matcher(scope).find())) return source;

        String header = "\nuniform vec4 "+FLUX+";\nuniform vec4 "+AXIS+";\n";
        // One uniform branch, no textures, no depth reconstruction and no extra pass.
        // The existing skylight channel masks caves. The pack still owns BRDF and exposure.
        String code = """
                if (gtlCelestialAxis.w > 0.0001 && isEyeInWater == 0) {
                    float gtlOpen = clamp(%1$s, 0.0, 1.0);
                    float gtlFace = clamp(dot(%2$s, gtlCelestialAxis.xyz), 0.0, 1.0);
                    vec3 gtlDim = vec3(1.0) - vec3(0.96, 0.91, 0.77) * (gtlOpen * gtlCelestialFlux.a);
                    %3$s *= gtlDim;
                    %4$s
                    %3$s += min(gtlCelestialFlux.rgb, vec3(5.0))
                         * (gtlOpen * (0.23 + 0.77 * gtlFace) * %5$s);
                }
                """.formatted(exposure,normal,target,extra,scale);
        LogUtils.getLogger().info("Civilization sky: {} incident light {}", pack, target);
        String lit = source.substring(0,declaration) + header + source.substring(declaration,at) + "\n" + code
                + source.substring(at);
        return atmosphere(lit, photon);
    }

    // The cloud bank is evaluated by the pack. Carry the same incident light through
    // its final sky colour, keeping cloud detail and the pack's own exposure curve.
    private static String atmosphere(String source, boolean photon) {
        String dir = photon ? "world_dir" : "worldDir";
        String dst = photon ? "scene_color" : "sceneData";
        String atSky = photon ? "\\bscene_color\\s*=\\s*draw_sky\\s*\\(\\s*world_dir\\s*,\\s*atmosphere\\s*\\)\\s*;"
                              : "sceneData = mix\\(gtlSky, max\\(gtlBase, gtlLight\\), gtlLower\\);";
        var anchor = Pattern.compile(atSky).matcher(source);
        if (!anchor.find()) return source;
        int at = anchor.end();
        if (anchor.find() || !Pattern.compile("\\bvec3\\s+"+dir+"\\s*=\\s*normalize\\b")
                .matcher(source).region(0,at).find()) return source;
        String code = """
                if (gtlCelestialAxis.w > 0.0001 && isEyeInWater == 0) {
                    float gtlMu = clamp(dot(%1$s, gtlCelestialAxis.xyz), 0.0, 1.0);
                    float gtlHorizon = smoothstep(-0.06, 0.24, %1$s.y);
                    float gtlAir = gtlHorizon * (0.07 + gtlMu * gtlMu * (0.18 + 0.75 * gtlMu));
                    float gtlScatter = min(0.075, 0.17 * max(%2$s.g, 0.0)) + %3$s;
                    %2$s *= vec3(1.0) - vec3(0.81, 0.75, 0.63) * gtlCelestialFlux.a;
                    %2$s += min(gtlCelestialFlux.rgb, vec3(5.0)) * (gtlAir * gtlScatter);
                }
                """.formatted(dir,dst,photon ? "0.018" : "0.038 * (1.0 - gtlTransmit)");
        return source.substring(0,at) + "\n" + code + source.substring(at);
    }
}
